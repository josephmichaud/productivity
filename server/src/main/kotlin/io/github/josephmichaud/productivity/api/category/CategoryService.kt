package io.github.josephmichaud.productivity.api.category

import org.springframework.data.domain.Sort
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class CategoryService(private val categoryRepository: CategoryRepository) {

    fun list(): List<CategoryResponse> =
        categoryRepository.findAll(Sort.by("categoryKey")).map(CategoryResponse::from)
}
