package com.sheepskip.app.customrule

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ElementRuleSelectorDiffTest {
    @Test fun exampleFromDifferentSnapshotsRemovesHeightAndTopAndKeepsSharedGeometry() {
        val old = "[vid=\"c6c\"][visibleToUser=true][width=285 && height=88][depth=16][index=1][left=831 && top=1229]"
        val new = "[vid=\"c6c\"][visibleToUser=true][width=285 && height=33][depth=16][index=1][left=831 && top=1455]"
        val result = ElementRuleSelectorDiff.compare(old, new)
        assertFalse(result.identical)
        assertEquals(2, result.changes.size)
        assertEquals("height=88 与 height=33 不一致，可能是变化值", result.changes[0].message)
        assertEquals("top=1229 与 top=1455 不一致，可能是变化值", result.changes[1].message)
        assertEquals("[vid=\"c6c\"][visibleToUser=true][width=285][depth=16][index=1][left=831]", result.proposedSelector)
    }

    @Test fun identicalSelectorsReportNoChanges() {
        val selector = "[vid=\"btn\"][visibleToUser=true][width=80 && height=60]"
        val result = ElementRuleSelectorDiff.compare(selector, selector)
        assertTrue(result.identical)
        assertTrue(result.changes.isEmpty())
        assertEquals(selector, result.proposedSelector)
    }

    @Test fun quotedAmpersandsAreNotSplitAndNewOnlyAttributesAreKept() {
        val old = "[text=\"a && b\"][visibleToUser=true][width=10 && height=20]"
        val new = "[text=\"a && b\"][visibleToUser=true][width=10 && height=30][clickable=true]"
        val result = ElementRuleSelectorDiff.compare(old, new)
        assertEquals(2, result.changes.size)
        assertEquals("height=20 与 height=30 不一致，可能是变化值", result.changes[0].message)
        assertTrue(result.changes[1].message.contains("新规则新增 clickable=true"))
        assertEquals("[text=\"a && b\"][visibleToUser=true][width=10][clickable=true]", result.proposedSelector)
    }

    @Test fun oldOnlyAttributeIsReportedAndNotCarriedIntoProposedSelector() {
        val old = "[vid=\"x\"][visibleToUser=true][left=1 && top=2]"
        val new = "[vid=\"x\"][visibleToUser=true]"
        val result = ElementRuleSelectorDiff.compare(old, new)
        assertEquals(2, result.changes.size)
        assertTrue(result.changes.all { it.message.contains("旧规则独有") })
        assertEquals("[vid=\"x\"][visibleToUser=true]", result.proposedSelector)
    }
}
