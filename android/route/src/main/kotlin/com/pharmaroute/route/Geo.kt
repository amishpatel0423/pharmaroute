package com.pharmaroute.route

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

object Geo {
    private const val EARTH_RADIUS_M = 6_371_008.8

    /** Straight roads are rare: scale straight-line distance to approximate driving distance. */
    const val ROAD_FACTOR = 1.3

    /** Average urban driving speed used for offline estimates, in metres per second (about 40 km/h). */
    const val AVG_SPEED_MPS = 40_000.0 / 3600.0

    fun haversineMeters(a: LatLng, b: LatLng): Double {
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLng = Math.toRadians(b.lng - a.lng)
        val h = sin(dLat / 2).let { it * it } +
            cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLng / 2).let { it * it }
        return 2 * EARTH_RADIUS_M * atan2(sqrt(h), sqrt(1 - h))
    }

    /** Angle of [p] around [origin], in radians, range (-PI, PI]. Uses an equirectangular projection. */
    fun bearing(origin: LatLng, p: LatLng): Double {
        val x = (p.lng - origin.lng) * cos(Math.toRadians(origin.lat))
        val y = p.lat - origin.lat
        return atan2(y, x)
    }

    /** Offline estimate for a drive between two points. */
    fun estimateLeg(a: LatLng, b: LatLng): Leg {
        val d = haversineMeters(a, b) * ROAD_FACTOR
        return Leg(d.roundToLong(), (d / AVG_SPEED_MPS).roundToLong())
    }

    fun centroid(points: List<LatLng>): LatLng =
        LatLng(points.sumOf { it.lat } / points.size, points.sumOf { it.lng } / points.size)
}
