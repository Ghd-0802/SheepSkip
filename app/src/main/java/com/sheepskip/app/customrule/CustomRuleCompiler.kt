package com.sheepskip.app.customrule

import com.sheepskip.app.engine.GkdRuleDocument
import com.sheepskip.app.engine.LearnedTap
import com.sheepskip.app.engine.SkipType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.util.Locale

/**
 * v2 规格 → 本机原生 GKD 规则的唯一编译入口。
 *
 * 编译产物仍走 GkdRuleDocument.load 自检；执行、调度、动作守卫、记录与开关完全复用现有链路。
 * 坐标点击与无目标的返回动作以窗口根节点选择器 [parent=null] 作触发锚点，
 * 落点用相对根节点宽高的比例表达式换算。
 */
internal object CustomRuleCompiler {
    private const val META = "_sheepskip"
    private const val ROOT_ANCHOR = "[parent=null]"
    private val specJson = Json { encodeDefaults = true }

    fun compile(spec: CustomRuleSpec, ruleId: String, createdAt: Long, groupKey: Int): JsonObject {
        val issues = CustomRuleSpecs.validate(spec)
        require(issues.isEmpty()) { issues.first() }
        val window = requireNotNull(spec.matchWindow) { "请选择匹配窗口快照" }
        val type = SkipType.of(spec.skipType) ?: SkipType.OTHER
        val conditions = ArrayList<String>()
        val excludes = ArrayList<String>()
        for (rule in spec.elements) {
            val selector = ElementSelectorBuilder.effectiveSelector(rule)
            require(selector.isNotBlank()) { "${rule.name} 匹配条件不能为空" }
            if (rule.mode == MatchMode.NOT_EXISTS) {
                excludes += selector
            } else {
                conditions += selector
            }
        }
        val action = requireNotNull(spec.action.type) { "请选择最终操作" }
        val target = when (action) {
            ActionType.CLICK_NODE, ActionType.CLICK_CENTER, ActionType.LONG_CLICK_NODE,
            ActionType.LONG_CLICK_CENTER, ActionType.OFFSET_CLICK, ActionType.LEGACY_CLICK -> {
                requireNotNull(spec.action.targetElement) { "请设置点击目标元素" }
                requireNotNull(CustomRuleSpecs.effectiveTargetSelector(spec.action)).also {
                    require(it.isNotBlank()) { "请填写目标元素定位规则" }
                }
            }
            // 自定义坐标点击/长按与滑动使用根锚点（窗口区域），位置/滑动坐标均按快照比例换算。
            ActionType.CLICK, ActionType.LONG_CLICK, ActionType.SWIPE, ActionType.BACK -> ROOT_ANCHOR
        }
        val nativeAction = when (action) {
            // 自定义位置点击 / 长按：根锚点 + position 比例坐标，触摸执行。
            ActionType.CLICK, ActionType.CLICK_CENTER -> "clickCenter"
            ActionType.OFFSET_CLICK -> "clickCenter"
            ActionType.CLICK_NODE -> "clickNode"
            ActionType.LONG_CLICK, ActionType.LONG_CLICK_CENTER -> "longClickCenter"
            ActionType.LONG_CLICK_NODE -> "longClickNode"
            ActionType.SWIPE -> "swipe"
            ActionType.BACK -> "back"
            ActionType.LEGACY_CLICK -> "click"
        }
        val category = when (type) {
            SkipType.SPLASH -> "SPLASH"
            SkipType.LOCAL_AD, SkipType.SEGMENT_AD, SkipType.FEATURE, SkipType.OTHER -> "INAPP"
            else -> "POPUP"
        }
        val config = spec.config
        val meta = buildJsonObject {
            put("id", ruleId)
            put("source", "USER")
            put("category", category)
            put("type", type.key)
            put("note", spec.name.trim())
            put("appName", spec.appName)
            put("remark", spec.remark)
            put("createdAt", createdAt)
            if (spec.toastOnMatch) put("toastOnMatch", true)
            if (action == ActionType.CLICK || action == ActionType.CLICK_CENTER ||
                action == ActionType.OFFSET_CLICK || action == ActionType.LEGACY_CLICK) {
                put("learnedTap", specJson.encodeToJsonElement(LearnedTap.serializer(),
                    LearnedTap(config.tapRoute, config.tapMillis)))
            }
            put("builder", specJson.encodeToJsonElement(CustomRuleSpec.serializer(),
                spec.copy(pkg = window.pkg, name = spec.name.trim())))
        }
        val ruleJson = buildJsonObject {
            put("key", 0)
            put("name", spec.name.trim())
            put("matches", JsonArray((conditions + target).map(::JsonPrimitive)))
            if (excludes.isNotEmpty()) put("excludeAllMatches", JsonArray(excludes.map(::JsonPrimitive)))
            val activityIds = CustomRuleSpecs.effectiveActivityIds(spec)
            if (activityIds.isNotEmpty()) {
                put("activityIds", buildJsonArray { activityIds.forEach { add(JsonPrimitive(it)) } })
            }
            put("action", nativeAction)
            if (action == ActionType.CLICK || action == ActionType.LONG_CLICK) {
                val point = requireNotNull(spec.action.point)
                put("position", buildJsonObject {
                    put("left", "width * " + decimal(point.fx))
                    put("top", "height * " + decimal(point.fy))
                })
            }
            if (action == ActionType.OFFSET_CLICK) {
                // GKD position 的 width/height 是当前命中元素（matches 末位目标元素）的边界：
                // left/top 是相对元素左/上边的距离，因此 clickX = left + width * (0.5 + offsetX%)。
                val ox = requireNotNull(spec.action.offsetXPercent) { "请点选偏移坐标（先选元素再点选位置）" }
                val oy = requireNotNull(spec.action.offsetYPercent) { "请点选偏移坐标（先选元素再点选位置）" }
                put("position", buildJsonObject {
                    put("left", "width * " + decimal(0.5f + ox / 100f))
                    put("top", "height * " + decimal(0.5f + oy / 100f))
                })
            }
            if (action == ActionType.SWIPE) {
                val start = requireNotNull(spec.action.swipeStart)
                val end = requireNotNull(spec.action.swipeEnd)
                put("swipeArg", swipeJson(start, end, config.swipeDurationMs))
            }
            put("fastQuery", false)
            put("resetMatch", spec.resetMatch)
            config.delayMs?.let { put("actionDelay", it) }
            config.maxCount?.let { put("actionMaximum", it) }
            config.cooldownMs?.let { put("actionCd", it) }
            config.matchTimeMs?.let { put("matchTime", it) }
            config.matchDelayMs?.let { put("matchDelay", it) }
            put(META, meta)
        }
        // 分组名只用稳定规则标识，改名称不会换成新的分组而丢失开关状态。
        val groupName = "自定义构建-${ruleId.substringAfterLast(':')}"
        return buildJsonObject {
            put("id", GkdRuleDocument.LOCAL_ID)
            put("name", "用户本地规则")
            put("version", 1)
            put("apps", buildJsonArray {
                add(buildJsonObject {
                    put("id", window.pkg)
                    put("name", spec.appName)
                    put("groups", buildJsonArray {
                        add(buildJsonObject {
                            put("key", groupKey)
                            put("name", groupName)
                            put("rules", buildJsonArray { add(ruleJson) })
                        })
                    })
                })
            })
        }
    }

    private fun decimal(value: Float): String = String.format(Locale.US, "%.5f", value.toDouble())

    /** 滑动：按快照上拖线选定的起点/终点归一化坐标构造屏幕比例 swipeArg。 */
    private fun swipeJson(start: NormPoint, end: NormPoint, duration: Long) = buildJsonObject {
        put("start", buildJsonObject {
            put("x", "screenWidth * " + decimal(start.fx))
            put("y", "screenHeight * " + decimal(start.fy))
        })
        put("end", buildJsonObject {
            put("x", "screenWidth * " + decimal(end.fx))
            put("y", "screenHeight * " + decimal(end.fy))
        })
        put("duration", duration)
    }
}
