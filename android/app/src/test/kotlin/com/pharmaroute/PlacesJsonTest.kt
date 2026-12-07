package com.pharmaroute

import com.pharmaroute.platform.PlacesJson
import com.pharmaroute.route.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlacesJsonTest {
    @Test fun parsesSuggestionsWithStreetAndCity() {
        val body = """
            {"suggestions":[
              {"placePrediction":{"placeId":"abc","text":{"text":"10220 104 Ave NW, Edmonton, AB, Canada"},
                "structuredFormat":{"mainText":{"text":"10220 104 Ave NW"},"secondaryText":{"text":"Edmonton, AB, Canada"}}}},
              {"queryPrediction":{"text":{"text":"pizza"}}},
              {"placePrediction":{"placeId":"def","text":{"text":"Whyte Ave"}}}
            ]}
        """.trimIndent()
        val list = PlacesJson.suggestions(body)
        assertEquals(listOf("abc", "def"), list.map { it.placeId })
        assertEquals("10220 104 Ave NW", list[0].main)
        assertEquals("Edmonton, AB, Canada", list[0].secondary)
        assertEquals("10220 104 Ave NW, Edmonton, AB, Canada", list[0].full)
        assertEquals("Whyte Ave", list[1].full)
    }

    @Test fun badResponsesGiveNothing() {
        assertTrue(PlacesJson.suggestions("{}").isEmpty())
        assertTrue(PlacesJson.suggestions("not json").isEmpty())
        assertNull(PlacesJson.details("""{"formattedAddress":"x"}"""))
    }

    @Test fun parsesPlaceDetails() {
        val c = PlacesJson.details("""{"formattedAddress":"10220 104 Ave NW, Edmonton, AB T5J 0H6, Canada","location":{"latitude":53.546,"longitude":-113.497}}""")!!
        assertEquals("10220 104 Ave NW, Edmonton, AB T5J 0H6, Canada", c.address)
        assertEquals(53.546, c.location.lat, 1e-9)
    }

    @Test fun requestIsLimitedToCanadaAndBiasedToThePharmacy() {
        val req = PlacesJson.suggestionsRequest("10220 104", LatLng(53.5, -113.5), "tok")
        assertTrue(req.contains("\"includedRegionCodes\":[\"ca\"]"))
        assertTrue(req.contains("\"latitude\":53.5"))
        assertTrue(req.contains("\"sessionToken\":\"tok\""))
    }
}
