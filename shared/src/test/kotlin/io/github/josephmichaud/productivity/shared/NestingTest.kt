package io.github.josephmichaud.productivity.shared

import kotlin.test.Test
import kotlin.test.assertEquals

class NestingTest {

    private data class Item(val key: String, val parentKey: String? = null)

    private fun nest(vararg items: Item) =
        nestUnderParents(items.toList(), Item::key, Item::parentKey).map { it.item.key to it.depth }

    @Test
    fun `children follow their parent one level deeper, at every level`() {
        val result = nest(
            Item("WORK-001"),
            Item("WORK-003", parentKey = "WORK-002"),
            Item("WORK-002", parentKey = "WORK-001"),
            Item("WORK-004"),
            Item("WORK-005", parentKey = "WORK-001"),
        )

        assertEquals(
            listOf("WORK-001" to 0, "WORK-002" to 1, "WORK-003" to 2, "WORK-005" to 1, "WORK-004" to 0),
            result,
        )
    }

    @Test
    fun `an item whose parent isn't in the list stays at the top level, in place`() {
        val result = nest(Item("WORK-001"), Item("WORK-007", parentKey = "WORK-006"), Item("WORK-008"))

        assertEquals(listOf("WORK-001" to 0, "WORK-007" to 0, "WORK-008" to 0), result)
    }

    @Test
    fun `items in a parent loop are still shown`() {
        val result = nest(Item("WORK-001", parentKey = "WORK-002"), Item("WORK-002", parentKey = "WORK-001"))

        assertEquals(listOf("WORK-001" to 0, "WORK-002" to 1), result)
    }
}
