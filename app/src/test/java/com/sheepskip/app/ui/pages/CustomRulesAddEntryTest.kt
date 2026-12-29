package com.sheepskip.app.ui.pages

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** 自定义名单（APP 列表根页与某个应用规则页）都要有「添加自定义规则」入口，并带上当前应用上下文。 */
class CustomRulesAddEntryTest {
    private val root = File("src/main/java/com/sheepskip/app")

    @Test fun customListRootAndPerAppPagesExposeAddRuleButton() {
        val page = root.resolve("ui/pages/CustomRulesPage.kt").readText()
        assertTrue(page.contains("onCreateRule: (pkg: String?, appName: String) -> Unit"))
        assertTrue(page.contains("CustomRuleAddButton(\"添加自定义规则\") { if (!saving) onCreateRule(null, \"\") }"))
        assertTrue(page.contains("onCreateRule(page.takeIf { it.isNotBlank() }, label(page))"))
        assertTrue(page.contains("private fun CustomRuleAddButton("))
    }

    @Test fun creatorAcceptsPrefilledAppForNewRulesAndHostWiresIt() {
        val creator = root.resolve("ui/pages/RuleCreatorPage.kt").readText()
        assertTrue(creator.contains("newPkg: String? = null"))
        assertTrue(creator.contains("newAppName: String = \"\""))
        assertTrue(creator.contains("pkg = newPkg.orEmpty()"))
        val host = root.resolve("MainActivity.kt").readText()
        assertTrue(host.contains("onCreateRule = { pkg, appName ->"))
        assertTrue(host.contains("ruleCreatorNewPkg = pkg; ruleCreatorNewApp = appName; showRuleCreator = true"))
        assertTrue(host.contains("newPkg = ruleCreatorNewPkg, newAppName = ruleCreatorNewApp"))
    }
}
