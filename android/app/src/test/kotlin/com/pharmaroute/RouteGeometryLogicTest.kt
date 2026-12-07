package com.pharmaroute

import com.google.maps.android.PolyUtil
import com.pharmaroute.data.Stop
import com.pharmaroute.data.StopStatus
import com.pharmaroute.map.MarkerKind
import com.pharmaroute.map.RouteGeometryLogic
import com.pharmaroute.route.LatLng
import com.pharmaroute.route.Leg
import com.pharmaroute.route.Pin
import com.pharmaroute.route.PlannedStop
import com.pharmaroute.route.Priority
import com.pharmaroute.route.RoutePlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.google.android.gms.maps.model.LatLng as GLatLng

class RouteGeometryLogicTest {
    private val origin = LatLng(53.5461, -113.4938)
    private val a = Stop(id = "a", address = "A", lat = 53.54, lng = -113.50, sequence = 1)
    private val b = Stop(id = "b", address = "B", lat = 53.52, lng = -113.52, sequence = 2)
    private val c = Stop(id = "c", address = "C", lat = 53.50, lng = -113.55, sequence = 3)
    private val noGps = Stop(id = "x", address = "Unknown", sequence = 4)
    private val stops = listOf(a, b, c, noGps)
    private val locations = stops.filter { it.hasLocation }.associate { it.id to LatLng(it.lat!!, it.lng!!) }

    private val roadA = PolyUtil.encode(listOf(GLatLng(origin.lat, origin.lng), GLatLng(53.545, -113.497), GLatLng(a.lat!!, a.lng!!)))
    private val plan = RoutePlan(
        stops = listOf(
            PlannedStop("a", Leg(1200, 180, roadA)),
            PlannedStop("b", Leg(2600, 300, "_p~iF~ps|U")),
            PlannedStop("c", Leg(3100, 360, null)),
            PlannedStop("x", null),
        ),
        returnLeg = Leg(5000, 600, "_mqNvxq`@"),
        offline = false,
    )
    private val rows = RouteGeometryLogic.rowsFromPlan(plan, origin, locations, routeId = 42)

    // --- Storage round-trip ---

    @Test fun rowsKeepOrderPolylinesAndStartPoints() {
        assertEquals(listOf("a", "b", "c", null), rows.map { it.toStopId })
        assertEquals(listOf(0, 1, 2, 3), rows.map { it.segmentIndex })
        assertTrue(rows.all { it.routeId == 42L })
        assertEquals(listOf(roadA, "_p~iF~ps|U", null, "_mqNvxq`@"), rows.map { it.polyline })
        assertEquals(listOf(1200L, 2600L, 3100L, 5000L), rows.map { it.distanceMeters })
        // Each drive starts where the previous one ended; the first at the origin.
        assertEquals(origin.lat, rows[0].fromLat!!, 0.0)
        assertEquals(a.lat!!, rows[1].fromLat!!, 0.0)
        assertEquals(c.lng!!, rows[3].fromLng!!, 0.0)
    }

    @Test fun storedPolylineDecodesToTheSameRoad() {
        val decoded = PolyUtil.decode(rows[0].polyline!!)
        assertEquals(3, decoded.size)
        assertEquals(origin.lat, decoded.first().latitude, 1e-5)
        assertEquals(a.lng!!, decoded.last().longitude, 1e-5)
        assertEquals(rows[0].polyline, PolyUtil.encode(decoded))
    }

    @Test fun stopsWithoutCoordinatesAreNotOnTheLine() {
        assertFalse(rows.any { it.toStopId == "x" })
    }

    // --- Route changed detection ---

    private fun Stop.done(at: Long) = copy(status = StopStatus.DELIVERED, completedAt = at)

    @Test fun freshRouteIsUnchanged() {
        assertFalse(RouteGeometryLogic.routeChanged(rows, stops))
    }

    @Test fun deliveringInOrderKeepsTheLine() {
        assertFalse(RouteGeometryLogic.routeChanged(rows, listOf(a.done(1), b.done(2), c, noGps)))
    }

    @Test fun undoingTheLastDeliveryKeepsTheLine() {
        // a and b delivered, b undone: the driver is still heading to b.
        assertFalse(RouteGeometryLogic.routeChanged(rows, listOf(a.done(1), b, c, noGps)))
    }

    @Test fun undoingAnEarlierDeliveryChangesTheRoute() {
        // a and b delivered, a undone: the driver has to go back to a.
        assertTrue(RouteGeometryLogic.routeChanged(rows, listOf(a, b.done(2), c, noGps)))
    }

    @Test fun manualReorderChangesTheRoute() {
        assertTrue(RouteGeometryLogic.routeChanged(rows, listOf(a, b.copy(sequence = 3), c.copy(sequence = 2), noGps)))
    }

    @Test fun addingOrDeletingAStopChangesTheRoute() {
        val d = Stop(id = "d", address = "D", lat = 53.6, lng = -113.4, sequence = 5)
        assertTrue(RouteGeometryLogic.routeChanged(rows, stops + d))
        assertTrue(RouteGeometryLogic.routeChanged(rows, listOf(a, c, noGps)))
    }

    @Test fun noStoredLineIsNeverChanged() {
        assertFalse(RouteGeometryLogic.routeChanged(emptyList(), stops))
    }

    @Test fun completedDrivesAreDone() {
        val byId = listOf(a.done(1), b, c).associateBy { it.id }
        assertEquals(listOf(true, false, false, false), rows.map { RouteGeometryLogic.segmentDone(it, byId) })
    }

    // --- Marker state mapping ---

    @Test fun markerKinds() {
        assertEquals(MarkerKind.NORMAL, RouteGeometryLogic.markerKind(a))
        assertEquals(MarkerKind.EMERGENCY, RouteGeometryLogic.markerKind(a.copy(priority = Priority.EMERGENCY)))
        assertEquals(MarkerKind.PINNED, RouteGeometryLogic.markerKind(a.copy(pin = Pin.FIRST)))
        assertEquals(MarkerKind.PINNED, RouteGeometryLogic.markerKind(a.copy(pin = Pin.LAST)))
        assertEquals(MarkerKind.DELIVERED, RouteGeometryLogic.markerKind(a.copy(status = StopStatus.DELIVERED, priority = Priority.EMERGENCY)))
        assertEquals(MarkerKind.FAILED, RouteGeometryLogic.markerKind(a.copy(status = StopStatus.FAILED, pin = Pin.FIRST)))
    }

    @Test fun emergencyWinsOverPin() {
        assertEquals(MarkerKind.EMERGENCY, RouteGeometryLogic.markerKind(a.copy(priority = Priority.EMERGENCY, pin = Pin.FIRST)))
    }

    @Test fun minutesSavedOnlyWhenFaster() {
        assertEquals(12, RouteGeometryLogic.minutesSaved(3600, 3600 - 12 * 60))
        assertNull(RouteGeometryLogic.minutesSaved(3600, 3590))
        assertNull(RouteGeometryLogic.minutesSaved(3000, 3600))
    }
}
