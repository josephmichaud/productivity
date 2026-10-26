package io.github.josephmichaud.productivity.api.category

data class CategoryResponse(
    val key: String,
    val name: String,
) {
    companion object {
        fun from(category: Category) = CategoryResponse(
            key = category.categoryKey,
            name = category.name,
        )
    }
}
