package com.sheepskip.app.priv

import android.content.Context
import android.os.SystemClock

/**
 * 特权通道（Shizuku / root / ADB）读取当前聚焦窗口与顶层 Activity。
 *
 * 快通道（高频、短超时）：`dumpsys window` 的 `mCurrentFocus`/`mFocusedApp` 与
 * `dumpsys activity activities` 的 `topResumedActivity`，用于实时显示与事件兜底。
 * 慢通道（独立线程、低频、单独超时并缓存）：`dumpsys activity top` 的
 * `Active fragments`/`FragmentRecord`，补充 DialogFragment/BottomSheetDialog 类名
 * （部分 ROM 的 mCurrentFocus 在弹窗时仍显示宿主 Activity）。
 */
internal object TopActivityProbe {
    private const val FAST_COMMAND =
        "dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' ; " +
            "dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity' | head -n 2"
    private const val FRAGMENT_COMMAND =
        "dumpsys activity top | grep -E 'Active fragments|FragmentRecord' | head -n 20"
    private val windowToken = Regex("""Window\{[^}]*?\s+u\d+\s+([A-Za-z0-9_.]+)/([A-Za-z0-9_.$]+)""")
    private val recordToken = Regex("""ActivityRecord\{[^}]*?\s+u\d+\s+([A-Za-z0-9_.]+)/([A-Za-z0-9_.$]+)""")
    private val qualifiedClass = Regex("""([A-Za-z_][A-Za-z0-9_]*(?:\.[A-Za-z0-9_]+)+)""")

    data class Top(val pkg: String, val focusedClass: String?, val resumedClass: String?)

    @Volatile private var unavailableUntil = 0L
    @Volatile private var fragmentDialog: String? = null
    @Volatile private var fragmentAt = 0L
    @Volatile private var fragmentRequestAt = 0L
    @Volatile private var fragmentInFlight = false

    /** 快通道：单次命令硬超时（默认 1.2 秒），不包含耗时的 dumpsys activity top。 */
    fun query(context: Context, timeoutMs: Long = 1_200L): Top? {
        val now = SystemClock.elapsedRealtime()
        if (now < unavailableUntil) return null
        val channel = channel(context) ?: return null
        val result = runCatching { Privilege.exec(context, channel, FAST_COMMAND, timeoutMs) }.getOrNull() ?: return null
        return parse(result.output)
    }

    private fun channel(context: Context): Privilege.Channel? {
        val channel = runCatching { Privilege.detect(context) }.getOrNull()
        if (channel == null || channel == Privilege.Channel.NONE) {
            unavailableUntil = SystemClock.elapsedRealtime() + 8_000L
            return null
        }
        return channel
    }

    /** 当前活跃的 DialogFragment/BottomSheetDialog 类（4 秒内有效），由后台低频查询更新。 */
    fun currentFragmentDialog(): String? =
        fragmentDialog?.takeIf { SystemClock.elapsedRealtime() - fragmentAt <= 4_000L }

    /** 后台低频查询 Active fragments；独立线程，不阻塞快速探测，同一时间只跑一个。 */
    fun requestFragmentDialog(context: Context) {
        val now = SystemClock.elapsedRealtime()
        if (now - fragmentRequestAt < 1_500L || fragmentInFlight) return
        fragmentRequestAt = now
        fragmentInFlight = true
        Thread {
            try {
                val channel = channel(context) ?: return@Thread
                val result = runCatching { Privilege.exec(context, channel, FRAGMENT_COMMAND, 2_500L) }.getOrNull()
                val raw = result?.output.orEmpty()
                if (raw.isNotBlank()) {
                    val cls = fragmentDialogClass(raw)
                    if (cls != null) {
                        fragmentDialog = cls
                        fragmentAt = SystemClock.elapsedRealtime()
                    } else if (SystemClock.elapsedRealtime() - fragmentAt > 6_000L) {
                        fragmentDialog = null
                    }
                }
            } finally {
                fragmentInFlight = false
            }
        }.apply { name = "sheepskip-fragment-probe"; isDaemon = true }.start()
    }

    /** 解析快通道 dumpsys 输出中的聚焦窗口与顶层 Activity（独立函数便于单测）。 */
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
