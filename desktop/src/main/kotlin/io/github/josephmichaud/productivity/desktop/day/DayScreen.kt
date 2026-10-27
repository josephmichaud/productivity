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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.josephmichaud.productivity.desktop.api.TicketResponse
import io.github.josephmichaud.productivity.desktop.ui.durationLabel
import io.github.josephmichaud.productivity.desktop.ui.statusLabel
import java.time.format.DateTimeFormatter

private val dateFormat = DateTimeFormatter.ofPattern("EEEE, MMM d")

/** Today's picks on top, with the To-Do and In Progress pool below as "up next". */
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
            groups(state.picks, keyPrefix = "pick")

            section("Up next")
            if (state.upNext.isEmpty() && !state.loading) {
                item { Hint("Nothing else in To-Do or In Progress.") }
            }
            groups(state.upNext, keyPrefix = "next")
        }
    }
}

/** Each category's name, then its tickets. [keyPrefix] keeps keys unique between the two sections. */
private fun LazyListScope.groups(groups: List<TicketGroup>, keyPrefix: String) {
    groups.forEach { group ->
        item(key = "$keyPrefix-group-${group.categoryName}") {
            Text(
                group.categoryName,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 16.dp, top = 8.dp),
            )
        }
        items(group.tickets, key = { "$keyPrefix-${it.key}" }) { TicketRow(it) }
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
private fun TicketRow(ticket: TicketResponse) {
    val details = listOfNotNull(statusLabel(ticket.status), ticket.estimateMinutes?.let(::durationLabel))
    ListItem(
        headlineContent = { Text(ticket.name) },
        supportingContent = { Text("${ticket.key} · ${details.joinToString(" · ")}") },
    )
}

@Composable
private fun Hint(text: String) {
    Box(Modifier.padding(16.dp)) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
