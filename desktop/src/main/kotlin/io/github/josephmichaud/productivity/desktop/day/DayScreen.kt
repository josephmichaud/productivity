package io.github.josephmichaud.productivity.desktop.day

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.josephmichaud.productivity.desktop.api.TicketResponse
import io.github.josephmichaud.productivity.desktop.tickets.TicketGroup
import io.github.josephmichaud.productivity.desktop.ui.durationLabel
import io.github.josephmichaud.productivity.desktop.ui.statusLabel
import io.github.josephmichaud.productivity.shared.TicketStatus
import java.time.format.DateTimeFormatter

private val dateFormat = DateTimeFormatter.ofPattern("EEEE, MMM d")
private val indentStep = 32.dp // per level a ticket sits under its parent

/** Today's picks on top, then the To-Do and In Progress pool as "up next", then the Backlog, with a status dropdown on each ticket. */
@Composable
fun DayScreen(viewModel: DayViewModel = viewModel { DayViewModel() }) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(state.date.format(dateFormat), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            if (state.loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            TextButton(onClick = viewModel::refresh) { Text("Refresh") }
        }
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

        LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            section("Today's picks")
            if (state.picks.isEmpty() && !state.loading) {
                item { Hint("Nothing picked for today. Plan it from the phone's Plan tab.") }
            }
            groups(state.picks, keyPrefix = "pick", state.updating, viewModel::setStatus)

            section("Up next")
            if (state.upNext.isEmpty() && !state.loading) {
                item { Hint("Nothing else in To-Do or In Progress.") }
            }
            groups(state.upNext, keyPrefix = "next", state.updating, viewModel::setStatus)

            section("Backlog")
            if (state.backlog.isEmpty() && !state.loading) {
                item { Hint("Nothing in Backlog.") }
            }
            groups(state.backlog, keyPrefix = "backlog", state.updating, viewModel::setStatus)
        }
    }
}

/** Each category's name, then its tickets. [keyPrefix] keeps keys unique between the sections. */
private fun LazyListScope.groups(
    groups: List<TicketGroup>,
    keyPrefix: String,
    updating: Set<String>,
    onSetStatus: (key: String, status: TicketStatus) -> Unit,
) {
    groups.forEach { group ->
        item(key = "$keyPrefix-group-${group.categoryName}") {
            Text(
                group.categoryName,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 16.dp, top = 8.dp),
            )
        }
        items(group.rows, key = { "$keyPrefix-${it.item.key}" }) { (ticket, depth) ->
            TicketRow(
                ticket,
                depth,
                updating = ticket.key in updating,
                onSetStatus = { onSetStatus(ticket.key, it) },
            )
        }
    }
}

private fun LazyListScope.section(title: String) {
    item(key = "section-$title") {
        Column(Modifier.padding(top = 16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            HorizontalDivider(Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun TicketRow(ticket: TicketResponse, depth: Int, updating: Boolean, onSetStatus: (TicketStatus) -> Unit) {
    val details = listOfNotNull(ticket.key, ticket.estimateMinutes?.let(::durationLabel))
    ListItem(
        modifier = Modifier.padding(start = indentStep * depth),
        headlineContent = { Text(ticket.name) },
        supportingContent = { Text(details.joinToString(" · ")) },
        trailingContent = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (updating) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                StatusDropdown(ticket.status, enabled = !updating, onSelect = onSetStatus)
            }
        },
    )
}

/** Shows the current status; clicking it lists every status to switch to. */
@Composable
private fun StatusDropdown(current: TicketStatus, enabled: Boolean, onSelect: (TicketStatus) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, enabled = enabled) {
            Text(statusLabel(current))
            Icon(Icons.Filled.ArrowDropDown, contentDescription = "Change status")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            TicketStatus.entries.forEach { status ->
                DropdownMenuItem(
                    text = { Text(statusLabel(status)) },
                    leadingIcon = if (status == current) {
                        { Icon(Icons.Filled.Check, contentDescription = "Current status") }
                    } else null,
                    onClick = {
                        expanded = false
                        onSelect(status)
                    },
                )
            }
        }
    }
}

@Composable
private fun Hint(text: String) {
    Box(Modifier.padding(16.dp)) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
