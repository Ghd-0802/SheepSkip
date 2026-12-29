package com.sheepskip.app.customrule

import com.sheepskip.app.ai.AiSnapshotNode

/**
 * 快照点选的命中集合。
 *
 * 与原生 SnapshotLearning.pick 的粒度对齐：面积小的优先；但这里保留点击点上的
 * **全部**可见、非输入节点（包括重叠的非祖先分支），供上一层级 / 下一层级逐级切换。
 * 只看树最深节点会让深层大容器挡住浅层小徽标/小文本，小内容就点不到了。
 */
internal object SnapshotHitPicker {
    fun hitsAt(nodes: List<AiSnapshotNode>, x: Int, y: Int): List<AiSnapshotNode> = nodes.filter { node ->
        val l = ElementSelectorBuilder.intAttr(node, "left")
        val t = ElementSelectorBuilder.intAttr(node, "top")
        val r = ElementSelectorBuilder.intAttr(node, "right")
        val b = ElementSelectorBuilder.intAttr(node, "bottom")
        val width = ElementSelectorBuilder.intAttr(node, "width")
        val height = ElementSelectorBuilder.intAttr(node, "height")
        val editable = ElementSelectorBuilder.attr(node, "editable")
        val visible = ElementSelectorBuilder.attr(node, "visibleToUser")
        l <= x && x < r && t <= y && y < b && width > 0 && height > 0 &&
            editable != "true" && visible != "false"
    }

    /** 面积小的在前（与原生 pick 的最小命中优先一致）；同面积按树更深者优先，保证顺序稳定。 */
    fun fineToCoarse(nodes: List<AiSnapshotNode>): List<AiSnapshotNode> = nodes.sortedWith(
        compareBy<AiSnapshotNode> {
            ElementSelectorBuilder.intAttr(it, "width").toLong() * ElementSelectorBuilder.intAttr(it, "height").toLong()
        }.thenByDescending { it.attr["depth"]?.toString()?.toIntOrNull() ?: 0 }
            .thenByDescending { it.id }
    )

    fun orderedHits(nodes: List<AiSnapshotNode>, x: Int, y: Int): List<AiSnapshotNode> =
        fineToCoarse(hitsAt(nodes, x, y))

    /** 初始选中已有节点时，从它向上到根节点组成候选，仍按面积从小到大排列。 */
    fun orderedAncestors(node: AiSnapshotNode, byId: Map<Int, AiSnapshotNode>): List<AiSnapshotNode> {
        val result = ArrayList<AiSnapshotNode>()
        val seen = HashSet<Int>()
        var current: AiSnapshotNode? = node
        while (current != null && seen.add(current.id)) {
            result.add(current)
            current = byId[current.pid]
        }
        return fineToCoarse(result)
    }
}
