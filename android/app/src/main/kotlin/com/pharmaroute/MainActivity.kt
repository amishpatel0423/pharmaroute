package com.pharmaroute

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.pharmaroute.ui.bulk.BulkAddScreen
import com.pharmaroute.ui.bulk.BulkAddViewModel
import com.pharmaroute.ui.edit.EditStopScreen
import com.pharmaroute.ui.edit.EditStopViewModel
import com.pharmaroute.ui.route.RouteScreen
import com.pharmaroute.ui.route.RouteViewModel
import com.pharmaroute.ui.settings.SettingsScreen
import com.pharmaroute.ui.settings.SettingsViewModel
import com.pharmaroute.ui.summary.SummaryScreen
import com.pharmaroute.ui.summary.SummaryViewModel
import com.pharmaroute.ui.theme.PharmaRouteTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PharmaRouteTheme {
                RequestPermissions()
                AppNavigation()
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
    const val EDIT = "edit?id={id}"
    const val BULK = "bulk"
    const val SETTINGS = "settings"
    const val SUMMARY = "summary"
    fun edit(id: String?) = if (id == null) "edit" else "edit?id=$id"
}

@Composable
private fun AppNavigation() {
    val nav = rememberNavController()
    val context = LocalContext.current
    val container = context.appContainer
    val appContext = context.applicationContext

    NavHost(nav, startDestination = Routes.ROUTE) {
        composable(Routes.ROUTE) {
            val vm = viewModel { RouteViewModel(container, appContext) }
            RouteScreen(
                vm = vm,
                signatureDir = container.signatureDir,
                onAddStop = { nav.navigate(Routes.edit(null)) },
                onBulkAdd = { nav.navigate(Routes.BULK) },
                onEditStop = { nav.navigate(Routes.edit(it)) },
                onSettings = { nav.navigate(Routes.SETTINGS) },
                onSummary = { nav.navigate(Routes.SUMMARY) },
            )
        }
        composable(
            Routes.EDIT,
            arguments = listOf(navArgument("id") { type = NavType.StringType; nullable = true; defaultValue = null }),
        ) { entry ->
            val id = entry.arguments?.getString("id")
            val vm = viewModel(key = "edit-$id") { EditStopViewModel(container, id) }
            EditStopScreen(vm, onDone = { nav.popBackStack() })
        }
        composable(Routes.BULK) {
            val vm = viewModel { BulkAddViewModel(container) }
            BulkAddScreen(vm, onDone = { nav.popBackStack() })
        }
        composable(Routes.SETTINGS) {
            val vm = viewModel { SettingsViewModel(container, appContext) }
            SettingsScreen(vm, onBack = { nav.popBackStack() })
        }
        composable(Routes.SUMMARY) {
            val vm = viewModel { SummaryViewModel(container) }
            SummaryScreen(vm, onBack = { nav.popBackStack() })
        }
    }
}
