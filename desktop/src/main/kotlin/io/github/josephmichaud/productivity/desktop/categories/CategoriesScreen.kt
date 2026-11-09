package io.github.josephmichaud.productivity.desktop.categories

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.josephmichaud.productivity.desktop.api.CategoryResponse

private val keyWidth = 120.dp
private val countWidth = 80.dp
private val sidePadding = 16.dp

/** Every category in a small table like All's; click one to change it, or add a new one. */
@Composable
fun CategoriesScreen(viewModel: CategoriesViewModel = viewModel { CategoriesViewModel() }) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = sidePadding, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Categories", style = MaterialTheme.typography.titleMedium)
            if (!state.loading || state.categories.isNotEmpty()) {
                Text("${state.categories.size}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box(Modifier.weight(1f))
            if (state.loading) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            TextButton(onClick = viewModel::refresh) { Text("Refresh") }
            TextButton(onClick = viewModel::startAdding) { Text("New category") }
        }
        state.error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = sidePadding, vertical = 4.dp))
        }

        val heading = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
        val headingColor = MaterialTheme.colorScheme.onSurfaceVariant
        TableRow(Modifier.background(MaterialTheme.colorScheme.surfaceContainer)) {
            Text("Key", Modifier.width(keyWidth), style = heading, color = headingColor)
            Text("Name", Modifier.weight(1f), style = heading, color = headingColor)
            Text("Tickets", Modifier.width(countWidth), style = heading, color = headingColor)
        }
        HorizontalDivider()

        LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            items(state.categories, key = { it.key }) { category ->
                CategoryRow(category, onClick = { viewModel.startEditing(category) })
            }
        }
    }

    state.form?.let { form ->
        CategoryDialog(form, viewModel::onKeyChange, viewModel::onNameChange, onSave = viewModel::save, onCancel = viewModel::cancel)
    }
}

@Composable
private fun CategoryRow(category: CategoryResponse, onClick: () -> Unit) {
    val style = MaterialTheme.typography.bodyMedium
    TableRow(Modifier.clickable(onClickLabel = "Edit ${category.name}", onClick = onClick).pointerHoverIcon(PointerIcon.Hand)) {
        Text(category.key, Modifier.width(keyWidth), style = style)
        Text(category.name, Modifier.weight(1f), style = style)
        Text("${category.ticketCount}", Modifier.width(countWidth), style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TableRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier.fillMaxWidth().height(32.dp).padding(horizontal = sidePadding),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** Adding or editing a category. Enter saves; the Inbox's key is fixed. */
@Composable
private fun CategoryDialog(
    form: CategoryForm,
    onKeyChange: (String) -> Unit,
    onNameChange: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    val saveOnEnter = Modifier.fillMaxWidth().onPreviewKeyEvent { event ->
        val enter = event.key == Key.Enter || event.key == Key.NumPadEnter
        if (enter && event.type == KeyEventType.KeyDown) onSave()
        enter
    }
    val isInbox = form.original?.key == INBOX_KEY
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(form.original?.let { "Edit ${it.name}" } ?: "New category") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = form.key,
                    onValueChange = onKeyChange,
                    label = { Text("Key") },
                    enabled = !isInbox,
                    singleLine = true,
                    supportingText = {
                        Text(
                            when {
                                isInbox -> "The Inbox's key can't change: new tickets go there by default."
                                form.keyChanged -> "Every ticket key in this category changes too: " +
                                    "${form.original!!.key}-004 becomes ${form.key}-004."
                                else -> "Starts every ticket key, like ${form.key.ifEmpty { "WORK" }}-001. 2 to 10 letters or digits."
                            },
                            color = if (form.keyChanged) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    modifier = saveOnEnter,
                )
                OutlinedTextField(
                    value = form.name,
                    onValueChange = onNameChange,
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = saveOnEnter,
                )
                form.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = onSave, enabled = !form.saving) { Text(if (form.original == null) "Add" else "Save") }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
    )
}
