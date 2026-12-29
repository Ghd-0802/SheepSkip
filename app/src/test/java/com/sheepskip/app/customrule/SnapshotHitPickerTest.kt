package com.sheepskip.app.customrule

import com.sheepskip.app.ai.AiSnapshotNode
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SnapshotHitPickerTest {
    private fun node(
        id: Int, pid: Int, left: Int, top: Int, right: Int, bottom: Int,
        visible: Boolean = true, editable: Boolean = false, depth: Int = 0,
    ) = AiSnapshotNode(id, pid, buildJsonObject {
        put("left", left); put("top", top); put("right", right); put("bottom", bottom)
        put("width", right - left); put("height", bottom - top)
        put("visibleToUser", visible); put("editable", editable); put("depth", depth)
    })

    @Test fun shallowSmallBadgeWinsOverDeepLargeContainer() {
        // 根 → 深层大容器链；小徽标是根下的浅层兄弟分支（非深层节点的祖先）。
        // 只取“树最深节点”会命中深层大容器，小徽标永远点不到；候选集必须包含二者并按面积排序。
        val root = node(0, -1, 0, 0, 1080, 2400, depth = 0)
        val deepOuter = node(1, 0, 0, 0, 1080, 2400, depth = 1)
        val deepInner = node(2, 1, 100, 200, 700, 900, depth = 2)
        val badge = node(3, 0, 100, 200, 160, 260, depth = 1)
        val ordered = SnapshotHitPicker.orderedHits(listOf(root, deepOuter, deepInner, badge), 120, 220)
        assertEquals(listOf(3, 2, 1, 0), ordered.map { it.id })
    }

    @Test fun detectsSmallContentInsideDeepContainer() {
        val root = node(0, -1, 0, 0, 1080, 2400, depth = 0)
        val container = node(1, 0, 0, 0, 1080, 2400, depth = 1)
        val text = node(2, 1, 500, 100, 560, 130, depth = 2)
        val ordered = SnapshotHitPicker.orderedHits(listOf(root, container, text), 510, 110)
        assertEquals(2, ordered.first().id)
        assertEquals(listOf(2, 1, 0), ordered.map { it.id })
    }

    @Test fun excludesInvisibleEditableZeroSizeAndPointsOutside() {
        val root = node(0, -1, 0, 0, 1000, 1000)
        val invisible = node(1, 0, 0, 0, 100, 100, visible = false)
        val editable = node(2, 0, 0, 0, 100, 100, editable = true)
        val zero = node(3, 0, 0, 0, 0, 0)
        val ordered = SnapshotHitPicker.orderedHits(listOf(root, invisible, editable, zero), 10, 10)
        assertEquals(listOf(0), ordered.map { it.id })
        assertTrue(SnapshotHitPicker.orderedHits(listOf(root), 2000, 2000).isEmpty())
    }

    @Test fun initialAncestorCandidatesAreFineToCoarse() {
        val root = node(0, -1, 0, 0, 1080, 2400, depth = 0)
        val outer = node(1, 0, 0, 0, 1080, 2400, depth = 1)
        val inner = node(2, 1, 10, 10, 200, 200, depth = 2)
        val byId = listOf(root, outer, inner).associateBy { it.id }
        assertEquals(listOf(2, 1, 0), SnapshotHitPicker.orderedAncestors(inner, byId).map { it.id })
    }
}
