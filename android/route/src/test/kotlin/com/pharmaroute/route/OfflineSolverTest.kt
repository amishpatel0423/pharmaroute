package com.pharmaroute.route

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineSolverTest {
    private val solver = OfflineSolver()

    private fun length(origin: LatLng, order: List<RouteStop>, end: LatLng?): Double {
        var total = 0.0
        var prev = origin
        for (s in order) {
            total += Geo.haversineMeters(prev, s.location!!)
            prev = s.location
        }
        if (end != null) total += Geo.haversineMeters(prev, end)
        return total
    }

    @Test fun beatsOrEqualsNaiveOrderOnRandomSets() {
        repeat(200) { seed ->
            val stops = TestData.randomStops(2 + seed % 30, seed)
            for (end in listOf(null, TestData.pharmacy)) {
                val r = solver.solveNow(TestData.origin, stops, end)
                val naive = length(TestData.origin, stops, end)
                val optimized = length(TestData.origin, r.order, end)
                assertTrue("seed $seed: $optimized > $naive", optimized <= naive + 1e-6)
                assertEquals(stops.toSet(), r.order.toSet())
            }
        }
    }

    @Test fun clearlyImprovesAShuffledLine() {
        // Points on a line, given in a zig-zag order: the optimum is to walk the line.
        val pts = (1..10).map { LatLng(53.5, -113.5 + it * 0.01) }
        val zigzag = listOf(0, 9, 1, 8, 2, 7, 3, 6, 4, 5).map { RouteStop("p$it", pts[it]) }
        val origin = LatLng(53.5, -113.5)
        val r = solver.solveNow(origin, zigzag, null)
        assertEquals((0..9).map { "p$it" }, r.order.map { it.id })
    }

    @Test fun legsAlignWithOrderAndEndLeg() {
        val stops = TestData.randomStops(6, 4)
        val r = solver.solveNow(TestData.origin, stops, TestData.pharmacy)
        assertEquals(6, r.legs.size)
        assertTrue(r.endLeg!!.distanceMeters > 0)
        assertTrue(r.legs.all { it.durationSeconds > 0 })
    }
}
