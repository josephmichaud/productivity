package io.github.josephmichaud.productivity.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.josephmichaud.productivity.desktop.all.AllScreen
import io.github.josephmichaud.productivity.desktop.all.AllViewModel
import io.github.josephmichaud.productivity.desktop.categories.CategoriesScreen
import io.github.josephmichaud.productivity.desktop.categories.CategoriesViewModel
import io.github.josephmichaud.productivity.desktop.day.DayScreen
import io.github.josephmichaud.productivity.desktop.day.DayViewModel
import io.github.josephmichaud.productivity.desktop.api.TicketResponse
import io.github.josephmichaud.productivity.desktop.quickadd.QuickAddDialog
import io.github.josephmichaud.productivity.desktop.settings.LocalSettings
import io.github.josephmichaud.productivity.desktop.ui.ArchiveIcon
import io.github.josephmichaud.productivity.desktop.ui.FolderIcon

private enum class AppScreen(val label: String, val icon: ImageVector) {
    ALL("All", Icons.AutoMirrored.Filled.List),
    TODAY("Today", Icons.Filled.DateRange),
    ARCHIVED("Archived", ArchiveIcon),
    CATEGORIES("Categories", FolderIcon),
}

/** The ticket pop-up is open: adding anywhere or in [categoryKey], adding under [parent], or changing [editing]. */
private data class TicketForm(
    val parent: TicketResponse? = null,
    val editing: TicketResponse? = null,
    val categoryKey: String? = null,
)

private const val SIDEBAR_EXPANDED = "sidebar.expanded" // settings key

/**
 * App shell: a sidebar of screens on the left, which expands to show their names, and the chosen
 * screen. Adding and editing tickets open as a pop-up over it.
 */
@Composable
fun BufferApp() {
    var screen by remember { mutableStateOf(AppScreen.ALL) }
    var form by remember { mutableStateOf<TicketForm?>(null) }
    var expanded by remember { mutableStateOf(LocalSettings.getBoolean(SIDEBAR_EXPANDED, true)) }
    val dayViewModel = viewModel { DayViewModel() }
    // Two tables from the same view model class, so each needs its own key
    val allViewModel = viewModel(key = "all") { AllViewModel() }
    val archivedViewModel = viewModel(key = "archived") { AllViewModel(archived = true) }
    val categoriesViewModel = viewModel { CategoriesViewModel() }

    Row(Modifier.fillMaxSize()) {
        Sidebar(
            current = screen,
            expanded = expanded,
            onToggle = {
                expanded = !expanded
                LocalSettings.putBoolean(SIDEBAR_EXPANDED, expanded)
            },
            onSelect = { option ->
                // The other screens may have changed tickets, so lists reload on the way in
                if (option != screen) when (option) {
                    AppScreen.TODAY -> dayViewModel.refresh()
                    AppScreen.ALL -> allViewModel.refresh()
                    AppScreen.ARCHIVED -> archivedViewModel.refresh()
                    AppScreen.CATEGORIES -> categoriesViewModel.refresh()
                }
                screen = option
            },
            onAdd = { form = TicketForm() },
        )
        VerticalDivider()
        Box(Modifier.fillMaxHeight().weight(1f)) {
            when (screen) {
                AppScreen.ALL -> AllScreen(
                    allViewModel,
                    onEdit = { form = TicketForm(editing = it) },
                    onAddChild = { form = TicketForm(parent = it) },
                    onAddInCategory = { form = TicketForm(categoryKey = it) },
                )
                AppScreen.TODAY -> DayScreen(dayViewModel)
                AppScreen.ARCHIVED -> AllScreen(archivedViewModel)
                AppScreen.CATEGORIES -> CategoriesScreen(categoriesViewModel)
            }
        }
    }

    form?.let {
        QuickAddDialog(
            parent = it.parent,
            editing = it.editing,
            categoryKey = it.categoryKey,
            onClose = {
                form = null
                // So new and changed tickets show up
                when (screen) {
                    AppScreen.ALL -> allViewModel.refresh()
                    AppScreen.TODAY -> dayViewModel.refresh()
                    AppScreen.CATEGORIES -> categoriesViewModel.refresh() // ticket counts
                    AppScreen.ARCHIVED -> Unit // the pop-up only opens from the other screens
                }
            },
        )
    }
}

@Composable
private fun Sidebar(
    current: AppScreen,
    expanded: Boolean,
    onToggle: () -> Unit,
    onSelect: (AppScreen) -> Unit,
    onAdd: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxHeight()
            .width(if (expanded) 180.dp else 56.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        IconButton(onClick = onToggle) {
            Icon(Icons.Filled.Menu, contentDescription = if (expanded) "Collapse sidebar" else "Expand sidebar")
        }
        AppScreen.entries.forEach { option ->
            SidebarItem(option.label, option.icon, selected = option == current, expanded = expanded, onClick = { onSelect(option) })
        }
        SidebarItem("Add", Icons.Filled.Add, selected = false, expanded = expanded, onClick = onAdd) // opens the pop-up
    }
}

/** One sidebar entry: its icon, plus its name when the sidebar is expanded. */
@Composable
private fun SidebarItem(label: String, icon: ImageVector, selected: Boolean, expanded: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val content = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant
    Row(
        Modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) colors.secondaryContainer else Color.Transparent)
            .clickable(onClick = onClick)
            .pointerHoverIcon(PointerIcon.Hand)
            .padding(horizontal = 10.dp), // centres the icon when collapsed
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = if (expanded) null else label, tint = content, modifier = Modifier.size(20.dp))
        if (expanded) Text(label, color = content, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}
