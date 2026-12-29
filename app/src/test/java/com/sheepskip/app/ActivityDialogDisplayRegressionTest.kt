package com.sheepskip.app

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 悬浮层/底部弹窗 Activity 识别回归护栏（2026-12-29 R42 复盘）。
 *
 * 设备实测（Xiaomi HyperOS / Android 17）：Dialog 的 TYPE_WINDOW_STATE_CHANGED 事件
 * className 就是真实 Dialog 子类名（AOSP Dialog.dispatchPopulateAccessibilityEvent 设置），
 * 而 dumpsys window 的 mCurrentFocus 与窗口标题只有宿主 MainActivity。
 * 之前页面缓存刷新写在 READY_FOR_DEVICE 提前 return 之后的 when(eventType) 分支里，
 * 事件永远走不到那段代码，导致只能依赖 dumpsys 特权探测（又慢又不准）。
 *
 * 这些断言防止再次把事件入口的页面记录挪到提前 return 之后，或重新引入高频 dumpsys 探测。
 */
class ActivityDialogDisplayRegressionTest {
    private val service = File("src/main/java/com/sheepskip/app/SkipService.kt").readText()
    private val engine = File("src/main/java/com/sheepskip/app/engine/RuleEngine.kt").readText()

    @Test fun windowStateEventRecordsDisplayBeforeReadyForDeviceEarlyReturn() {
        val dispatch = service.substringAfter("private fun dispatchAccessibilityEvent(")
        val record = dispatch.indexOf("recordDisplayFromEvent(evPkg, event.className?.toString())")
        val nativeBranch = dispatch.indexOf("e.enqueueNativeEvent(event)")
        assertTrue("dispatch 必须调用 recordDisplayFromEvent", record >= 0)
        assertTrue("recordDisplayFromEvent 必须在 READY_FOR_DEVICE/enqueueNativeEvent 提前返回之前", nativeBranch > record)
        assertTrue(dispatch.contains("if (t == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) recordDisplayFromEvent"))
    }

    @Test fun eventPageRecorderAcceptsDialogSubclassAndCachesIt() {
        val recorder = service.substringAfter("private fun recordDisplayFromEvent(")
            .substringBefore("internal fun rememberDisplayActivity(")
        assertTrue(recorder.contains("displayEventPage(pkg, cls, null)"))
        assertTrue(recorder.contains("rememberDisplayActivity(pkg, page)"))
        val displayEventPage = service.substringAfter("private fun displayEventPage(")
            .substringBefore("private fun acceptableTitle(")
        assertTrue(displayEventPage.contains("cls.endsWith(\"Dialog\")"))
        assertTrue(displayEventPage.contains("learningPageAllowed(pkg, it, packageName)"))
    }

    @Test fun displayPrefersEventCacheOverWindowStackTitles() {
        val display = engine.substringAfter("internal fun displayActivity()")
            .substringBefore("private var lastWinEventAt")
        val eventCache = display.indexOf("newestResolvedActivity()")
        val windowStack = display.indexOf("resolveWindowActivity()")
        assertTrue("displayActivity 必须先读事件缓存", eventCache >= 0 && windowStack > eventCache)
        val newest = service.substringAfter("internal fun newestResolvedActivity()")
            .substringBefore("private fun recordDisplayFromEvent(")
        assertTrue(newest.contains("displayPageActivity"))
        assertFalse("显示层不再使用特权探测结果", newest.contains("privilegedPage"))
    }

    @Test fun noPeriodicDumpsysPrivilegeProbeInServiceRuntime() {
        assertFalse("SkipService 运行期不得再起 dumpsys 特权探测", service.contains("requestPrivilegedActivityProbe("))
        assertFalse("SkipService 运行期不得调用 TopActivityProbe.query", service.contains("TopActivityProbe.query"))
        assertFalse(service.contains("sheepskip-top-activity"))
    }

    @Test fun windowStackFallbackUsesEventConfirmedDialogBeforeLastHostActivity() {
        val fallback = service.substringAfter("internal fun resolveWindowActivity(")
            .substringBefore("private fun verifiedActivity(")
        assertTrue(fallback.contains("displayPageActivity?.takeIf"))
        assertTrue(fallback.contains("displayPagePkg == pkg"))
        assertTrue(fallback.contains("?: lastRealActivity[pkg]"))
    }
}
