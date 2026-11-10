package io.github.josephmichaud.productivity.desktop.quickadd

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.josephmichaud.productivity.desktop.api.TicketResponse

/**
 * The add form as a pop-up over the current screen, adding anywhere (starting in [categoryKey]) or
 * under [parent], or changing
 * [editing]. Each time it opens the form starts fresh; Esc, the close button or clicking outside
 * closes it, and so does saving an edit.
 */
@Composable
fun QuickAddDialog(parent: TicketResponse?, editing: TicketResponse?, categoryKey: String? = null, onClose: () -> Unit) {
    // A view model store that lives only while the pop-up is open, so the next one starts fresh
    val owner = remember(parent?.key, editing?.key, categoryKey) {
        object : ViewModelStoreOwner {
            override val viewModelStore = ViewModelStore()
        }
    }
    DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }

    Dialog(onDismissRequest = onClose) {
        Surface(
            Modifier
                .width(600.dp)
                // Editing fits its content, up to what the window allows; adding keeps room for
                // the list of tickets added so far
                .then(if (editing != null) Modifier.heightIn(max = 640.dp) else Modifier.height(560.dp))
                .onPreviewKeyEvent { event ->
                val escape = event.key == Key.Escape && event.type == KeyEventType.KeyDown
                if (escape) onClose()
                escape
            },
            shape = MaterialTheme.shapes.large,
            tonalElevation = 6.dp,
        ) {
            Column {
                Row(Modifier.fillMaxWidth().padding(start = 24.dp, top = 12.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when {
                            editing != null -> "Edit ${editing.key}"
                            parent != null -> "New child ticket"
                            else -> "New ticket"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "Close") }
                }
                Box(Modifier.weight(1f, fill = false)) {
                    CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                        val viewModel = viewModel { QuickAddViewModel(parent = parent, editing = editing, categoryKey = categoryKey) }
                        val state by viewModel.state.collectAsStateWithLifecycle()
                        LaunchedEffect(state.saved) { if (state.saved) onClose() }
                        QuickAddScreen(viewModel)
                    }
                }
            }
        }
    }
}
