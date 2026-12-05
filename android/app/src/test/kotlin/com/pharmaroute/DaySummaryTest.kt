package com.pharmaroute

import com.pharmaroute.data.EventTypes
import com.pharmaroute.data.Stop
import com.pharmaroute.data.StopEvent
import com.pharmaroute.data.StopStatus
import com.pharmaroute.summary.DaySummaryCalc
import com.pharmaroute.ui.common.Format
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class DaySummaryTest {
    private val stops = listOf(
        Stop(id = "a", address = "1 Main St, Edmonton", sequence = 1, status = StopStatus.DELIVERED, completedAt = 0, legDistanceMeters = 1000, codAmountCents = 1250),
        Stop(id = "b", address = "2 \"Oak\" Ave, Edmonton", label = "Bag 9", sequence = 2, status = StopStatus.FAILED, failReason = "No answer", legDistanceMeters = 2500, codAmountCents = 500),
        Stop(id = "c", address = "3 Pine Rd", sequence = 3, legDistanceMeters = 4000),
    )
    private val events = listOf(
        StopEvent(stopId = "a", type = EventTypes.ADDED, at = 100, lat = null, lng = null),
        StopEvent(stopId = "a", type = EventTypes.DELIVERED, at = 500, lat = null, lng = null),
        StopEvent(stopId = "b", type = EventTypes.FAILED, at = 900, lat = null, lng = null),
    )

    @Test fun computesTotals() {
        val s = DaySummaryCalc.compute(stops, events)
        assertEquals(1, s.delivered)
        assertEquals(1, s.failed)
        assertEquals(1, s.pending)
        assertEquals(3500, s.distanceMeters)
        assertEquals(1250, s.codCollectedCents)
        assertEquals(500, s.codOutstandingCents)
        assertEquals(100L, s.startedAt)
        assertEquals(900L, s.endedAt)
    }

    @Test fun csvQuotesAndOrders() {
        val csv = DaySummaryCalc.csv(stops, ZoneOffset.UTC)
        val lines = csv.trimEnd().split("\r\n")
        assertEquals(4, lines.size)
        assertTrue(lines[0].startsWith("sequence,label,address"))
        assertEquals("1,,\"1 Main St, Edmonton\",DELIVERED,,1970-01-01 00:00,12.50,,app", lines[1])
        assertTrue(lines[2].contains("\"2 \"\"Oak\"\" Ave, Edmonton\""))
    }

    @Test fun csvNeutralisesFormulas() {
        assertEquals("'=HYPERLINK(1)", DaySummaryCalc.escape("=HYPERLINK(1)"))
        assertEquals("-12", DaySummaryCalc.escape("-12"))
    }

    @Test fun publicLabelNeverUsesAddress() {
        assertEquals("Stop #3", stops[2].publicLabel())
        assertEquals("Bag 9", stops[1].publicLabel())
    }

    @Test fun parsesMoney() {
        assertEquals(1250L, Format.parseMoney("$12.50"))
        assertEquals(1250L, Format.parseMoney("12.5"))
        assertEquals(1200L, Format.parseMoney("12"))
        assertNull(Format.parseMoney("abc"))
        assertNull(Format.parseMoney("-3"))
        assertEquals("$12.05", Format.money(1205))
    }
}
