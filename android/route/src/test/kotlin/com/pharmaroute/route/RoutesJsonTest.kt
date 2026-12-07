package com.pharmaroute.route

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class RoutesJsonTest {

    @Test fun parsesOptimizedResponse() {
        val r = RoutesJson.parseResponse(TestData.fixture("routes_optimized.json"), intermediateCount = 3)
        assertEquals(listOf(2, 0, 1), r.optimizedIndex)
        assertEquals(12000, r.distanceMeters)
        assertEquals(1560, r.durationSeconds)
        assertEquals(4, r.legs.size)
        assertEquals(Leg(2100, 300), r.legs[0])
    }

    @Test fun parsesLegAndRoutePolylines() {
        val r = RoutesJson.parseResponse(TestData.fixture("routes_with_polylines.json"), intermediateCount = 2)
        assertEquals("_p~iF~ps|U_ulLnnqC_mqNvxq`@", r.polyline)
        assertEquals(listOf("_p~iF~ps|U_ulLnnqC", "_mqNvxq`@", null), r.legs.map { it.polyline })
        // Responses without polylines (older field mask) still parse.
        val plain = RoutesJson.parseResponse(TestData.fixture("routes_optimized.json"), intermediateCount = 3)
        assertEquals(null, plain.polyline)
        assertTrue(plain.legs.all { it.polyline == null })
    }

    @Test fun fieldMaskAsksForRouteGeometry() {
        assertTrue("routes.legs.polyline.encodedPolyline" in RoutesJson.FIELD_MASK.split(","))
        assertTrue("routes.polyline.encodedPolyline" in RoutesJson.FIELD_MASK.split(","))
    }

    @Test fun missingOptimizedIndexMeansIdentity() {
        val r = RoutesJson.parseResponse(TestData.fixture("routes_no_intermediates.json"), intermediateCount = 0)
        assertEquals(emptyList<Int>(), r.optimizedIndex)
        assertEquals(8123, r.distanceMeters)
        assertEquals(611, r.durationSeconds)
    }

    @Test fun invalidOptimizedIndexFallsBackToIdentity() {
        // The fixture has 3 indexes; if we claim 4 intermediates the indexes don't form a permutation.
        val r = RoutesJson.parseResponse(TestData.fixture("routes_optimized.json"), intermediateCount = 4)
        assertEquals(listOf(0, 1, 2, 3), r.optimizedIndex)
    }

    @Test fun emptyResponseThrows() {
        try {
            RoutesJson.parseResponse(TestData.fixture("routes_empty.json"), 0)
            fail("expected exception")
        } catch (e: RoutesApiException) {
            assertTrue(e.message!!.contains("No drivable route"))
        }
    }

    @Test fun parsesErrorBody() {
        assertEquals(
            "PERMISSION_DENIED: Requests from this Android client application <empty> are blocked.",
            RoutesJson.parseError(TestData.fixture("routes_error_403.json")),
        )
    }

    @Test fun parsesDurations() {
        assertEquals(1234, RoutesJson.parseDuration("1234s"))
        assertEquals(12, RoutesJson.parseDuration("12.5s"))
        assertEquals(0, RoutesJson.parseDuration(null))
    }

    @Test fun requestHasRequiredFields() {
        val body = RoutesJson.buildRequest(
            TestData.origin, TestData.pharmacy,
            listOf(LatLng(53.5, -113.4), LatLng(53.6, -113.6)),
            optimize = true, options = RoutesOptions(avoidTolls = true),
        )
        val o = Json.parseToJsonElement(body).jsonObject
        assertEquals("DRIVE", o["travelMode"]!!.jsonPrimitive.content)
        assertEquals("TRAFFIC_UNAWARE", o["routingPreference"]!!.jsonPrimitive.content)
        assertTrue(o["optimizeWaypointOrder"]!!.jsonPrimitive.boolean)
        assertEquals(2, o["intermediates"]!!.jsonArray.size)
        assertEquals(
            53.5461,
            o["origin"]!!.jsonObject["location"]!!.jsonObject["latLng"]!!.jsonObject["latitude"]!!.jsonPrimitive.content.toDouble(),
            1e-9,
        )
        assertTrue(o["routeModifiers"]!!.jsonObject["avoidTolls"]!!.jsonPrimitive.boolean)
    }

    @Test fun requestWithOneIntermediateDoesNotAskForOptimization() {
        val body = RoutesJson.buildRequest(TestData.origin, TestData.pharmacy, listOf(LatLng(53.5, -113.4)), true, RoutesOptions(trafficAware = true))
        val o = Json.parseToJsonElement(body).jsonObject
        assertFalse(o.containsKey("optimizeWaypointOrder"))
        assertFalse(o.containsKey("routeModifiers"))
        assertEquals("TRAFFIC_AWARE", o["routingPreference"]!!.jsonPrimitive.content)
    }

    @Test fun clientSendsKeyFieldMaskAndAndroidHeaders() = runTest {
        var seen: Map<String, String> = emptyMap()
        val client = GoogleRoutesClient(
            http = { _, headers, _ -> seen = headers; HttpResponse(200, TestData.fixture("routes_optimized.json")) },
            apiKey = "test-key",
            extraHeaders = mapOf("X-Android-Package" to "com.pharmaroute", "X-Android-Cert" to "ABCD"),
        )
        val r = client.computeRoute(TestData.origin, TestData.pharmacy, List(3) { LatLng(53.5 + it * 0.01, -113.5) }, true)
        assertEquals(listOf(2, 0, 1), r.optimizedIndex)
        assertEquals("test-key", seen["X-Goog-Api-Key"])
        assertEquals(RoutesJson.FIELD_MASK, seen["X-Goog-FieldMask"])
        assertEquals("com.pharmaroute", seen["X-Android-Package"])
        assertEquals("ABCD", seen["X-Android-Cert"])
    }

    @Test fun clientTurnsHttpErrorsIntoExceptions() = runTest {
        val client = GoogleRoutesClient({ _, _, _ -> HttpResponse(403, TestData.fixture("routes_error_403.json")) }, "k")
        try {
            client.computeRoute(TestData.origin, TestData.pharmacy, emptyList(), false)
            fail("expected exception")
        } catch (e: RoutesApiException) {
            assertEquals(403, e.httpCode)
            assertTrue(e.message!!.contains("PERMISSION_DENIED"))
        }
    }
}
