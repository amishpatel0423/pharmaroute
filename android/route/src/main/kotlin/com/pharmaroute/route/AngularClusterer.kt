package com.pharmaroute.route

import kotlin.math.ceil
import kotlin.math.PI

/**
 * Splits a large set of stops into geographic groups of at most [maxSize] by sorting them by angle
 * around the origin (a "sweep"). The sweep starts at the widest empty angular gap so that no group
 * straddles two sides of the origin. Groups are returned in sweep order, so neighbouring groups are
 * neighbouring sectors. Sizes are balanced (they differ by at most one).
 */
object AngularClusterer {
    fun split(origin: LatLng, stops: List<RouteStop>, maxSize: Int): List<List<RouteStop>> {
        require(maxSize > 0)
        if (stops.size <= maxSize) return listOf(stops)
        val sorted = stops.sortedBy { Geo.bearing(origin, it.location!!) }
        val angles = sorted.map { Geo.bearing(origin, it.location!!) }

        // Find the widest gap between consecutive angles (including the wrap-around) and start after it.
        var startIdx = 0
        var widest = -1.0
        for (i in sorted.indices) {
            val next = if (i == sorted.lastIndex) angles[0] + 2 * PI else angles[i + 1]
            val gap = next - angles[i]
            if (gap > widest) {
                widest = gap
                startIdx = (i + 1) % sorted.size
            }
        }
        val sweep = sorted.drop(startIdx) + sorted.take(startIdx)

        val groups = ceil(sweep.size / maxSize.toDouble()).toInt()
        val base = sweep.size / groups
        val extra = sweep.size % groups
        val out = ArrayList<List<RouteStop>>(groups)
        var idx = 0
        for (g in 0 until groups) {
            val size = base + if (g < extra) 1 else 0
            out += sweep.subList(idx, idx + size)
            idx += size
        }
        return out
    }
}
