package com.sheepskip.app.customrule

import com.sheepskip.app.ai.AiSnapshotNode
import com.sheepskip.app.engine.ActionKind
import com.sheepskip.app.engine.GkdRuleDocument
import com.sheepskip.app.engine.Rule
import com.sheepskip.app.engine.RuleSource
import com.sheepskip.app.engine.SkipType
import com.sheepskip.app.engine.TapRoute
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomRuleBuilderTest {
    private fun node(id: Int, pid: Int, vararg attrs: Pair<String, Any>) = AiSnapshotNode(id, pid, buildJsonObject {
        for ((key, value) in attrs) {
            when (value) {
                is Int -> put(key, value)
                is Boolean -> put(key, value)
                else -> put(key, value.toString())
            }
        }
    })

    private val mute = node(1, 0,
        "vid" to "btn_mute", "name" to "android.widget.Button", "text" to "静音",
        "left" to 100, "top" to 200, "right" to 180, "bottom" to 260, "width" to 80, "height" to 60,
        "visibleToUser" to true)
    private val banner = node(2, 0,
        "id" to "com.demo.app:id/ad_banner", "name" to "android.view.View",
        "left" to 0, "top" to 400, "right" to 300, "bottom" to 500, "width" to 300, "height" to 100,
        "visibleToUser" to true)

    private fun identity(node: AiSnapshotNode) = requireNotNull(
        ElementSelectorBuilder.identityOf(node, "com.demo.app", 1000L, 5))

    private val window = SnapshotRef(1000L, 5, "com.demo.app", "com.demo.app.MainActivity", 1080, 2400)

    @Test fun selectorPrefersVidThenIdThenTextThenClass() {
        assertEquals("[vid=\"btn_mute\"][visibleToUser=true]", identity(mute).selector)
        assertEquals("[vid=\"ad_banner\"][visibleToUser=true]", identity(banner).selector)
        val textOnly = node(3, 0, "text" to "跳过 \"广告\"", "name" to "android.widget.TextView",
            "left" to 0, "top" to 0, "right" to 10, "bottom" to 10, "visibleToUser" to true)
        assertEquals("[text=\"跳过 \\\"广告\\\"\"][visibleToUser=true]", identity(textOnly).selector)
        val classOnly = node(4, 0, "name" to "android.widget.FrameLayout",
            "left" to 0, "top" to 0, "right" to 10, "bottom" to 10, "visibleToUser" to true)
        assertEquals("[name=\"android.widget.FrameLayout\"][visibleToUser=true]", identity(classOnly).selector)
    }

    @Test fun elementClickCompilesAllFiveModesAndRoundTripsBuilder() {
        val spec = CustomRuleSpec(
            pkg = "com.demo.app", appName = "Demo", name = "点击静音", remark = "示例",
            skipType = SkipType.FEATURE.key, resetMatch = "match", matchWindow = window,
            elements = listOf(
                ElementRule("1", "元素规则1", identity(mute), MatchMode.EXISTS),
                ElementRule("2", "元素规则2", identity(banner), MatchMode.NOT_EXISTS),
                ElementRule("3", "元素规则3", identity(mute), MatchMode.RANGE,
                    region = RegionRect(90, 190, 200, 280, 1080, 2400)),
                ElementRule("4", "元素规则4", identity(mute), MatchMode.HEIGHT,
                    compare = CompareOp.GT, value = 40),
                ElementRule("5", "元素规则5", identity(banner), MatchMode.WIDTH,
                    compare = CompareOp.LT, value = 320),
            ),
            action = FinalAction(ActionType.CLICK_CENTER, targetElement = identity(mute)),
            config = ActionConfig(delayMs = 120, maxCount = 3, cooldownMs = 1500,
                matchTimeMs = 8000, matchDelayMs = 300, tapRoute = TapRoute.GESTURE, tapMillis = 200),
        )
        val doc = CustomRuleCompiler.compile(spec, "user:com.demo.app:1", 1L, 77)
        val loaded = GkdRuleDocument.load(doc)
        val rule = loaded.models.single()
        assertEquals("user:com.demo.app:1", rule.id)
        assertEquals(RuleSource.USER, rule.source)
        assertEquals("点击静音", rule.note)
        assertEquals("com.demo.app", rule.pkg)
        assertEquals(listOf("com.demo.app.MainActivity"), rule.activityIds)
        assertEquals(0, rule.key)
        assertTrue(rule.contextSelectors.any { it == "[vid=\"btn_mute\"][visibleToUser=true]" })
        assertTrue(rule.contextSelectors.any {
            it == "[vid=\"btn_mute\"][visibleToUser=true][left>=90 && top>=190 && right<=200 && bottom<=280]"
        })
        assertTrue(rule.contextSelectors.any {
            it == "[vid=\"btn_mute\"][visibleToUser=true][width=80][height>40]"
        })
        assertTrue(rule.contextSelectors.any {
            it == "[vid=\"ad_banner\"][visibleToUser=true][width<320]"
        })
        assertEquals("[vid=\"btn_mute\"][visibleToUser=true]", rule.matchSelector)
        assertEquals(1, rule.excludeAllMatches.size)
        assertEquals(ActionKind.CLICK_CENTER, rule.actionKind)
        assertEquals(120L, rule.actionDelayMs)
        assertEquals(3, rule.nativeActionMaximum)
        assertEquals(1500L, rule.nativeActionCdMs)
        assertEquals(8000L, rule.matchTimeMs)
        assertEquals(300L, rule.matchDelayMs)
        assertEquals("match", rule.resetMatch)
        assertEquals(TapRoute.GESTURE, rule.learnedTap?.route)
        assertEquals(200L, rule.learnedTap?.millis)
        val restored = requireNotNull(GkdRuleDocument.customBuilder(rule))
        assertEquals(spec.copy(name = "点击静音"), restored.copy(pkg = "com.demo.app"))
        rule.compile()
        assertTrue(rule.valid)
    }

    @Test fun coordinateClickAnchorsRootAndUsesRatioPosition() {
        val spec = CustomRuleSpec(
            pkg = "com.demo.app", appName = "Demo", name = "坐标点击", matchWindow = window,
            elements = listOf(ElementRule("1", "元素规则1", identity(mute), MatchMode.EXISTS)),
            action = FinalAction(ActionType.CLICK, point = NormPoint(0.5f, 0.25f)),
        )
        val rule = GkdRuleDocument.load(CustomRuleCompiler.compile(spec, "user:com.demo.app:2", 2L, 78)).models.single()
        assertEquals("[parent=null]", rule.matchSelector)
        assertEquals(ActionKind.CLICK_CENTER, rule.actionKind)
        assertEquals("width * 0.50000", rule.position?.left)
        assertEquals("height * 0.25000", rule.position?.top)
        rule.compile()
        assertTrue(rule.valid)
    }

    @Test fun backWithOnlyNotExistsConditionCompiles() {
        val spec = CustomRuleSpec(
            pkg = "com.demo.app", appName = "Demo", name = "广告消失后返回", matchWindow = window,
            elements = listOf(ElementRule("1", "元素规则1", identity(banner), MatchMode.NOT_EXISTS)),
            action = FinalAction(ActionType.BACK),
            config = ActionConfig(tapMillis = 0),
        )
        val rule = GkdRuleDocument.load(CustomRuleCompiler.compile(spec, "user:com.demo.app:3", 3L, 79)).models.single()
        assertEquals(ActionKind.BACK, rule.actionKind)
        assertEquals("[parent=null]", rule.matchSelector)
        assertEquals(listOf("[vid=\"ad_banner\"][visibleToUser=true]"), rule.excludeAllMatches)
        assertTrue(rule.contextSelectors.isEmpty())
        assertNull(rule.learnedTap)
        rule.compile()
        assertTrue(rule.valid)
    }

    @Test fun validationReportsMissingMandatoryPieces() {
        val issues = CustomRuleSpecs.validate(CustomRuleSpec())
        assertTrue(issues.any { it.contains("规则名称") })
        assertTrue(issues.any { it.contains("匹配窗口") })
        assertTrue(issues.any { it.contains("至少添加一条元素规则") })
        assertTrue(issues.any { it.contains("请选择最终操作") })
        val incomplete = CustomRuleSpec(
            pkg = "com.demo.app", name = "x", matchWindow = window,
            elements = listOf(ElementRule("1", "元素规则1", identity(mute), MatchMode.RANGE)),
            action = FinalAction(ActionType.CLICK_CENTER),
        )
        val more = CustomRuleSpecs.validate(incomplete)
        assertTrue(more.any { it.contains("尚未选择范围") })
        assertTrue(more.any { it.contains("请设置点击目标元素") })
        val ok = incomplete.copy(
            elements = listOf(ElementRule("1", "元素规则1", identity(mute), MatchMode.RANGE,
                region = RegionRect(0, 0, 100, 100, 1080, 2400))),
            action = FinalAction(ActionType.CLICK_CENTER, targetElement = identity(mute)),
        )
        assertTrue(CustomRuleSpecs.validate(ok).isEmpty())
    }

    @Test fun elementNamesIncrementOverOccupiedSlots() {
        fun e(n: String) = ElementRule(n, n, identity(mute), MatchMode.EXISTS)
        assertEquals("元素规则1", CustomRuleSpecs.nextElementName(emptyList()))
        assertEquals("元素规则2", CustomRuleSpecs.nextElementName(listOf(e("元素规则1"))))
        assertEquals("元素规则3", CustomRuleSpecs.nextElementName(listOf(e("元素规则1"), e("元素规则2"))))
    }

    @Test fun defaultRuleNameUsesSmallestFreeSequence() {
        assertEquals("自定义规则1", CustomRuleSpecs.defaultRuleName(emptyList()))
        assertEquals("自定义规则3", CustomRuleSpecs.defaultRuleName(listOf("自定义规则1", "自定义规则2")))
        assertEquals("自定义规则2", CustomRuleSpecs.defaultRuleName(listOf("自定义规则1", "自定义规则3", "其他")))
        assertEquals("自定义规则2", CustomRuleSpecs.defaultRuleName(listOf(" 自定义规则1 ")))
    }

    @Test fun builtDocumentKeepsOtherRulesUntouchedWhenReplaced() {
        val first = CustomRuleSpec(pkg = "com.demo.app", appName = "Demo", name = "A", matchWindow = window,
            elements = listOf(ElementRule("1", "元素规则1", identity(mute), MatchMode.EXISTS)),
            action = FinalAction(ActionType.BACK))
        val doc = CustomRuleCompiler.compile(first, "user:com.demo.app:1", 1L, 70)
        val rule = GkdRuleDocument.load(doc).models.single()
        val root = GkdRuleDocument.empty()
        val next = GkdRuleDocument.replace(root, listOf(rule)) { it.pkg == rule.pkg && it.id == rule.id }
        val again = GkdRuleDocument.load(next)
        assertEquals(1, again.models.size)
        assertEquals("user:com.demo.app:1", again.models.single().id)
        assertNotNull(GkdRuleDocument.customBuilder(again.models.single()))
        assertFalse(GkdRuleDocument.isNative(buildJsonObject { put("x", 1) }))
    }

    @Test fun builderRuleRejectsLegacyFieldEditButAllowsDelete() {
        val spec = CustomRuleSpec(pkg = "com.demo.app", appName = "Demo", name = "A", matchWindow = window,
            elements = listOf(ElementRule("1", "元素规则1", identity(mute), MatchMode.EXISTS)),
            action = FinalAction(ActionType.BACK))
        val rule = GkdRuleDocument.load(CustomRuleCompiler.compile(spec, "user:com.demo.app:9", 9L, 90)).models.single()
        val root = GkdRuleDocument.fromModels(listOf(rule))
        val edit = GkdRuleDocument.customEdit(rule).copy(note = "改名")
        val failure = runCatching { GkdRuleDocument.changeCustom(root, rule, edit) }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException && failure.message!!.contains("规则创建器"))
        val deleted = GkdRuleDocument.changeCustom(root, rule, null)
        assertTrue(GkdRuleDocument.load(deleted).models.isEmpty())
    }

    @Test fun compiledRulesEnterExecutionCatalogWithMatchDemand() {
        val spec = CustomRuleSpec(pkg = "com.demo.app", appName = "Demo", name = "点击静音", matchWindow = window,
            elements = listOf(ElementRule("1", "元素规则1", identity(mute), MatchMode.EXISTS)),
            action = FinalAction(ActionType.CLICK_CENTER, targetElement = identity(mute)))
        val doc = CustomRuleCompiler.compile(spec, "user:com.demo.app:10", 10L, 91)
        val root = GkdRuleDocument.replace(GkdRuleDocument.empty(), GkdRuleDocument.load(doc).models) { false }
        val loaded = GkdRuleDocument.load(root)
        val input = com.sheepskip.app.engine.GkdNativeLoader.load(root.toString())
        val graph = com.sheepskip.app.engine.GkdExecutionCatalog(
            listOf(input.subscription), loaded.models,
            li.gkd.app.rule.RuleRuntime(now = { 1000L }), { null }, { _, _ -> true },
            nativeDocuments = listOf(loaded),
        )
        assertTrue(graph.hasMatchDemand("com.demo.app", "com.demo.app.MainActivity"))
        assertFalse(graph.hasMatchDemand("com.demo.app", "com.demo.app.OtherActivity"))
    }

    @Test fun toastOnMatchFlagCompilesRoundTripsAndDefaultsOff() {
        val base = CustomRuleSpec(pkg = "com.demo.app", appName = "Demo", name = "点击静音",
            matchWindow = window,
            elements = listOf(ElementRule("1", "元素规则1", identity(mute), MatchMode.EXISTS)),
            action = FinalAction(ActionType.CLICK_CENTER, targetElement = identity(mute)))
        val plain = GkdRuleDocument.load(CustomRuleCompiler.compile(base, "user:com.demo.app:20", 20L, 92)).models.single()
        assertFalse(plain.toastOnMatch)
        val flagged = base.copy(toastOnMatch = true)
        val rule = GkdRuleDocument.load(CustomRuleCompiler.compile(flagged, "user:com.demo.app:21", 21L, 93)).models.single()
        assertTrue(rule.toastOnMatch)
        assertEquals("点击静音", rule.note)
        val restored = requireNotNull(GkdRuleDocument.customBuilder(rule))
        assertTrue(restored.toastOnMatch)
        // 走本机规则替换往返后标记与规格不丢失
        val root = GkdRuleDocument.replace(GkdRuleDocument.empty(), listOf(rule)) { false }
        val saved = GkdRuleDocument.load(root).models.single()
        assertTrue(saved.toastOnMatch)
        assertTrue(requireNotNull(GkdRuleDocument.customBuilder(saved)).toastOnMatch)
    }

    @Test fun centerClickUsesTouchCenterWithoutPosition() {
        val spec = CustomRuleSpec(
            pkg = "com.demo.app", appName = "Demo", name = "中心点击静音", matchWindow = window,
            elements = listOf(ElementRule("1", "元素规则1", identity(mute), MatchMode.EXISTS)),
            action = FinalAction(ActionType.CLICK_CENTER, targetElement = identity(mute)),
            config = ActionConfig(tapRoute = TapRoute.GESTURE, tapMillis = 150),
        )
        assertEquals("[vid=\"btn_mute\"][visibleToUser=true]", spec.action.targetElement?.selector)
        val rule = GkdRuleDocument.load(CustomRuleCompiler.compile(spec, "user:com.demo.app:30", 30L, 94)).models.single()
        // 目标仍是元素选择器；无 position → 原生 ClickCenter 按节点矩形中心点计算触摸坐标。
        assertEquals("[vid=\"btn_mute\"][visibleToUser=true]", rule.matchSelector)
        assertEquals(ActionKind.CLICK_CENTER, rule.actionKind)
        assertNull(rule.position)
        assertEquals(TapRoute.GESTURE, rule.learnedTap?.route)
        assertEquals(150L, rule.learnedTap?.millis)
        rule.compile()
        assertTrue(rule.valid)
        val restored = requireNotNull(GkdRuleDocument.customBuilder(rule))
        assertEquals(ActionType.CLICK_CENTER, restored.action.type)
        assertEquals(identity(mute), restored.action.targetElement)
        // 没有目标元素时校验拦为不完整（可存草稿、不能启动）
        val missing = CustomRuleSpecs.validate(spec.copy(action = FinalAction(ActionType.CLICK_CENTER)))
        assertTrue(missing.any { it.contains("请设置点击目标元素") })
    }

    @Test fun actionSetAlignsWithDesiredSemantics() {
        val base = CustomRuleSpec(pkg = "com.demo.app", appName = "Demo", name = "动作对齐", matchWindow = window,
            elements = listOf(ElementRule("1", "元素规则1", identity(mute), MatchMode.EXISTS)))
        val point = NormPoint(0.5f, 0.25f)
        fun compiled(type: ActionType, config: ActionConfig = ActionConfig()): Rule =
            GkdRuleDocument.load(CustomRuleCompiler.compile(
                base.copy(name = "动作-${type.name}", action = FinalAction(
                    type = type, targetElement = identity(mute), point = point,
                    swipeStart = NormPoint(0.8f, 0.5f), swipeEnd = NormPoint(0.2f, 0.5f),
                ), config = config),
                "user:com.demo.app:${type.ordinal + 100}", 100L + type.ordinal, 200 + type.ordinal,
            )).models.single()
        // 点击 = 自定义位置点击（根锚点 + 比例坐标，触摸执行）
        val click = compiled(ActionType.CLICK)
        assertEquals(ActionKind.CLICK_CENTER, click.actionKind)
        assertEquals("[parent=null]", click.matchSelector)
        assertEquals("width * 0.50000", click.position?.left)
        assertEquals("height * 0.25000", click.position?.top)
        // 节点点击 = 目标元素 ACTION_CLICK
        val nodeClick = compiled(ActionType.CLICK_NODE)
        assertEquals(ActionKind.CLICK_NODE, nodeClick.actionKind)
        assertEquals("[vid=\"btn_mute\"][visibleToUser=true]", nodeClick.matchSelector)
        // 中心点点击 = 目标元素中心触摸（无 position）
        val centerClick = compiled(ActionType.CLICK_CENTER)
        assertEquals(ActionKind.CLICK_CENTER, centerClick.actionKind)
        assertEquals("[vid=\"btn_mute\"][visibleToUser=true]", centerClick.matchSelector)
        assertNull(centerClick.position)
        // 长按 = 指定坐标长按（根锚点 + position，触摸 500ms）
        val longClick = compiled(ActionType.LONG_CLICK)
        assertEquals(ActionKind.LONG_CLICK_CENTER, longClick.actionKind)
        assertEquals("[parent=null]", longClick.matchSelector)
        assertEquals("width * 0.50000", longClick.position?.left)
        // 节点长按 / 中心点长按
        assertEquals(ActionKind.LONG_CLICK_NODE, compiled(ActionType.LONG_CLICK_NODE).actionKind)
        val centerLong = compiled(ActionType.LONG_CLICK_CENTER)
        assertEquals(ActionKind.LONG_CLICK_CENTER, centerLong.actionKind)
        assertNull(centerLong.position)
        // 返回
        assertEquals(ActionKind.BACK, compiled(ActionType.BACK).actionKind)
        // 滑动 = 拖线两点（0.8,0.5 -> 0.2,0.5 = 左滑），根锚点 + 屏幕比例表达式
        val swipe = compiled(ActionType.SWIPE, ActionConfig(swipeDirection = "left", swipeDurationMs = 400, tapMillis = 0))
        assertEquals(ActionKind.SWIPE_ARG, swipe.actionKind)
        assertEquals("[parent=null]", swipe.matchSelector)
        assertEquals("screenWidth * 0.80000", swipe.swipeStartX)
        assertEquals("screenHeight * 0.50000", swipe.swipeStartY)
        assertEquals("screenWidth * 0.20000", swipe.swipeEndX)
        assertEquals("screenHeight * 0.50000", swipe.swipeEndY)
        assertEquals(400L, swipe.swipeDurationMs)
        // 旧版元素点击兼容动作
        val legacy = compiled(ActionType.LEGACY_CLICK)
        assertEquals(ActionKind.CLICK, legacy.actionKind)
        assertEquals("[vid=\"btn_mute\"][visibleToUser=true]", legacy.matchSelector)
        assertNull(legacy.position)
        // 校验：滑动必须有起止点、时长 50..2000；长按不要求点击时长；自定义点击/长按必须有坐标
        assertTrue(CustomRuleSpecs.validate(base.copy(
            action = FinalAction(ActionType.SWIPE),
            config = ActionConfig(swipeDurationMs = 400))).any { it.contains("拖动划线") })
        assertTrue(CustomRuleSpecs.validate(base.copy(
            action = FinalAction(ActionType.SWIPE, swipeStart = NormPoint(0.8f, 0.5f), swipeEnd = NormPoint(0.2f, 0.5f)),
            config = ActionConfig(swipeDurationMs = 10))).any { it.contains("滑动时长") })
        assertTrue(CustomRuleSpecs.validate(base.copy(
            action = FinalAction(ActionType.LONG_CLICK),
            config = ActionConfig(tapMillis = 0))).any { it.contains("长按坐标") })
        assertTrue(CustomRuleSpecs.validate(base.copy(
            action = FinalAction(ActionType.LONG_CLICK, point = point),
            config = ActionConfig(tapMillis = 0))).isEmpty())
        // 方向由两点计算
        assertEquals("left", CustomRuleSpecs.swipeDirectionOf(NormPoint(0.8f, 0.5f), NormPoint(0.2f, 0.5f)))
        assertEquals("up", CustomRuleSpecs.swipeDirectionOf(NormPoint(0.5f, 0.8f), NormPoint(0.5f, 0.2f)))
        assertEquals("right", CustomRuleSpecs.swipeDirectionOf(NormPoint(0.2f, 0.5f), NormPoint(0.8f, 0.5f)))
        assertEquals("down", CustomRuleSpecs.swipeDirectionOf(NormPoint(0.5f, 0.2f), NormPoint(0.5f, 0.8f)))
    }

    @Test fun oldActionEnumSerialNamesStillDecode() {
        fun typeOf(name: String) = Json { ignoreUnknownKeys = true }.decodeFromString(CustomRuleSpec.serializer(),
            "{\"schemaVersion\":2,\"pkg\":\"com.demo.app\",\"name\":\"n\",\"action\":{\"type\":\"$name\"}}").action.type
        assertEquals(ActionType.LEGACY_CLICK, typeOf("ELEMENT_CLICK"))
        assertEquals(ActionType.CLICK_CENTER, typeOf("CENTER_CLICK"))
        assertEquals(ActionType.CLICK, typeOf("COORDINATE_CLICK"))
        assertEquals(ActionType.LONG_CLICK, typeOf("LONG_CLICK"))
        assertEquals(ActionType.BACK, typeOf("BACK"))
        assertEquals("\"ELEMENT_CLICK\"", Json.encodeToString(ActionType.serializer(), ActionType.LEGACY_CLICK))
        assertEquals("\"CENTER_CLICK\"", Json.encodeToString(ActionType.serializer(), ActionType.CLICK_CENTER))
        assertEquals("\"COORDINATE_CLICK\"", Json.encodeToString(ActionType.serializer(), ActionType.CLICK))
    }

    @Test fun selectorOverrideIsUsedByValidationAndCompiler() {
        val custom = "[text=\"广告\"][visibleToUser=true]"
        val element = ElementRule("1", "元素规则1", identity(mute), MatchMode.RANGE, selectorOverride = custom)
        val spec = CustomRuleSpec(pkg = "com.demo.app", appName = "Demo", name = "手动条件", matchWindow = window,
            elements = listOf(element), action = FinalAction(ActionType.CLICK_CENTER, targetElement = identity(mute)))
        // 手动写条件时，不再要求自动模式的参数（如 RANGE 的范围）
        assertTrue(CustomRuleSpecs.validate(spec).isEmpty())
        val compiled = GkdRuleDocument.load(CustomRuleCompiler.compile(spec, "user:com.demo.app:40", 40L, 95)).models.single()
        assertEquals(custom, compiled.contextSelectors.single())
        val restored = requireNotNull(GkdRuleDocument.customBuilder(compiled))
        assertEquals(custom, restored.elements.single().selectorOverride)
        val blank = spec.copy(elements = listOf(element.copy(selectorOverride = "   ")))
        assertTrue(CustomRuleSpecs.validate(blank).any { it.contains("匹配条件不能为空") })
        // NOT_EXISTS 手动条件同样覆盖默认元素标识
        val negated = spec.copy(
            elements = listOf(element.copy(mode = MatchMode.NOT_EXISTS,
                selectorOverride = "[vid=\"btn_mute\"][visibleToUser=true]")),
            action = FinalAction(ActionType.BACK),
        )
        val negRule = GkdRuleDocument.load(CustomRuleCompiler.compile(negated, "user:com.demo.app:41", 41L, 96)).models.single()
        assertEquals(listOf("[vid=\"btn_mute\"][visibleToUser=true]"), negRule.excludeAllMatches)
    }

    @Test fun classOnlyImageViewGetsSizeDepthAndUniqueDisambiguation() {
        fun img(id: Int, pid: Int, l: Int, t: Int, w: Int, h: Int, depth: Int, index: Int) = node(id, pid,
            "name" to "android.widget.ImageView", "visibleToUser" to true,
            "left" to l, "top" to t, "right" to l + w, "bottom" to t + h, "width" to w, "height" to h,
            "depth" to depth, "index" to index, "childCount" to 0)
        val rootNode = node(0, -1, "name" to "android.widget.FrameLayout", "visibleToUser" to true,
            "left" to 0, "top" to 0, "right" to 1080, "bottom" to 2400, "width" to 1080, "height" to 2400,
            "depth" to 0, "index" to 0, "childCount" to 2)
        val a = img(1, 0, 10, 20, 100, 80, 1, 0)
        val b = img(2, 0, 200, 20, 100, 80, 1, 1) // 同尺寸同层级不同 index
        val c = img(3, 1, 10, 20, 100, 80, 2, 0)  // 不同层级
        val tree = listOf(rootNode, a, b, c)
        val selA = requireNotNull(ElementSelectorBuilder.identity(a, "com.demo.app", tree))
        val selB = requireNotNull(ElementSelectorBuilder.identity(b, "com.demo.app", tree))
        val selC = requireNotNull(ElementSelectorBuilder.identity(c, "com.demo.app", tree))
        // 仅类名回退时追加框体尺寸与目标层级
        assertTrue(selA.startsWith("[name=\"android.widget.ImageView\"][visibleToUser=true][width=100 && height=80][depth=1]"))
        assertTrue(selC.contains("[width=100 && height=80][depth=2]"))
        // 同尺寸同层级仍重复时追加同级 index 保证唯一
        assertTrue(selA.contains("[index=0]"))
        assertTrue(selB.contains("[index=1]"))
        assertFalse(selA == selB)
        // 同级 index 也冲突时追加位置 left/top
        val d = img(4, 0, 300, 40, 100, 80, 1, 1)
        val selD = requireNotNull(ElementSelectorBuilder.identity(d, "com.demo.app", listOf(rootNode, b, d)))
        assertTrue(selD.contains("[index=1]"))
        assertTrue(selD.contains("[left=300 && top=40]"))
        // 生成的选择器能被 GKD 引擎编译并用于规则
        val identityA = requireNotNull(ElementSelectorBuilder.identityOf(a, "com.demo.app", 1000L, null, tree))
        val identityB = requireNotNull(ElementSelectorBuilder.identityOf(b, "com.demo.app", 1000L, null, tree))
        val spec = CustomRuleSpec(pkg = "com.demo.app", appName = "Demo", name = "多图", matchWindow = window,
            elements = listOf(ElementRule("1", "元素规则1", identityA, MatchMode.EXISTS)),
            action = FinalAction(ActionType.CLICK_CENTER, targetElement = identityB))
        val rule = GkdRuleDocument.load(CustomRuleCompiler.compile(spec, "user:com.demo.app:50", 50L, 97)).models.single()
        assertEquals(identityA.selector, rule.contextSelectors.single())
        assertEquals(identityB.selector, rule.matchSelector)
        rule.compile()
        assertTrue(rule.valid)
        // 有稳定 vid 的强标识不追加尺寸/层级
        assertEquals("[vid=\"btn_mute\"][visibleToUser=true]", ElementSelectorBuilder.identity(mute, "com.demo.app", tree))
    }

    @Test fun scopeConfirmationPersistsInSpecAndValidation() {
        val noActivityWindow = SnapshotRef(1000L, 5, "com.demo.app", null, 1080, 2400)
        val baseSpec = CustomRuleSpec(
            pkg = "com.demo.app", appName = "Demo", name = "范围确认测试", matchWindow = noActivityWindow,
            elements = listOf(ElementRule("1", "元素规则1", identity(mute), MatchMode.EXISTS)),
            action = FinalAction(ActionType.BACK),
        )
        assertTrue(CustomRuleSpecs.validate(baseSpec).any { it.contains("请确认按应用范围匹配") })
        val confirmed = baseSpec.copy(scopeConfirmed = true)
        assertTrue(CustomRuleSpecs.validate(confirmed).isEmpty())
        val rule = GkdRuleDocument.load(CustomRuleCompiler.compile(confirmed, "user:com.demo.app:60", 60L, 98)).models.single()
        assertTrue(requireNotNull(GkdRuleDocument.customBuilder(rule)).scopeConfirmed)
        // 配置了匹配时长时无需确认
        val withTime = baseSpec.copy(scopeConfirmed = false, config = ActionConfig(matchTimeMs = 5000))
        assertTrue(CustomRuleSpecs.validate(withTime).isEmpty())
    }

    @Test fun exportBuildsGkdCompatibleConfigWithMultipleAppsAndRoundTrips() {
        val windowB = window.copy(pkg = "com.other.app", activityId = "com.other.app.MainActivity")
        val specA = CustomRuleSpec(
            pkg = "com.demo.app", appName = "Demo", name = "导出规则A", toastOnMatch = true,
            matchWindow = window,
            elements = listOf(ElementRule("1", "元素规则1", identity(mute), MatchMode.EXISTS)),
            action = FinalAction(ActionType.CLICK_CENTER, targetElement = identity(mute)),
        )
        val specB = CustomRuleSpec(
            pkg = "com.other.app", appName = "Other", name = "导出规则B",
            matchWindow = windowB,
            elements = listOf(ElementRule("1", "元素规则1", identity(mute), MatchMode.EXISTS)),
            action = FinalAction(ActionType.CLICK, point = NormPoint(0.5f, 0.25f)),
        )
        val ruleA = GkdRuleDocument.load(CustomRuleCompiler.compile(specA, "user:com.demo.app:70", 70L, 99)).models.single()
        val ruleB = GkdRuleDocument.load(CustomRuleCompiler.compile(specB, "user:com.other.app:70", 70L, 100)).models.single()
        val text = CustomRuleTransfer.buildExport(listOf(ruleA, ruleB))
        val root = GkdRuleDocument.parse(text)
        assertTrue(GkdRuleDocument.isNative(root))
        val loaded = GkdRuleDocument.load(root)
        assertEquals(setOf("com.demo.app", "com.other.app"), loaded.models.map { it.pkg }.toSet())
        val restoredA = loaded.models.single { it.pkg == "com.demo.app" }
        assertEquals("导出规则A", restoredA.note)
        val specRestored = requireNotNull(GkdRuleDocument.customBuilder(restoredA))
        assertEquals(ActionType.CLICK_CENTER, specRestored.action.type)
        assertTrue(specRestored.toastOnMatch)
        assertEquals(specA.elements, specRestored.elements)
        // 导入合并回本机空规则文档后仍可读取
        val merged = GkdRuleDocument.merge(GkdRuleDocument.empty(), root)
        assertEquals(2, GkdRuleDocument.load(merged).models.size)
    }

    @Test fun fuzzyTextModeValidatesKeywordAndCompilesTextContainsSelector() {
        val base = CustomRuleSpec(pkg = "com.demo.app", appName = "Demo", name = "模糊文本",
            matchWindow = window,
            elements = listOf(ElementRule("1", "元素规则1", identity(mute),
                MatchMode.FUZZY_TEXT, keyword = "  ")),
            action = FinalAction(ActionType.CLICK_CENTER, targetElement = identity(mute)))
        assertTrue(CustomRuleSpecs.validate(base).any { it.contains("请输入模糊匹配关键字") })
        val keyword = " 跳过\"广告\" "
        val withKeyword = base.copy(elements = listOf(base.elements.single().copy(keyword = keyword)))
        assertTrue(CustomRuleSpecs.validate(withKeyword).isEmpty())
        val selector = ElementSelectorBuilder.selectorFor(withKeyword.elements.single())
        assertEquals("[visibleToUser=true][text*=\"跳过\\\"广告\\\"\"]", selector)
        assertEquals(selector, ElementSelectorBuilder.effectiveSelector(withKeyword.elements.single()))
        val rule = GkdRuleDocument.load(CustomRuleCompiler.compile(withKeyword, "user:com.demo.app:80", 80L, 101)).models.single()
        assertEquals(listOf(selector), rule.contextSelectors)
        rule.compile()
        assertTrue(rule.valid)
        // 规则元数据往返后关键字仍在，加载后仍生成同一模糊匹配条件
        val restored = requireNotNull(GkdRuleDocument.customBuilder(rule)).elements.single()
        assertEquals(MatchMode.FUZZY_TEXT, restored.mode)
        assertEquals(keyword, restored.keyword)
        assertEquals(selector, ElementSelectorBuilder.selectorFor(restored))
        // 手动编辑匹配条件优先于关键字自动生成
        val manual = restored.copy(selectorOverride = "[text^=\"跳过\"]")
        assertEquals("[text^=\"跳过\"]", ElementSelectorBuilder.effectiveSelector(manual))
    }

    @Test fun exportedRuleWithoutActivityCompilesAppScopedAndCrossPackageActivityScopesIt() {
        val savedAt = 1798527402518L
        val noActivity = SnapshotRef(savedAt, 20341, "com.luna.music", null, 1200, 2608)
        val element = NodeIdentity(savedAt, 20341, 18,
            "[name=\"android.view.ViewGroup\"][visibleToUser=true][width=1056 && height=144][depth=17]",
            listOf(72, 2224, 1128, 2368), "android.view.ViewGroup", text = null)
        val spec = CustomRuleSpec(pkg = "com.luna.music", appName = "汽水音乐", name = "关闭明日提示",
            resetMatch = "activity", matchWindow = noActivity, scopeConfirmed = true,
            elements = listOf(ElementRule("1", "元素规则1", element, MatchMode.EXISTS)),
            action = FinalAction(ActionType.CLICK, point = NormPoint(0.9091667f, 0.5832055f)),
            config = ActionConfig(delayMs = 100, maxCount = 1))
        val rule = GkdRuleDocument.load(CustomRuleCompiler.compile(
            spec, "user:com.luna.music:1798525629598", 1798525629598L, 8074398)).models.single()
        assertNull(rule.activityIds)
        rule.compile()
        assertTrue(rule.valid)
        assertEquals("[parent=null]", rule.matchSelector)
        assertEquals("[name=\"android.view.ViewGroup\"][visibleToUser=true][width=1056 && height=144][depth=17]",
            rule.contextSelectors.single())
        // 快照记录到跨包 Activity（com.luna.biz... 位于 com.luna.music 应用内）后，规则带页面限定
        val scopedSpec = spec.copy(matchWindow = noActivity.copy(activityId = "com.luna.biz.main.main.MainActivity"))
        val scoped = GkdRuleDocument.load(CustomRuleCompiler.compile(
            scopedSpec, "user:com.luna.music:1798525629598", 1798525629598L, 8074398)).models.single()
        assertEquals(listOf("com.luna.biz.main.main.MainActivity"), scoped.activityIds)
        scoped.compile()
        assertTrue(scoped.valid)
    }

    @Test fun manualActivityIdsOverrideSnapshotAndSupportMultiplePages() {
        val main = "com.luna.biz.main.main.MainActivity"
        val dialog = "com.luna.biz.hybrid.dialog.AnimatedCommercialSheetDialog"
        val snapshotWindow = window.copy(pkg = "com.luna.music", activityId = main)
        val spec = CustomRuleSpec(pkg = "com.luna.music", appName = "汽水音乐", name = "明日提示",
            matchWindow = snapshotWindow,
            elements = listOf(ElementRule("1", "元素规则1", identity(mute), MatchMode.EXISTS)),
            action = FinalAction(ActionType.BACK))
        // 未手填时使用快照识别到的页面
        assertEquals(listOf(main), CustomRuleSpecs.effectiveActivityIds(spec))
        // 手填多个覆盖快照
        val manual = spec.copy(activityIds = listOf(main, dialog))
        assertEquals(listOf(main, dialog), CustomRuleSpecs.effectiveActivityIds(manual))
        val rule = GkdRuleDocument.load(CustomRuleCompiler.compile(manual, "user:com.luna.music:91", 91L, 102)).models.single()
        assertEquals(listOf(main, dialog), rule.activityIds)
        rule.compile()
        assertTrue(rule.valid)
        // 往返后保留手动列表
        assertEquals(listOf(main, dialog), requireNotNull(GkdRuleDocument.customBuilder(rule)).activityIds)
        // 逗号/换行分隔、去空白、去重
        assertEquals(listOf(main, dialog), CustomRuleSpecs.parseActivityLines(" $main \n\n $dialog，$main"))
        // 快照未识别页面时需确认应用范围；手填 Activity 后不再需要
        val fallback = spec.copy(matchWindow = snapshotWindow.copy(activityId = null), scopeConfirmed = false)
        assertTrue(CustomRuleSpecs.validate(fallback).any { it.contains("请确认按应用范围匹配") })
        assertTrue(CustomRuleSpecs.validate(fallback.copy(activityIds = listOf(main, dialog))).isEmpty())
        // 非法名称校验
        assertTrue(CustomRuleSpecs.validate(fallback.copy(activityIds = listOf("com.bad Activity")))
            .any { it.contains("不能包含空格") })
    }

    @Test fun fuzzyTextFuzziesDescWhenIdentityUsedDescAndDropsExactBase() {
        val descNode = node(9, 0, "name" to "android.widget.TextView", "desc" to "第3天畅听",
            "left" to 70, "top" to 600, "right" to 900, "bottom" to 680, "width" to 830, "height" to 80,
            "visibleToUser" to true)
        val descIdentity = requireNotNull(ElementSelectorBuilder.identityOf(descNode, "com.demo.app", 1000L, 5))
        assertEquals("[desc=\"第3天畅听\"][visibleToUser=true]", descIdentity.selector)
        val descRule = ElementRule("1", "元素规则1", descIdentity, MatchMode.FUZZY_TEXT, keyword = "畅听")
        // desc 定位改为仅模糊 desc，不再保留原精确 desc 约束
        assertEquals("[visibleToUser=true][desc*=\"畅听\"]", ElementSelectorBuilder.selectorFor(descRule))
        // text 定位（btn_mute 同时有 vid 与 text）改为仅模糊 text，不再保留 vid 绝对定位
        val textRule = ElementRule("2", "元素规则2", identity(mute), MatchMode.FUZZY_TEXT, keyword = "静音")
        assertEquals("[visibleToUser=true][text*=\"静音\"]", ElementSelectorBuilder.selectorFor(textRule))
        val spec = CustomRuleSpec(pkg = "com.demo.app", appName = "Demo", name = "模糊字段",
            matchWindow = window, elements = listOf(descRule, textRule),
            action = FinalAction(ActionType.BACK))
        val compiled = GkdRuleDocument.load(CustomRuleCompiler.compile(spec, "user:com.demo.app:95", 95L, 103)).models.single()
        assertEquals(listOf("[visibleToUser=true][desc*=\"畅听\"]", "[visibleToUser=true][text*=\"静音\"]"), compiled.contextSelectors)
        compiled.compile()
        assertTrue(compiled.valid)
    }

    @Test fun widthAndHeightModesDropFixedGeometryAndKeepOnlyRequestedParameters() {
        val img = node(3, 0, "name" to "android.widget.ImageView", "visibleToUser" to true,
            "left" to 10, "top" to 20, "right" to 110, "bottom" to 100, "width" to 100, "height" to 80)
        val imgId = requireNotNull(ElementSelectorBuilder.identityOf(img, "com.demo.app", 1000L, 5, listOf(img)))
        assertTrue(imgId.selector.contains("[width=100 && height=80]"))
        val heightRule = ElementRule("1", "高度", imgId, MatchMode.HEIGHT, compare = CompareOp.GT, value = 50)
        // 高度判断：只保留固定宽度 + 动态高度参数（去掉固定高度/层级）
        assertEquals("[name=\"android.widget.ImageView\"][visibleToUser=true][width=100][height>50]",
            ElementSelectorBuilder.selectorFor(heightRule))
        val widthRule = ElementRule("2", "宽度", imgId, MatchMode.WIDTH, compare = CompareOp.LT, value = 120)
        // 宽度判断：高度不再作为自动条件，仅按宽度参数判断
        assertEquals("[name=\"android.widget.ImageView\"][visibleToUser=true][width<120]",
            ElementSelectorBuilder.selectorFor(widthRule))
        val spec = CustomRuleSpec(pkg = "com.demo.app", appName = "Demo", name = "宽高判断",
            matchWindow = window, elements = listOf(heightRule, widthRule),
            action = FinalAction(ActionType.BACK))
        val compiled = GkdRuleDocument.load(CustomRuleCompiler.compile(spec, "user:com.demo.app:96", 96L, 104)).models.single()
        assertEquals(listOf(
            "[name=\"android.widget.ImageView\"][visibleToUser=true][width=100][height>50]",
            "[name=\"android.widget.ImageView\"][visibleToUser=true][width<120]",
        ), compiled.contextSelectors)
        compiled.compile()
        assertTrue(compiled.valid)
    }
}
