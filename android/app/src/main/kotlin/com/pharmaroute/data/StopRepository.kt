package com.pharmaroute.data

import androidx.room.withTransaction
import com.pharmaroute.map.RouteGeometryLogic
import com.pharmaroute.route.LatLng
import com.pharmaroute.route.Pin
import com.pharmaroute.route.PinRules
import com.pharmaroute.route.Priority
import com.pharmaroute.route.RoutePlan
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

enum class FailReason(val code: String, val label: String) {
    NO_ANSWER("no_answer", "No answer"),
    WRONG_ADDRESS("wrong_address", "Wrong address"),
    REFUSED("refused", "Refused"),
    NEEDS_ID("needs_id", "Needs ID"),
    OTHER("other", "Other"),
}

/** What the app sends to the Discord bot. Label and counts only: no names, addresses or notes. */
@Serializable
data class BotEventPayload(
    val stopId: String,
    val type: String,
    val at: Long,
    val label: String,
    val reason: String? = null,
    val progress: BotProgress,
)

@Serializable
data class BotProgress(val delivered: Int, val failed: Int, val remaining: Int, val etaSeconds: Long? = null)

class StopRepository(
    private val db: AppDatabase,
    private val settings: SettingsStore,
    private val signatureDir: File,
    /** Called after an event is queued for the bot, to schedule delivery. */
    private val onOutboxQueued: () -> Unit,
) {
    private val dao = db.stopDao()
    private val json = Json { encodeDefaults = false }

    val stops: Flow<List<Stop>> = dao.observeStops()
    val events: Flow<List<StopEvent>> = dao.observeEvents()
    val meta: Flow<RouteMeta> = dao.observeMeta().map { it ?: RouteMeta() }
    val outboxCount: Flow<Int> = dao.observeOutboxCount()
    val geometry: Flow<List<RouteGeometry>> = dao.observeGeometry()

    suspend fun stop(id: String) = dao.stop(id)
    suspend fun allStops() = dao.stops()
    suspend fun allEvents() = dao.events()
    suspend fun meta(): RouteMeta = dao.meta() ?: RouteMeta()
    private suspend fun updateMeta(transform: (RouteMeta) -> RouteMeta) = dao.upsertMeta(transform(meta()))

    data class SaveResult(val error: String? = null, val emergencyMidRoute: Boolean = false)

    /** Adds or updates a stop, enforcing the one-FIRST / one-LAST and no-emergency-LAST rules. */
    suspend fun save(stop: Stop): SaveResult = db.withTransaction {
        val all = dao.stops()
        val existing = all.firstOrNull { it.id == stop.id }
        val rule = PinRules.save(all.map { it.pinState() }, stop.pinState())
        if (rule is PinRules.Result.Rejected) return@withTransaction SaveResult(rule.message)
        applyPins((rule as PinRules.Result.Ok).pins, all)

        val toSave = if (existing == null) stop.copy(sequence = (dao.maxSequence() ?: 0) + 1) else stop
        dao.upsert(toSave)

        val m = meta()
        val routeStarted = m.lastOptimizedAt != null || all.any { it.status != StopStatus.PENDING }
        val newEmergency = stop.priority == Priority.EMERGENCY && existing?.priority != Priority.EMERGENCY
        val alert = newEmergency && routeStarted && stop.status == StopStatus.PENDING
        dao.upsertMeta(m.copy(dirty = true, emergencyAlert = m.emergencyAlert || alert))
        if (existing == null) record(toSave, EventTypes.ADDED, null)
        SaveResult(emergencyMidRoute = alert)
    }

    suspend fun setPin(id: String, pin: Pin): String? = db.withTransaction {
        val all = dao.stops()
        when (val r = PinRules.setPin(all.map { it.pinState() }, id, pin)) {
            is PinRules.Result.Rejected -> r.message
            is PinRules.Result.Ok -> {
                applyPins(r.pins, all)
                updateMeta { it.copy(dirty = true) }
                null
            }
        }
    }

    suspend fun setPriority(id: String, priority: Priority): String? = db.withTransaction {
        val all = dao.stops()
        when (val r = PinRules.setPriority(all.map { it.pinState() }, id, priority)) {
            is PinRules.Result.Rejected -> r.message
            is PinRules.Result.Ok -> {
                val stop = all.first { it.id == id }
                dao.upsert(stop.copy(priority = priority))
                val m = meta()
                val alert = priority == Priority.EMERGENCY && stop.priority != Priority.EMERGENCY && m.lastOptimizedAt != null
                dao.upsertMeta(m.copy(dirty = true, emergencyAlert = m.emergencyAlert || alert))
                null
            }
        }
    }

    suspend fun delete(id: String) {
        val stop = dao.stop(id) ?: return
        db.withTransaction {
            dao.delete(id)
            updateMeta { it.copy(dirty = true, navigatingStopId = it.navigatingStopId.takeUnless { n -> n == id }) }
        }
        stop.signaturePath?.let { File(it).delete() }
        record(stop, EventTypes.DELETED, null)
    }

    suspend fun complete(id: String, at: LatLng?, signaturePath: String? = null) {
        val stop = dao.stop(id) ?: return
        val done = stop.copy(
            status = StopStatus.DELIVERED,
            completedAt = System.currentTimeMillis(),
            failReason = null,
            signaturePath = signaturePath ?: stop.signaturePath,
        )
        db.withTransaction {
            dao.upsert(done)
            updateMeta { it.copy(navigatingStopId = it.navigatingStopId.takeUnless { n -> n == id }) }
        }
        record(done, EventTypes.DELIVERED, at)
    }

    suspend fun fail(id: String, reason: FailReason, otherText: String?, at: LatLng?) {
        val stop = dao.stop(id) ?: return
        val text = if (reason == FailReason.OTHER && !otherText.isNullOrBlank()) "Other: ${otherText.trim()}" else reason.label
        val failed = stop.copy(status = StopStatus.FAILED, completedAt = System.currentTimeMillis(), failReason = text)
        db.withTransaction {
            dao.upsert(failed)
            updateMeta { it.copy(navigatingStopId = it.navigatingStopId.takeUnless { n -> n == id }) }
        }
        // Only the reason code goes to Discord; free text stays on the phone.
        record(failed, EventTypes.FAILED, at, reasonCode = reason.code)
    }

    /** Puts a delivered or failed stop back in the pending list at its previous position. */
    suspend fun undo(id: String, at: LatLng?) {
        val stop = dao.stop(id) ?: return
        if (stop.status == StopStatus.PENDING) return
        val restored = db.withTransaction {
            // Make room only if another pending stop took this slot (e.g. after a manual reorder).
            stop.sequence?.let { if (dao.pendingAt(it) > 0) dao.shiftPendingFrom(it) }
            val r = stop.copy(status = StopStatus.PENDING, completedAt = null, failReason = null, signaturePath = null)
            dao.upsert(r)
            r
        }
        stop.signaturePath?.let { File(it).delete() }
        record(restored, EventTypes.UNDO, at)
    }

    /** Failed stop goes back to the end of the pending list. */
    suspend fun retry(id: String) {
        val stop = dao.stop(id) ?: return
        db.withTransaction {
            dao.upsert(
                stop.copy(
                    status = StopStatus.PENDING, completedAt = null, failReason = null,
                    sequence = (dao.maxSequence() ?: 0) + 1,
                ),
            )
            updateMeta { it.copy(dirty = true) }
        }
        dao.insertEvent(StopEvent(stopId = id, type = "RETRY", at = System.currentTimeMillis(), lat = null, lng = null))
    }

    /** Applies an optimized plan to the pending stops. Completed stops keep their numbers. */
    suspend fun applyPlan(plan: RoutePlan, origin: LatLng) = db.withTransaction {
        val all = dao.stops().associateBy { it.id }
        val now = System.currentTimeMillis()
        // Keep the road geometry with the plan so the map can draw it offline and on reopen.
        val locations = all.values.filter { it.hasLocation }.associate { it.id to LatLng(it.lat!!, it.lng!!) }
        dao.clearGeometry()
        dao.insertGeometry(RouteGeometryLogic.rowsFromPlan(plan, origin, locations, routeId = now))
        val base = all.values.count { it.status != StopStatus.PENDING }
        val updated = plan.stops.mapIndexedNotNull { i, p ->
            all[p.id]?.takeIf { it.status == StopStatus.PENDING }?.copy(
                sequence = base + i + 1,
                legDistanceMeters = p.leg?.distanceMeters,
                legDurationSeconds = p.leg?.durationSeconds,
            )
        }
        dao.upsertAll(updated)
        updateMeta {
            it.copy(
                lastOptimizedAt = now,
                offline = plan.offline,
                offlineReason = plan.fallbackReason,
                manuallyOrdered = false,
                dirty = false,
                emergencyAlert = false,
                returnLegMeters = plan.returnLeg?.distanceMeters,
                returnLegSeconds = plan.returnLeg?.durationSeconds,
            )
        }
    }

    /** Manual drag-to-reorder override. [orderedPendingIds] is the full new pending order. */
    suspend fun reorder(orderedPendingIds: List<String>) = db.withTransaction {
        val all = dao.stops().associateBy { it.id }
        val base = all.values.count { it.status != StopStatus.PENDING }
        dao.upsertAll(orderedPendingIds.mapIndexedNotNull { i, id -> all[id]?.copy(sequence = base + i + 1) })
        updateMeta { it.copy(manuallyOrdered = true) }
    }

    suspend fun setNavigating(id: String?) = updateMeta { it.copy(navigatingStopId = id) }

    suspend fun dismissEmergencyAlert() = updateMeta { it.copy(emergencyAlert = false) }

    suspend fun recordSync(error: String?) =
        updateMeta { it.copy(lastSyncAt = if (error == null) System.currentTimeMillis() else it.lastSyncAt, lastSyncError = error) }

    /** Wipes stops, events, queued Discord events and signatures. Settings are kept. */
    /** Past days, newest first. */
    val history: Flow<List<DeliveryRecord>> = dao.observeHistory()

    suspend fun historyList(): List<DeliveryRecord> = dao.history()

    /** Adds records from a backup; ones already here are left alone. */
    suspend fun addHistory(rows: List<DeliveryRecord>) = dao.insertHistory(rows)

    /** Wipes the day, keeping delivered and failed stops in the history first. */
    suspend fun clearDay() {
        db.withTransaction {
            dao.insertHistory(HistoryArchive.records(dao.stops()))
            dao.clearStops()
            dao.clearEvents()
            dao.clearOutbox()
            dao.clearGeometry()
            dao.upsertMeta(RouteMeta())
        }
        signatureDir.deleteRecursively()
    }

    // --- Discord outbox ---

    suspend fun outbox() = dao.outbox()
    suspend fun dequeue(id: Long) = dao.dequeue(id)
    suspend fun markAttempt(id: Long) = dao.markAttempt(id)

    suspend fun progress(): BotProgress {
        val all = dao.stops()
        val pending = all.filter { it.status == StopStatus.PENDING }
        val eta = pending.sumOf { it.legDurationSeconds ?: 0 }.takeIf { pending.isNotEmpty() && it > 0 }
        return BotProgress(
            delivered = all.count { it.status == StopStatus.DELIVERED },
            failed = all.count { it.status == StopStatus.FAILED },
            remaining = pending.size,
            etaSeconds = eta,
        )
    }

    private suspend fun record(stop: Stop, type: String, at: LatLng?, reasonCode: String? = null) {
        val now = System.currentTimeMillis()
        dao.insertEvent(StopEvent(stopId = stop.id, type = type, at = now, lat = at?.lat, lng = at?.lng))
        if (!settings.current.botConfigured) return
        val payload = BotEventPayload(
            stopId = stop.id,
            type = type,
            at = now,
            label = stop.publicLabel(),
            reason = reasonCode,
            progress = progress(),
        )
        dao.enqueue(OutboxEvent(payloadJson = json.encodeToString(BotEventPayload.serializer(), payload)))
        onOutboxQueued()
    }

    private suspend fun applyPins(pins: Map<String, Pin>, all: List<Stop>) {
        val byId = all.associateBy { it.id }
        pins.forEach { (id, pin) -> byId[id]?.let { dao.upsert(it.copy(pin = pin)) } }
    }

    private fun Stop.pinState() = PinRules.PinState(id, pin, priority)
}
