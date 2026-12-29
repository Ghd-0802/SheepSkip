package com.sheepskip.app.priv

import android.content.Context
import android.os.SystemClock

/**
 * 特权通道（Shizuku / root / ADB）读取当前聚焦窗口与顶层 Activity。
 * 行业工具常用的 `dumpsys window` / `dumpsys activity` 方式：
 *  - mCurrentFocus / mFocusedApp 给出当前获得焦点的窗口标题（Activity 或底部弹窗/Dialog 类名）；
 *  - topResumedActivity / mResumedActivity 给出真正的顶层 Activity。
 * 仅由后台线程调用，单次命令有超时；无特权通道时短暂缓存不可用状态，避免频繁探测。
 */
internal object TopActivityProbe {
    private const val COMMAND =
        "dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' ; " +
            "dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity' | head -n 2 ; " +
            "dumpsys activity top | grep -E 'Active fragments|FragmentRecord|Dialog|BottomSheet' | head -n 30"
    private val windowToken = Regex("""Window\{[^}]*?\s+u\d+\s+([A-Za-z0-9_.]+)/([A-Za-z0-9_.$]+)""")
    private val recordToken = Regex("""ActivityRecord\{[^}]*?\s+u\d+\s+([A-Za-z0-9_.]+)/([A-Za-z0-9_.$]+)""")
    private val qualifiedClass = Regex("""([A-Za-z_][A-Za-z0-9_]*(?:\.[A-Za-z0-9_]+)+)""")

    data class Top(val pkg: String, val focusedClass: String?, val resumedClass: String?)

    @Volatile private var unavailableUntil = 0L

    fun query(context: Context, timeoutMs: Long = 1_500L): Top? {
        val now = SystemClock.elapsedRealtime()
        if (now < unavailableUntil) return null
        val channel = runCatching { Privilege.detect(context) }.getOrNull()
        if (channel == null || channel == Privilege.Channel.NONE) {
            unavailableUntil = now + 8_000L
            return null
        }
        val result = runCatching { Privilege.exec(context, channel, COMMAND, timeoutMs) }.getOrNull() ?: return null
        return parse(result.output)
    }

    /** 解析 dumpsys 输出中的聚焦窗口与顶层 Activity（独立函数便于单测）。 */
    internal fun parse(raw: String): Top? {
        val text = raw
        if (text.isBlank()) return null
        var focusedPkg: String? = null
        var focusedClass: String? = null
        var focusedAppPkg: String? = null
        var focusedAppClass: String? = null
        var resumedPkg: String? = null
        var resumedClass: String? = null
        for (line in text.lineSequence()) {
            val trimmed = line.trim()
            when {
                trimmed.startsWith("mCurrentFocus") -> {
                    val m = windowToken.find(trimmed) ?: continue
                    focusedPkg = m.groupValues[1]
                    focusedClass = m.groupValues[2].let { if (it.startsWith('.')) focusedPkg + it else it }
                }
                trimmed.startsWith("mFocusedApp") -> {
                    val m = recordToken.find(trimmed) ?: continue
                    focusedAppPkg = m.groupValues[1]
                    focusedAppClass = m.groupValues[2].let { if (it.startsWith('.')) focusedAppPkg + it else it }
                }
                trimmed.startsWith("topResumedActivity") || trimmed.startsWith("mResumedActivity") -> {
                    val m = recordToken.find(trimmed) ?: continue
                    resumedPkg = m.groupValues[1]
                    resumedClass = m.groupValues[2].let { if (it.startsWith('.')) resumedPkg + it else it }
                }
            }
        }
        val pkg = focusedPkg ?: resumedPkg ?: focusedAppPkg ?: return null
        val dialogFragment = fragmentDialogClass(text)
        // 底部弹窗常是 DialogFragment：部分 ROM 的 mCurrentFocus 仍显示宿主 Activity，
        // 真正的弹窗类只出现在 dumpsys activity top 的 Active fragments / FragmentRecord 里。
        val focused = when {
            focusedClass != null && focusedClass.endsWith("Dialog") -> focusedClass
            dialogFragment != null -> dialogFragment
            else -> focusedClass?.takeIf { focusedPkg == pkg }
        }
        val resumed = (resumedClass?.takeIf { resumedPkg == pkg })
            ?: focusedAppClass?.takeIf { focusedAppPkg == pkg }
        return Top(pkg, focused, resumed)
    }

    /** 从 dumpsys activity top 的 fragment 列表提取当前 Dialog/BottomSheetDialog 类名（排除系统框架类）。 */
    internal fun fragmentDialogClass(raw: String): String? {
        for (line in raw.lineSequence()) {
            val trimmed = line.trim()
            if (!(trimmed.contains("FragmentRecord") || trimmed.contains("Active fragments") ||
                    trimmed.contains("Dialog") || trimmed.contains("BottomSheet"))) continue
            for (match in qualifiedClass.findAll(trimmed)) {
                val name = match.groupValues[1]
                if (name.startsWith("android.") || name.startsWith("androidx.") ||
                    name.startsWith("com.android.") || name.startsWith("com.google.android.")) continue
                if (name.endsWith("Dialog") || name.endsWith("BottomSheetDialog")) return name
            }
        }
        return null
    }
}
