package com.pharmaroute.platform

import android.content.Context
import android.content.pm.PackageManager

/**
 * The Google key compiled into this build (MAPS_API_KEY from local.properties or the CI secret).
 * The Maps SDK reads it from the manifest; routing uses it too unless the user enters their own key
 * in Settings, so a fresh install gets road routing with no setup.
 * The key is restricted in Google Cloud to this app's package + signing certificate and to the
 * Maps SDK for Android and Routes API only.
 */
object BuiltInMapsKey {
    private const val PLACEHOLDER = "DEFAULT_API_KEY"

    fun get(context: Context): String? = runCatching {
        val info = context.packageManager.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
        info.metaData?.getString("com.google.android.geo.API_KEY")
    }.getOrNull()?.takeIf { it.isNotBlank() && it != PLACEHOLDER }

    /** The user's key from Settings if set, otherwise the built-in one. */
    fun effective(context: Context, userKey: String): String? = userKey.trim().ifBlank { null } ?: get(context)
}
