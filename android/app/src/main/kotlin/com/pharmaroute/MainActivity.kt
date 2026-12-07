package com.pharmaroute

import android.Manifest
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pharmaroute.data.ThemeMode
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.pharmaroute.ui.bulk.BulkAddScreen
import com.pharmaroute.ui.bulk.BulkAddViewModel
import com.pharmaroute.ui.components.FitText
import com.pharmaroute.ui.components.PRSnackbar
import com.pharmaroute.ui.components.tick
import com.pharmaroute.ui.edit.EditStopScreen
import com.pharmaroute.ui.edit.EditStopViewModel
import com.pharmaroute.platform.AddressGeocoder
import com.pharmaroute.route.LatLng
import android.net.Uri
import com.pharmaroute.ui.route.CompletedScreen
import com.pharmaroute.ui.route.RouteScreen
import com.pharmaroute.ui.route.RouteViewModel
import com.pharmaroute.ui.route.UiAction
import com.pharmaroute.ui.settings.SettingsScreen
import com.pharmaroute.ui.settings.SettingsViewModel
import com.pharmaroute.ui.summary.SummaryScreen
import com.pharmaroute.ui.summary.SummaryViewModel
import com.pharmaroute.ui.theme.PRColors
import com.pharmaroute.ui.theme.PRType
import com.pharmaroute.ui.theme.PharmaRouteTheme
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val appSettings by appContainer.settings.settings.collectAsStateWithLifecycle()
            val dark = when (appSettings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            LaunchedEffect(dark) {
                // Status and navigation bars sit on the grey background, edge to edge, like Rally.
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            PharmaRouteTheme(darkTheme = dark) {
                RequestPermissions()
                AppRoot()
            }
        }
    }
}

@Composable
private fun RequestPermissions() {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }
    LaunchedEffect(Unit) {
        val perms = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        launcher.launch(perms.toTypedArray())
    }
}

private object Routes {
    const val ROUTE = "route"
    const val COMPLETED = "completed"
    const val SUMMARY = "summary"
    const val SETTINGS = "settings"
    const val EDIT = "edit?id={id}&address={address}&lat={lat}&lng={lng}"
    const val BULK = "bulk"
    fun edit(id: String?) = if (id == null) "edit" else "edit?id=$id"

    /** Add stop prefilled with a confirmed address (long-press on the map). */
    fun addAt(c: AddressGeocoder.Candidate) =
        "edit?address=${Uri.encode(c.address)}&lat=${c.location.lat}&lng=${c.location.lng}"
}

private enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    Route(Routes.ROUTE, "Route", Icons.Rounded.Route),
    Completed(Routes.COMPLETED, "Completed", Icons.Rounded.CheckCircle),
    Summary(Routes.SUMMARY, "Summary", Icons.Rounded.Assessment),
    Settings(Routes.SETTINGS, "Settings", Icons.Rounded.Settings),
}

private const val UNDO_WINDOW_MS = 8_000L

@Composable
private fun AppRoot() {
    val nav = rememberNavController()
    val context = LocalContext.current
    val container = context.appContainer
    val appContext = context.applicationContext
    // One route view model shared by the Route and Completed tabs, so Undo works from either.
    val routeVm = viewModel { RouteViewModel(container, appContext) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current

    // "Delivered #3 · UNDO" stays for 8 seconds.
    LaunchedEffect(routeVm) {
        routeVm.events.collect { msg ->
            scope.launch {
                snackbar.currentSnackbarData?.dismiss()
                val result = withTimeoutOrNull(UNDO_WINDOW_MS) {
                    snackbar.showSnackbar(msg.text, msg.actionLabel, withDismissAction = msg.actionLabel == null, duration = SnackbarDuration.Indefinite)
                }
                if (result == SnackbarResult.ActionPerformed) {
                    when (val a = msg.action) {
                        is UiAction.Undo -> { haptics.tick(); routeVm.undo(a.stopId) }
                        UiAction.Reoptimize -> routeVm.optimize()
                        null -> Unit
                    }
                }
            }
        }
    }

    val backStack by nav.currentBackStackEntryAsState()
    val destination = backStack?.destination
    val onTab = Tab.entries.any { tab -> destination?.hierarchy?.any { it.route == tab.route } == true }

    Scaffold(
        containerColor = PRColors.Background,
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbar) { PRSnackbar(it) } },
        bottomBar = {
            // Hidden on Add / Edit and Bulk add, which are pushed screens.
            if (onTab) PRTabBar(nav, isSelected = { tab -> destination?.hierarchy?.any { it.route == tab.route } == true })
        },
    ) { inner ->
        NavHost(nav, startDestination = Routes.ROUTE, modifier = Modifier.padding(inner).consumeWindowInsets(inner)) {
            composable(Routes.ROUTE) {
                RouteScreen(
                    vm = routeVm,
                    signatureDir = container.signatureDir,
                    onAddStop = { nav.navigate(Routes.edit(null)) },
                    onAddStopAt = { nav.navigate(Routes.addAt(it)) },
                    onBulkAdd = { nav.navigate(Routes.BULK) },
                    onEditStop = { nav.navigate(Routes.edit(it)) },
                )
            }
            composable(Routes.COMPLETED) { CompletedScreen(routeVm) }
            composable(Routes.SUMMARY) {
                val vm = viewModel { SummaryViewModel(container) }
                SummaryScreen(vm)
            }
            composable(Routes.SETTINGS) {
                val vm = viewModel { SettingsViewModel(container, appContext) }
                SettingsScreen(vm)
            }
            composable(
                Routes.EDIT,
                arguments = listOf("id", "address", "lat", "lng").map { name ->
                    navArgument(name) { type = NavType.StringType; nullable = true; defaultValue = null }
                },
            ) { entry ->
                val args = entry.arguments
                val id = args?.getString("id")
                val prefill = args?.getString("address")?.let { address ->
                    val lat = args.getString("lat")?.toDoubleOrNull()
                    val lng = args.getString("lng")?.toDoubleOrNull()
                    if (lat != null && lng != null) AddressGeocoder.Candidate(address, LatLng(lat, lng)) else null
                }
                val vm = viewModel(key = "edit-$id-${prefill?.address}") { EditStopViewModel(container, id, prefill) }
                EditStopScreen(vm, onDone = { nav.popBackStack() })
            }
            composable(Routes.BULK) {
                val vm = viewModel { BulkAddViewModel(container) }
                BulkAddScreen(vm, onDone = { nav.popBackStack() })
            }
        }
    }
}

/** Copied from Rally's RallyTabBar: white bar, no elevation, Sky selected, Caption labels. */
@Composable
private fun PRTabBar(navController: NavHostController, isSelected: (Tab) -> Boolean) {
    Box {
        NavigationBar(containerColor = PRColors.Surface, tonalElevation = 0.dp) {
            Tab.entries.forEach { tab ->
                NavigationBarItem(
                    selected = isSelected(tab),
                    onClick = {
                        navController.navigate(tab.route) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    icon = { Icon(tab.icon, contentDescription = null) },
                    label = { FitText(tab.label, style = PRType.Caption.copy(color = LocalContentColor.current)) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = PRColors.SkyInk,
                        selectedTextColor = PRColors.SkyInk,
                        unselectedIconColor = PRColors.TextSecondaryAccessible,
                        unselectedTextColor = PRColors.TextSecondaryAccessible,
                        indicatorColor = PRColors.Sky.copy(alpha = 0.12f),
                    ),
                )
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = PRColors.Divider)
    }
}
