package com.sheepskip.app.ui.pages

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 规则编辑器滚动性能与布局护栏：
 * 1) 内容项少但每项都是重型表单，使用 verticalScroll(Column)：滚动只改变 placement，
 *    不在每帧重新组合/测量 Lazy item；元素规则仍在第③步「规则配置」同一张 LSCard 内部。
 * 2) 每张 LSCard / ElementRuleCard 保留 Modifier.clip(shape) GraphicsLayer 缓存。
 * 3) 编辑页关闭标题 Haze 毛玻璃的逐帧重模糊。
 */
class RuleCreatorScrollPerformanceTest {
    private val root = File("src/main/java/com/sheepskip/app")

    @Test fun editorUsesVerticalScrollInsteadOfLazyColumn() {
        val page = root.resolve("ui/pages/RuleCreatorPage.kt").readText()
        assertTrue(page.contains("val scroll = rememberScrollState()"))
        assertTrue(page.contains(".verticalScroll(scroll)"))
        assertFalse("规则编辑器不得再用 LazyColumn 逐帧测量重型 item", page.contains("LazyColumn("))
        assertFalse(page.contains("itemsIndexed(spec.elements"))
        assertFalse(page.contains("StepThreeCardSegment("))
    }

    @Test fun elementRuleCardsStayInsideStepThreeConfigCard() {
        val page = root.resolve("ui/pages/RuleCreatorPage.kt").readText()
        val stepThree = page.substringAfter("Text(\"③ 规则配置\"").substringBefore("FinalActionSection(")
        assertTrue("ElementRuleCard 必须位于第③步规则配置卡片内部", stepThree.contains("ElementRuleCard("))
        assertTrue(stepThree.contains("spec.elements.forEachIndexed { index, rule ->"))
        assertTrue(stepThree.contains("key(rule.id)"))
        assertTrue(stepThree.contains("filterNot { it.id == rule.id }"))
        assertTrue("第③步与元素卡必须在同一个 LSCard 内", stepThree.contains("LSCard {"))
    }

    @Test fun cardsKeepClipGraphicsLayersAndEditorDisablesHeaderHazeBlur() {
        val page = root.resolve("ui/pages/RuleCreatorPage.kt").readText()
        val elements = root.resolve("ui/pages/RuleCreatorElements.kt").readText()
        val header = root.resolve("ui/CollapsingHeader.kt").readText()
        assertTrue(page.contains("LSCard {"))
        assertTrue(elements.contains(".clip(RoundedCornerShape(16.dp)).background(c.choicePillBg.copy(alpha = 0.55f))"))
        assertTrue(page.contains("glassBlur = false"))
        assertTrue(header.contains("enableBlur: Boolean = true"))
        assertTrue(header.contains("val blur = enableBlur && UiCompatibility.blurEnabled"))
        assertTrue(header.contains("glassBlur: Boolean = true"))
    }
}
