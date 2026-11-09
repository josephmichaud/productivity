package io.github.josephmichaud.productivity.desktop.all

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.josephmichaud.productivity.desktop.api.TicketResponse
import io.github.josephmichaud.productivity.desktop.ui.durationLabel
import io.github.josephmichaud.productivity.desktop.ui.statusLabel
import io.github.josephmichaud.productivity.desktop.ui.typeLabel
import io.github.josephmichaud.productivity.shared.TicketStatus

// Table layout: Name takes the remaining width, the other columns are fixed so they line up
private val keyWidth = 104.dp
private val typeWidth = 80.dp
private val statusWidth = 104.dp
private val estimateWidth = 80.dp
private val rowHeight = 28.dp
private val sidePadding = 16.dp
private val indentStep = 24.dp // per level a ticket sits under its parent

/** Every ticket in a compact table, one section per category, with the column headings always in view. */
@Composable
fun AllScreen(viewModel: AllViewModel = viewModel { AllViewModel() }) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = sidePadding, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("All tickets", style = MaterialTheme.typography.titleMedium)
            if (!state.loading || state.sections.isNotEmpty()) {
                Text("${state.ticketCount}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box(Modifier.weight(1f))
            if (state.loading) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            TextButton(onClick = viewModel::refresh) { Text("Refresh") }
        }
        state.error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = sidePadding, vertical = 4.dp))
        }

        HeaderRow()
        HorizontalDivider()

        val listState = rememberLazyListState()
        Box(Modifier.fillMaxWidth().weight(1f)) {
            LazyColumn(Modifier.fillMaxSize(), state = listState) {
                if (state.sections.isEmpty() && !state.loading && state.error == null) {
                    item { Text("No tickets yet.", Modifier.padding(sidePadding), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                state.sections.forEach { section ->
                    item(key = "category-${section.categoryName}") {
                        CategoryRow(section.categoryName, section.rows.size)
                    }
                    items(section.rows, key = { it.item.key }) { (ticket, depth) ->
                        TicketRow(
                            ticket,
                            depth,
                            updating = ticket.key in state.updating,
                            onSetStatus = { viewModel.setStatus(ticket.key, it) },
                        )
                    }
                }
            }
            VerticalScrollbar(
                rememberScrollbarAdapter(listState),
                Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun HeaderRow() {
    val style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    TableRow(Modifier.background(MaterialTheme.colorScheme.surfaceContainer)) {
        Cell("Name", Modifier.weight(1f), style, color)
        Cell("Key", Modifier.width(keyWidth), style, color)
        Cell("Type", Modifier.width(typeWidth), style, color)
        Cell("Status", Modifier.width(statusWidth), style, color, TextAlign.Center) // over the centered tags
        Cell("Estimate", Modifier.width(estimateWidth), style, color)
    }
}

/** A category's name and how many tickets it has, above its tickets. */
@Composable
private fun CategoryRow(name: String, count: Int) {
    Column {
        TableRow(Modifier.padding(top = 8.dp)) {
            Text(name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Text(
                "  $count",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** One ticket. Done tickets are dimmed so open work stands out. */
@Composable
private fun TicketRow(ticket: TicketResponse, depth: Int, updating: Boolean, onSetStatus: (TicketStatus) -> Unit) {
    val style = MaterialTheme.typography.bodyMedium
    val color = if (ticket.status == TicketStatus.DONE) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
    TableRow {
        Cell(ticket.name, Modifier.weight(1f).padding(start = indentStep * depth), style, color)
        Cell(ticket.key, Modifier.width(keyWidth), style, color)
        Cell(typeLabel(ticket.type), Modifier.width(typeWidth), style, color)
        Box(Modifier.width(statusWidth).padding(end = 8.dp), contentAlignment = Alignment.Center) {
            StatusPicker(ticket.status, updating, onSetStatus)
        }
        Cell(ticket.estimateMinutes?.let(::durationLabel).orEmpty(), Modifier.width(estimateWidth), style, color)
    }
}

/** Tag colors for each status, picked for the light theme. Backlog has none, so it reads as plain text. */
private fun statusColors(status: TicketStatus): Pair<Color, Color>? = when (status) {
    TicketStatus.BACKLOG -> null
    TicketStatus.TODO -> Color(0xFFE4E5E9) to Color(0xFF44474E)        // grey
    TicketStatus.IN_PROGRESS -> Color(0xFFD7E3FF) to Color(0xFF1849A9) // blue
    TicketStatus.DONE -> Color(0xFFD5F2DC) to Color(0xFF1E6B35)        // green
}

/** The status tag; clicking it lists the other statuses, the next ones in the workflow first. */
@Composable
private fun StatusPicker(current: TicketStatus, updating: Boolean, onSelect: (TicketStatus) -> Unit) {
    if (updating) {
        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
        return
    }
    var expanded by remember { mutableStateOf(false) }
    Box {
        StatusTag(
            current,
            Modifier
                .clip(tagShape)
                .clickable(onClickLabel = "Change status") { expanded = true }
                .pointerHoverIcon(PointerIcon.Hand),
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            nextStatuses(current).forEach { status ->
                DropdownMenuItem(
                    text = { StatusTag(status) },
                    onClick = {
                        expanded = false
                        onSelect(status)
                    },
                    modifier = Modifier.height(32.dp),
                )
            }
        }
    }
}

private val tagShape = RoundedCornerShape(percent = 50)

/** The status as a rounded tag. */
@Composable
private fun StatusTag(status: TicketStatus, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.labelMedium
    val colors = statusColors(status)
    Text(
        statusLabel(status),
        modifier
            .then(if (colors != null) Modifier.background(colors.first, tagShape) else Modifier)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        style = if (colors != null) style.copy(fontWeight = FontWeight.SemiBold) else style,
        color = colors?.second ?: MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
    )
}

@Composable
private fun TableRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier.fillMaxWidth().height(rowHeight).padding(horizontal = sidePadding),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun Cell(text: String, modifier: Modifier, style: TextStyle, color: Color, align: TextAlign = TextAlign.Start) {
    Text(
        text,
        modifier.padding(end = 8.dp),
        style = style,
        color = color,
        textAlign = align,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
