package com.pharmaroute.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.pharmaroute.route.Pin
import com.pharmaroute.route.Priority
import java.util.UUID

enum class StopStatus { PENDING, DELIVERED, FAILED }

object Sources {
    const val APP = "app"
    const val DISCORD = "discord"
}

@Entity(tableName = "stops")
data class Stop(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val address: String,
    val lat: Double? = null,
    val lng: Double? = null,
    /** Short label only, e.g. "Bag 14" or initials. Never a patient name: labels are sent to Discord. */
    val label: String? = null,
    val phone: String? = null,
    /** Gate code, buzz number, "leave with concierge". */
    val notes: String? = null,
    val priority: Priority = Priority.NORMAL,
    val pin: Pin = Pin.NONE,
    val requiresSignature: Boolean = false,
    val refrigerated: Boolean = false,
    /** Cash or copay to collect, in cents. */
    val codAmountCents: Long? = null,
    val status: StopStatus = StopStatus.PENDING,
    val failReason: String? = null,
    val completedAt: Long? = null,
    /** Position in the route. Kept after completion so Undo can restore the same position. */
    val sequence: Int? = null,
    val source: String = Sources.APP,
    val createdAt: Long = System.currentTimeMillis(),
    /** Drive into this stop from the previous one, from the last optimization. */
    val legDistanceMeters: Long? = null,
    val legDurationSeconds: Long? = null,
    val signaturePath: String? = null,
) {
    val hasLocation: Boolean get() = lat != null && lng != null

    /** What we may show outside the app (Discord): the label, or the stop number. Never the address. */
    fun publicLabel(): String = label?.takeIf { it.isNotBlank() } ?: "Stop #${sequence ?: "?"}"
}

object EventTypes {
    const val DELIVERED = "DELIVERED"
    const val FAILED = "FAILED"
    const val UNDO = "UNDO"
    const val ADDED = "ADDED"
    const val DELETED = "DELETED"
}

/** Audit trail; also the source of the day summary. */
@Entity(tableName = "stop_events", indices = [Index("stopId")])
data class StopEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val stopId: String,
    val type: String,
    val at: Long,
    val lat: Double?,
    val lng: Double?,
)

/** Events waiting to be sent to the Discord bot. Survives restarts and dead zones. */
@Entity(tableName = "outbox")
data class OutboxEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val payloadJson: String,
    val createdAt: Long = System.currentTimeMillis(),
    val attempts: Int = 0,
)

/** Single-row state for the current route. */
@Entity(tableName = "route_meta")
data class RouteMeta(
    @PrimaryKey val id: Int = 0,
    val lastOptimizedAt: Long? = null,
    /** The last plan used the straight-line heuristic. */
    val offline: Boolean = false,
    val offlineReason: String? = null,
    /** The driver reordered by hand since the last Optimize. */
    val manuallyOrdered: Boolean = false,
    /** Stops were added or pins changed since the last Optimize. */
    val dirty: Boolean = false,
    val returnLegMeters: Long? = null,
    val returnLegSeconds: Long? = null,
    /** Stop the driver was sent to in Google Maps; used for the "Arrived?" prompt. */
    val navigatingStopId: String? = null,
    /** An emergency stop arrived mid-route and the driver has not re-optimized yet. */
    val emergencyAlert: Boolean = false,
    val lastSyncAt: Long? = null,
    val lastSyncError: String? = null,
)

/**
 * Road geometry of the last optimized route, one row per drive. Saved with the plan so the map
 * draws instantly on reopen and offline. [routeId] is the optimization time; [segmentIndex] 0 is
 * the drive from the start point to the first stop. [toStopId] is null for the return leg to the
 * pharmacy. [polyline] is null when the plan was a straight-line estimate.
 */
@Entity(tableName = "route_geometry", primaryKeys = ["routeId", "segmentIndex"])
data class RouteGeometry(
    val routeId: Long,
    val segmentIndex: Int,
    val toStopId: String?,
    val polyline: String?,
    val distanceMeters: Long?,
    val durationSec: Long?,
    val fromLat: Double?,
    val fromLng: Double?,
)

/**
 * One finished stop from a past day. "Clear day" moves delivered and failed stops here, so the
 * driver keeps their history (and it can be backed up to Google Drive). Signatures are not kept.
 */
@Entity(tableName = "delivery_history", indices = [Index("day")])
data class DeliveryRecord(
    /** The stop's id: unique, so restoring a backup twice never duplicates a record. */
    @PrimaryKey val id: String,
    /** Local date the stop was completed, yyyy-MM-dd. */
    val day: String,
    val address: String,
    val label: String? = null,
    val status: StopStatus,
    val failReason: String? = null,
    val completedAt: Long,
    val codAmountCents: Long? = null,
    val distanceMeters: Long? = null,
    val source: String = Sources.APP,
)
