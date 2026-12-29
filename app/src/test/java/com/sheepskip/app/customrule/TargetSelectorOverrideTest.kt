package com.sheepskip.app.customrule

import com.sheepskip.app.ai.AiSnapshotNode
import com.sheepskip.app.engine.GkdRuleDocument
import com.sheepskip.app.engine.SkipType
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TargetSelectorOverrideTest {
    private fun node(id: Int, pid: Int, vararg attrs: Pair<String, Any>) = AiSnapshotNode(id, pid, buildJsonObject {
        for ((key, value) in attrs) when (value) {
            is Int -> put(key, value)
            is Boolean -> put(key, value)
            else -> put(key, value.toString())
        }
    })

    private val mute = node(1, 0,
        "vid" to "btn_mute", "name" to "android.widget.Button", "text" to "静音",
        "left" to 100, "top" to 200, "right" to 180, "bottom" to 260, "width" to 80, "height" to 60,
        "visibleToUser" to true)

    private fun identity(node: AiSnapshotNode) = requireNotNull(
        ElementSelectorBuilder.identityOf(node, "com.demo.app", 1000L, 5))

    private val window = SnapshotRef(1000L, 5, "com.demo.app", "com.demo.app.MainActivity", 1080, 2400)

    private fun baseSpec() = CustomRuleSpec(
        pkg = "com.demo.app", appName = "Demo", name = "中心点击静音",
        skipType = SkipType.FEATURE.key, matchWindow = window,
        elements = listOf(ElementRule("1", "元素规则1", identity(mute), MatchMode.EXISTS)),
        action = FinalAction(ActionType.CLICK_CENTER, targetElement = identity(mute)),
    )

    @Test fun targetSelectorOverrideIsUsedByCompilerAndRoundTripsBuilderMetadata() {
        val manual = "[vid=\"btn_mute\"][visibleToUser=true][width=80]"
        val spec = baseSpec().copy(action = baseSpec().action.copy(targetSelectorOverride = manual))
        assertTrue(CustomRuleSpecs.validate(spec).isEmpty())
        assertEquals(manual, CustomRuleSpecs.effectiveTargetSelector(spec.action))
        val rule = GkdRuleDocument.load(CustomRuleCompiler.compile(spec, "user:com.demo.app:70", 70L, 5)).models.single()
        rule.compile()
        assertTrue(rule.valid)
        val nativeJson = requireNotNull(rule.nativeRuleJson)
        assertTrue(nativeJson.contains(manual.replace("\"", "\\\"")) || nativeJson.contains(manual))
        val restored = requireNotNull(GkdRuleDocument.customBuilder(rule))
        assertEquals(manual, restored.action.targetSelectorOverride)
        assertEquals(manual, CustomRuleSpecs.effectiveTargetSelector(restored.action))
        // JSON 序列化往返保留手动定位规则。
        val json = Json.encodeToString(CustomRuleSpec.serializer(), spec)
        val decoded = Json.decodeFromString(CustomRuleSpec.serializer(), json)
        assertEquals(manual, decoded.action.targetSelectorOverride)
    }

    @Test fun blankManualTargetSelectorFailsValidationAndNullFallsBackToSnapshotSelector() {
        val spec = baseSpec()
        assertEquals(identity(mute).selector, CustomRuleSpecs.effectiveTargetSelector(spec.action))
        assertNull(spec.action.targetSelectorOverride)
        val blank = spec.copy(action = spec.action.copy(targetSelectorOverride = "   "))
        assertTrue(CustomRuleSpecs.validate(blank).any { it.contains("请填写目标元素定位规则") })
        val cleared = spec.copy(action = spec.action.copy(targetSelectorOverride = null))
        assertEquals(identity(mute).selector, CustomRuleSpecs.effectiveTargetSelector(cleared.action))
        assertTrue(CustomRuleSpecs.validate(cleared).isEmpty())
    }
}
