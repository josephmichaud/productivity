package io.github.josephmichaud.productivity.api.category

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern

// Keys are 2-10 letters and digits starting with a letter, like the database's check. Lowercase is
// accepted and stored uppercase.
private const val KEY_PATTERN = "[A-Za-z][A-Za-z0-9]{1,9}"
private const val KEY_MESSAGE = "must be 2 to 10 letters or digits, starting with a letter"

data class CreateCategoryRequest(
    @field:NotBlank @field:Pattern(regexp = KEY_PATTERN, message = KEY_MESSAGE)
    val key: String,
    @field:NotBlank
    val name: String,
)

/** PATCH body: a field left out stays the same. Changing the key changes every ticket key in the category. */
data class UpdateCategoryRequest(
    @field:Pattern(regexp = KEY_PATTERN, message = KEY_MESSAGE)
    val key: String? = null,
    @field:Pattern(regexp = ".*\\S.*", message = "must not be blank")
    val name: String? = null,
)

data class CategoryResponse(
    val key: String,
    val name: String,
    val ticketCount: Int = 0, // tickets that aren't archived
) {
    companion object {
        fun from(category: Category, ticketCount: Int = 0) = CategoryResponse(
            key = category.categoryKey,
            name = category.name,
            ticketCount = ticketCount,
        )
    }
}
