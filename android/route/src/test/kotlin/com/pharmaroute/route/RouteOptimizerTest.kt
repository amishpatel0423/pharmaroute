package com.pharmaroute.route

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteOptimizerTest {
    private val optimizer = RouteOptimizer()

    /** Acceptance scenario: 15 stops, one FIRST, one LAST, two EMERGENCY. */
    private fun acceptanceStops(): List<RouteStop> {
        val base = TestData.randomStops(15, seed = 7)
        return base.mapIndexed { i, s ->
            when (i) {
                3 -> s.copy(pin = Pin.FIRST)
                9 -> s.copy(pin = Pin.LAST)
                5, 12 -> s.copy(priority = Priority.EMERGENCY)
                else -> s
            }
        }
    }

    private fun assertOrderRules(stops: List<RouteStop>, ids: List<String>) {
        val byId = stops.associateBy { it.id }
        val ordered = ids.map { byId.getValue(it) }
        val emergencyCount = stops.count { it.priority == Priority.EMERGENCY && it.pin != Pin.FIRST }
        val firstIsEmergency = stops.any { it.pin == Pin.FIRST && it.priority == Priority.EMERGENCY }
        val lead = if (firstIsEmergency) 1 else 0
        // Emergencies come before everything else.
        assertTrue(ordered.drop(lead).take(emergencyCount).all { it.priority == Priority.EMERGENCY })
        // FIRST right after the emergencies (or first of all when it is itself an emergency).
        stops.firstOrNull { it.pin == Pin.FIRST }?.let { f ->
            assertEquals(f.id, if (firstIsEmergency) ids[0] else ids[emergencyCount])
        }
        // LAST is last.
        stops.firstOrNull { it.pin == Pin.LAST }?.let { assertEquals(it.id, ids.last()) }
        // Every emergency is before every normal stop.
        val lastEmergency = ordered.indexOfLast { it.priority == Priority.EMERGENCY }
        val firstNormal = ordered.indexOfFirst { it.priority == Priority.NORMAL && it.pin == Pin.NONE }
        if (lastEmergency >= 0 && firstNormal >= 0) assertTrue(lastEmergency < firstNormal)
    }

    private fun assertPermutation(stops: List<RouteStop>, ids: List<String>) {
        assertEquals(stops.size, ids.size)
        assertEquals(stops.map { it.id }.toSet(), ids.toSet())
    }

    @Test fun acceptanceOrderOffline() = runTest {
        val stops = acceptanceStops()
        val plan = optimizer.optimize(OptimizeRequest(TestData.origin, stops), online = null)
        assertTrue(plan.offline)
        assertPermutation(stops, plan.orderedIds)
        assertOrderRules(stops, plan.orderedIds)
        assertEquals(setOf("s5", "s12"), plan.orderedIds.take(2).toSet())
        assertEquals("s3", plan.orderedIds[2])
        assertEquals("s9", plan.orderedIds.last())
    }

    @Test fun acceptanceOrderOnlineUsesTwoRequests() = runTest {
        val stops = acceptanceStops()
        val client = FakeRoutesClient()
        val plan = optimizer.optimize(OptimizeRequest(TestData.origin, stops), RoutesApiSolver(client))
        assertFalse(plan.offline)
        assertPermutation(stops, plan.orderedIds)
        assertOrderRules(stops, plan.orderedIds)
        // Emergencies -> FIRST is one request, normals -> LAST is another.
        assertEquals(2, client.requests.size)
        assertTrue(plan.stops.all { it.leg != null })
    }

    @Test fun segmentsAreChained() = runTest {
        val stops = acceptanceStops()
        val client = FakeRoutesClient()
        optimizer.optimize(OptimizeRequest(TestData.origin, stops), RoutesApiSolver(client))
        val first = stops.first { it.pin == Pin.FIRST }.location
        assertEquals(TestData.origin, client.requests[0].first)
        assertEquals(first, client.requests[0].second)
        assertEquals(first, client.requests[1].first) // next segment starts where the last ended
    }

    @Test fun emergencyThatIsAlsoFirstGoesFirst() = runTest {
        val stops = TestData.randomStops(8, seed = 3).mapIndexed { i, s ->
            when (i) {
                0 -> s.copy(priority = Priority.EMERGENCY)
                4 -> s.copy(priority = Priority.EMERGENCY, pin = Pin.FIRST)
                else -> s
            }
        }
        val plan = optimizer.optimize(OptimizeRequest(TestData.origin, stops), null)
        assertEquals(listOf("s4", "s0"), plan.orderedIds.take(2))
        assertPermutation(stops, plan.orderedIds)
    }

    @Test fun returnToPharmacyAddsReturnLeg() = runTest {
        val stops = acceptanceStops()
        val plan = optimizer.optimize(OptimizeRequest(TestData.origin, stops, TestData.pharmacy, true), null)
        assertNotNull(plan.returnLeg)
        assertEquals("s9", plan.orderedIds.last()) // LAST stop, then the pharmacy
        val noLast = stops.map { if (it.pin == Pin.LAST) it.copy(pin = Pin.NONE) else it }
        val plan2 = optimizer.optimize(OptimizeRequest(TestData.origin, noLast, TestData.pharmacy, true), null)
        assertNotNull(plan2.returnLeg)
        val plan3 = optimizer.optimize(OptimizeRequest(TestData.origin, noLast, TestData.pharmacy, false), null)
        assertNull(plan3.returnLeg)
    }

    @Test fun apiErrorFallsBackToOffline() = runTest {
        val stops = acceptanceStops()
        val failing = RoutesApiSolver(FakeRoutesClient(RoutesApiException("Routes API error: PERMISSION_DENIED", 403)))
        val plan = optimizer.optimize(OptimizeRequest(TestData.origin, stops), failing)
        assertTrue(plan.offline)
        assertEquals("Routes API error: PERMISSION_DENIED", plan.fallbackReason)
        assertPermutation(stops, plan.orderedIds)
        assertOrderRules(stops, plan.orderedIds)
    }

    @Test fun unlocatedStopsAreKeptInTheirGroup() = runTest {
        val stops = acceptanceStops().toMutableList()
        stops[1] = stops[1].copy(location = null) // a normal stop
        stops[12] = stops[12].copy(location = null) // an emergency
        val plan = optimizer.optimize(OptimizeRequest(TestData.origin, stops), RoutesApiSolver(FakeRoutesClient()))
        assertPermutation(stops, plan.orderedIds)
        assertOrderRules(stops, plan.orderedIds)
        assertNull(plan.stops.first { it.id == "s1" }.leg)
    }

    @Test fun manyRandomRoutesAreValidPermutations() = runTest {
        repeat(25) { seed ->
            val base = TestData.randomStops(5 + seed * 3, seed)
            val stops = base.mapIndexed { i, s ->
                when {
                    i == 0 -> s.copy(pin = Pin.FIRST)
                    i == 1 && seed % 2 == 0 -> s.copy(pin = Pin.LAST)
                    i % 7 == 3 -> s.copy(priority = Priority.EMERGENCY)
                    else -> s
                }
            }
            for (solver in listOf(null, RoutesApiSolver(FakeRoutesClient()))) {
                val plan = optimizer.optimize(OptimizeRequest(TestData.origin, stops, TestData.pharmacy, seed % 3 == 0), solver)
                assertPermutation(stops, plan.orderedIds)
                assertOrderRules(stops, plan.orderedIds)
            }
        }
    }

    @Test fun emptyAndSingleStop() = runTest {
        assertTrue(optimizer.optimize(OptimizeRequest(TestData.origin, emptyList()), null).stops.isEmpty())
        val one = TestData.randomStops(1, 1)
        assertEquals(listOf("s0"), optimizer.optimize(OptimizeRequest(TestData.origin, one), RoutesApiSolver(FakeRoutesClient())).orderedIds)
    }
}
