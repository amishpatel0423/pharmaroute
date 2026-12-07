package com.pharmaroute.map

import com.pharmaroute.data.RouteGeometry
import com.pharmaroute.data.Stop
import com.pharmaroute.data.StopStatus
import com.pharmaroute.route.LatLng
import com.pharmaroute.route.Pin
import com.pharmaroute.route.Priority
import com.pharmaroute.route.RoutePlan

/** How a stop's marker is drawn on the route map. */
enum class MarkerKind { NORMAL, EMERGENCY, PINNED, DELIVERED, FAILED }

/** Pure route-map logic, kept free of Android and Maps classes so it can be unit tested. */
object RouteGeometryLogic {

    fun markerKind(stop: Stop): MarkerKind = when {
        stop.status == StopStatus.DELIVERED -> MarkerKind.DELIVERED
        stop.status == StopStatus.FAILED -> MarkerKind.FAILED
        stop.priority == Priority.EMERGENCY -> MarkerKind.EMERGENCY
        stop.pin != Pin.NONE -> MarkerKind.PINNED
        else -> MarkerKind.NORMAL
    }

    /**
     * One row per drive in [plan], starting at [origin]. Stops without coordinates are skipped (they
     * are not on the map). The return leg to the pharmacy, if any, has a null [RouteGeometry.toStopId].
     */
    fun rowsFromPlan(plan: RoutePlan, origin: LatLng, locations: Map<String, LatLng>, routeId: Long): List<RouteGeometry> {
        val rows = mutableListOf<RouteGeometry>()
        var from = origin
        for (p in plan.stops) {
            val to = locations[p.id] ?: continue
            rows += RouteGeometry(
                routeId = routeId,
                segmentIndex = rows.size,
                toStopId = p.id,
                polyline = p.leg?.polyline,
                distanceMeters = p.leg?.distanceMeters,
                durationSec = p.leg?.durationSeconds,
                fromLat = from.lat,
                fromLng = from.lng,
            )
            from = to
        }
        plan.returnLeg?.let { leg ->
            rows += RouteGeometry(routeId, rows.size, null, leg.polyline, leg.distanceMeters, leg.durationSeconds, from.lat, from.lng)
        }
        return rows
    }

    /** Stop order the stored line was drawn for. */
    fun plannedOrder(rows: List<RouteGeometry>): List<String> = rows.mapNotNull { it.toStopId }

    /**
     * The order the driver is actually following: stops already done (in the order they were done),
     * then the pending stops by number. Only stops on the map count.
     */
    fun actualOrder(stops: List<Stop>, planned: Set<String>): List<String> {
        val done = stops.filter { it.status != StopStatus.PENDING && it.id in planned }.sortedBy { it.completedAt ?: 0L }
        val pending = stops.filter { it.status == StopStatus.PENDING && it.hasLocation }
            .sortedWith(compareBy<Stop, Int?>(nullsLast()) { it.sequence }.thenBy { it.createdAt })
        return (done + pending).map { it.id }
    }

    /**
     * True when the stored line no longer matches the route: a manual reorder, an added or deleted
     * stop, a stop done out of order, or an undo that puts the driver back behind a stop already done.
     */
    fun routeChanged(rows: List<RouteGeometry>, stops: List<Stop>): Boolean {
        if (rows.isEmpty()) return false
        val planned = plannedOrder(rows)
        return planned != actualOrder(stops, planned.toSet())
    }

    /** A drive is done (drawn grey) once the stop it leads to is delivered or failed. */
    fun segmentDone(row: RouteGeometry, stopsById: Map<String, Stop>): Boolean =
        row.toStopId?.let { stopsById[it]?.status != StopStatus.PENDING } ?: false

    /** Minutes saved by a new order compared with the old one; null unless it is at least a minute faster. */
    fun minutesSaved(oldSeconds: Long, newSeconds: Long): Int? {
        val saved = (oldSeconds - newSeconds) / 60
        return saved.toInt().takeIf { it >= 1 }
    }
}
