package com.sheepskip.app.ui.pages

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 规则编辑器护栏：元素规则视觉上属于第③步同一张连续卡片，但每张卡是独立 Lazy item（避免整块测量卡顿）；编辑页关闭标题毛玻璃。 */
class RuleCreatorScrollPerformanceTest {
    private val root = File("src/main/java/com/sheepskip/app")

    @Test fun elementRuleCardsStayInsideStepThreeCardAsIndependentLazySegments() {
        val page = root.resolve("ui/pages/RuleCreatorPage.kt").readText()
        assertTrue(page.contains("import androidx.compose.foundation.lazy.itemsIndexed"))
        assertTrue(page.contains("itemsIndexed(spec.elements, key = { _, item -> \"creator-step3-el:${'$'}{item.id}\" })"))
        assertTrue(page.contains("StepThreeCardSegment("))
        assertTrue(page.contains("first = true,"))
        assertTrue(page.contains("last = spec.elements.isEmpty()"))
        assertTrue(page.contains("last = index == spec.elements.lastIndex"))
        assertFalse("不得把所有元素卡片塞回同一个 Column 测量", page.contains("spec.elements.forEachIndexed { index, rule ->"))
        assertTrue(page.contains("key(rule.id)"))
        assertTrue(page.contains("filterNot { it.id == rule.id }"))
        val stepThree = page.substringAfter("Text(\"③ 规则配置\"").substringBefore("FinalActionSection(")
        assertTrue("ElementRuleCard 必须仍位于第③步连续卡片片段内", stepThree.contains("StepThreeCardSegment(") && stepThree.contains("ElementRuleCard("))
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
