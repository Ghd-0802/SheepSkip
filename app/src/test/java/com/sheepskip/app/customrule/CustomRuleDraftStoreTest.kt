package com.sheepskip.app.customrule

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CustomRuleDraftStoreTest {
    @Test fun savesListsUpdatesAndDeletesDrafts() {
        val dir = File(System.getProperty("java.io.tmpdir"), "sheepskip-draft-test-" + System.nanoTime())
        dir.mkdirs()
        try {
            val store = CustomRuleDraftStore(dir)
            val spec = CustomRuleSpec(pkg = "com.demo.app", name = "自定义规则1")
            val draft = CustomRuleDraft("draft:1", 100L, 100L, spec)
            store.save(draft)
            assertEquals(listOf("draft:1"), store.list().map { it.id })
            // 同一 id 再次保存视为更新，不产生重复条目
            store.save(draft.copy(updatedAt = 200L, spec = spec.copy(remark = "更新")))
            assertEquals(1, store.list().size)
            assertEquals("更新", store.list().single().spec.remark)
            store.save(CustomRuleDraft("draft:2", 300L, 300L, CustomRuleSpec(name = "自定义规则2")))
            assertEquals(2, store.list().size)
            store.delete("draft:1")
            assertEquals(listOf("draft:2"), store.list().map { it.id })
            // 新实例从磁盘读回，确认持久化
            assertEquals(listOf("draft:2"), CustomRuleDraftStore(dir).list().map { it.id })
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun corruptDraftFileIsIgnoredWithoutCrashing() {
        val dir = File(System.getProperty("java.io.tmpdir"), "sheepskip-draft-corrupt-" + System.nanoTime())
        dir.mkdirs()
        try {
            File(dir, "custom_rule_drafts.json").writeText("{broken")
            assertTrue(CustomRuleDraftStore(dir).list().isEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }
}
