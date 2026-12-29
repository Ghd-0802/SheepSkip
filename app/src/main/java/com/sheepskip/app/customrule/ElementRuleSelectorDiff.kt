package com.sheepskip.app.customrule

/** 单条选择器属性在新旧规则之间的差异。oldTerm/newTerm 保留原始 `键=值` 文本方便直接展示。 */
internal data class SelectorAttrDiff(
    val key: String,
    val oldTerm: String?,
    val newTerm: String?,
) {
    val message: String
        get() = when {
            oldTerm != null && newTerm != null -> "$oldTerm 与 $newTerm 不一致，可能是变化值"
            oldTerm != null -> "旧规则独有的 $oldTerm 已不再使用"
            newTerm != null -> "新规则新增 $newTerm"
            else -> key
        }
}

internal data class ElementRuleSelectorComparison(
    val oldSelector: String,
    val newSelector: String,
    /** 以新规则为基础去掉两边取值不一致的动态属性后的建议选择器。 */
    val proposedSelector: String,
    val changes: List<SelectorAttrDiff>,
) {
    val identical: Boolean get() = changes.isEmpty()
}

/**
 * 对比同一元素在不同快照下生成的 GKD 选择器。
 *
 * 例：
 * 旧 `[vid="c6c"][visibleToUser=true][width=285 && height=88][depth=16][index=1][left=831 && top=1229]`
 * 新 `[vid="c6c"][visibleToUser=true][width=285 && height=33][depth=16][index=1][left=831 && top=1455]`
 * → 变化 height=88/33、top=1229/1455；建议 `[vid="c6c"][visibleToUser=true][width=285][depth=16][index=1][left=831]`
 *
 * 规则：方括号块内按顶层 `&&` 拆成属性项；同名属性在新旧中取值不同则报告并从建议值中删除，
 * 其余相同属性和新规则新增的属性保留；仅旧规则有的属性只作为提示（新结果本来就不含）。
 */
internal object ElementRuleSelectorDiff {
    private val keyRegex = Regex("""^\s*([A-Za-z_][A-Za-z0-9_]*)""")

    fun compare(oldSelector: String, newSelector: String): ElementRuleSelectorComparison {
        val oldBlocks = blocks(oldSelector)
        val newBlocks = blocks(newSelector)
        val oldTerms = LinkedHashMap<String, String>()
        val newTerms = LinkedHashMap<String, String>()
        oldBlocks.forEach { block -> splitTerms(block).forEach { term -> oldTerms[keyOf(term)] = term } }
        newBlocks.forEach { block -> splitTerms(block).forEach { term -> newTerms[keyOf(term)] = term } }

        val changedKeys = LinkedHashSet<String>()
        val changes = ArrayList<SelectorAttrDiff>()
        for ((key, oldTerm) in oldTerms) {
            val newTerm = newTerms[key]
            if (newTerm == null) {
                changes += SelectorAttrDiff(key, oldTerm, null)
            } else if (oldTerm.trim() != newTerm.trim()) {
                changedKeys += key
                changes += SelectorAttrDiff(key, oldTerm, newTerm)
            }
        }
        for ((key, newTerm) in newTerms) {
            if (key !in oldTerms) changes += SelectorAttrDiff(key, null, newTerm)
        }

        val proposed = newBlocks.mapNotNull { block ->
            val kept = splitTerms(block).filterNot { keyOf(it) in changedKeys }
            if (kept.isEmpty()) null else "[" + kept.joinToString(" && ") + "]"
        }.joinToString("")
        return ElementRuleSelectorComparison(oldSelector.trim(), newSelector.trim(), proposed, changes)
    }

    private fun keyOf(term: String): String =
        keyRegex.find(term)?.groupValues?.getOrNull(1) ?: "term:$term"

    /** 提取选择器里所有方括号块的内容（跳过引号内的括号）。 */
    private fun blocks(selector: String): List<String> {
        val out = ArrayList<String>()
        var i = 0
        var quote: Char? = null
        var escaped = false
        while (i < selector.length) {
            val ch = selector[i]
            if (escaped) { escaped = false; i++; continue }
            if (ch == '\\') { escaped = true; i++; continue }
            if (quote != null) { if (ch == quote) quote = null; i++; continue }
            if (ch == '"' || ch == '\'') { quote = ch; i++; continue }
            if (ch != '[') { i++; continue }
            var j = i + 1
            var innerQuote: Char? = null
            var innerEscaped = false
            val sb = StringBuilder()
            while (j < selector.length) {
                val c = selector[j]
                if (innerEscaped) { sb.append(c); innerEscaped = false; j++; continue }
                if (c == '\\') { sb.append(c); innerEscaped = true; j++; continue }
                if (innerQuote != null) {
                    sb.append(c)
                    if (c == innerQuote) innerQuote = null
                    j++
                    continue
                }
                if (c == '"' || c == '\'') { innerQuote = c; sb.append(c); j++; continue }
                if (c == ']') break
                sb.append(c)
                j++
            }
            out += sb.toString()
            i = j + 1
        }
        return out
    }

    /** 按引号外的顶层 `&&` 拆分一个属性块。 */
    private fun splitTerms(block: String): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        var quote: Char? = null
        var escaped = false
        var i = 0
        while (i < block.length) {
            val ch = block[i]
            if (escaped) { sb.append(ch); escaped = false; i++; continue }
            if (ch == '\\') { sb.append(ch); escaped = true; i++; continue }
            if (quote != null) { sb.append(ch); if (ch == quote) quote = null; i++; continue }
            if (ch == '"' || ch == '\'') { quote = ch; sb.append(ch); i++; continue }
            if (ch == '&' && i + 1 < block.length && block[i + 1] == '&') {
                val term = sb.toString().trim()
                if (term.isNotEmpty()) out += term
                sb.clear()
                i += 2
                continue
            }
            sb.append(ch)
            i++
        }
        val last = sb.toString().trim()
        if (last.isNotEmpty()) out += last
        return out
    }
}
