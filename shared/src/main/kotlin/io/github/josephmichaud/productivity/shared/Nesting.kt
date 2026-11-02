package io.github.josephmichaud.productivity.shared

/** An item in a list, with how many of its ancestors are also in the list (0 = top level). */
data class Nested<T>(val item: T, val depth: Int)

/**
 * Orders [items] so each one comes right after its parent, when the parent is also in the list,
 * one level deeper than it. Items whose parent isn't in the list stay at the top level. Otherwise
 * the given order is kept, among the top-level items and among each item's children.
 */
fun <T> nestUnderParents(items: List<T>, key: (T) -> String, parentKey: (T) -> String?): List<Nested<T>> {
    val keys = items.map(key).toSet()
    val childrenOf = items.groupBy { item -> parentKey(item)?.takeIf { it in keys } }
    val result = mutableListOf<Nested<T>>()
    val added = mutableSetOf<String>()

    fun add(item: T, depth: Int) {
        if (!added.add(key(item))) return
        result += Nested(item, depth)
        childrenOf[key(item)].orEmpty().forEach { add(it, depth + 1) }
    }

    childrenOf[null].orEmpty().forEach { add(it, 0) }
    // Items in a parent loop have no top-level ancestor; show them rather than drop them
    items.forEach { add(it, 0) }
    return result
}
