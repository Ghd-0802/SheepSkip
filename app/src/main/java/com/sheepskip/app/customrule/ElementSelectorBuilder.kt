package com.sheepskip.app.customrule

import com.sheepskip.app.ai.AiSnapshotNode
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/** 把快照节点转成可迁移的 GKD 选择器；规则一经保存即固化，运行时不依赖快照文件。 */
internal object ElementSelectorBuilder {
    fun attr(node: AiSnapshotNode, key: String): String? {
        val value = node.attr[key] as? JsonPrimitive ?: return null
        if (value is JsonNull) return null
        return value.content.takeIf { it.isNotBlank() && it.length <= 200 }
    }

    fun intAttr(node: AiSnapshotNode, key: String): Int =
        attr(node, key)?.toIntOrNull() ?: 0

    fun bounds(node: AiSnapshotNode): List<Int> = listOf(
        intAttr(node, "left"), intAttr(node, "top"), intAttr(node, "right"), intAttr(node, "bottom"),
    )

    private fun stableShort(value: String?): String? = value?.takeIf {
        it.length in 3..200 && !it.all(Char::isDigit) && !it.contains("0_resource_name")
    }

    private fun escape(value: String) = value.replace("\\", "\\\\").replace("\"", "\\\"")

    /** 模糊文本关键字：去掉首尾空白并把换行/连续空白压成单空格，避免破坏选择器字符串字面量。 */
    internal fun keywordText(value: String?): String =
        value?.trim()?.replace(Regex("\\s+"), " ").orEmpty()

    private fun baseSelector(node: AiSnapshotNode, pkg: String): String? {
        val id = attr(node, "id")
        val vidAttr = attr(node, "vid")
        val text = attr(node, "text")
        val desc = attr(node, "desc")
        val cls = attr(node, "name")
        val qualified = id?.takeIf { it.startsWith("$pkg:id/") }?.substringAfter(":id/")?.let(::stableShort)
        val vid = qualified ?: stableShort(vidAttr?.substringAfterLast('/'))
        return when {
            vid != null -> "[vid=\"${escape(vid)}\"]"
            id != null -> "[id=\"${escape(id)}\"]"
            text != null -> "[text=\"${escape(text)}\"]"
            desc != null -> "[desc=\"${escape(desc)}\"]"
            cls != null -> "[name=\"${escape(cls)}\"]"
            else -> null
        }
    }

    private fun depthOf(node: AiSnapshotNode, tree: List<AiSnapshotNode>): Int? {
        attr(node, "depth")?.toIntOrNull()?.let { return it }
        if (tree.isEmpty()) return null
        val byId = tree.associateBy { it.id }
        var current = byId[node.id] ?: node
        var depth = 0
        val seen = HashSet<Int>()
        while (seen.add(current.id)) {
            val parent = byId[current.pid] ?: return depth
            depth++
            current = parent
        }
        return depth
    }

    /**
     * 元素标识：vid/id 优先，其次文案、描述、类名；再附加可见性条件。
     * 仅类名（如 ImageView）或同标识在快照中不唯一时，追加框体尺寸与目标层级（depth）作为参考约束；
     * 若仍不能区分，再追加同级 index 与位置（left/top），保证同一快照选中的不同目标生成不同选择器。
     */
    fun identity(node: AiSnapshotNode, pkg: String, tree: List<AiSnapshotNode> = emptyList()): String? {
        val base = baseSelector(node, pkg) ?: return null
        val visible = attr(node, "visibleToUser") == "true"
        val selector = StringBuilder(base)
        // 快照中该节点本身就是可见的才附带可见性约束；不可见的容器/层仍可按存在性定位。
        if (visible) selector.append("[visibleToUser=true]")
        val classOnly = base.startsWith("[name=")
        val duplicates = tree.isNotEmpty() && tree.count { baseSelector(it, pkg) == base } > 1
        if (tree.isEmpty() || (!classOnly && !duplicates)) return selector.toString()
        val width = intAttr(node, "width")
        val height = intAttr(node, "height")
        val depth = depthOf(node, tree)
        if (width > 0 && height > 0) selector.append("[width=$width && height=$height]")
        if (depth != null) selector.append("[depth=$depth]")
        val index = attr(node, "index")?.toIntOrNull() ?: -1
        val left = intAttr(node, "left")
        val top = intAttr(node, "top")
        fun baseSame(other: AiSnapshotNode): Boolean =
            other.id != node.id && baseSelector(other, pkg) == base &&
                (attr(other, "visibleToUser") == "true") == visible
        fun sizeDepthSame(other: AiSnapshotNode): Boolean =
            (width <= 0 || height <= 0 || (intAttr(other, "width") == width && intAttr(other, "height") == height)) &&
                (depth == null || depthOf(other, tree) == depth)
        fun ambiguous(includeIndex: Boolean, includePosition: Boolean): Boolean = tree.any { other ->
            baseSame(other) && sizeDepthSame(other) &&
                (!includeIndex || index < 0 || attr(other, "index")?.toIntOrNull() == index) &&
                (!includePosition || (intAttr(other, "left") == left && intAttr(other, "top") == top))
        }
        if (ambiguous(includeIndex = false, includePosition = false) && index >= 0) {
            selector.append("[index=$index]")
        }
        if (ambiguous(includeIndex = index >= 0, includePosition = false)) {
            selector.append("[left=$left && top=$top]")
        }
        return selector.toString()
    }

    fun identityOf(
        node: AiSnapshotNode,
        pkg: String,
        snapshotSavedAt: Long,
        windowId: Int?,
        tree: List<AiSnapshotNode> = emptyList(),
    ): NodeIdentity? {
        val selector = identity(node, pkg, tree) ?: return null
        return NodeIdentity(
            snapshotSavedAt = snapshotSavedAt,
            windowId = windowId,
            nodeId = node.id,
            selector = selector,
            bounds = bounds(node),
            className = attr(node, "name").orEmpty(),
            text = attr(node, "text"),
            viewId = attr(node, "id")?.substringAfterLast('/') ?: attr(node, "vid"),
            desc = attr(node, "desc"),
        )
    }

    /** 元素选择器加上匹配方式的约束块；多个条件块对同一节点生效。 */
    fun selectorFor(rule: ElementRule): String {
        if (rule.mode == MatchMode.FUZZY_TEXT) {
            val keyword = keywordText(rule.keyword)
            if (keyword.isEmpty()) return ""
            val escaped = escape(keyword)
            val base = rule.element.selector
            val visible = if (base.contains("[visibleToUser=true]")) "[visibleToUser=true]" else ""
            // 以元素原有身份使用的属性为准：desc 定位的节点模糊 desc，其余模糊 text；
            // 不再保留原来的精确 desc/text/vid/id，否则模糊匹配没有意义。
            val useDesc = base.startsWith("[desc=") ||
                (!base.startsWith("[text=") && rule.element.text.isNullOrBlank() && !rule.element.desc.isNullOrBlank())
            val attribute = if (useDesc) "desc" else "text"
            return "$visible[$attribute*=\"$escaped\"]"
        }
        if (rule.mode == MatchMode.WIDTH || rule.mode == MatchMode.HEIGHT) {
            val base = withoutGeometry(rule.element.selector)
            val condition = rule.compare?.let { op ->
                rule.value?.let {
                    "[${if (rule.mode == MatchMode.WIDTH) "width" else "height"}${op.symbol}$it]"
                }.orEmpty()
            }.orEmpty()
            // 高度判断：只保留固定宽度 + 动态高度参数；宽度判断：只用宽度条件，不再把高度作为自动条件。
            val fixedWidth = if (rule.mode == MatchMode.HEIGHT && rule.element.width > 0) {
                "[width=${rule.element.width}]"
            } else ""
            return base + fixedWidth + condition
        }
        val base = rule.element.selector
        val suffix = when (rule.mode) {
            MatchMode.EXISTS, MatchMode.NOT_EXISTS, MatchMode.FUZZY_TEXT, MatchMode.WIDTH, MatchMode.HEIGHT -> ""
            MatchMode.RANGE -> rule.region?.let {
                "[left>=${it.x1} && top>=${it.y1} && right<=${it.x2} && bottom<=${it.y2}]"
            }.orEmpty()
        }
        return base + suffix
    }

    private val identityGeometry = Regex(
        """\[width=\d+ && height=\d+\]|\[depth=-?\d+\]|\[index=-?\d+\]|\[left=-?\d+ && top=-?\d+\]""")

    /** 去掉 identity() 为区分同类节点追加的固定几何块，只保留语义标识与可见性守卫。 */
    private fun withoutGeometry(selector: String): String = selector.replace(identityGeometry, "")

    /** 去掉几何约束后的语义身份，用于在不同快照里寻找同一元素。 */
    fun semanticIdentity(selector: String): String = withoutGeometry(selector)

    /** 条件文本框实际展示/生效的选择器：手动编辑优先；不存在类默认用元素标识选择器。 */
    fun effectiveSelector(rule: ElementRule): String =
        rule.selectorOverride?.trim()
            ?: if (rule.mode == MatchMode.NOT_EXISTS) rule.element.selector else selectorFor(rule)
}
