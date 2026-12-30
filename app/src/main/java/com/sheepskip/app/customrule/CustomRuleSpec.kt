package com.sheepskip.app.customrule

import com.sheepskip.app.engine.SkipType
import com.sheepskip.app.engine.TapRoute
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 规则创建器 v2 的结构化草稿/元数据。计划见 docs/CUSTOM_RULE_BUILDER.md。 */
@Serializable
data class CustomRuleSpec(
    val schemaVersion: Int = 2,
    val pkg: String = "",
    val appName: String = "",
    val name: String = "",
    val remark: String = "",
    /** 命中并成功执行后弹出 Toast，内容为当前规则名称。 */
    val toastOnMatch: Boolean = false,
    /** 未识别 Activity 时用户已确认按应用范围匹配；持久化保存，重新进入编辑仍显示已勾选。 */
    val scopeConfirmed: Boolean = false,
    val skipType: String = SkipType.OTHER.key,
    val resetMatch: String = "activity",
    val matchWindow: SnapshotRef? = null,
    /** 手动填写的页面 Activity 列表（可多个）；非空时优先于快照识别的 activityId。 */
    val activityIds: List<String> = emptyList(),
    val elements: List<ElementRule> = emptyList(),
    val action: FinalAction = FinalAction(),
    val config: ActionConfig = ActionConfig(),
)

@Serializable
data class SnapshotRef(
    val savedAt: Long,
    val windowId: Int? = null,
    val pkg: String,
    val activityId: String? = null,
    val width: Int,
    val height: Int,
)

@Serializable
data class NodeIdentity(
    val snapshotSavedAt: Long,
    val windowId: Int? = null,
    val nodeId: Int,
    val selector: String,
    val bounds: List<Int> = emptyList(),
    val className: String = "",
    val text: String? = null,
    val viewId: String? = null,
    val desc: String? = null,
) {
    val width: Int get() = if (bounds.size == 4) (bounds[2] - bounds[0]).coerceAtLeast(0) else 0
    val height: Int get() = if (bounds.size == 4) (bounds[3] - bounds[1]).coerceAtLeast(0) else 0

    fun label(): String {
        val shortClass = className.substringAfterLast('.').ifBlank { "元素" }
        val body = text?.takeIf { it.isNotBlank() }?.let { "「$it」" }
            ?: desc?.takeIf { it.isNotBlank() }?.let { "「$it」" }
            ?: viewId?.takeIf { it.isNotBlank() }?.let { " $it" }
            ?: ""
        return shortClass + body
    }
}

@Serializable
data class RegionRect(
    val x1: Int,
    val y1: Int,
    val x2: Int,
    val y2: Int,
    val width: Int,
    val height: Int,
) {
    fun text(): String = "$x1,$y1,$x2,$y2"
}

@Serializable
enum class MatchMode(val label: String) {
    EXISTS("存在"),
    NOT_EXISTS("不存在"),
    RANGE("坐标范围判断"),
    HEIGHT("元素高度判断"),
    WIDTH("元素宽度判断"),
    /** 元素文本包含指定关键字（GKD 选择器 text*=关键字）。 */
    FUZZY_TEXT("模糊文本"),
}

@Serializable
enum class CompareOp(val label: String, val symbol: String) {
    GT("大于", ">"),
    LT("小于", "<"),
    EQ("等于", "="),
}

@Serializable
data class ElementRule(
    val id: String,
    val name: String,
    val element: NodeIdentity,
    val mode: MatchMode = MatchMode.EXISTS,
    val region: RegionRect? = null,
    val compare: CompareOp? = null,
    val value: Int? = null,
    /** FUZZY_TEXT 模式下按包含关系匹配关键字；自动生成 `[text*="关键字"]`。 */
    val keyword: String? = null,
    /** 手动编辑后的完整匹配条件（GKD 选择器文本，覆盖自动生成的选择器）；null 表示使用自动生成。 */
    val selectorOverride: String? = null,
)

@Serializable
enum class ActionType(val label: String) {
    /** 点击：按快照中选定的自定义位置点击（根锚点 + 比例 position，触摸执行）。旧名 COORDINATE_CLICK 兼容。 */
    @SerialName("COORDINATE_CLICK") CLICK("点击"),
    /** 节点点击：对目标元素直接发送 ACTION_CLICK。 */
    CLICK_NODE("节点点击"),
    /** 中心点点击：触摸目标元素当前中心（旧版 CENTER_CLICK 序列化名兼容）。 */
    @SerialName("CENTER_CLICK") CLICK_CENTER("中心点点击"),
    /** 长按：在快照中选定的自定义坐标长按（触摸 500ms）。 */
    LONG_CLICK("长按"),
    /** 节点长按：对目标元素直接发送 ACTION_LONG_CLICK。 */
    LONG_CLICK_NODE("节点长按"),
    /** 中心点长按：触摸目标元素当前中心长按（500ms）。 */
    LONG_CLICK_CENTER("中心点长按"),
    /** 偏移点击：先选目标元素，再在快照点选坐标；以元素中心为原点按元素宽高计算偏移百分比。 */
    OFFSET_CLICK("偏移点击"),
    /** 滑动：在快照上拖动划线记录起点/终点与方向，触发时按屏幕比例执行。 */
    SWIPE("滑动"),
    /** 返回：系统返回键。 */
    BACK("返回"),
    /** 旧草稿兼容：旧版「元素点击 / 点击」= 对目标元素 click（可点 ACTION_CLICK，否则触摸中心）。 */
    @SerialName("ELEMENT_CLICK") LEGACY_CLICK("元素点击（旧）"),
}

@Serializable
data class NormPoint(val fx: Float, val fy: Float)

@Serializable
data class FinalAction(
    val type: ActionType? = null,
    val targetElement: NodeIdentity? = null,
    /** 手动编辑后的目标元素定位规则（GKD 选择器）；null 表示使用 targetElement.selector。 */
    val targetSelectorOverride: String? = null,
    /** 偏移点击：相对目标元素中心的 X 偏移百分比（元素宽度 = 100%）。 */
    val offsetXPercent: Float? = null,
    /** 偏移点击：相对目标元素中心的 Y 偏移百分比（元素高度 = 100%）。 */
    val offsetYPercent: Float? = null,
    val point: NormPoint? = null,
    /** SWIPE 起点/终点（相对快照宽高的归一化比例 0..1）。 */
    val swipeStart: NormPoint? = null,
    val swipeEnd: NormPoint? = null,
)

/** 偏移点击的坐标换算：把快照上点选的坐标换算为相对目标元素中心的百分比偏移。 */
object OffsetClickMath {
    fun offsetPercent(
        element: NodeIdentity,
        snapshotWidth: Int,
        snapshotHeight: Int,
        point: NormPoint,
    ): Pair<Float, Float>? {
        if (snapshotWidth <= 0 || snapshotHeight <= 0) return null
        val bounds = element.bounds
        if (bounds.size != 4) return null
        val left = bounds[0]
        val top = bounds[1]
        val right = bounds[2]
        val bottom = bounds[3]
        val width = right - left
        val height = bottom - top
        if (width <= 0 || height <= 0) return null
        val centerX = (left + right) / 2f
        val centerY = (top + bottom) / 2f
        val pickedX = point.fx * snapshotWidth
        val pickedY = point.fy * snapshotHeight
        val offsetX = ((pickedX - centerX) / width * 100f)
        val offsetY = ((pickedY - centerY) / height * 100f)
        if (!offsetX.isFinite() || !offsetY.isFinite()) return null
        fun round2(value: Float): Float = kotlin.math.round(value * 100f) / 100f
        return round2(offsetX) to round2(offsetY)
    }
}

@Serializable
data class ActionConfig(
    val delayMs: Long? = null,
    val maxCount: Int? = null,
    val cooldownMs: Long? = null,
    val matchTimeMs: Long? = null,
    val matchDelayMs: Long? = null,
    val tapRoute: TapRoute = TapRoute.AUTO,
    val tapMillis: Long = 120,
    /** 滑动方向：up / down / left / right（仅 SWIPE 使用）。 */
    val swipeDirection: String = "left",
    /** 滑动时长（毫秒，50..2000，仅 SWIPE 使用）。 */
    val swipeDurationMs: Long = 300,
)

object CustomRuleSpecs {
    const val MAX_ELEMENTS = 10
    const val MAX_NAME = 40
    const val MAX_REMARK = 200
    const val MAX_ELEMENT_NAME = 20
    const val MAX_PIXEL_VALUE = 100_000
    const val MAX_KEYWORD = 50
    const val MAX_ACTIVITIES = 12
    const val MAX_ACTIVITY_LENGTH = 200

    /** 把手动输入文本拆成 Activity 列表：按换行、英文/中文逗号或分号分隔，去重保序。 */
    fun parseActivityLines(text: String): List<String> =
        text.split(Regex("[\\r\\n,，;；]+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

    /** 规则实际生效的页面限定：手填列表优先；未填时退回快照识别到的页面。 */
    fun effectiveActivityIds(spec: CustomRuleSpec): List<String> {
        val manual = spec.activityIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (manual.isNotEmpty()) return manual
        return listOfNotNull(spec.matchWindow?.activityId?.trim()?.takeIf { it.isNotEmpty() })
    }

    fun newDraft(): CustomRuleSpec = CustomRuleSpec()

    /** 最终操作的目标元素实际生效的定位规则：手动编辑优先，否则用快照选点的选择器。 */
    fun effectiveTargetSelector(action: FinalAction): String? =
        if (action.targetSelectorOverride != null) action.targetSelectorOverride.trim()
        else action.targetElement?.selector?.trim()?.takeIf { it.isNotEmpty() }

    /** 默认名称「自定义规则N」：N 取最小未占用的正整数（避开已有规则与草稿名称）。 */
    fun defaultRuleName(existingNames: Collection<String>): String {
        val used = existingNames.mapTo(hashSetOf()) { it.trim() }
        var index = 1
        while ("自定义规则$index" in used) index++
        return "自定义规则$index"
    }

    fun nextElementName(existing: List<ElementRule>): String {
        val used = existing.mapTo(hashSetOf()) { it.name.trim() }
        var index = 1
        while ("元素规则$index" in used) index++
        return "元素规则$index"
    }

    /** 由滑动起点/终点计算方向：水平/垂直位移绝对值大者决定方向。 */
    fun swipeDirectionOf(start: NormPoint, end: NormPoint): String {
        val dx = end.fx - start.fx
        val dy = end.fy - start.fy
        return if (kotlin.math.abs(dx) >= kotlin.math.abs(dy)) {
            if (dx >= 0f) "right" else "left"
        } else {
            if (dy >= 0f) "down" else "up"
        }
    }

    fun swipeDirectionLabel(direction: String): String = when (direction) {
        "up" -> "上滑"
        "down" -> "下滑"
        "right" -> "右滑"
        else -> "左滑"
    }

    fun validate(spec: CustomRuleSpec): List<String> {
        val issues = ArrayList<String>()
        if (spec.pkg.isBlank()) issues += "缺少目标应用"
        val name = spec.name.trim()
        if (name.isEmpty()) issues += "请输入规则名称"
        else if (name.length > MAX_NAME) issues += "规则名称不能超过 ${MAX_NAME} 字"
        if (spec.remark.length > MAX_REMARK) issues += "备注不能超过 ${MAX_REMARK} 字"
        if (SkipType.of(spec.skipType) == null) issues += "请选择规则分类"
        if (spec.resetMatch !in setOf("activity", "app", "match")) issues += "次数重置方式无效"
        if (spec.matchWindow == null) issues += "请选择匹配窗口快照"
        else if (spec.matchWindow.pkg != spec.pkg) issues += "匹配窗口与应用不一致，请重新选择"
        if (spec.activityIds.size > MAX_ACTIVITIES) issues += "Activity 最多填写 $MAX_ACTIVITIES 个"
        spec.activityIds.forEach { raw ->
            val activity = raw.trim()
            if (activity.isNotEmpty()) {
                if (activity.length > MAX_ACTIVITY_LENGTH) issues += "Activity 名称不能超过 $MAX_ACTIVITY_LENGTH 字"
                if (activity.any(Char::isWhitespace)) issues += "Activity 名称不能包含空格：$activity"
            }
        }
        val scopeWindow = spec.matchWindow
        if (scopeWindow != null && effectiveActivityIds(spec).isEmpty() &&
            (spec.config.matchTimeMs ?: 0L) <= 0L && !spec.scopeConfirmed) {
            issues += "请确认按应用范围匹配"
        }
        if (spec.elements.isEmpty()) issues += "至少添加一条元素规则"
        if (spec.elements.size > MAX_ELEMENTS) issues += "元素规则不能超过 $MAX_ELEMENTS 条"
        val seenNames = HashSet<String>()
        spec.elements.forEachIndexed { index, rule ->
            val label = rule.name.trim().ifBlank { "元素规则${index + 1}" }
            if (rule.name.isBlank()) issues += "第 ${index + 1} 条元素规则缺少名称"
            else if (rule.name.trim().length > MAX_ELEMENT_NAME) issues += "元素规则名称不能超过 $MAX_ELEMENT_NAME 字"
            if (!seenNames.add(rule.name.trim())) issues += "元素规则名称重复：$label"
            if (rule.selectorOverride != null) {
                if (rule.selectorOverride.trim().isEmpty()) issues += "$label 匹配条件不能为空"
            } else {
                if (rule.element.selector.isBlank()) issues += "$label 缺少可用元素，请重新选择"
                when (rule.mode) {
                    MatchMode.RANGE -> {
                        val region = rule.region
                        if (region == null) issues += "$label 尚未选择范围"
                        else if (region.x1 >= region.x2 || region.y1 >= region.y2 || region.x1 < 0 || region.y1 < 0 ||
                            region.x2 > region.width || region.y2 > region.height) issues += "$label 的范围无效，请重新选择"
                    }
                    MatchMode.HEIGHT, MatchMode.WIDTH -> {
                        if (rule.compare == null) issues += "$label 请选择比较方式"
                        val value = rule.value
                        if (value == null) issues += "$label 请输入数值"
                        else if (value < 0 || value > MAX_PIXEL_VALUE) issues += "$label 数值应在 0 至 $MAX_PIXEL_VALUE 之间"
                    }
                    MatchMode.FUZZY_TEXT -> {
                        val keyword = rule.keyword?.trim().orEmpty()
                        if (keyword.isEmpty()) issues += "$label 请输入模糊匹配关键字"
                        else if (keyword.length > MAX_KEYWORD) issues += "$label 模糊匹配关键字不能超过 $MAX_KEYWORD 字"
                    }
                    else -> Unit
                }
            }
        }
        val action = spec.action
        if (action.type == null) issues += "请选择最终操作"
        else when (action.type) {
            ActionType.CLICK, ActionType.LONG_CLICK -> {
                val point = action.point
                val labelWord = if (action.type == ActionType.CLICK) "点击坐标" else "长按坐标"
                if (point == null) issues += "请设置$labelWord"
                else if (point.fx !in 0f..1f || point.fy !in 0f..1f) issues += "${labelWord}超出快照范围，请重新设置"
            }
            ActionType.SWIPE -> {
                val start = action.swipeStart
                val end = action.swipeEnd
                if (start == null || end == null) issues += "请拖动划线设置滑动起点和终点"
                else if (start.fx !in 0f..1f || start.fy !in 0f..1f || end.fx !in 0f..1f || end.fy !in 0f..1f) {
                    issues += "滑动坐标超出快照范围，请重新划线"
                } else if (start == end) {
                    issues += "滑动起点和终点不能相同"
                }
            }
            ActionType.CLICK_NODE, ActionType.CLICK_CENTER, ActionType.LONG_CLICK_NODE,
            ActionType.LONG_CLICK_CENTER, ActionType.LEGACY_CLICK -> {
                val target = action.targetElement
                if (target == null) issues += "请设置点击目标元素"
                else if (effectiveTargetSelector(action).isNullOrBlank()) issues += "请填写目标元素定位规则"
            }
            ActionType.OFFSET_CLICK -> {
                if (action.targetElement == null) issues += "请设置偏移点击的目标元素"
                else if (effectiveTargetSelector(action).isNullOrBlank()) issues += "请填写目标元素定位规则"
                val ox = action.offsetXPercent
                val oy = action.offsetYPercent
                if (ox == null || oy == null || !ox.isFinite() || !oy.isFinite()) {
                    issues += "请点选偏移坐标（先选元素再点选位置）"
                } else if (kotlin.math.abs(ox) > 10_000f || kotlin.math.abs(oy) > 10_000f) {
                    issues += "偏移百分比超出合理范围"
                }
            }
            ActionType.BACK -> Unit
        }
        val config = spec.config
        fun checkLong(value: Long?, max: Long, label: String) {
            if (value != null && (value < 0 || value > max)) issues += "$label 应在 0 至 $max 毫秒之间"
        }
        checkLong(config.delayMs, Int.MAX_VALUE.toLong(), "动作延迟")
        checkLong(config.cooldownMs, Int.MAX_VALUE.toLong(), "动作冷却")
        checkLong(config.matchTimeMs, Int.MAX_VALUE.toLong(), "匹配时长")
        checkLong(config.matchDelayMs, Int.MAX_VALUE.toLong(), "匹配延迟")
        if (config.maxCount != null && config.maxCount < 0) issues += "最多次数不能为负数"
        val tapActions = setOf(ActionType.CLICK, ActionType.CLICK_CENTER, ActionType.OFFSET_CLICK, ActionType.LEGACY_CLICK)
        if (action.type in tapActions && config.tapMillis !in 1..499) issues += "点击时长应为 1 至 499 毫秒"
        if (action.type == ActionType.SWIPE) {
            if (config.swipeDirection !in setOf("up", "down", "left", "right")) issues += "滑动方向无效"
            if (config.swipeDurationMs !in 50..2000) issues += "滑动时长应为 50 至 2000 毫秒"
        }
        return issues
    }
}
