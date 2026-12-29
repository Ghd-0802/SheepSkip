package com.sheepskip.app.priv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 特权 dumpsys 输出解析：区分底部弹窗 Dialog 类与顶层 MainActivity。 */
class TopActivityProbeTest {
    @Test fun focusedDialogWindowIsDistinctFromTopResumedMainActivity() {
        val raw = """
              mCurrentFocus=Window{2f3a1b u0 com.luna.music/com.luna.common.arch.page.fragment.dialog.actionsheet.DesignLabMorePanelBottomSheetDialog}
              mFocusedApp=ActivityRecord{4c8d2e u0 com.luna.music/.biz.LaunchActivity t4521}
              topResumedActivity=ActivityRecord{7a9b0c u0 com.luna.music/com.luna.biz.main.main.MainActivity t4521}
        """.trimIndent()
        val top = requireNotNull(TopActivityProbe.parse(raw))
        assertEquals("com.luna.music", top.pkg)
        assertEquals(
            "com.luna.common.arch.page.fragment.dialog.actionsheet.DesignLabMorePanelBottomSheetDialog",
            top.focusedClass,
        )
        assertEquals("com.luna.biz.main.main.MainActivity", top.resumedClass)
    }

    @Test fun shortActivityNameIsExpandedAndMissingFocusFallsBackToResumed() {
        val shortName = " topResumedActivity=ActivityRecord{7a9b0c u0 com.luna.music/.MainActivity t4521}"
        val top = requireNotNull(TopActivityProbe.parse(shortName))
        assertEquals("com.luna.music", top.pkg)
        assertNull(top.focusedClass)
        assertEquals("com.luna.music.MainActivity", top.resumedClass)
        assertNull(TopActivityProbe.parse(""))
        assertNull(TopActivityProbe.parse("mCurrentFocus=null"))
    }

    @Test fun dialogFragmentClassIsRecoveredFromActiveFragmentsWhenFocusShowsHostActivity() {
        val raw = """
              mCurrentFocus=Window{2f3a1b u0 com.luna.music/com.luna.biz.main.main.MainActivity}
              mFocusedApp=ActivityRecord{4c8d2e u0 com.luna.music/com.luna.biz.main.main.MainActivity t4521}
              topResumedActivity=ActivityRecord{7a9b0c u0 com.luna.music/com.luna.biz.main.main.MainActivity t4521}
                Active fragments:
                  FragmentRecord{9d1e2f u0 com.luna.music/com.luna.common.arch.page.fragment.dialog.actionsheet.DesignLabMorePanelBottomSheetDialog}
        """.trimIndent()
        val top = requireNotNull(TopActivityProbe.parse(raw))
        assertEquals("com.luna.music", top.pkg)
        assertEquals(
            "com.luna.common.arch.page.fragment.dialog.actionsheet.DesignLabMorePanelBottomSheetDialog",
            top.focusedClass,
        )
        assertEquals("com.luna.biz.main.main.MainActivity", top.resumedClass)
        assertNull(TopActivityProbe.fragmentDialogClass("FragmentRecord{1 u0 com.luna.music/com.luna.music.ui.HomeFragment}"))
    }
}
