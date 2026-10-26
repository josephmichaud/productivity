package io.github.josephmichaud.productivity.api.category

import org.springframework.data.jpa.repository.JpaRepository

interface CategoryRepository : JpaRepository<Category, Int> {
    fun findByCategoryKey(categoryKey: String): Category?
}
