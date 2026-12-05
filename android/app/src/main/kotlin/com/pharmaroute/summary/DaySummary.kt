package com.pharmaroute.summary

import com.pharmaroute.data.EventTypes
import com.pharmaroute.data.Stop
import com.pharmaroute.data.StopEvent
import com.pharmaroute.data.StopStatus
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class DaySummary(
    val delivered: Int,
    val failed: Int,
    val pending: Int,
    /** Sum of the planned legs into every delivered or failed stop. */
    val distanceMeters: Long,
    val codCollectedCents: Long,
    val codOutstandingCents: Long,
    val startedAt: Long?,
    val endedAt: Long?,
)

object DaySummaryCalc {
    fun compute(stops: List<Stop>, events: List<StopEvent>): DaySummary {
        val done = stops.filter { it.status != StopStatus.PENDING }
        val delivered = stops.filter { it.status == StopStatus.DELIVERED }
        val activity = events.filter { it.type == EventTypes.DELIVERED || it.type == EventTypes.FAILED }
        return DaySummary(
            delivered = delivered.size,
            failed = stops.count { it.status == StopStatus.FAILED },
            pending = stops.count { it.status == StopStatus.PENDING },
            distanceMeters = done.sumOf { it.legDistanceMeters ?: 0 },
            codCollectedCents = delivered.sumOf { it.codAmountCents ?: 0 },
            codOutstandingCents = stops.filter { it.status != StopStatus.DELIVERED }.sumOf { it.codAmountCents ?: 0 },
            startedAt = events.minOfOrNull { it.at },
            endedAt = activity.maxOfOrNull { it.at },
        )
    }

    private val timeFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    fun csv(stops: List<Stop>, zone: ZoneId = ZoneId.systemDefault()): String {
        val header = listOf("sequence", "label", "address", "status", "fail_reason", "completed_at", "cod_amount", "signature", "source")
        val rows = stops.sortedWith(compareBy(nullsLast()) { it.sequence }).map { s ->
            listOf(
                s.sequence?.toString().orEmpty(),
                s.label.orEmpty(),
                s.address,
                s.status.name,
                s.failReason.orEmpty(),
                s.completedAt?.let { timeFormat.format(Instant.ofEpochMilli(it).atZone(zone)) }.orEmpty(),
                s.codAmountCents?.let { "%d.%02d".format(it / 100, it % 100) }.orEmpty(),
                if (s.signaturePath != null) "yes" else "",
                s.source,
            )
        }
        return (listOf(header) + rows).joinToString("\r\n") { row -> row.joinToString(",") { escape(it) } } + "\r\n"
    }

    internal fun escape(value: String): String {
        // Also neutralise spreadsheet formula injection (=, +, -, @ at the start).
        val safe = if (value.isNotEmpty() && value[0] in "=+-@" && value.toDoubleOrNull() == null) "'$value" else value
        return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }
}
