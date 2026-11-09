package io.github.josephmichaud.productivity.desktop.all

import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.josephmichaud.productivity.desktop.api.TicketResponse
import io.github.josephmichaud.productivity.desktop.ui.durationLabel
import io.github.josephmichaud.productivity.desktop.ui.statusLabel
import io.github.josephmichaud.productivity.desktop.ui.typeLabel
import io.github.josephmichaud.productivity.shared.TicketStatus
import io.github.josephmichaud.productivity.shared.TicketType
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

// Table layout: Name takes the remaining width, the other columns are fixed so they line up
private val keyWidth = 104.dp
private val typeWidth = 80.dp
private val statusWidth = 104.dp
private val estimateWidth = 80.dp
private val rowHeight = 28.dp
private val sidePadding = 16.dp
private val indentStep = 24.dp // per level a ticket sits under its parent

/**
 * Every ticket in a compact table, one section per category, with the column headings always in view,
 * and a filters panel on the right that can be hidden.
 */
@Composable
fun AllScreen(
    viewModel: AllViewModel = viewModel { AllViewModel() },
    onEdit: (TicketResponse) -> Unit = {},
    onAddChild: (parent: TicketResponse) -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    Row(Modifier.fillMaxSize()) {
        TicketTable(state, viewModel, onEdit, onAddChild, Modifier.weight(1f))
        if (state.filtersOpen) {
            VerticalDivider()
            FiltersPanel(state.showDone, viewModel::setShowDone)
        }
    }
}

@Composable
private fun TicketTable(
    state: AllState,
    viewModel: AllViewModel,
    onEdit: (TicketResponse) -> Unit,
    onAddChild: (TicketResponse) -> Unit,
    modifier: Modifier,
) {
    Column(modifier.fillMaxHeight()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = sidePadding, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("All tickets", style = MaterialTheme.typography.titleMedium)
            if (!state.loading || state.sections.isNotEmpty()) {
                // "42 of 118" when filters hide some
                val count = if (state.ticketCount == state.totalCount) "${state.totalCount}" else "${state.ticketCount} of ${state.totalCount}"
                Text(count, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box(Modifier.weight(1f))
            if (state.loading) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            TextButton(onClick = viewModel::refresh) { Text("Refresh") }
            TextButton(onClick = viewModel::toggleFilters) { Text(if (state.filtersOpen) "Hide filters" else "Filters") }
        }
        state.error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = sidePadding, vertical = 4.dp))
        }

        HeaderRow(state.sort, viewModel::sortBy)
        HorizontalDivider()

        val listState = rememberLazyListState()
        Box(Modifier.fillMaxWidth().weight(1f)) {
            LazyColumn(Modifier.fillMaxSize(), state = listState) {
                if (state.sections.isEmpty() && !state.loading && state.error == null) {
                    val hint = if (state.totalCount == 0) "No tickets yet." else "Every ticket is Done. Tick Show Done to see them."
                    item { Text(hint, Modifier.padding(sidePadding), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                state.sections.forEach { section ->
                    item(key = "category-${section.categoryName}") {
                        CategoryRow(section.categoryName, section.rows.size)
                    }
                    items(section.rows, key = { it.item.key }) { (ticket, depth) ->
                        ContextMenuArea(items = { ticketMenu(state.menuTargets(ticket.key), onEdit, onAddChild) }) {
                            TicketRow(
                                ticket,
                                depth,
                                selected = ticket.key in state.selected,
                                updating = ticket.key in state.updating,
                                onPress = { event -> onRowPress(event, ticket.key, viewModel) },
                                onSetStatus = { viewModel.setStatus(ticket.key, it) },
                            )
                        }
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

/** Choices for which tickets the table shows. */
@Composable
private fun FiltersPanel(showDone: Boolean, onShowDoneChange: (Boolean) -> Unit) {
    Column(
        Modifier
            .fillMaxHeight()
            .width(200.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("Filters", style = MaterialTheme.typography.titleSmall)
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(4.dp))
                .toggleable(value = showDone, role = Role.Checkbox, onValueChange = onShowDoneChange)
                .pointerHoverIcon(PointerIcon.Hand),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = showDone, onCheckedChange = null) // the whole row toggles it
            Text("Show Done", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Column headings; clicking one sorts by that column, with an arrow showing which way. */
@Composable
private fun HeaderRow(sort: TableSort?, onSort: (SortColumn) -> Unit) {
    TableRow(Modifier.background(MaterialTheme.colorScheme.surfaceContainer)) {
        Heading("Name", SortColumn.NAME, sort, onSort, Modifier.weight(1f))
        Heading("Key", SortColumn.KEY, sort, onSort, Modifier.width(keyWidth))
        Heading("Type", SortColumn.TYPE, sort, onSort, Modifier.width(typeWidth))
        Heading("Status", SortColumn.STATUS, sort, onSort, Modifier.width(statusWidth), centered = true) // over the centered tags
        Heading("Estimate", SortColumn.ESTIMATE, sort, onSort, Modifier.width(estimateWidth))
    }
}

/** One clickable column heading, with an arrow when the table is sorted by its column. */
@Composable
private fun Heading(
    title: String,
    column: SortColumn,
    tableSort: TableSort?,
    onSort: (SortColumn) -> Unit,
    modifier: Modifier,
    centered: Boolean = false,
) {
    val sort = tableSort?.takeIf { it.column == column }
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier
            .fillMaxHeight()
            .padding(end = 8.dp)
            .clickable(onClickLabel = "Sort by $title") { onSort(column) }
            .pointerHoverIcon(PointerIcon.Hand),
        horizontalArrangement = if (centered) Arrangement.Center else Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = color,
            maxLines = 1,
        )
        if (sort != null) {
            Icon(
                if (sort.descending) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowUp,
                contentDescription = if (sort.descending) "Sorted descending" else "Sorted ascending",
                tint = color,
                modifier = Modifier.size(16.dp),
            )
        }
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

/** Selects rows like File Explorer: click, Ctrl+click to add or remove, Shift+click for a range. */
private fun onRowPress(event: PointerEvent, key: String, viewModel: AllViewModel) {
    val modifiers = event.keyboardModifiers
    when {
        event.buttons.isSecondaryPressed -> viewModel.selectForMenu(key) // the right-click menu opens too
        modifiers.isShiftPressed -> viewModel.selectRange(key)
        modifiers.isCtrlPressed || modifiers.isMetaPressed -> viewModel.toggleSelected(key)
        else -> viewModel.select(key)
    }
}

/** The right-click menu for [targets]: one ticket, or every selected one. */
private fun ticketMenu(
    targets: List<TicketResponse>,
    onEdit: (TicketResponse) -> Unit,
    onAddChild: (TicketResponse) -> Unit,
): List<ContextMenuItem> {
    val keys = targets.map { it.key }
    val single = targets.singleOrNull()
    val edit = single?.let { ticket -> ContextMenuItem("Edit") { onEdit(ticket) } }
    // Subtasks are the bottom level, so they can't have children
    val addChild = single?.takeIf { it.type != TicketType.SUBTASK }?.let { parent ->
        ContextMenuItem("Add child ticket") { onAddChild(parent) }
    }
    val copy = ContextMenuItem(if (keys.size == 1) "Copy key" else "Copy ${keys.size} keys") {
        copyToClipboard(keys.joinToString(System.lineSeparator()))
    }
    return listOfNotNull(edit, addChild, copy)
}

private fun copyToClipboard(text: String) =
    Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)

/** One ticket. Done tickets are dimmed so open work stands out. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TicketRow(
    ticket: TicketResponse,
    depth: Int,
    selected: Boolean,
    updating: Boolean,
    onPress: (PointerEvent) -> Unit,
    onSetStatus: (TicketStatus) -> Unit,
) {
    val style = MaterialTheme.typography.bodyMedium
    val color = if (ticket.status == TicketStatus.DONE) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
    TableRow(
        Modifier
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .onPointerEvent(PointerEventType.Press) { onPress(it) }
    ) {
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
private fun Cell(text: String, modifier: Modifier, style: TextStyle, color: Color) {
    Text(text, modifier.padding(end = 8.dp), style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
}
