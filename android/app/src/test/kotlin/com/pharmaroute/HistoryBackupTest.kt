package com.pharmaroute

import com.pharmaroute.account.BackupCodec
import com.pharmaroute.account.BackupFormatException
import com.pharmaroute.account.GoogleAccount
import com.pharmaroute.data.AppSettings
import com.pharmaroute.data.HistoryArchive
import com.pharmaroute.data.StartMode
import com.pharmaroute.data.Stop
import com.pharmaroute.data.StopStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class HistoryBackupTest {
    private val zone = ZoneId.of("America/Edmonton")
    private fun at(day: Int, hour: Int) = ZonedDateTime.of(2026, 12, day, hour, 0, 0, 0, zone).toInstant().toEpochMilli()

    private val delivered = Stop(id = "a", address = "1 Main St", label = "B12", status = StopStatus.DELIVERED, completedAt = at(3, 10), codAmountCents = 500, legDistanceMeters = 2000, phone = "780-555-0100", notes = "gate 4")
    private val failed = Stop(id = "b", address = "2 Main St", status = StopStatus.FAILED, failReason = "No answer", completedAt = at(3, 11))
    private val pending = Stop(id = "c", address = "3 Main St")
    private val nextDay = Stop(id = "d", address = "4 Main St", status = StopStatus.DELIVERED, completedAt = at(4, 9))

    @Test fun clearDayKeepsOnlyFinishedStops() {
        val rows = HistoryArchive.records(listOf(delivered, failed, pending), zone)
        assertEquals(listOf("a", "b"), rows.map { it.id })
        assertEquals("2026-12-03", rows[0].day)
        assertEquals(StopStatus.FAILED, rows[1].status)
        assertEquals("No answer", rows[1].failReason)
    }

    @Test fun lateNightDeliveryCountsOnItsLocalDay() {
        val late = delivered.copy(completedAt = at(3, 23))
        assertEquals("2026-12-03", HistoryArchive.records(listOf(late), zone).single().day)
    }

    @Test fun daysAreNewestFirstWithTotals() {
        val days = HistoryArchive.days(HistoryArchive.records(listOf(delivered, failed, nextDay), zone))
        assertEquals(listOf(LocalDate.of(2026, 12, 4), LocalDate.of(2026, 12, 3)), days.map { it.date })
        val dec3 = days[1]
        assertEquals(1, dec3.delivered)
        assertEquals(1, dec3.failed)
        assertEquals(2000, dec3.distanceMeters)
        assertEquals(500, dec3.codCollectedCents)
    }

    private val account = GoogleAccount("id1", "Sam Driver", "Sam", "sam@example.com")
    private val settings = AppSettings(
        mapsApiKey = "AIza-secret-key",
        botToken = "bot-secret",
        botUrl = "https://bot.example.com",
        startMode = StartMode.PHARMACY,
        pharmacyAddress = "10 Pharmacy Rd",
        pharmacyLat = 53.5,
        pharmacyLng = -113.5,
        avoidTolls = true,
    )

    @Test fun backupHasHistoryButNoSecretsOrContactDetails() {
        val history = HistoryArchive.records(listOf(nextDay), zone)
        val text = BackupCodec.encode(BackupCodec.build(account, settings, history, listOf(delivered, pending), now = 1L))
        assertFalse(text.contains("AIza-secret-key"))
        assertFalse(text.contains("bot-secret"))
        assertFalse(text.contains("bot.example.com"))
        assertFalse(text.contains("780-555-0100"))
        assertFalse(text.contains("gate 4"))
        val back = BackupCodec.decode(text)
        // Past history plus today's finished stop; the pending stop is not history.
        assertEquals(setOf("a", "d"), back.history.map { it.id }.toSet())
        assertEquals("10 Pharmacy Rd", back.settings.pharmacyAddress)
    }

    @Test fun restoreSkipsStopsStillOnTodaysRoute() {
        val file = BackupCodec.decode(BackupCodec.encode(BackupCodec.build(account, settings, emptyList(), listOf(delivered, failed), now = 1L)))
        assertEquals(listOf("b"), BackupCodec.recordsToRestore(file, localStopIds = setOf("a")).map { it.id })
        assertEquals(2, BackupCodec.recordsToRestore(file, localStopIds = emptySet()).size)
    }

    @Test fun settingsRestoreOnlyOnAFreshPhone() {
        val file = BackupCodec.build(account, settings, emptyList(), emptyList(), now = 1L)
        val fresh = BackupCodec.restoreSettings(AppSettings(), file)
        assertEquals("10 Pharmacy Rd", fresh.pharmacyAddress)
        assertEquals(StartMode.PHARMACY, fresh.startMode)
        assertTrue(fresh.avoidTolls)
        assertEquals("", fresh.mapsApiKey)

        val setUp = AppSettings(pharmacyAddress = "Other Pharmacy")
        assertEquals(setUp, BackupCodec.restoreSettings(setUp, file))
    }

    @Test(expected = BackupFormatException::class)
    fun garbageIsRejected() {
        BackupCodec.decode("not json")
    }

    @Test(expected = BackupFormatException::class)
    fun newerBackupIsRejected() {
        BackupCodec.decode("""{"version":99,"exportedAt":1,"accountEmail":"x","settings":{"startMode":"PHARMACY","pharmacyAddress":"","returnToPharmacy":false,"avoidTolls":false,"avoidHighways":false,"trafficAware":false,"offerWaze":false},"history":[]}""")
    }
}
