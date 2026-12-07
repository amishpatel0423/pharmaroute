package com.pharmaroute.route

/**
 * Orders a segment with the Google Routes API (optimizeWaypointOrder).
 *
 * - No fixed end: the stop farthest (straight line) from the origin becomes the destination and the
 *   rest are optimized as intermediates. A route that ends far away tends to sweep outward without
 *   doubling back, which is a good default for a delivery run with no required end point.
 * - More than [maxIntermediates] stops: they are split into angular clusters around the origin
 *   ([AngularClusterer]) and each cluster is optimized with its own request, chained in sweep order.
 *   Each cluster except the last ends at its stop nearest to the next cluster's centre.
 */
class RoutesApiSolver(
    private val client: RoutesClient,
    private val maxIntermediates: Int = RoutesJson.MAX_INTERMEDIATES,
) : SegmentSolver {

    override suspend fun solve(origin: LatLng, stops: List<RouteStop>, fixedEnd: LatLng?): SegmentResult {
        if (stops.isEmpty()) {
            if (fixedEnd == null) return SegmentResult(emptyList(), emptyList(), null)
            val r = client.computeRoute(origin, fixedEnd, emptyList(), optimize = false)
            return SegmentResult(emptyList(), emptyList(), Leg(r.distanceMeters, r.durationSeconds, r.legs.firstOrNull()?.polyline ?: r.polyline))
        }

        val destStop: RouteStop? = if (fixedEnd == null) stops.maxBy { Geo.haversineMeters(origin, it.location!!) } else null
        val intermediates = if (destStop != null) stops - destStop else stops
        val destination = fixedEnd ?: destStop!!.location!!

        val order = mutableListOf<RouteStop>()
        val legs = mutableListOf<Leg>()
        var cur = origin

        val chunks = if (intermediates.size <= maxIntermediates) {
            listOf(intermediates)
        } else {
            AngularClusterer.split(origin, intermediates, maxIntermediates)
        }

        for ((i, chunk) in chunks.withIndex()) {
            val isLast = i == chunks.lastIndex
            if (!isLast) {
                // End this chunk at the stop nearest the next chunk, then continue from there.
                val nextCentre = Geo.centroid(chunks[i + 1].map { it.location!! })
                val exit = chunk.minBy { Geo.haversineMeters(it.location!!, nextCentre) }
                val inner = chunk - exit
                val r = client.computeRoute(cur, exit.location!!, inner.map { it.location!! }, optimize = true)
                val ordered = r.optimizedIndex.map { inner[it] } + exit
                order += ordered
                legs += legsFor(r, cur, ordered.map { it.location!! })
                cur = exit.location!!
            } else {
                if (chunk.isEmpty() && destStop == null && fixedEnd != null) {
                    val r = client.computeRoute(cur, destination, emptyList(), optimize = false)
                    return SegmentResult(order, legs, Leg(r.distanceMeters, r.durationSeconds, r.legs.firstOrNull()?.polyline ?: r.polyline))
                }
                val r = client.computeRoute(cur, destination, chunk.map { it.location!! }, optimize = true)
                val ordered = r.optimizedIndex.map { chunk[it] }
                val points = ordered.map { it.location!! } + destination
                val all = legsFor(r, cur, points)
                order += ordered
                legs += all.dropLast(1)
                return if (destStop != null) {
                    order += destStop
                    legs += all.last()
                    SegmentResult(order, legs, null)
                } else {
                    SegmentResult(order, legs, all.last())
                }
            }
        }
        error("unreachable")
    }

    /**
     * Legs from the API, one per hop (origin -> p0 -> p1 ... -> last). If the API omitted legs, fall back
     * to straight-line estimates scaled so their sum matches the route totals.
     */
    private fun legsFor(r: ComputeRouteResult, origin: LatLng, points: List<LatLng>): List<Leg> {
        if (r.legs.size == points.size) return r.legs
        val estimates = mutableListOf<Leg>()
        var prev = origin
        for (p in points) {
            estimates += Geo.estimateLeg(prev, p)
            prev = p
        }
        val estDist = estimates.sumOf { it.distanceMeters }.coerceAtLeast(1)
        val estDur = estimates.sumOf { it.durationSeconds }.coerceAtLeast(1)
        return estimates.map {
            Leg(
                if (r.distanceMeters > 0) r.distanceMeters * it.distanceMeters / estDist else it.distanceMeters,
                if (r.durationSeconds > 0) r.durationSeconds * it.durationSeconds / estDur else it.durationSeconds,
            )
        }
    }
}
