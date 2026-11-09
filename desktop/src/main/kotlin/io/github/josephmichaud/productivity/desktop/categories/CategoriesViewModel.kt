package io.github.josephmichaud.productivity.desktop.categories

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.josephmichaud.productivity.desktop.api.ApiClient
import io.github.josephmichaud.productivity.desktop.api.BufferApi
import io.github.josephmichaud.productivity.desktop.api.CategoryResponse
import io.github.josephmichaud.productivity.desktop.api.CreateCategoryRequest
import io.github.josephmichaud.productivity.desktop.api.UpdateCategoryRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import retrofit2.HttpException
import java.io.IOException

/** The Inbox's key can't change: new tickets go there by default, by its key. */
const val INBOX_KEY = "INBOX"

private val KEY_PATTERN = Regex("[A-Z][A-Z0-9]{1,9}") // the same rule as the server's

/** The add or edit pop-up's fields. [original] is the category being edited, or null when adding. */
data class CategoryForm(
    val original: CategoryResponse?,
    val key: String,
    val name: String,
    val saving: Boolean = false,
    val error: String? = null,
) {
    /** A new key changes every ticket key in the category, which is worth a warning. */
    val keyChanged: Boolean get() = original != null && key != original.key
}

data class CategoriesState(
    val categories: List<CategoryResponse> = emptyList(),
    val form: CategoryForm? = null, // the pop-up, while it's open
    val loading: Boolean = false,
    val error: String? = null,
)

/** Every category with its ticket count, and a pop-up to add one or change one's key or name. */
class CategoriesViewModel(private val api: BufferApi = ApiClient.api) : ViewModel() {

    private val _state = MutableStateFlow(CategoriesState())
    val state: StateFlow<CategoriesState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val categories = api.categories()
                _state.update { it.copy(categories = categories, loading = false) }
            } catch (e: IOException) {
                _state.update { it.copy(loading = false, error = "Can't reach the server") }
            } catch (e: HttpException) {
                _state.update { it.copy(loading = false, error = "Server error (${e.code()})") }
            }
        }
    }

    fun startAdding() = _state.update { it.copy(form = CategoryForm(original = null, key = "", name = "")) }

    fun startEditing(category: CategoryResponse) =
        _state.update { it.copy(form = CategoryForm(original = category, key = category.key, name = category.name)) }

    /** Keys are uppercase letters and digits, at most 10, so anything else is dropped as it's typed. */
    fun onKeyChange(text: String) = updateForm {
        it.copy(key = text.uppercase().filter { c -> c in 'A'..'Z' || c in '0'..'9' }.take(10), error = null)
    }

    fun onNameChange(text: String) = updateForm { it.copy(name = text, error = null) }

    fun cancel() = _state.update { it.copy(form = null) }

    /** Adds the category, or sends whatever changed; the pop-up closes once the server agrees. */
    fun save() {
        val form = _state.value.form ?: return
        if (form.saving) return
        val name = form.name.trim()
        when {
            !KEY_PATTERN.matches(form.key) -> return updateForm { it.copy(error = "The key needs 2 to 10 letters or digits, starting with a letter") }
            name.isEmpty() -> return updateForm { it.copy(error = "The name can't be blank") }
        }

        val original = form.original
        val update = original?.let {
            UpdateCategoryRequest(key = form.key.takeIf { it != original.key }, name = name.takeIf { it != original.name })
        }
        if (update != null && update.key == null && update.name == null) return cancel() // nothing changed

        updateForm { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            try {
                if (original == null) api.createCategory(CreateCategoryRequest(form.key, name))
                else api.updateCategory(original.key, update!!)
                _state.update { it.copy(form = null) }
                refresh()
            } catch (e: IOException) {
                updateForm { it.copy(saving = false, error = "Can't reach the server") }
            } catch (e: HttpException) {
                updateForm { it.copy(saving = false, error = serverMessage(e)) }
            }
        }
    }

    private fun updateForm(change: (CategoryForm) -> CategoryForm) =
        _state.update { state -> state.copy(form = state.form?.let(change)) }
}

/** The server explains a refused change in the error's "detail", e.g. "There's already a category with the key WORK". */
private fun serverMessage(e: HttpException): String {
    val detail = runCatching {
        Json.parseToJsonElement(e.response()?.errorBody()?.string().orEmpty()).jsonObject["detail"]?.jsonPrimitive?.content
    }.getOrNull()
    return detail ?: "Server error (${e.code()})"
}
