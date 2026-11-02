package io.github.josephmichaud.productivity.android.plan

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.josephmichaud.productivity.android.ui.durationLabel
import io.github.josephmichaud.productivity.android.ui.statusLabel
import java.time.format.DateTimeFormatter

private val dateFormat = DateTimeFormatter.ofPattern("EEE, MMM d")
private val indentStep = 24.dp // per level a ticket sits under its parent

/** Tick the tickets for today or tomorrow, then save the plan in one go. */
@Composable
fun PlanScreen(viewModel: PlanViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DaySelector(selected = state.day, onSelect = viewModel::selectDay, modifier = Modifier.weight(1f))
            IconButton(onClick = viewModel::refresh) { Icon(Icons.Filled.Refresh, contentDescription = "Refresh") }
        }

        Text("Plan for ${state.date.format(dateFormat)}", style = MaterialTheme.typography.titleLarge)
        Text(summary(state), style = MaterialTheme.typography.bodyMedium)

        Box(Modifier.weight(1f).fillMaxWidth()) {
            val nothingListed = state.groups.isEmpty() && state.backlog.isEmpty()
            when {
                state.loading && nothingListed ->
                    CircularProgressIndicator(Modifier.align(Alignment.Center))
                nothingListed && state.error == null ->
                    Text("Nothing to plan yet. Add a ticket to plan it.", Modifier.align(Alignment.Center))
                else -> TicketList(state, onToggle = viewModel::toggle)
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            val error = state.error
            val message = state.message
            when {
                error != null -> Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
                message != null -> Text(message, modifier = Modifier.weight(1f))
                else -> Box(Modifier.weight(1f))
            }
            Button(onClick = viewModel::save, enabled = state.hasChanges && !state.saving) { Text("Save plan") }
        }
    }
}

@Composable
private fun TicketList(state: PlanState, onToggle: (String) -> Unit) {
    LazyColumn {
        groups(state.groups, keyPrefix = "pool", state.selected, onToggle)
        if (state.backlog.isNotEmpty()) {
            item(key = "section-backlog") {
                Text("Backlog", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 24.dp))
            }
            groups(state.backlog, keyPrefix = "backlog", state.selected, onToggle)
        }
    }
}

/** Each category's name, then its tickets. [keyPrefix] keeps keys unique, as a category can be in both lists. */
private fun LazyListScope.groups(
    groups: List<TicketGroup>,
    keyPrefix: String,
    selected: Set<String>,
    onToggle: (String) -> Unit,
) {
    groups.forEach { group ->
        item(key = "$keyPrefix-header-${group.categoryName}") {
            Text(
                group.categoryName,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
            )
            HorizontalDivider()
        }
        items(group.rows, key = { "$keyPrefix-${it.item.key}" }) { (ticket, depth) ->
            val details = listOfNotNull(statusLabel(ticket.status), ticket.estimateMinutes?.let(::durationLabel))
            ListItem(
                leadingContent = {
                    Checkbox(checked = ticket.key in selected, onCheckedChange = { onToggle(ticket.key) })
                },
                headlineContent = { Text(ticket.name) },
                supportingContent = { Text("${ticket.key} · ${details.joinToString(" · ")}") },
                // Indented inside the clickable area, so the whole row still toggles
                modifier = Modifier.clickable { onToggle(ticket.key) }.padding(start = indentStep * depth),
            )
        }
    }
}

@Composable
private fun DaySelector(selected: PlanDay, onSelect: (PlanDay) -> Unit, modifier: Modifier = Modifier) {
    val days = listOf(PlanDay.TODAY to "Today", PlanDay.TOMORROW to "Tomorrow")
    SingleChoiceSegmentedButtonRow(modifier) {
        days.forEachIndexed { index, (day, label) ->
            SegmentedButton(
                selected = day == selected,
                onClick = { onSelect(day) },
                shape = SegmentedButtonDefaults.itemShape(index, days.size),
            ) { Text(label) }
        }
    }
}

/** e.g. "2 picked · 2h 30m estimated", with a note past the usual 1–2. */
private fun summary(state: PlanState): String {
    val count = state.selected.size
    val estimate = state.selectedEstimateMinutes
    val parts = buildList {
        add("$count picked")
        if (estimate > 0) add("${durationLabel(estimate)} estimated")
    }
    val note = if (count > 2) " · more than your usual 1–2" else ""
    return parts.joinToString(" · ") + note
}
