package io.github.josephmichaud.productivity.api.category

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface CategoryRepository : JpaRepository<Category, Int> {
    fun findByCategoryKey(categoryKey: String): Category?

    fun existsByNameIgnoreCase(name: String): Boolean

    /** [category ID, number of tickets that aren't archived], for categories with any. */
    @Query("select t.category.categoryId, count(t) from Ticket t where t.archivedAt is null group by t.category.categoryId")
    fun countOpenTickets(): List<Array<Any>>
}
