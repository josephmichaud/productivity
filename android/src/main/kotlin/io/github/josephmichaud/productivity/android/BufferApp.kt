package io.github.josephmichaud.productivity.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import io.github.josephmichaud.productivity.shared.TicketStatus
import kotlinx.serialization.Serializable
import kotlin.reflect.KClass

@Serializable object AddRoute
@Serializable object PlanRoute

private data class Tab(val route: Any, val routeClass: KClass<*>, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab(AddRoute, AddRoute::class, "Add", Icons.Filled.Add),
    Tab(PlanRoute, PlanRoute::class, "Plan", Icons.Filled.DateRange),
)

/** App shell: bottom navigation between the quick-add and plan screens. */
@Composable
fun BufferApp() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()

    Scaffold(
        bottomBar = {
            NavigationBar {
                tabs.forEach { tab ->
                    NavigationBarItem(
                        selected = backStackEntry?.destination?.hasRoute(tab.routeClass) == true,
                        onClick = {
                            navController.navigate(tab.route) {
                                popUpTo(AddRoute) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = null) },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { innerPadding ->
        NavHost(navController, startDestination = AddRoute, modifier = Modifier.padding(innerPadding)) {
            // Placeholders until BUFFER-027 (quick-add) and BUFFER-029 (plan tomorrow)
            composable<AddRoute> { Placeholder("Quick add: new tickets go to ${TicketStatus.BACKLOG}") }
            composable<PlanRoute> { Placeholder("Plan tomorrow") }
        }
    }
}

@Composable
private fun Placeholder(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text)
    }
}
