package com.pharmaroute.route

import kotlin.random.Random

/** Edmonton-area test points. */
object TestData {
    val origin = LatLng(53.5461, -113.4938)
    val pharmacy = LatLng(53.5232, -113.5263)

    fun randomStops(count: Int, seed: Int, prefix: String = "s"): List<RouteStop> {
        val rnd = Random(seed)
        return List(count) { i ->
            RouteStop(
                id = "$prefix$i",
                location = LatLng(53.40 + rnd.nextDouble() * 0.25, -113.70 + rnd.nextDouble() * 0.45),
            )
        }
    }

    fun fixture(name: String): String =
        requireNotNull(javaClass.getResource("/fixtures/$name")) { "missing fixture $name" }.readText()
}

/**
 * Fake Routes API: records each request and returns the intermediates in nearest-neighbour order,
 * with straight-line legs. No network.
 */
class FakeRoutesClient(private val failWith: Exception? = null) : RoutesClient {
    val requests = mutableListOf<Triple<LatLng, LatLng, List<LatLng>>>()

    override suspend fun computeRoute(
        origin: LatLng,
        destination: LatLng,
        intermediates: List<LatLng>,
        optimize: Boolean,
    ): ComputeRouteResult {
        failWith?.let { throw it }
        require(intermediates.size <= RoutesJson.MAX_INTERMEDIATES) { "too many intermediates: ${intermediates.size}" }
        requests += Triple(origin, destination, intermediates)
        val remaining = intermediates.indices.toMutableList()
        val order = mutableListOf<Int>()
        var cur = origin
        while (remaining.isNotEmpty()) {
            val next = remaining.minBy { Geo.haversineMeters(cur, intermediates[it]) }
            remaining.remove(next)
            order += next
            cur = intermediates[next]
        }
        val points = order.map { intermediates[it] } + destination
        var prev = origin
        val legs = points.map { p -> Geo.estimateLeg(prev, p).also { prev = p } }
        return ComputeRouteResult(order, legs.sumOf { it.distanceMeters }, legs.sumOf { it.durationSeconds }, legs)
    }
}
