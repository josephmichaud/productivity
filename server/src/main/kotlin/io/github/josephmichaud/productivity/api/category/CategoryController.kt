package io.github.josephmichaud.productivity.api.category

import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.net.URI

@RestController
@RequestMapping("/api/categories")
class CategoryController(private val categoryService: CategoryService) {

    @GetMapping
    fun list(): List<CategoryResponse> = categoryService.list()

    @PostMapping
    fun create(@Valid @RequestBody request: CreateCategoryRequest): ResponseEntity<CategoryResponse> {
        val category = categoryService.create(request)
        return ResponseEntity.created(URI.create("/api/categories/${category.key}")).body(category)
    }

    @PatchMapping("/{key}")
    fun update(@PathVariable key: String, @Valid @RequestBody request: UpdateCategoryRequest): CategoryResponse =
        categoryService.update(key, request)
}
