package com.pharmaroute.sync

import com.pharmaroute.data.SettingsStore
import com.pharmaroute.data.Sources
import com.pharmaroute.data.Stop
import com.pharmaroute.data.StopRepository
import com.pharmaroute.platform.AddressGeocoder
import com.pharmaroute.platform.Notifier
import com.pharmaroute.route.Pin
import com.pharmaroute.route.Priority
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Pulls stops queued in Discord and pushes the event outbox to the bot.
 * The outbox lives in Room, so events queued in a dead zone are sent when the phone is back online.
 */
class SyncManager(
    private val repo: StopRepository,
    private val settings: SettingsStore,
    private val geocoder: AddressGeocoder,
    private val notifier: Notifier,
) {
    private val mutex = Mutex()

    data class Result(val imported: Int = 0, val emergencies: Int = 0, val sent: Int = 0, val error: String? = null)

    private fun api(): BotApi? = settings.current.takeIf { it.botConfigured }?.let { BotApi(it.botUrl, it.botToken) }

    suspend fun sync(): Result = mutex.withLock {
        val api = api() ?: return Result()
        try {
            val sent = flush(api)
            val (imported, emergencies) = pull(api)
            repo.recordSync(null)
            Result(imported, emergencies, sent)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = e.message ?: "Could not reach the server"
            repo.recordSync(msg)
            Result(error = msg)
        }
    }

    /** Sends queued events. Returns true when the outbox is empty afterwards. */
    suspend fun flushOutbox(): Boolean = mutex.withLock {
        val api = api() ?: return true
        runCatching { flush(api) }.isSuccess
    }

    suspend fun testConnection(url: String, token: String): String =
        try {
            BotApi(url, token).health()
            BotApi(url, token).fetchStops() // also checks the token
            "Connected"
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "Failed: ${e.message ?: e.javaClass.simpleName}"
        }

    private suspend fun flush(api: BotApi): Int {
        var sent = 0
        while (true) {
            val batch = repo.outbox()
            if (batch.isEmpty()) return sent
            for (event in batch) {
                try {
                    api.postEvent(event.payloadJson)
                } catch (e: Exception) {
                    repo.markAttempt(event.id)
                    throw e
                }
                repo.dequeue(event.id)
                sent++
            }
        }
    }

    private suspend fun pull(api: BotApi): Pair<Int, Int> {
        val remote = api.fetchStops()
        if (remote.isEmpty()) return 0 to 0
        val existing = repo.allStops().map { it.id }.toSet()
        val bias = settings.current.pharmacy
        val emergencyLabels = mutableListOf<String>()
        var imported = 0
        for (r in remote) {
            val id = "discord-${r.id}"
            if (id in existing) continue // already imported; the ack below may have failed last time
            val match = geocoder.lookup(r.address, bias, max = 1).firstOrNull()
            val priority = if (r.emergency) Priority.EMERGENCY else Priority.NORMAL
            val pin = when {
                r.first -> Pin.FIRST
                r.last && !r.emergency -> Pin.LAST
                else -> Pin.NONE
            }
            val stop = Stop(
                id = id,
                address = match?.address ?: r.address,
                lat = match?.location?.lat,
                lng = match?.location?.lng,
                label = r.label,
                notes = listOfNotNull(
                    if (match == null) "⚠ Address not found on map. Check it." else null,
                    r.notes,
                ).joinToString("\n").ifBlank { null },
                priority = priority,
                pin = pin,
                source = Sources.DISCORD,
            )
            if (repo.save(stop).error == null) {
                imported++
                if (r.emergency) emergencyLabels += stop.label ?: "Stop from Discord"
            }
        }
        api.ack(remote.map { it.id })
        if (imported > 0) notifier.notifyNewStops(imported, emergencyLabels)
        return imported to emergencyLabels.size
    }
}
