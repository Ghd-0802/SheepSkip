package com.sheepskip.app.customrule

import com.sheepskip.app.ai.AiSnapshot
import com.sheepskip.app.ai.AiSnapshotNode
import com.sheepskip.app.engine.LearningSnapshot
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleQuickTestTest {
    private fun node(id: Int, pid: Int, childCount: Int, index: Int, vararg attrs: Pair<String, Any>) =
        AiSnapshotNode(id, pid, buildJsonObject {
            put("childCount", childCount); put("index", index)
            for ((key, value) in attrs) {
                when (value) {
                    is Int -> put(key, value)
                    is Boolean -> put(key, value)
                    else -> put(key, value.toString())
                }
            }
        })

    private val root = node(0, -1, 2, 0,
        "name" to "android.widget.FrameLayout", "visibleToUser" to true,
        "left" to 0, "top" to 0, "right" to 1080, "bottom" to 2400, "width" to 1080, "height" to 2400)
    private val mute = node(1, 0, 0, 0,
        "vid" to "btn_mute", "name" to "android.widget.Button", "text" to "静音", "visibleToUser" to true,
        "left" to 100, "top" to 200, "right" to 180, "bottom" to 260, "width" to 80, "height" to 60)
    private val banner = node(2, 0, 0, 1,
        "text" to "广告", "name" to "android.widget.TextView", "visibleToUser" to true,
        "left" to 0, "top" to 400, "right" to 300, "bottom" to 500, "width" to 300, "height" to 100)

    private fun snapshot(complete: Boolean = true): LearningSnapshot =
        LearningSnapshot(
            tree = AiSnapshot("com.demo.app", "com.demo.app.MainActivity",
                listOf(root, mute, banner), complete = complete),
            width = 1080, height = 2400, savedAt = 1000L,
        )

    private fun identity(node: AiSnapshotNode) =
        requireNotNull(ElementSelectorBuilder.identityOf(node, "com.demo.app", 1000L, null))

    private fun rule(
        name: String, node: AiSnapshotNode, mode: MatchMode,
        region: RegionRect? = null, compare: CompareOp? = null, value: Int? = null,
    ) = ElementRule(name, name, identity(node), mode, region, compare, value)

    @Test fun evaluatesAllFiveModesWithoutExecutingAnyAction() {
        val missing = NodeIdentity(
            snapshotSavedAt = 1000L, nodeId = 99, selector = "[text=\"不存在的文本\"][visibleToUser=true]",
        )
        val spec = CustomRuleSpec(
            pkg = "com.demo.app", name = "匹配测试",
            elements = listOf(
                rule("存在静音", mute, MatchMode.EXISTS),
                rule("静音不存在", mute, MatchMode.NOT_EXISTS),
                rule("范围命中", mute, MatchMode.RANGE, region = RegionRect(90, 190, 200, 280, 1080, 2400)),
                rule("范围未命中", mute, MatchMode.RANGE, region = RegionRect(0, 0, 50, 50, 1080, 2400)),
                rule("高度大于40", mute, MatchMode.HEIGHT, compare = CompareOp.GT, value = 40),
                rule("高度小于40", mute, MatchMode.HEIGHT, compare = CompareOp.LT, value = 40),
                rule("宽度等于80", mute, MatchMode.WIDTH, compare = CompareOp.EQ, value = 80),
                rule("宽度大于100", banner, MatchMode.WIDTH, compare = CompareOp.GT, value = 100),
                ElementRule("不存在文本", "不存在文本", missing, MatchMode.NOT_EXISTS),
                rule("缺范围参数", mute, MatchMode.RANGE),
            ),
            // 故意不设置最终操作/目标：快捷测试不应依赖或执行它们
            action = FinalAction(),
        )
        val result = RuleQuickTest.evaluate(spec, snapshot())
        assertEquals(1000L, result.savedAt)
        assertEquals("com.demo.app", result.pkg)
        assertEquals("com.demo.app.MainActivity", result.activityId)
        assertFalse(result.incomplete)
        assertEquals(10, result.elements.size)

        fun check(name: String, matched: Boolean, count: Int? = null, errorContains: String? = null) {
            val item = result.elements.single { it.name == name }
            assertEquals(name, matched, item.matched)
            if (count != null) assertEquals(name, count, item.matchedCount)
            if (errorContains != null) assertTrue(name, item.error.orEmpty().contains(errorContains))
            if (errorContains == null) assertNull(name, item.error)
        }
        check("存在静音", true, 1)
        check("静音不存在", false, 1)
        check("范围命中", true, 1)
        check("范围未命中", false, 0)
        check("高度大于40", true, 1)
        check("高度小于40", false, 0)
        check("宽度等于80", true, 1)
        check("宽度大于100", true, 1)
        check("不存在文本", true, 0)
        check("缺范围参数", false, errorContains = "范围未设置")
        assertFalse(result.allMatched)
        assertEquals(6, result.passedCount)
    }

    @Test fun allMatchedAndIncompleteSnapshotFlag() {
        val spec = CustomRuleSpec(
            pkg = "com.demo.app", name = "全部满足",
            elements = listOf(
                rule("存在静音", mute, MatchMode.EXISTS),
                rule("存在广告", banner, MatchMode.EXISTS),
            ),
        )
        val complete = RuleQuickTest.evaluate(spec, snapshot(complete = true))
        assertTrue(complete.allMatched)
        assertFalse(complete.incomplete)
        assertEquals(2, complete.passedCount)

        val incomplete = RuleQuickTest.evaluate(spec, snapshot(complete = false))
        assertTrue(incomplete.allMatched)
        assertTrue(incomplete.incomplete)
    }

    @Test fun emptyElementListMatchesNothing() {
        val result = RuleQuickTest.evaluate(CustomRuleSpec(pkg = "com.demo.app", name = "空"), snapshot())
        assertTrue(result.elements.isEmpty())
        assertFalse(result.allMatched)
        assertNotNull(result.pkg)
    }

    @Test fun selectorOverrideDrivesQuickTestAndAllowsSkippingModeParams() {
        val rule = ElementRule(
            id = "1", name = "手动条件", element = identity(mute), mode = MatchMode.RANGE,
            selectorOverride = "[text=\"广告\"][visibleToUser=true]",
        )
        val spec = CustomRuleSpec(
            pkg = "com.demo.app", name = "手动条件",
            matchWindow = SnapshotRef(1000L, null, "com.demo.app", "com.demo.app.MainActivity", 1080, 2400),
            elements = listOf(rule),
            action = FinalAction(ActionType.BACK),
        )
        assertTrue(CustomRuleSpecs.validate(spec).isEmpty())
        val result = RuleQuickTest.evaluate(spec, snapshot())
        assertTrue(result.elements.single().matched)
        assertEquals(1, result.elements.single().matchedCount)
        assertNull(result.elements.single().error)

        val blankSpec = spec.copy(elements = listOf(rule.copy(selectorOverride = "   ")))
        assertTrue(CustomRuleSpecs.validate(blankSpec).any { it.contains("匹配条件不能为空") })
        val blank = RuleQuickTest.evaluate(blankSpec, snapshot())
        assertFalse(blank.elements.single().matched)
        assertTrue(blank.elements.single().error.orEmpty().contains("匹配条件不能为空"))
    }

    @Test fun fuzzyTextUsesDescOrTextAccordingToOriginalIdentityAndMatchesSnapshot() {
        val rootNode = node(0, -1, 2, 0, "name" to "android.widget.FrameLayout", "visibleToUser" to true,
            "left" to 0, "top" to 0, "right" to 1080, "bottom" to 2400, "width" to 1080, "height" to 2400)
        val descNode = node(1, 0, 0, 0, "name" to "android.widget.TextView", "desc" to "第3天畅听",
            "visibleToUser" to true, "left" to 70, "top" to 600, "right" to 900, "bottom" to 680, "width" to 830, "height" to 80)
        val textNode = node(2, 0, 0, 1, "name" to "android.widget.TextView", "text" to "第3天畅听",
            "visibleToUser" to true, "left" to 70, "top" to 700, "right" to 900, "bottom" to 780, "width" to 830, "height" to 80)
        val snap = LearningSnapshot(AiSnapshot("com.demo.app", "com.demo.app.MainActivity",
            listOf(rootNode, descNode, textNode)), 1080, 2400, 1000L)
        val descIdentity = requireNotNull(ElementSelectorBuilder.identityOf(descNode, "com.demo.app", 1000L, null))
        val textIdentity = requireNotNull(ElementSelectorBuilder.identityOf(textNode, "com.demo.app", 1000L, null))
        assertEquals("[desc=\"第3天畅听\"][visibleToUser=true]", descIdentity.selector)
        assertEquals("[text=\"第3天畅听\"][visibleToUser=true]", textIdentity.selector)
        val spec = CustomRuleSpec(pkg = "com.demo.app", name = "模糊文本", elements = listOf(
            ElementRule("1", "desc 模糊", descIdentity, MatchMode.FUZZY_TEXT, keyword = "畅听"),
            ElementRule("2", "text 模糊", textIdentity, MatchMode.FUZZY_TEXT, keyword = "畅听"),
        ))
        val result = RuleQuickTest.evaluate(spec, snap)
        assertTrue(result.elements[0].matched)
        assertTrue(result.elements[1].matched)
        assertEquals("[visibleToUser=true][desc*=\"畅听\"]", ElementSelectorBuilder.effectiveSelector(spec.elements[0]))
        assertEquals("[visibleToUser=true][text*=\"畅听\"]", ElementSelectorBuilder.effectiveSelector(spec.elements[1]))
        // 快照里只有 desc 节点时，手写固定 text*= 匹配不到（说明仅固定 text 的问题）
        val descOnlyRoot = node(0, -1, 1, 0, "name" to "android.widget.FrameLayout", "visibleToUser" to true,
            "left" to 0, "top" to 0, "right" to 1080, "bottom" to 2400, "width" to 1080, "height" to 2400)
        val descOnly = LearningSnapshot(AiSnapshot("com.demo.app", "com.demo.app.MainActivity",
            listOf(descOnlyRoot, descNode.copy(pid = 0))), 1080, 2400, 1000L)
        val manual = spec.copy(elements = listOf(spec.elements[0].copy(selectorOverride = "[visibleToUser=true][text*=\"畅听\"]")))
        assertFalse(RuleQuickTest.evaluate(manual, descOnly).elements[0].matched)
        assertTrue(RuleQuickTest.evaluate(spec.copy(elements = listOf(spec.elements[0])), descOnly).elements[0].matched)
    }

    @Test fun heightJudgementKeepsFixedWidthAndUsesDynamicHeight() {
        fun img(id: Int, top: Int, h: Int) = node(id, 0, 0, id - 1,
            "name" to "android.widget.ImageView", "visibleToUser" to true,
            "left" to 10, "top" to top, "right" to 110, "bottom" to top + h, "width" to 100, "height" to h)
        val rootNode = node(0, -1, 2, 0, "name" to "android.widget.FrameLayout", "visibleToUser" to true,
            "left" to 0, "top" to 0, "right" to 1080, "bottom" to 2400, "width" to 1080, "height" to 2400)
        val a = img(1, 20, 80)
        val b = img(2, 200, 60)
        val snap = LearningSnapshot(AiSnapshot("com.demo.app", "com.demo.app.MainActivity",
            listOf(rootNode, a, b)), 1080, 2400, 1000L)
        val idA = requireNotNull(ElementSelectorBuilder.identityOf(a, "com.demo.app", 1000L, null, listOf(rootNode, a, b)))
        assertTrue(idA.selector.contains("[width=100 && height=80]"))
        val heightSpec = CustomRuleSpec(pkg = "com.demo.app", name = "高度", elements = listOf(
            ElementRule("1", "高度动态", idA, MatchMode.HEIGHT, compare = CompareOp.GT, value = 50)))
        val heightResult = RuleQuickTest.evaluate(heightSpec, snap).elements.single()
        assertTrue(heightResult.matched)
        // 固定宽度 100 + 动态高度 >50：80 与 60 高的两个同宽图标都命中（旧固定 height=80 只会命中一个）
        assertEquals(2, heightResult.matchedCount)
        val widthSpec = heightSpec.copy(elements = listOf(
            ElementRule("1", "宽度", idA, MatchMode.WIDTH, compare = CompareOp.LT, value = 120)))
        val widthResult = RuleQuickTest.evaluate(widthSpec, snap).elements.single()
        assertTrue(widthResult.matched)
        assertEquals(2, widthResult.matchedCount)
    }
}
