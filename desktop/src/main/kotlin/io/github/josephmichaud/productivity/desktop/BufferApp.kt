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
import io.github.josephmichaud.productivity.desktop.day.DayScreen
import io.github.josephmichaud.productivity.desktop.day.DayViewModel
import io.github.josephmichaud.productivity.desktop.quickadd.QuickAddScreen

private enum class AppTab(val label: String) { TODAY("Today"), ADD("Add") }

/** App shell: tabs between the day and quick-add screens. */
@Composable
fun BufferApp() {
    var tab by remember { mutableStateOf(AppTab.TODAY) }
    val dayViewModel = viewModel { DayViewModel() }

    Column(Modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = tab.ordinal) {
            AppTab.entries.forEach { option ->
                Tab(
                    selected = option == tab,
                    onClick = {
                        // Coming back from adding, so the new tickets show up
                        if (option == AppTab.TODAY && tab != AppTab.TODAY) dayViewModel.refresh()
                        tab = option
                    },
                    text = { Text(option.label) },
                )
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            when (tab) {
                AppTab.TODAY -> DayScreen(dayViewModel)
                AppTab.ADD -> QuickAddScreen()
            }
        }
    }
}
