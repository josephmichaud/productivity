package io.github.josephmichaud.productivity.android.quickadd

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.josephmichaud.productivity.shared.TicketStatus
import io.github.josephmichaud.productivity.shared.TicketType

/**
 * Type a name and press Send to add a ticket. Category, type and status stay set between tickets;
 * description and estimate are per ticket, under "More details".
 */
@Composable
fun QuickAddScreen(viewModel: QuickAddViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }

    // Open the keyboard straight away, so adding starts with typing
    LaunchedEffect(Unit) { focus.requestFocus() }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = state.text,
            onValueChange = viewModel::onTextChange,
            label = { Text("New ticket") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { viewModel.submit() }),
            trailingIcon = {
                if (state.saving) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            },
            supportingText = state.error?.let { error -> { Text(error, color = MaterialTheme.colorScheme.error) } },
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OptionDropdown(
                label = "Category",
                options = state.categories.map { it.key },
                selected = state.categoryKey,
                optionLabel = { key -> state.categories.firstOrNull { it.key == key }?.name ?: key },
                onSelect = viewModel::onCategoryChange,
                modifier = Modifier.weight(1f),
            )
            OptionDropdown(
                label = "Type",
                options = TicketType.entries,
                selected = state.type,
                optionLabel = ::typeLabel,
                onSelect = viewModel::onTypeChange,
                modifier = Modifier.weight(1f),
            )
        }

        StatusSelector(selected = state.status, onSelect = viewModel::onStatusChange)

        TextButton(onClick = viewModel::toggleDetails) {
            Text(if (state.showDetails) "Hide details" else "More details")
        }
        if (state.showDetails) {
            OutlinedTextField(
                value = state.description,
                onValueChange = viewModel::onDescriptionChange,
                label = { Text("Description") },
                minLines = 2,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = state.estimateText,
                onValueChange = viewModel::onEstimateChange,
                label = { Text("Estimate (minutes)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Button(
            onClick = viewModel::submit,
            enabled = state.text.isNotBlank() && !state.saving,
            modifier = Modifier.align(Alignment.End),
        ) { Text("Add") }

        LazyColumn {
            items(state.added, key = { it.key }) { ticket ->
                ListItem(
                    headlineContent = { Text(ticket.name) },
                    supportingContent = { Text("${ticket.key} · ${typeLabel(ticket.type)} · ${statusLabel(ticket.status)}") },
                )
            }
        }
    }
}

/** Backlog / To-Do toggle; the only statuses a new ticket starts in. */
@Composable
private fun StatusSelector(selected: TicketStatus, onSelect: (TicketStatus) -> Unit) {
    val options = listOf(TicketStatus.BACKLOG, TicketStatus.TODO)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, status ->
            SegmentedButton(
                selected = status == selected,
                onClick = { onSelect(status) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
            ) { Text(statusLabel(status)) }
        }
    }
}

/** A read-only dropdown for picking one option from a list. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> OptionDropdown(
    label: String,
    options: List<T>,
    selected: T,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = modifier) {
        OutlinedTextField(
            value = optionLabel(selected),
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    },
                )
            }
        }
    }
}

private fun typeLabel(type: TicketType) = type.name.lowercase().replaceFirstChar(Char::uppercase)

private fun statusLabel(status: TicketStatus) = when (status) {
    TicketStatus.BACKLOG -> "Backlog"
    TicketStatus.TODO -> "To-Do"
    TicketStatus.IN_PROGRESS -> "In Progress"
    TicketStatus.DONE -> "Done"
}
