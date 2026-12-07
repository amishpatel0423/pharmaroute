package com.pharmaroute.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Turns finished stops into history records, and groups history into days. Pure, so it's unit-tested. */
object HistoryArchive {
    fun records(stops: List<Stop>, zone: ZoneId = ZoneId.systemDefault()): List<DeliveryRecord> =
        stops.filter { it.status != StopStatus.PENDING && it.completedAt != null }.map { s ->
            DeliveryRecord(
                id = s.id,
                day = Instant.ofEpochMilli(s.completedAt!!).atZone(zone).toLocalDate().toString(),
                address = s.address,
                label = s.label,
                status = s.status,
                failReason = s.failReason,
                completedAt = s.completedAt,
                codAmountCents = s.codAmountCents,
                distanceMeters = s.legDistanceMeters,
                source = s.source,
            )
        }

    data class Day(
        val date: LocalDate,
        val delivered: Int,
        val failed: Int,
        val distanceMeters: Long,
        val codCollectedCents: Long,
        val records: List<DeliveryRecord>,
    )

    /** Newest day first; stops within a day in the order they were done. */
    fun days(history: List<DeliveryRecord>): List<Day> =
        history.groupBy { it.day }.mapNotNull { (day, rows) ->
            val date = runCatching { LocalDate.parse(day) }.getOrNull() ?: return@mapNotNull null
            val delivered = rows.filter { it.status == StopStatus.DELIVERED }
            Day(
                date = date,
                delivered = delivered.size,
                failed = rows.count { it.status == StopStatus.FAILED },
                distanceMeters = rows.sumOf { it.distanceMeters ?: 0 },
                codCollectedCents = delivered.sumOf { it.codAmountCents ?: 0 },
                records = rows.sortedBy { it.completedAt },
            )
        }.sortedByDescending { it.date }
}
