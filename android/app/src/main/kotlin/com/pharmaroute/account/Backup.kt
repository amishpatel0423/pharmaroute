package com.pharmaroute.account

import com.pharmaroute.data.AppSettings
import com.pharmaroute.data.DeliveryRecord
import com.pharmaroute.data.HistoryArchive
import com.pharmaroute.data.StartMode
import com.pharmaroute.data.Stop
import com.pharmaroute.data.StopStatus
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What goes to Google Drive: the delivery history (including today's finished stops) and the
 * non-secret settings. Never the API key, the bot token, signatures, phone numbers or notes.
 */
@Serializable
data class BackupFile(
    val version: Int = VERSION,
    val exportedAt: Long,
    val accountEmail: String,
    val settings: BackupSettings,
    val history: List<BackupRecord>,
) {
    companion object {
        const val VERSION = 1
    }
}

@Serializable
data class BackupSettings(
    val startMode: String,
    val pharmacyAddress: String,
    val pharmacyLat: Double? = null,
    val pharmacyLng: Double? = null,
    val returnToPharmacy: Boolean,
    val avoidTolls: Boolean,
    val avoidHighways: Boolean,
    val trafficAware: Boolean,
    val offerWaze: Boolean,
)

@Serializable
data class BackupRecord(
    val id: String,
    val day: String,
    val address: String,
    val label: String? = null,
    val status: String,
    val failReason: String? = null,
    val completedAt: Long,
    val codAmountCents: Long? = null,
    val distanceMeters: Long? = null,
    val source: String,
)

class BackupFormatException(message: String) : Exception(message)

object BackupCodec {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun build(account: GoogleAccount, settings: AppSettings, history: List<DeliveryRecord>, today: List<Stop>, now: Long): BackupFile {
        // Today's finished stops count as history too, so a phone lost mid-shift loses nothing done.
        val all = (history + HistoryArchive.records(today)).distinctBy { it.id }
        return BackupFile(
            exportedAt = now,
            accountEmail = account.email,
            settings = BackupSettings(
                startMode = settings.startMode.name,
                pharmacyAddress = settings.pharmacyAddress,
                pharmacyLat = settings.pharmacyLat,
                pharmacyLng = settings.pharmacyLng,
                returnToPharmacy = settings.returnToPharmacy,
                avoidTolls = settings.avoidTolls,
                avoidHighways = settings.avoidHighways,
                trafficAware = settings.trafficAware,
                offerWaze = settings.offerWaze,
            ),
            history = all.map {
                BackupRecord(it.id, it.day, it.address, it.label, it.status.name, it.failReason, it.completedAt, it.codAmountCents, it.distanceMeters, it.source)
            },
        )
    }

    fun encode(file: BackupFile): String = json.encodeToString(BackupFile.serializer(), file)

    fun decode(text: String): BackupFile {
        val file = try {
            json.decodeFromString(BackupFile.serializer(), text)
        } catch (e: Exception) {
            throw BackupFormatException("The Drive backup couldn't be read.")
        }
        if (file.version > BackupFile.VERSION) throw BackupFormatException("This backup is from a newer PharmaRoute. Update the app first.")
        return file
    }

    /** History records to add to this phone: skips stops that are still in today's route here. */
    fun recordsToRestore(file: BackupFile, localStopIds: Set<String>): List<DeliveryRecord> =
        file.history.filter { it.id !in localStopIds }.mapNotNull { r ->
            val status = runCatching { StopStatus.valueOf(r.status) }.getOrNull()?.takeIf { it != StopStatus.PENDING } ?: return@mapNotNull null
            DeliveryRecord(r.id, r.day, r.address, r.label, status, r.failReason, r.completedAt, r.codAmountCents, r.distanceMeters, r.source)
        }

    /** Settings from the backup, applied only on a phone that hasn't been set up (no pharmacy yet). */
    fun restoreSettings(local: AppSettings, file: BackupFile): AppSettings {
        if (local.pharmacyAddress.isNotBlank()) return local
        val s = file.settings
        return local.copy(
            startMode = runCatching { StartMode.valueOf(s.startMode) }.getOrDefault(local.startMode),
            pharmacyAddress = s.pharmacyAddress,
            pharmacyLat = s.pharmacyLat,
            pharmacyLng = s.pharmacyLng,
            returnToPharmacy = s.returnToPharmacy,
            avoidTolls = s.avoidTolls,
            avoidHighways = s.avoidHighways,
            trafficAware = s.trafficAware,
            offerWaze = s.offerWaze,
        )
    }
}
