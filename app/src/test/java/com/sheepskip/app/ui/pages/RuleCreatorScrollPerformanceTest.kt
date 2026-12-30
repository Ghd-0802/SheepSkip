package com.sheepskip.app.ui.pages

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 规则编辑器护栏：元素规则必须位于第③步「规则配置」卡片内部，且编辑页关闭标题毛玻璃逐帧重模糊。 */
class RuleCreatorScrollPerformanceTest {
    private val root = File("src/main/java/com/sheepskip/app")

    @Test fun elementRuleCardsStayInsideStepThreeConfigCard() {
        val page = root.resolve("ui/pages/RuleCreatorPage.kt").readText()
        assertFalse("元素规则不得再作为第③步卡片之外的独立 Lazy item", page.contains("itemsIndexed(spec.elements"))
        assertFalse(page.contains("import androidx.compose.foundation.lazy.itemsIndexed"))
        assertTrue(page.contains("spec.elements.forEachIndexed { index, rule ->"))
        assertTrue(page.contains("key(rule.id)"))
        assertTrue(page.contains("filterNot { it.id == rule.id }"))
        val stepThree = page.substringAfter("Text(\"③ 规则配置\"").substringBefore("FinalActionSection(")
        assertTrue("ElementRuleCard 必须位于第③步规则配置卡片内部", stepThree.contains("ElementRuleCard("))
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
