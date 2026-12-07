package com.pharmaroute.ui.route

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pharmaroute.AppContainer
import com.pharmaroute.data.AppSettings
import com.pharmaroute.data.FailReason
import com.pharmaroute.data.RouteMeta
import com.pharmaroute.data.StartMode
import com.pharmaroute.data.Stop
import com.pharmaroute.data.StopStatus
import com.pharmaroute.platform.MapsLauncher
import com.pharmaroute.map.RouteGeometryLogic
import com.pharmaroute.platform.AddressGeocoder
import com.pharmaroute.route.Geo
import com.pharmaroute.route.OptimizeRequest
import com.pharmaroute.route.Pin
import com.pharmaroute.route.Priority
import com.pharmaroute.route.RouteStop
import com.pharmaroute.route.LatLng
import com.pharmaroute.ui.common.Format
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface UiAction {
    data class Undo(val stopId: String) : UiAction
    data object Reoptimize : UiAction
}

data class UiMessage(val text: String, val actionLabel: String? = null, val action: UiAction? = null)

/** One-off events for the map: fit the camera and show a toast pill after Optimize. */
sealed interface MapEvent {
    data class Optimized(val toast: String, val firstTime: Boolean) : MapEvent
}

data class RouteUiState(
    val pending: List<Stop> = emptyList(),
    val completed: List<Stop> = emptyList(),
    val meta: RouteMeta = RouteMeta(),
    val settings: AppSettings = AppSettings(),
    val outboxCount: Int = 0,
    val optimizing: Boolean = false,
    val syncing: Boolean = false,
    val arrivalPrompt: Stop? = null,
) {
    val total: Int get() = pending.size + completed.size
    val delivered: Int get() = completed.count { it.status == StopStatus.DELIVERED }
    val failed: Int get() = completed.count { it.status == StopStatus.FAILED }

    /** Remaining drive, from the legs of the last optimization (plus the return leg when enabled). */
    val remainingSeconds: Long
        get() = pending.sumOf { it.legDurationSeconds ?: 0 } + if (settings.returnToPharmacy) meta.returnLegSeconds ?: 0 else 0
    val remainingMeters: Long
        get() = pending.sumOf { it.legDistanceMeters ?: 0 } + if (settings.returnToPharmacy) meta.returnLegMeters ?: 0 else 0
    val hasEstimate: Boolean get() = meta.lastOptimizedAt != null && pending.any { it.legDistanceMeters != null }
}

private const val FAR_START_KM = 150.0

private data class LocalState(val optimizing: Boolean = false, val syncing: Boolean = false, val arrivalId: String? = null)

class RouteViewModel(private val container: AppContainer, private val appContext: Context) : ViewModel() {
    private val repo = container.repo
    private val local = MutableStateFlow(LocalState())
    private val messages = Channel<UiMessage>(Channel.BUFFERED)
    val events = messages.receiveAsFlow()
    private val mapMessages = Channel<MapEvent>(Channel.BUFFERED)
    val mapEvents = mapMessages.receiveAsFlow()

    /** What the route map draws. The line is "changed" after an undo, reorder, add or delete. */
    val mapModel: StateFlow<MapModel> = combine(repo.stops, repo.geometry, repo.meta, container.settings.settings) { stops, geometry, meta, settings ->
        val pending = stops.filter { it.status == StopStatus.PENDING }
            .sortedWith(compareBy<Stop, Int?>(nullsLast()) { it.sequence }.thenBy { it.createdAt })
        val changed = RouteGeometryLogic.routeChanged(geometry, stops) ||
            (meta.dirty && pending.isNotEmpty() && meta.lastOptimizedAt != null)
        MapModel(
            stops = stops,
            nextId = pending.firstOrNull { it.hasLocation }?.id,
            geometry = geometry,
            routeChanged = changed && geometry.isNotEmpty(),
            pharmacy = settings.pharmacy,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MapModel(emptyList(), null, emptyList(), false, null))

    val state: StateFlow<RouteUiState> = combine(
        repo.stops, repo.meta, container.settings.settings, repo.outboxCount, local,
    ) { stops, meta, settings, outbox, l ->
        val pending = stops.filter { it.status == StopStatus.PENDING }
            .sortedWith(compareBy<Stop, Int?>(nullsLast()) { it.sequence }.thenBy { it.createdAt })
        val completed = stops.filter { it.status != StopStatus.PENDING }.sortedByDescending { it.completedAt }
        RouteUiState(
            pending = pending,
            completed = completed,
            meta = meta,
            settings = settings,
            outboxCount = outbox,
            optimizing = l.optimizing,
            syncing = l.syncing,
            arrivalPrompt = l.arrivalId?.let { id -> pending.firstOrNull { it.id == id } },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RouteUiState())

    private fun say(text: String, actionLabel: String? = null, action: UiAction? = null) {
        messages.trySend(UiMessage(text, actionLabel, action))
    }

    private fun Stop.number(): String = "#${sequence ?: "?"}"

    fun optimize() {
        if (local.value.optimizing) return
        viewModelScope.launch {
            local.update { it.copy(optimizing = true) }
            try {
                val s = container.settings.current
                val pending = repo.allStops().filter { it.status == StopStatus.PENDING }
                if (pending.isEmpty()) {
                    say("No stops to optimize")
                    return@launch
                }
                val origin: LatLng? = when (s.startMode) {
                    StartMode.CURRENT_LOCATION -> container.location.current() ?: s.pharmacy
                    StartMode.PHARMACY -> s.pharmacy ?: container.location.current()
                }
                if (origin == null) {
                    say("Can't get your location. Allow location access, or set a pharmacy address in Settings.")
                    return@launch
                }
                val request = OptimizeRequest(
                    origin = origin,
                    stops = pending.map { RouteStop(it.id, if (it.hasLocation) LatLng(it.lat!!, it.lng!!) else null, it.priority, it.pin) },
                    pharmacy = s.pharmacy,
                    returnToPharmacy = s.returnToPharmacy && s.pharmacy != null,
                )
                val firstTime = repo.meta().lastOptimizedAt == null
                val located = pending.filter { it.hasLocation }.associate { it.id to LatLng(it.lat!!, it.lng!!) }
                val oldOrder = pending.sortedWith(compareBy<Stop, Int?>(nullsLast()) { it.sequence }.thenBy { it.createdAt }).mapNotNull { located[it.id] }
                val plan = container.optimizer.optimize(request, container.onlineSolver())
                repo.applyPlan(plan, origin)
                val unlocated = pending.count { !it.hasLocation }
                val summary = "${Format.duration(plan.totalDurationSeconds)} · ${Format.distance(plan.totalDistanceMeters)}"
                // Old and new order estimated the same way (straight line), so the saving is like for like.
                val saved = RouteGeometryLogic.minutesSaved(estimateSeconds(origin, oldOrder), estimateSeconds(origin, plan.orderedIds.mapNotNull { located[it] }))
                val toast = buildString {
                    append(if (plan.offline) "Optimized offline" else "Route optimized")
                    append(" · ")
                    append(if (saved != null && !firstTime) "saved $saved min" else Format.duration(plan.totalDurationSeconds))
                }
                mapMessages.trySend(MapEvent.Optimized(toast, firstTime))
                val notes = buildList {
                    if (plan.offline && plan.fallbackReason != null && plan.fallbackReason != "No API key") add(plan.fallbackReason)
                    if (unlocated > 0) add("$unlocated stop(s) without a map location were put at the end.")
                    // A stale or wrong GPS fix makes the first leg absurd: say so.
                    val nearestKm = located.values.minOfOrNull { Geo.haversineMeters(origin, it) }?.div(1000)
                    if (nearestKm != null && nearestKm > FAR_START_KM) {
                        add("Your start point is ${nearestKm.toInt()} km from the nearest stop: check GPS, or start from the pharmacy (Settings).")
                    }
                }
                if (notes.isNotEmpty()) {
                    say((if (plan.offline) "Optimized offline (straight-line estimate): $summary. " else "Route optimized: $summary. ") + notes.joinToString(" "))
                }
            } finally {
                local.update { it.copy(optimizing = false) }
            }
        }
    }

    fun navigate(stop: Stop, waze: Boolean = false) {
        viewModelScope.launch {
            val ok = if (waze) MapsLauncher.navigateWaze(appContext, stop) else MapsLauncher.navigate(appContext, stop)
            if (ok) repo.setNavigating(stop.id) else say("No navigation app found. Install Google Maps.")
        }
    }

    fun navigateNext(waze: Boolean = false) {
        val next = state.value.pending.firstOrNull() ?: return say("No stops left")
        navigate(next, waze)
    }

    fun previewChunks(): List<MapsLauncher.PreviewChunk> = MapsLauncher.previewChunks(state.value.pending)

    fun openPreview(chunk: MapsLauncher.PreviewChunk) {
        if (!MapsLauncher.open(appContext, chunk.uri)) say("No maps app found")
    }

    fun call(stop: Stop) {
        val phone = stop.phone ?: return
        if (!MapsLauncher.dial(appContext, phone)) say("No phone app found")
    }

    fun textOnMyWay(stop: Stop) {
        val phone = stop.phone ?: return
        if (!MapsLauncher.textOnMyWay(appContext, phone)) say("No messaging app found")
    }

    fun complete(stop: Stop, signaturePath: String? = null) {
        viewModelScope.launch {
            repo.complete(stop.id, container.location.lastKnown(), signaturePath)
            local.update { if (it.arrivalId == stop.id) it.copy(arrivalId = null) else it }
            say("Delivered ${stop.number()}", "UNDO", UiAction.Undo(stop.id))
        }
    }

    fun fail(stop: Stop, reason: FailReason, otherText: String?) {
        viewModelScope.launch {
            repo.fail(stop.id, reason, otherText, container.location.lastKnown())
            local.update { if (it.arrivalId == stop.id) it.copy(arrivalId = null) else it }
            say("Failed ${stop.number()}: ${reason.label}", "UNDO", UiAction.Undo(stop.id))
        }
    }

    fun undo(stopId: String) {
        viewModelScope.launch {
            val stop = repo.stop(stopId) ?: return@launch
            repo.undo(stopId, container.location.lastKnown())
            // Offer, don't force, a re-optimize.
            say("Restored ${stop.number()} to the route", "RE-OPTIMIZE", UiAction.Reoptimize)
        }
    }

    fun retry(stopId: String) {
        viewModelScope.launch {
            repo.retry(stopId)
            say("Moved back to the end of the route")
        }
    }

    fun delete(stop: Stop) {
        viewModelScope.launch {
            repo.delete(stop.id)
            say("Deleted ${stop.number()}")
        }
    }

    fun setPin(stop: Stop, pin: Pin) {
        viewModelScope.launch {
            repo.setPin(stop.id, pin)?.let { say(it) }
        }
    }

    /** Signature / fridge toggles from the stop detail sheet. */
    fun setFlags(stop: Stop, signature: Boolean, fridge: Boolean) {
        viewModelScope.launch {
            val current = repo.stop(stop.id) ?: return@launch
            repo.save(current.copy(requiresSignature = signature, refrigerated = fridge))
        }
    }

    fun setEmergency(stop: Stop, emergency: Boolean) {
        viewModelScope.launch {
            val error = repo.setPriority(stop.id, if (emergency) Priority.EMERGENCY else Priority.NORMAL)
            if (error != null) say(error)
        }
    }

    /** Commits a manual drag-to-reorder. */
    fun reorder(orderedIds: List<String>) {
        viewModelScope.launch { repo.reorder(orderedIds) }
    }

    fun dismissEmergencyAlert() {
        viewModelScope.launch { repo.dismissEmergencyAlert() }
    }

    /** Called when the app comes back to the foreground: ask about the stop we navigated to. */
    fun onResume() {
        viewModelScope.launch {
            val id = repo.meta().navigatingStopId ?: return@launch
            val stop = repo.stop(id)
            if (stop?.status == StopStatus.PENDING) local.update { it.copy(arrivalId = id) }
        }
    }

    /** Address at a long-pressed map point, for "Add stop here". */
    suspend fun addressAt(point: LatLng): AddressGeocoder.Candidate? = container.geocoder.reverse(point)

    fun hasLocationPermission(): Boolean = container.location.hasPermission()

    suspend fun myLocation(): LatLng? = container.location.current()

    fun dismissArrival() {
        local.update { it.copy(arrivalId = null) }
    }

    fun refresh(silent: Boolean = false) {
        if (local.value.syncing || !container.settings.current.botConfigured) {
            if (!silent && !container.settings.current.botConfigured) say("Discord server isn't set up. See Settings.")
            return
        }
        viewModelScope.launch {
            local.update { it.copy(syncing = true) }
            try {
                val r = container.sync.sync()
                when {
                    r.error != null -> if (!silent) say("Sync failed: ${r.error}")
                    r.emergencies > 0 -> say("🚨 ${r.emergencies} emergency stop(s) added from Discord", "RE-OPTIMIZE", UiAction.Reoptimize)
                    r.imported > 0 -> say("${r.imported} new stop(s) from Discord", "OPTIMIZE", UiAction.Reoptimize)
                    !silent -> say("Up to date")
                }
            } finally {
                local.update { it.copy(syncing = false) }
            }
        }
    }
}

/** Straight-line drive time through [points] from [origin]. */
private fun estimateSeconds(origin: LatLng, points: List<LatLng>): Long {
    var prev = origin
    return points.sumOf { p -> Geo.estimateLeg(prev, p).durationSeconds.also { prev = p } }
}
