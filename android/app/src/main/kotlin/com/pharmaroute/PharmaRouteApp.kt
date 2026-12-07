package com.pharmaroute

import android.app.Application
import android.content.Context
import com.pharmaroute.data.AppDatabase
import com.pharmaroute.data.SettingsStore
import com.pharmaroute.data.StopRepository
import com.pharmaroute.platform.AddressGeocoder
import com.pharmaroute.platform.AndroidKeyHeaders
import com.pharmaroute.platform.LocationProvider
import com.pharmaroute.platform.Notifier
import com.pharmaroute.platform.OkHttpPost
import com.pharmaroute.route.GoogleRoutesClient
import com.pharmaroute.route.RouteOptimizer
import com.pharmaroute.route.RoutesApiSolver
import com.pharmaroute.route.RoutesOptions
import com.pharmaroute.route.SegmentSolver
import com.pharmaroute.sync.SyncManager
import com.pharmaroute.sync.SyncWorker
import java.io.File
import com.pharmaroute.account.AccountStore
import com.pharmaroute.account.DriveBackup
import com.pharmaroute.account.DriveBackupWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class PharmaRouteApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.notifier.createChannels()
        SyncWorker.schedulePeriodic(this, container.settings.current.botConfigured)
        // Back up to Google Drive a little after deliveries change, while someone is signed in.
        appScope.launch { DriveBackupWorker.watch(this@PharmaRouteApp, container.accounts, container.db) }
    }
}

/** Manual dependency container. */
class AppContainer(private val context: Context) {
    val settings = SettingsStore(context)
    val db = AppDatabase.create(context)
    val signatureDir = File(context.filesDir, "signatures")
    val repo = StopRepository(db, settings, signatureDir) { SyncWorker.scheduleFlush(context) }
    val location = LocationProvider(context)
    val geocoder = AddressGeocoder(context)
    val places = com.pharmaroute.platform.PlacesAutocomplete(context) { settings.current.mapsApiKey }
    val notifier = Notifier(context)
    val sync = SyncManager(repo, settings, geocoder, notifier)
    val optimizer = RouteOptimizer()
    val accounts = AccountStore(context)
    val drive = DriveBackup(context, accounts, settings, repo)

    /**
     * The Routes API solver, or null when there is no key at all (the optimizer then works offline).
     * Uses the key from Settings if the user entered one, otherwise the key built into the app.
     */
    fun onlineSolver(): SegmentSolver? {
        val s = settings.current
        val key = com.pharmaroute.platform.BuiltInMapsKey.effective(context, s.mapsApiKey) ?: return null
        val client = GoogleRoutesClient(
            http = OkHttpPost(),
            apiKey = key,
            options = RoutesOptions(trafficAware = s.trafficAware, avoidTolls = s.avoidTolls, avoidHighways = s.avoidHighways),
            extraHeaders = AndroidKeyHeaders.build(context),
        )
        return RoutesApiSolver(client)
    }
}

val Context.appContainer: AppContainer get() = (applicationContext as PharmaRouteApp).container
