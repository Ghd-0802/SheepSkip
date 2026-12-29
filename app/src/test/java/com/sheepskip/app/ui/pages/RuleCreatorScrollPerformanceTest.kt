package com.sheepskip.app.ui.pages

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 规则编辑器滚动性能护栏：元素规则必须是独立 Lazy 条目，且编辑页关闭标题毛玻璃逐帧重模糊。 */
class RuleCreatorScrollPerformanceTest {
    private val root = File("src/main/java/com/sheepskip/app")

    @Test fun elementRuleCardsAreIndependentLazyItems() {
        val page = root.resolve("ui/pages/RuleCreatorPage.kt").readText()
        assertTrue(page.contains("import androidx.compose.foundation.lazy.itemsIndexed"))
        assertTrue(page.contains("itemsIndexed(spec.elements, key = { _, item -> item.id })"))
        assertFalse("不得再把所有元素卡片塞进同一个 item 的 Column", page.contains("spec.elements.forEachIndexed { index, rule ->"))
        assertTrue(page.contains("filterNot { it.id == rule.id }"))
    }

    @Test fun editorDisablesPerFrameHeaderHazeBlur() {
        val page = root.resolve("ui/pages/RuleCreatorPage.kt").readText()
        assertTrue(page.contains("glassBlur = false"))
        val header = root.resolve("ui/CollapsingHeader.kt").readText()
        assertTrue(header.contains("enableBlur: Boolean = true"))
        assertTrue(header.contains("val blur = enableBlur && UiCompatibility.blurEnabled"))
        assertTrue(header.contains("glassBlur: Boolean = true"))
        assertTrue(header.contains("if (glassBlur) Modifier.compatHazeSource(source) else Modifier"))
    }
}
