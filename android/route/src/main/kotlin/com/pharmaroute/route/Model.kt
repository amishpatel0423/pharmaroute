package com.pharmaroute.route

enum class Priority { NORMAL, EMERGENCY }

enum class Pin { NONE, FIRST, LAST }

data class LatLng(val lat: Double, val lng: Double)

/** A stop as the optimizer sees it. [location] is null when the address could not be geocoded. */
data class RouteStop(
    val id: String,
    val location: LatLng?,
    val priority: Priority = Priority.NORMAL,
    val pin: Pin = Pin.NONE,
)

/** One drive between two points. [polyline] is the encoded road geometry from the Routes API; null for straight-line estimates. */
data class Leg(val distanceMeters: Long, val durationSeconds: Long, val polyline: String? = null)

/** A stop in visiting order. [leg] is the drive *into* this stop; null when the stop has no coordinates. */
data class PlannedStop(val id: String, val leg: Leg?)

data class RoutePlan(
    val stops: List<PlannedStop>,
    /** Last stop back to the pharmacy, when "Return to pharmacy" is on. */
    val returnLeg: Leg?,
    /** True when the plan came from the straight-line heuristic instead of the Routes API. */
    val offline: Boolean,
    /** Why the online optimizer was not used (no key, network error, API error). */
    val fallbackReason: String? = null,
) {
    val orderedIds: List<String> get() = stops.map { it.id }
    val totalDistanceMeters: Long get() = stops.sumOf { it.leg?.distanceMeters ?: 0 } + (returnLeg?.distanceMeters ?: 0)
    val totalDurationSeconds: Long get() = stops.sumOf { it.leg?.durationSeconds ?: 0 } + (returnLeg?.durationSeconds ?: 0)
}

data class OptimizeRequest(
    val origin: LatLng,
    val stops: List<RouteStop>,
    val pharmacy: LatLng? = null,
    val returnToPharmacy: Boolean = false,
)
