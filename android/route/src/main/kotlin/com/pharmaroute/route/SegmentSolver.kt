package com.pharmaroute.route

/**
 * Result of ordering one segment.
 * [legs] has one entry per stop in [order]: the drive into that stop.
 * [endLeg] is the drive from the last stop (or the origin, when there are no stops) to the fixed end, if any.
 */
data class SegmentResult(val order: List<RouteStop>, val legs: List<Leg>, val endLeg: Leg?) {
    init {
        require(order.size == legs.size) { "legs must align with order" }
    }
}

interface SegmentSolver {
    /**
     * Orders [stops] (all with a location) for a drive starting at [origin].
     * When [fixedEnd] is set the route must finish there; otherwise the end is free.
     */
    suspend fun solve(origin: LatLng, stops: List<RouteStop>, fixedEnd: LatLng?): SegmentResult
}
