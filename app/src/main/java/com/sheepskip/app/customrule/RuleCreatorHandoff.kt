package com.sheepskip.app.customrule

import com.sheepskip.app.engine.Rule

/**
 * 规则创建器保存生效后的短时交接缓存。
 *
 * 草稿补全保存后页面从「编辑草稿」切到「编辑新规则」，规则仓库的本地规则流是异步送达 Compose 的；
 * 用刚保存的 Rule 作为查不到规则时的兜底，避免短暂显示「未找到这条规则」。
 */
internal object RuleCreatorHandoff {
    private data class Saved(val rule: Rule, val at: Long, val fromDraftId: String?)
    @Volatile private var saved: Saved? = null

    fun remember(rule: Rule, fromDraftId: String? = null) {
        saved = Saved(rule, System.currentTimeMillis(), fromDraftId)
    }

    fun recent(pkg: String, id: String, maxAgeMs: Long = 15_000L): Rule? {
        val entry = saved ?: return null
        return entry.rule.takeIf {
            it.pkg == pkg && it.id == id && System.currentTimeMillis() - entry.at in 0..maxAgeMs
        }
    }

    /** 草稿补全保存后，按被删除的草稿 id 找回刚生成的规则（用于页面切换过渡）。 */
    fun savedFromDraft(draftId: String, maxAgeMs: Long = 15_000L): Rule? {
        val entry = saved ?: return null
        return entry.rule.takeIf {
            entry.fromDraftId == draftId && System.currentTimeMillis() - entry.at in 0..maxAgeMs
        }
    }
}
