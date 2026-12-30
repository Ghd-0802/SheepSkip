package com.sheepskip.app.customrule

import com.sheepskip.app.ai.AiSnapshotNode
import com.sheepskip.app.engine.ActionKind
import com.sheepskip.app.engine.GkdRuleDocument
import com.sheepskip.app.engine.SkipType
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OffsetClickTest {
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

    @Test fun offsetPercentIsRelativeToElementCenterAndSize() {
        val el = identity(mute)
        // 元素中心 (140,230)，宽 80 高 60；快照 1080x2400。
        val rightDown = requireNotNull(OffsetClickMath.offsetPercent(el, 1080, 2400, NormPoint(160f / 1080f, 245f / 2400f)))
        assertEquals(25f, rightDown.first, 0.001f)
        assertEquals(25f, rightDown.second, 0.001f)
        val topLeft = requireNotNull(OffsetClickMath.offsetPercent(el, 1080, 2400, NormPoint(100f / 1080f, 200f / 2400f)))
        assertEquals(-50f, topLeft.first, 0.001f)
        assertEquals(-50f, topLeft.second, 0.001f)
        val center = requireNotNull(OffsetClickMath.offsetPercent(el, 1080, 2400, NormPoint(140f / 1080f, 230f / 2400f)))
        assertEquals(0f, center.first, 0.001f)
        assertEquals(0f, center.second, 0.001f)
        assertNull(OffsetClickMath.offsetPercent(el.copy(bounds = emptyList()), 1080, 2400, NormPoint(0.5f, 0.5f)))
        assertNull(OffsetClickMath.offsetPercent(el, 0, 2400, NormPoint(0.5f, 0.5f)))
    }

    @Test fun offsetClickCompilesToElementRelativeClickCenterPosition() {
        val spec = CustomRuleSpec(
            pkg = "com.demo.app", appName = "Demo", name = "偏移点击静音",
            skipType = SkipType.FEATURE.key, matchWindow = window,
            elements = listOf(ElementRule("1", "元素规则1", identity(mute), MatchMode.EXISTS)),
            action = FinalAction(
                type = ActionType.OFFSET_CLICK,
                targetElement = identity(mute),
                offsetXPercent = 25f,
                offsetYPercent = -12.5f,
            ),
        )
        assertTrue(CustomRuleSpecs.validate(spec).isEmpty())
        val rule = GkdRuleDocument.load(CustomRuleCompiler.compile(spec, "user:com.demo.app:80", 80L, 6)).models.single()
        rule.compile()
        assertTrue(rule.valid)
        assertEquals(ActionKind.CLICK_CENTER, rule.actionKind)
        val json = requireNotNull(rule.nativeRuleJson)
        // clickX = left + width * (0.5 + 0.25) = 100 + 80*0.75 = 160；clickY = top + height*(0.5-0.125) = 200+60*0.375=222.5
        assertTrue(json.contains("width * 0.75000"))
        assertTrue(json.contains("height * 0.37500"))
        assertTrue(json.contains("[vid=\\\"btn_mute\\\"][visibleToUser=true]"))
        val restored = requireNotNull(GkdRuleDocument.customBuilder(rule))
        assertEquals(ActionType.OFFSET_CLICK, restored.action.type)
        assertEquals(25f, restored.action.offsetXPercent)
        assertEquals(-12.5f, restored.action.offsetYPercent)
        assertEquals(identity(mute), restored.action.targetElement)
        val roundTrip = Json.decodeFromString(CustomRuleSpec.serializer(), Json.encodeToString(CustomRuleSpec.serializer(), spec))
        assertEquals(ActionType.OFFSET_CLICK, roundTrip.action.type)
        assertEquals(25f, roundTrip.action.offsetXPercent)
        assertEquals(-12.5f, roundTrip.action.offsetYPercent)
    }

    @Test fun offsetClickRequiresElementAndPickedPoint() {
        val base = CustomRuleSpec(
            pkg = "com.demo.app", appName = "Demo", name = "偏移点击",
            matchWindow = window,
            elements = listOf(ElementRule("1", "元素1", identity(mute), MatchMode.EXISTS)),
            action = FinalAction(ActionType.OFFSET_CLICK, targetElement = identity(mute)),
        )
        val missingPoint = CustomRuleSpecs.validate(base)
        assertTrue(missingPoint.any { it.contains("请点选偏移坐标") })
        val missingElement = CustomRuleSpecs.validate(base.copy(action = base.action.copy(targetElement = null)))
        assertTrue(missingElement.any { it.contains("请设置偏移点击的目标元素") })
        val ok = base.copy(action = base.action.copy(offsetXPercent = 10f, offsetYPercent = -5f))
        assertTrue(CustomRuleSpecs.validate(ok).isEmpty())
        val blankTarget = ok.copy(action = ok.action.copy(targetSelectorOverride = "   "))
        assertTrue(CustomRuleSpecs.validate(blankTarget).any { it.contains("请填写目标元素定位规则") })
        assertNotNull(OffsetClickMath.offsetPercent(ok.action.targetElement!!, 1080, 2400, NormPoint(0.5f, 0.5f)))
    }
}
