package com.sheepskip.app.customrule

import com.sheepskip.app.ai.AiSnapshotAdapter
import com.sheepskip.app.engine.LearningSnapshot
import com.sheepskip.app.engine.SelectorCache
import li.gkd.selector.MatchOptions

/** 单条元素规则在某张快照上的匹配结果。 */
data class ElementTestResult(
    val name: String,
    val mode: MatchMode,
    val matched: Boolean,
    val matchedCount: Int = 0,
    val error: String? = null,
)

/** 一张快照的整条规则条件匹配结果（只看元素条件，不执行最终操作）。 */
data class SnapshotTestResult(
    val savedAt: Long,
    val pkg: String,
    val activityId: String?,
    val incomplete: Boolean,
    val elements: List<ElementTestResult>,
) {
    val allMatched: Boolean get() = elements.isNotEmpty() && elements.all { it.matched }
    val passedCount: Int get() = elements.count { it.matched }
}

/**
 * 规则快捷测试：把当前草稿的元素条件用 GKD 原生选择器引擎在选中快照的节点树上逐条求值。
 * 纯本地只读计算：不点击、不发送手势、不触发任何动作，也不依赖最终操作是否已配置。
 */
internal object RuleQuickTest {
    fun evaluate(spec: CustomRuleSpec, snapshot: LearningSnapshot): SnapshotTestResult {
        val adapter = AiSnapshotAdapter(snapshot.tree)
        val options = MatchOptions(false)
        val results = spec.elements.map { rule ->
            val override = rule.selectorOverride?.trim()
            val incompleteReason = when {
                rule.selectorOverride != null -> if (override.isNullOrEmpty()) "匹配条件不能为空" else null
                rule.element.selector.isBlank() -> "未选择元素"
                rule.mode == MatchMode.RANGE && rule.region == null -> "范围未设置"
                (rule.mode == MatchMode.HEIGHT || rule.mode == MatchMode.WIDTH) &&
                    (rule.compare == null || rule.value == null) -> "数值或比较方式未设置"
                else -> null
            }
            if (incompleteReason != null) {
                ElementTestResult(rule.name, rule.mode, matched = false, error = incompleteReason)
            } else {
                val selectorText = ElementSelectorBuilder.effectiveSelector(rule)
                val compiled = SelectorCache.compile(selectorText)
                if (compiled == null) {
                    ElementTestResult(rule.name, rule.mode, matched = false, error = "选择器无法编译")
                } else {
                    val ids = HashSet<Int>()
                    for (node in snapshot.tree.nodes) {
                        val hit = compiled.match(node, adapter, options)
                        if (hit != null) ids.add(hit.id)
                    }
                    val matched = if (rule.mode == MatchMode.NOT_EXISTS) ids.isEmpty() else ids.isNotEmpty()
                    ElementTestResult(rule.name, rule.mode, matched, ids.size)
                }
            }
        }
        return SnapshotTestResult(
            savedAt = snapshot.savedAt,
            pkg = snapshot.tree.appId,
            activityId = snapshot.tree.activityId,
            incomplete = adapter.incomplete,
            elements = results,
        )
    }
}
