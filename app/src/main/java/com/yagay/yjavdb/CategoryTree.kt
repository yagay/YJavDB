package com.yagay.yjavdb

/** The complete source path is identity; duplicate names in different branches stay separate. */
internal data class CategoryNode<T>(
    val path: List<String>,
    val entries: List<T>,
    val children: List<CategoryNode<T>>
) {
    val title: String get() = path.last()
    val id: String get() = path.joinToString("/") { "${it.length}:$it" }
    val parentId: String get() = path.dropLast(1).joinToString("/") { "${it.length}:$it" }
}

internal fun <T> categoryTree(entries: List<T>, pathOf: (T) -> List<String>): List<CategoryNode<T>> {
    class MutableNode(val path: List<String>) {
        val nodeEntries = mutableListOf<T>()
        val children = linkedMapOf<String, MutableNode>()
        fun freeze(): CategoryNode<T> = CategoryNode(path, nodeEntries.toList(), children.values.map { it.freeze() })
    }
    val root = MutableNode(emptyList())
    entries.forEach { entry ->
        val path = pathOf(entry).map(String::trim).filter(String::isNotEmpty)
        if (path.isNotEmpty()) {
            var node = root
            path.forEach { label ->
                val parent = node
                node = parent.children.getOrPut(label) { MutableNode(parent.path + label) }
            }
            node.nodeEntries.add(entry)
        }
    }
    return root.children.values.map { it.freeze() }
}

internal data class CategoryRow<T>(val node: CategoryNode<T>, val depth: Int, val expandable: Boolean, val open: Boolean)

/** Only expanded descendants enter the visible list. */
internal fun <T> visibleCategoryRows(
    roots: List<CategoryNode<T>>, hasContent: (CategoryNode<T>) -> Boolean,
    isOpen: (CategoryNode<T>) -> Boolean
): List<CategoryRow<T>> = buildList {
    fun visit(node: CategoryNode<T>, depth: Int) {
        val expandable = node.children.isNotEmpty() || hasContent(node)
        val open = expandable && isOpen(node)
        add(CategoryRow(node, depth, expandable, open))
        if (open) node.children.forEach { visit(it, depth + 1) }
    }
    roots.forEach { visit(it, 0) }
}

internal fun FilterGroup.categoryPath(): List<String> =
    path.filter { it.isNotBlank() }.let { parts ->
        if (parts.lastOrNull() == title) parts else parts + title
    }
