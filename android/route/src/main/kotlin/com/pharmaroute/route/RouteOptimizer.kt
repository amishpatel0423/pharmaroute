package com.pharmaroute.route

import kotlinx.coroutines.CancellationException

/**
 * Builds the visiting order:
 *  1. EMERGENCY stops, optimized among themselves from the origin.
 *  2. The FIRST pinned stop.
 *  3. NORMAL stops, optimized.
 *  4. The LAST pinned stop, then the pharmacy if "Return to pharmacy" is on.
 *
 * Each segment is optimized separately and chained: the end of one segment is the origin of the next.
 * A stop that is both EMERGENCY and FIRST is visited first, before the other emergencies.
 * Stops without coordinates keep their group but go to the end of it (they cannot be routed).
 */
class RouteOptimizer(private val offline: SegmentSolver = OfflineSolver()) {

    /**
     * Optimizes with [online] (the Routes API) when given. On any error the whole route is
     * recomputed with the offline heuristic and the plan is marked offline.
     */
    suspend fun optimize(request: OptimizeRequest, online: SegmentSolver?): RoutePlan {
        if (online == null) return build(request, offline).copy(offline = true, fallbackReason = "No API key")
        return try {
            build(request, online).copy(offline = false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            build(request, offline).copy(offline = true, fallbackReason = e.message ?: e.javaClass.simpleName)
        }
    }

    private suspend fun build(request: OptimizeRequest, solver: SegmentSolver): RoutePlan {
        val stops = request.stops
        val first = stops.firstOrNull { it.pin == Pin.FIRST }
        // An emergency can never be LAST; if one slipped through, it is treated as an emergency.
        val last = stops.firstOrNull { it.pin == Pin.LAST && it.priority != Priority.EMERGENCY && it.id != first?.id }
        val emergencies = stops.filter { it.priority == Priority.EMERGENCY && it.id != first?.id }
        val normals = stops.filter { it.priority != Priority.EMERGENCY && it.id != first?.id && it.id != last?.id }

        val out = mutableListOf<PlannedStop>()
        var cur = request.origin

        /** Orders [group] from [cur], then appends [end] (if any). Returns the leg into the end point. */
        suspend fun run(group: List<RouteStop>, end: RouteStop?, endPoint: LatLng?): Leg? {
            val located = group.filter { it.location != null }
            val unlocated = group.filter { it.location == null }
            val target = end?.location ?: endPoint
            var endLeg: Leg? = null
            if (located.isNotEmpty() || target != null) {
                val r = solver.solve(cur, located, target)
                r.order.forEachIndexed { i, s -> out += PlannedStop(s.id, r.legs[i]) }
                endLeg = r.endLeg
                cur = target ?: r.order.lastOrNull()?.location ?: cur
            }
            unlocated.forEach { out += PlannedStop(it.id, null) }
            if (end != null) out += PlannedStop(end.id, if (end.location != null) endLeg else null)
            return endLeg
        }

        if (first != null && first.priority == Priority.EMERGENCY) {
            run(emptyList(), first, null)
            run(emergencies, null, null)
        } else {
            run(emergencies, first, null)
        }

        val pharmacy = if (request.returnToPharmacy) request.pharmacy else null
        val returnLeg = if (last != null) {
            run(normals, last, null)
            if (pharmacy != null) run(emptyList(), null, pharmacy) else null
        } else {
            run(normals, null, pharmacy)
        }

        check(out.map { it.id }.toSet().size == stops.size && out.size == stops.size) {
            "optimizer lost or duplicated stops"
        }
        return RoutePlan(out, returnLeg, offline = false)
    }
}
