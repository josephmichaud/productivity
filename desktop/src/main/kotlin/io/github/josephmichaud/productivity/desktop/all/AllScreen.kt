package io.github.josephmichaud.productivity.desktop.all

import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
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
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.awt.event.MouseEvent
import java.awt.datatransfer.StringSelection

// Table layout: Name takes the remaining width, the other columns are fixed so they line up
private val keyWidth = 104.dp
private val typeWidth = 80.dp
private val statusWidth = 104.dp
private val estimateWidth = 80.dp
private val rowHeight = 28.dp
private val sidePadding = 16.dp
private val indentStep = 24.dp // per level a ticket sits under its parent
private val arrowSize = 20.dp  // the expand/collapse arrow, or the space where it would be

/**
 * Every ticket in a compact table, one section per category, with the column headings always in view,
 * and a filters panel on the right that can be hidden. The Archived view uses the same table, with
 * restoring and deleting in place of editing.
 */
@Composable
fun AllScreen(
    viewModel: AllViewModel = viewModel { AllViewModel() },
    onEdit: (TicketResponse) -> Unit = {},
    onAddChild: (parent: TicketResponse) -> Unit = {},
    onAddInCategory: (categoryKey: String) -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    Row(Modifier.fillMaxSize()) {
        TicketTable(state, viewModel, onEdit, onAddChild, onAddInCategory, Modifier.weight(1f))
        if (state.filtersOpen) {
            VerticalDivider()
            FiltersPanel(state.hiddenStatuses, viewModel::toggleStatusShown, viewModel::showOnly, viewModel::showAllStatuses)
        }
    }
}

@Composable
private fun TicketTable(
    state: AllState,
    viewModel: AllViewModel,
    onEdit: (TicketResponse) -> Unit,
    onAddChild: (TicketResponse) -> Unit,
    onAddInCategory: (String) -> Unit,
    modifier: Modifier,
) {
    // Tickets waiting for the "delete for good?" answer
    var confirmingDelete by remember { mutableStateOf<List<TicketResponse>?>(null) }

    Column(modifier.fillMaxHeight()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = sidePadding, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val title = when {
                state.archived -> "Archived"
                else -> state.view?.label ?: "All tickets" // named after the sidebar view the filter matches
            }
            Text(title, style = MaterialTheme.typography.titleMedium)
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
        state.savedAt?.let { savedAt ->
            // Says how old the tickets are while the table shows the saved copy
            val note = if (state.loading) "Showing tickets saved ${savedTimeLabel(savedAt)} while the server answers"
            else "Showing tickets saved ${savedTimeLabel(savedAt)}. Changes need the server."
            Text(
                note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = sidePadding, vertical = 4.dp),
            )
        }

        HeaderRow(state.sort, viewModel::sortBy)
        HorizontalDivider()

        val listState = rememberLazyListState()
        val tableFocus = remember { FocusRequester() }
        // The arrow keys work as soon as the screen opens
        LaunchedEffect(Unit) { tableFocus.requestFocus() }
        // Keep the cursor's row in view as the arrow keys move it
        LaunchedEffect(state.cursor) {
            val index = state.cursor?.let { itemIndex(state, it) } ?: return@LaunchedEffect
            val visible = listState.layoutInfo.visibleItemsInfo
            val first = visible.firstOrNull()?.index ?: return@LaunchedEffect
            val last = visible.last().index
            if (index <= first) listState.scrollToItem(index)
            else if (index >= last) listState.scrollToItem((index - visible.size + 2).coerceAtLeast(0))
        }
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .focusRequester(tableFocus)
                .focusable()
                .onPreviewKeyEvent { event ->
                    // Archived tickets aren't edited, so Enter does nothing there
                    onTableKey(event, state, viewModel, onOpen = if (state.archived) null else onEdit)
                }
        ) {
            LazyColumn(Modifier.fillMaxSize(), state = listState) {
                if (state.sections.isEmpty() && !state.loading && state.error == null) {
                    val hint = when {
                        state.totalCount > 0 -> "No tickets match the filters."
                        state.archived -> "Nothing archived."
                        else -> "No tickets yet."
                    }
                    item { Text(hint, Modifier.padding(sidePadding), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                state.sections.forEach { section ->
                    item(key = "category-${section.categoryName}") {
                        CategoryRow(
                            section.categoryName,
                            section.rows.size,
                            collapsed = section.categoryName in state.collapsedCategories,
                            onToggle = { viewModel.toggleCategory(section.categoryName) },
                            // Archived tickets only get restored or deleted, so nothing is added there
                            onAdd = if (state.archived) null else { { onAddInCategory(section.categoryKey) } },
                        )
                    }
                    items(state.visibleRows(section), key = { it.ticket.key }) { row ->
                        val ticket = row.ticket
                        ContextMenuArea(items = {
                            val targets = state.menuTargets(ticket.key)
                            if (state.archived) {
                                archivedMenu(targets, onRestore = { viewModel.restore(it) }, onDelete = { confirmingDelete = targets })
                            } else {
                                ticketMenu(targets, onEdit, onAddChild, onArchive = { viewModel.archive(it) })
                            }
                        }) {
                            TicketRow(
                                row,
                                progress = state.progress[ticket.key],
                                onToggle = { viewModel.toggleTicket(ticket.key) },
                                // Subtasks are the bottom level, so they can't have children
                                onAddChild = if (state.archived || ticket.type == TicketType.SUBTASK) null else { { onAddChild(ticket) } },
                                selected = ticket.key in state.selected,
                                updating = ticket.key in state.updating,
                                onPress = { event ->
                                    tableFocus.requestFocus() // so the arrow keys carry on from here
                                    // Archived tickets aren't edited, only restored or deleted
                                    onRowPress(event, ticket.key, viewModel, onOpen = { if (!state.archived) onEdit(ticket) })
                                },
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

    confirmingDelete?.let { targets ->
        ConfirmDeleteDialog(
            targets,
            onConfirm = {
                viewModel.delete(targets.map { it.key })
                confirmingDelete = null
            },
            onDismiss = { confirmingDelete = null },
        )
    }
}

/** Deleting can't be undone, unlike archiving, so it asks first. */
@Composable
private fun ConfirmDeleteDialog(targets: List<TicketResponse>, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (targets.size == 1) "Delete ${targets.single().key}?" else "Delete ${targets.size} tickets?") },
        text = {
            Text(
                if (targets.size == 1) {
                    "This permanently deletes \"${targets.single().name}\", along with anything under it, its history " +
                        "and its day picks. It can't be undone."
                } else {
                    "This permanently deletes them, along with anything under them, their history and their day " +
                        "picks. It can't be undone."
                }
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("Delete", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * Choices for which tickets the table shows: a ticked status is shown. "Only" shows just one status.
 * A parent stays when something under it is shown, so nothing appears without its place in the tree.
 */
@Composable
private fun FiltersPanel(
    hiddenStatuses: Set<TicketStatus>,
    onToggle: (TicketStatus) -> Unit,
    onShowOnly: (TicketStatus) -> Unit,
    onShowAll: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxHeight()
            .width(200.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("Filters", style = MaterialTheme.typography.titleSmall)
        Row(Modifier.height(32.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Status", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            if (hiddenStatuses.isNotEmpty()) TextButton(onClick = onShowAll) { Text("Show all") }
        }
        TicketStatus.entries.forEach { status ->
            StatusFilterRow(status, shown = status !in hiddenStatuses, onToggle = { onToggle(status) }, onShowOnly = { onShowOnly(status) })
        }
    }
}

/** A status's checkbox and tag, with an "Only" link while it's hovered. */
@Composable
private fun StatusFilterRow(status: TicketStatus, shown: Boolean, onToggle: () -> Unit, onShowOnly: () -> Unit) {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .hoverable(hover)
            .toggleable(value = shown, role = Role.Checkbox, onValueChange = { onToggle() })
            .pointerHoverIcon(PointerIcon.Hand),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = shown, onCheckedChange = null) // the whole row toggles it
        StatusTag(status, Modifier.padding(start = 4.dp))
        Box(Modifier.weight(1f)) // pushes "Only" to the right
        if (hovered) {
            Text(
                "Only",
                Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(onClickLabel = "Show only ${statusLabel(status)}", onClick = onShowOnly)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** Column headings; clicking one sorts by that column, with an arrow showing which way. */
@Composable
private fun HeaderRow(sort: TableSort?, onSort: (SortColumn) -> Unit) {
    TableRow(Modifier.background(MaterialTheme.colorScheme.surfaceContainer)) {
        Heading("Name", SortColumn.NAME, sort, onSort, Modifier.weight(1f).padding(start = arrowSize)) // past the arrows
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

/**
 * A category's name and how many tickets it has, above its tickets. Clicking it collapses or expands
 * them; hovering shows a button to add a ticket in it.
 */
@Composable
private fun CategoryRow(name: String, count: Int, collapsed: Boolean, onToggle: () -> Unit, onAdd: (() -> Unit)?) {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    Column(Modifier.padding(top = 8.dp)) {
        TableRow(
            Modifier
                .hoverable(hover)
                .clickable(onClickLabel = if (collapsed) "Expand $name" else "Collapse $name", onClick = onToggle)
                .pointerHoverIcon(PointerIcon.Hand)
        ) {
            // Spans the Name column, so the add button lines up with the tickets' ones
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                ExpandArrow(collapsed, tint = MaterialTheme.colorScheme.primary)
                Text(name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Text(
                    "  $count",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                AddButtonSlot(if (hovered) onAdd else null, "Add a ticket in $name")
            }
            Box(Modifier.width(keyWidth + typeWidth + statusWidth + estimateWidth)) // the other columns
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/**
 * The keyboard, like a tree in File Explorer: Up/Down move (Shift to extend the selection),
 * Right/Left expand and collapse or step into children and out to the parent, Home/End jump to the
 * ends, Enter opens the ticket and Esc clears the selection.
 */
private fun onTableKey(event: KeyEvent, state: AllState, viewModel: AllViewModel, onOpen: ((TicketResponse) -> Unit)?): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val shift = event.isShiftPressed
    when (event.key) {
        Key.DirectionDown -> viewModel.moveCursor(1, extend = shift)
        Key.DirectionUp -> viewModel.moveCursor(-1, extend = shift)
        Key.DirectionRight -> viewModel.expandOrEnter()
        Key.DirectionLeft -> viewModel.collapseOrLeave()
        Key.MoveHome -> viewModel.moveCursorToEnd(last = false, extend = shift)
        Key.MoveEnd -> viewModel.moveCursorToEnd(last = true, extend = shift)
        Key.Enter, Key.NumPadEnter -> {
            val ticket = state.cursorTicket ?: return false
            onOpen?.invoke(ticket) ?: return false
        }
        Key.Escape -> viewModel.clearSelection()
        else -> return false
    }
    return true
}

/** "at 3:42 PM" for today, "on Nov 8 at 3:42 PM" before that. */
private fun savedTimeLabel(epochMillis: Long): String {
    val time = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault())
    val clock = time.format(DateTimeFormatter.ofPattern("h:mm a"))
    return if (time.toLocalDate() == LocalDate.now()) "at $clock" else "on ${time.format(DateTimeFormatter.ofPattern("MMM d"))} at $clock"
}

/** Where a ticket's row is in the table's list, counting the category headings above it. */
private fun itemIndex(state: AllState, key: String): Int? {
    var index = 0
    for (section in state.sections) {
        index++ // the category heading
        val rows = state.visibleRows(section)
        val at = rows.indexOfFirst { it.ticket.key == key }
        if (at >= 0) return index + at
        index += rows.size
    }
    return null
}

/** Selects rows like File Explorer: click, Ctrl+click to add or remove, Shift+click for a range, double-click to open. */
private fun onRowPress(event: PointerEvent, key: String, viewModel: AllViewModel, onOpen: () -> Unit) {
    val modifiers = event.keyboardModifiers
    when {
        event.buttons.isSecondaryPressed -> viewModel.selectForMenu(key) // the right-click menu opens too
        modifiers.isShiftPressed -> viewModel.selectRange(key)
        modifiers.isCtrlPressed || modifiers.isMetaPressed -> viewModel.toggleSelected(key)
        else -> {
            viewModel.select(key)
            // A double-click, at Windows' double-click speed, opens the ticket. A press already taken
            // by the row's arrow or status tag is a click on those, not on the ticket.
            val clicks = (event.nativeEvent as? MouseEvent)?.clickCount ?: 1
            if (clicks == 2 && event.changes.none { it.isConsumed }) onOpen()
        }
    }
}

/** The right-click menu in All for [targets]: one ticket, or every selected one. */
private fun ticketMenu(
    targets: List<TicketResponse>,
    onEdit: (TicketResponse) -> Unit,
    onAddChild: (TicketResponse) -> Unit,
    onArchive: (List<String>) -> Unit,
): List<ContextMenuItem> {
    val keys = targets.map { it.key }
    val single = targets.singleOrNull()
    val edit = single?.let { ticket -> ContextMenuItem("Edit") { onEdit(ticket) } }
    // Subtasks are the bottom level, so they can't have children
    val addChild = single?.takeIf { it.type != TicketType.SUBTASK }?.let { parent ->
        ContextMenuItem("Add child ticket") { onAddChild(parent) }
    }
    val archive = ContextMenuItem(if (keys.size == 1) "Archive" else "Archive ${keys.size} tickets") { onArchive(keys) }
    return listOfNotNull(edit, addChild, archive, copyItem(keys))
}

/** The right-click menu in Archived: bring tickets back, or delete them for good after asking. */
private fun archivedMenu(
    targets: List<TicketResponse>,
    onRestore: (List<String>) -> Unit,
    onDelete: () -> Unit,
): List<ContextMenuItem> {
    val keys = targets.map { it.key }
    val count = if (keys.size == 1) "" else " ${keys.size} tickets"
    return listOf(
        ContextMenuItem("Restore$count") { onRestore(keys) },
        ContextMenuItem("Delete$count…", onDelete),
        copyItem(keys),
    )
}

private fun copyItem(keys: List<String>) = ContextMenuItem(if (keys.size == 1) "Copy key" else "Copy ${keys.size} keys") {
    copyToClipboard(keys.joinToString(System.lineSeparator()))
}

private fun copyToClipboard(text: String) =
    Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)

/** One ticket. Done tickets are dimmed so open work stands out. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TicketRow(
    row: VisibleRow,
    progress: ChildProgress?,
    onToggle: () -> Unit,
    onAddChild: (() -> Unit)?,
    selected: Boolean,
    updating: Boolean,
    onPress: (PointerEvent) -> Unit,
    onSetStatus: (TicketStatus) -> Unit,
) {
    val ticket = row.ticket
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val style = MaterialTheme.typography.bodyMedium
    val color = if (ticket.status == TicketStatus.DONE) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
    TableRow(
        Modifier
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .hoverable(hover)
            .onPointerEvent(PointerEventType.Press) { onPress(it) }
    ) {
        Row(Modifier.weight(1f).padding(start = indentStep * row.depth), verticalAlignment = Alignment.CenterVertically) {
            if (row.hasChildren) {
                ExpandArrow(
                    row.collapsed,
                    Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable(onClickLabel = if (row.collapsed) "Expand" else "Collapse", onClick = onToggle)
                        .pointerHoverIcon(PointerIcon.Hand),
                )
            } else {
                Box(Modifier.size(arrowSize)) // keeps names lined up with those that have an arrow
            }
            // The badge sits right after the name; a long name gives way to it
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Cell(ticket.name, Modifier.weight(1f, fill = false), style, color)
                progress?.let { ProgressBadge(it) }
            }
            AddButtonSlot(if (hovered) onAddChild else null, "Add a child ticket")
        }
        Cell(ticket.key, Modifier.width(keyWidth), style, color)
        Cell(typeLabel(ticket.type), Modifier.width(typeWidth), style, color)
        Box(Modifier.width(statusWidth).padding(end = 8.dp), contentAlignment = Alignment.Center) {
            StatusPicker(ticket.status, updating, onSetStatus)
        }
        Cell(ticket.estimateMinutes?.let(::durationLabel).orEmpty(), Modifier.width(estimateWidth), style, color)
    }
}

/**
 * The right end of the Name column, holding a small "+" while its row is hovered ([onClick] set).
 * The space is kept either way, so every row's "+" is in the same place and names don't shift.
 */
@Composable
private fun AddButtonSlot(onClick: (() -> Unit)?, label: String) {
    Box(Modifier.padding(end = 12.dp).size(arrowSize)) { // the gap keeps it apart from the Key column
        if (onClick != null) {
            Icon(
                Icons.Filled.Add,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(onClickLabel = label, onClick = onClick)
                    .pointerHoverIcon(PointerIcon.Hand),
            )
        }
    }
}

/** "2/5": how many of a parent's children are Done. */
@Composable
private fun ProgressBadge(progress: ChildProgress) {
    Text(
        "${progress.done}/${progress.total}",
        Modifier
            .padding(end = 8.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, tagShape)
            .padding(horizontal = 6.dp, vertical = 1.dp),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        softWrap = false,
    )
}

/** Points right when collapsed, down when expanded. */
@Composable
private fun ExpandArrow(collapsed: Boolean, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Icon(
        if (collapsed) Icons.AutoMirrored.Filled.KeyboardArrowRight else Icons.Filled.KeyboardArrowDown,
        contentDescription = if (collapsed) "Collapsed" else "Expanded",
        tint = tint,
        modifier = modifier.size(arrowSize),
    )
}

/** Tag colors for each status, picked for the light theme. Backlog has none, so it reads as plain text. */
private fun statusColors(status: TicketStatus): Pair<Color, Color>? = when (status) {
    TicketStatus.BACKLOG -> null
    TicketStatus.TODO -> Color(0xFFE4E5E9) to Color(0xFF44474E)        // grey
    TicketStatus.IN_PROGRESS -> Color(0xFFD7E3FF) to Color(0xFF1849A9) // blue
    TicketStatus.DONE -> Color(0xFFD5F2DC) to Color(0xFF1E6B35)        // green
}

/** The status tag; clicking it lists every status in workflow order, with the current one ticked. */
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
            // Always workflow order, so each status is in the same place every time
            TicketStatus.entries.forEach { status ->
                DropdownMenuItem(
                    text = { StatusTag(status) },
                    trailingIcon = if (status == current) {
                        { Icon(Icons.Filled.Check, contentDescription = "Current status", Modifier.size(16.dp)) }
                    } else null,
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
        softWrap = false, // a label is never cut at a space, like "In Progress" to "In"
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
