package io.github.josephmichaud.productivity.desktop.quickadd

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.josephmichaud.productivity.desktop.ui.durationLabel
import io.github.josephmichaud.productivity.desktop.ui.statusLabel
import io.github.josephmichaud.productivity.desktop.ui.typeLabel
import io.github.josephmichaud.productivity.shared.TicketStatus
import io.github.josephmichaud.productivity.shared.TicketType

/**
 * Type a name and press Enter to add a ticket; the description and estimate are under "More details".
 * When editing, the same form shows the ticket's values, and Enter or Save saves them.
 */
@Composable
fun QuickAddScreen(viewModel: QuickAddViewModel = viewModel { QuickAddViewModel() }) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }

    val editing = state.editing != null

    // Adding starts with typing
    LaunchedEffect(Unit) { focus.requestFocus() }

    // The fields scroll when they don't fit, so the Add/Save button below them always stays in view
    Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = state.text,
                onValueChange = viewModel::onTextChange,
                label = { Text(if (editing) "Name" else "New ticket") },
                singleLine = true,
                trailingIcon = {
                    if (state.saving) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                },
                supportingText = state.error?.let { error -> { Text(error, color = MaterialTheme.colorScheme.error) } },
                modifier = Modifier.fillMaxWidth().focusRequester(focus).onPreviewKeyEvent { event ->
                    val enter = event.key == Key.Enter || event.key == Key.NumPadEnter
                    if (enter && event.type == KeyEventType.KeyDown) viewModel.submit()
                    enter
                },
            )

            // A child has to be in its parent's category, so the parent takes the category's place
            state.parent?.let { parent ->
                Text(
                    "Under ${parent.key} · ${parent.name}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                // Moving a ticket to another category is its own change (BUFFER-049), so editing leaves it out
                if (state.parent == null && !editing) {
                    OptionDropdown(
                        label = "Category",
                        options = state.categories.map { it.key },
                        selected = state.categoryKey,
                        optionLabel = { key -> state.categories.firstOrNull { it.key == key }?.name ?: key },
                        onSelect = viewModel::onCategoryChange,
                    )
                }
                OptionDropdown(
                    label = "Type",
                    options = TicketType.entries,
                    selected = state.type,
                    optionLabel = ::typeLabel,
                    onSelect = viewModel::onTypeChange,
                )
                if (editing) {
                    OptionDropdown(
                        label = "Status",
                        options = TicketStatus.entries,
                        selected = state.status,
                        optionLabel = ::statusLabel,
                        onSelect = viewModel::onStatusChange,
                    )
                } else {
                    StatusSelector(selected = state.status, onSelect = viewModel::onStatusChange)
                }
            }

            TextButton(onClick = viewModel::toggleDetails) {
                Text(if (state.showDetails) "Hide details" else "More details")
            }
            if (state.showDetails) {
                OutlinedTextField(
                    value = state.description,
                    onValueChange = viewModel::onDescriptionChange,
                    label = { Text("Description") },
                    minLines = 2,
                    maxLines = 10, // longer ones scroll inside the field
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = state.estimateText,
                    onValueChange = viewModel::onEstimateChange,
                    label = { Text("Estimate (minutes)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            state.editing?.let { ticket ->
                // Added to the ticket's total on Save, as its own entry in the history
                OutlinedTextField(
                    value = state.timeText,
                    onValueChange = viewModel::onTimeChange,
                    label = { Text("Add time worked") },
                    placeholder = { Text("1h 30m, 1.5h or 45") },
                    singleLine = true,
                    supportingText = { Text(timeSoFar(ticket.timeSpentMinutes, ticket.estimateMinutes)) },
                    modifier = Modifier.fillMaxWidth().onPreviewKeyEvent { event ->
                        val enter = event.key == Key.Enter || event.key == Key.NumPadEnter
                        if (enter && event.type == KeyEventType.KeyDown) viewModel.submit()
                        enter
                    },
                )
            }
        }

        Button(
            onClick = viewModel::submit,
            enabled = state.text.isNotBlank() && !state.saving,
            modifier = Modifier.align(Alignment.End),
        ) { Text(if (editing) "Save" else "Add") }
    }
}

/** "1h 30m worked so far, of a 2h estimate", or "Nothing logged yet". */
private fun timeSoFar(spentMinutes: Int, estimateMinutes: Int?): String {
    val estimate = estimateMinutes?.let { ", of a ${durationLabel(it)} estimate" }.orEmpty()
    return if (spentMinutes == 0) "Nothing logged yet$estimate" else "${durationLabel(spentMinutes)} worked so far$estimate"
}

/** Backlog / To-Do toggle; the only statuses a new ticket starts in. */
@Composable
private fun StatusSelector(selected: TicketStatus, onSelect: (TicketStatus) -> Unit) {
    val options = listOf(TicketStatus.BACKLOG, TicketStatus.TODO)
    SingleChoiceSegmentedButtonRow {
        options.forEachIndexed { index, status ->
            SegmentedButton(
                selected = status == selected,
                onClick = { onSelect(status) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
            ) { Text(statusLabel(status)) }
        }
    }
}

/** Shows the current choice; clicking it lists every option. */
@Composable
private fun <T> OptionDropdown(
    label: String,
    options: List<T>,
    selected: T,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }) {
            Text("$label: ${optionLabel(selected)}")
            Icon(Icons.Filled.ArrowDropDown, contentDescription = "Change ${label.lowercase()}")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    onClick = {
                        expanded = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}
