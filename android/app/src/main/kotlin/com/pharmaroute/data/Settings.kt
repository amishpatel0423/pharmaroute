package com.pharmaroute.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.pharmaroute.route.LatLng
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class StartMode { CURRENT_LOCATION, PHARMACY }

/** App appearance. SYSTEM follows the phone's dark mode setting. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class AppSettings(
    val mapsApiKey: String = "",
    val startMode: StartMode = StartMode.CURRENT_LOCATION,
    val pharmacyAddress: String = "",
    val pharmacyLat: Double? = null,
    val pharmacyLng: Double? = null,
    val returnToPharmacy: Boolean = false,
    val avoidTolls: Boolean = false,
    val avoidHighways: Boolean = false,
    val trafficAware: Boolean = false,
    val botUrl: String = "",
    val botToken: String = "",
    val offerWaze: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
) {
    val pharmacy: LatLng? get() = if (pharmacyLat != null && pharmacyLng != null) LatLng(pharmacyLat, pharmacyLng) else null
    val botConfigured: Boolean get() = botUrl.isNotBlank() && botToken.isNotBlank()
}

/**
 * Settings. Secrets (API key, bot token) live in EncryptedSharedPreferences; the rest in plain prefs.
 * Nothing here is hard-coded or committed.
 */
class SettingsStore(context: Context) {
    private val plain: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val secure: SharedPreferences = openEncrypted(context)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()
    val current: AppSettings get() = _settings.value

    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value)
        secure.edit {
            putString(KEY_API, next.mapsApiKey.trim())
            putString(KEY_BOT_TOKEN, next.botToken.trim())
        }
        plain.edit {
            putString("startMode", next.startMode.name)
            putString("pharmacyAddress", next.pharmacyAddress)
            putString("pharmacyLat", next.pharmacyLat?.toString())
            putString("pharmacyLng", next.pharmacyLng?.toString())
            putBoolean("returnToPharmacy", next.returnToPharmacy)
            putBoolean("avoidTolls", next.avoidTolls)
            putBoolean("avoidHighways", next.avoidHighways)
            putBoolean("trafficAware", next.trafficAware)
            putString("botUrl", next.botUrl.trim().trimEnd('/'))
            putBoolean("offerWaze", next.offerWaze)
            putString("themeMode", next.themeMode.name)
        }
        _settings.value = load()
    }

    private fun load() = AppSettings(
        mapsApiKey = secure.getString(KEY_API, "").orEmpty(),
        startMode = runCatching { StartMode.valueOf(plain.getString("startMode", null)!!) }.getOrDefault(StartMode.CURRENT_LOCATION),
        pharmacyAddress = plain.getString("pharmacyAddress", "").orEmpty(),
        pharmacyLat = plain.getString("pharmacyLat", null)?.toDoubleOrNull(),
        pharmacyLng = plain.getString("pharmacyLng", null)?.toDoubleOrNull(),
        returnToPharmacy = plain.getBoolean("returnToPharmacy", false),
        avoidTolls = plain.getBoolean("avoidTolls", false),
        avoidHighways = plain.getBoolean("avoidHighways", false),
        trafficAware = plain.getBoolean("trafficAware", false),
        botUrl = plain.getString("botUrl", "").orEmpty(),
        botToken = secure.getString(KEY_BOT_TOKEN, "").orEmpty(),
        offerWaze = plain.getBoolean("offerWaze", false),
        themeMode = runCatching { ThemeMode.valueOf(plain.getString("themeMode", null)!!) }.getOrDefault(ThemeMode.SYSTEM),
    )

    private companion object {
        const val KEY_API = "mapsApiKey"
        const val KEY_BOT_TOKEN = "botToken"
        const val SECURE_FILE = "secure_settings"

        fun openEncrypted(context: Context): SharedPreferences {
            fun open(): SharedPreferences {
                val key = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
                return EncryptedSharedPreferences.create(
                    context, SECURE_FILE, key,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
                )
            }
            return try {
                open()
            } catch (e: Exception) {
                // The keystore key can be lost (e.g. after a restore). Start fresh rather than crash;
                // the driver re-enters the key and token.
                context.deleteSharedPreferences(SECURE_FILE)
                open()
            }
        }
    }
}
