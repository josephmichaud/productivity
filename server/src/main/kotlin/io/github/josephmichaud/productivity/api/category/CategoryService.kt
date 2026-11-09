package io.github.josephmichaud.productivity.api.category

import io.github.josephmichaud.productivity.api.error.InvalidRequestException
import io.github.josephmichaud.productivity.api.error.NotFoundException
import org.springframework.data.domain.Sort
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class CategoryService(private val categoryRepository: CategoryRepository) {

    @Transactional(readOnly = true)
    fun list(): List<CategoryResponse> {
        val counts = categoryRepository.countOpenTickets().associate { (id, count) -> id as Int to (count as Long).toInt() }
        return categoryRepository.findAll(Sort.by("categoryKey")).map { CategoryResponse.from(it, counts[it.categoryId] ?: 0) }
    }

    fun create(request: CreateCategoryRequest): CategoryResponse {
        val key = request.key.uppercase()
        val name = request.name.trim()
        requireKeyFree(key)
        requireNameFree(name)
        return CategoryResponse.from(categoryRepository.save(Category(categoryKey = key, name = name)))
    }

    /**
     * Renames the category or changes its key. Ticket keys are built from the category key, so a new
     * key changes every ticket key in it (WORK-004 becomes JOB-004); their numbers stay the same.
     */
    fun update(key: String, request: UpdateCategoryRequest): CategoryResponse {
        val category = categoryRepository.findByCategoryKey(key.uppercase())
            ?: throw NotFoundException("Category $key not found")

        request.key?.uppercase()?.takeIf { it != category.categoryKey }?.let { newKey ->
            // New tickets go to the Inbox by default, by its key
            if (category.categoryKey == INBOX) throw InvalidRequestException("The Inbox's key can't change")
            requireKeyFree(newKey)
            category.categoryKey = newKey
        }
        request.name?.trim()?.takeIf { it != category.name }?.let { newName ->
            if (!newName.equals(category.name, ignoreCase = true)) requireNameFree(newName)
            category.name = newName
        }
        categoryRepository.flush()
        return list().first { it.key == category.categoryKey }
    }

    private fun requireKeyFree(key: String) {
        if (categoryRepository.findByCategoryKey(key) != null) throw InvalidRequestException("There's already a category with the key $key")
    }

    private fun requireNameFree(name: String) {
        if (categoryRepository.existsByNameIgnoreCase(name)) throw InvalidRequestException("There's already a category called $name")
    }

    private companion object {
        const val INBOX = "INBOX"
    }
}
