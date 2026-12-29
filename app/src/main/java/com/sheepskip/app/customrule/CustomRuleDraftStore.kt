package com.sheepskip.app.customrule

import com.sheepskip.app.engine.Rule
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/** 内容不完整的规则创建器草稿：可保存、可编辑，但不能启动执行。 */
@Serializable
data class CustomRuleDraft(
    val id: String,
    val createdAt: Long,
    val updatedAt: Long,
    val spec: CustomRuleSpec,
)

data class CustomRuleSaveOutcome(
    val active: Boolean,
    val rule: Rule? = null,
    val draft: CustomRuleDraft? = null,
    val issues: List<String> = emptyList(),
    /** 实际落盘的规范化规格（名称/备注已 trim；草稿名称为空时已补默认名）。 */
    val spec: CustomRuleSpec? = null,
)

/** 草稿独立存放，不进入 gkd_local.json，因此永远不会被规则引擎加载或执行。 */
internal class CustomRuleDraftStore(private val dir: File) {
    private val file = File(dir, "custom_rule_drafts.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun list(): List<CustomRuleDraft> = synchronized(lock) { read() }

    fun save(draft: CustomRuleDraft) {
        synchronized(lock) {
            val all = read().toMutableList()
            all.removeAll { it.id == draft.id }
            all.add(draft)
            write(all)
        }
        revision.value += 1
    }

    fun delete(id: String) {
        val changed = synchronized(lock) {
            val all = read()
            val next = all.filterNot { it.id == id }
            if (next.size == all.size) false else { write(next); true }
        }
        if (changed) revision.value += 1
    }

    private fun read(): List<CustomRuleDraft> {
        if (!file.isFile || file.length() <= 0L || file.length() > 4L * 1024 * 1024) return emptyList()
        return runCatching { json.decodeFromString<List<CustomRuleDraft>>(file.readText()) }
            .getOrDefault(emptyList())
    }

    private fun write(all: List<CustomRuleDraft>) {
        dir.mkdirs()
        val tmp = File(dir, "custom_rule_drafts.json.tmp")
        tmp.writeText(json.encodeToString(all))
        if (file.exists()) file.delete()
        if (!tmp.renameTo(file)) {
            file.writeText(json.encodeToString(all))
            tmp.delete()
        }
    }

    companion object {
        private val lock = Any()
        val revision = MutableStateFlow(0L)
    }
}
