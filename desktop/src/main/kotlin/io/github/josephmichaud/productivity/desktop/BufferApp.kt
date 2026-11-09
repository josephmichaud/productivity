package io.github.josephmichaud.productivity.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.josephmichaud.productivity.desktop.all.AllScreen
import io.github.josephmichaud.productivity.desktop.all.AllViewModel
import io.github.josephmichaud.productivity.desktop.day.DayScreen
import io.github.josephmichaud.productivity.desktop.day.DayViewModel
import io.github.josephmichaud.productivity.desktop.quickadd.QuickAddScreen

private enum class AppTab(val label: String) { TODAY("Today"), ALL("All"), ADD("Add") }

/** App shell: tabs between the day, all-tickets and quick-add screens. */
@Composable
fun BufferApp() {
    var tab by remember { mutableStateOf(AppTab.TODAY) }
    val dayViewModel = viewModel { DayViewModel() }
    val allViewModel = viewModel { AllViewModel() }

    Column(Modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = tab.ordinal) {
            AppTab.entries.forEach { option ->
                Tab(
                    selected = option == tab,
                    onClick = {
                        // Other tabs may have added tickets or changed statuses, so lists reload on the way in
                        if (option != tab) when (option) {
                            AppTab.TODAY -> dayViewModel.refresh()
                            AppTab.ALL -> allViewModel.refresh()
                            AppTab.ADD -> Unit
                        }
                        tab = option
                    },
                    text = { Text(option.label) },
                )
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            when (tab) {
                AppTab.TODAY -> DayScreen(dayViewModel)
                AppTab.ALL -> AllScreen(allViewModel)
                AppTab.ADD -> QuickAddScreen()
            }
        }
    }
}
