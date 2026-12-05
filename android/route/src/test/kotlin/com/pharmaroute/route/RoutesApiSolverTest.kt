package com.pharmaroute.route

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutesApiSolverTest {

    @Test fun moreThan25StopsSplitsIntoRequestsOfAtMost25() = runTest {
        for (count in listOf(26, 30, 51, 60, 120)) {
            val stops = TestData.randomStops(count, seed = count)
            val client = FakeRoutesClient()
            val r = RoutesApiSolver(client).solve(TestData.origin, stops, fixedEnd = null)
            assertEquals(stops.map { it.id }.toSet(), r.order.map { it.id }.toSet())
            assertEquals(count, r.order.size)
            assertEquals(count, r.legs.size)
            assertTrue(client.requests.all { it.third.size <= 25 })
            // Open end: one stop is the destination, so 26 stops still fit in one request (25 intermediates).
            if (count > 26) assertTrue("expected several requests for $count stops", client.requests.size >= 2)
            else assertEquals(1, client.requests.size)
            // Requests are chained: each starts where the previous one ended.
            client.requests.zipWithNext().forEach { (a, b) -> assertEquals(a.second, b.first) }
        }
    }

    @Test fun twentyFiveStopsWithFixedEndIsOneRequest() = runTest {
        val client = FakeRoutesClient()
        val r = RoutesApiSolver(client).solve(TestData.origin, TestData.randomStops(25, 2), TestData.pharmacy)
        assertEquals(1, client.requests.size)
        assertEquals(25, r.order.size)
        assertTrue(r.endLeg != null)
    }

    @Test fun openEndUsesFarthestStopAsDestination() = runTest {
        val stops = TestData.randomStops(10, seed = 11)
        val farthest = stops.maxBy { Geo.haversineMeters(TestData.origin, it.location!!) }
        val client = FakeRoutesClient()
        val r = RoutesApiSolver(client).solve(TestData.origin, stops, null)
        assertEquals(farthest.location, client.requests.single().second)
        assertEquals(farthest.id, r.order.last().id)
        assertEquals(null, r.endLeg)
    }

    @Test fun clustererProducesBalancedGroups() {
        val stops = TestData.randomStops(60, seed = 5)
        val groups = AngularClusterer.split(TestData.origin, stops, 25)
        assertEquals(3, groups.size)
        assertTrue(groups.all { it.size in 20..20 })
        assertEquals(stops.toSet(), groups.flatten().toSet())
        assertEquals(listOf(stops), AngularClusterer.split(TestData.origin, stops, 60))
        val g = AngularClusterer.split(TestData.origin, TestData.randomStops(26, 1), 25)
        assertEquals(listOf(13, 13), g.map { it.size })
    }
}
