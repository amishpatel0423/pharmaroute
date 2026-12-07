package com.pharmaroute.platform

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import com.pharmaroute.route.LatLng
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

/** Free, on-device geocoding (Android Geocoder). Usually needs a network connection. */
class AddressGeocoder(private val context: Context) {

    data class Candidate(val address: String, val location: LatLng)

    val available: Boolean get() = Geocoder.isPresent()

    /**
     * Looks up [query]. When [bias] is set (e.g. the pharmacy), results within about 80 km of it are
     * preferred; if there are none, the search is repeated without the bias.
     */
    suspend fun lookup(query: String, bias: LatLng? = null, max: Int = 5): List<Candidate> {
        if (query.isBlank() || !available) return emptyList()
        val geocoder = Geocoder(context, Locale.CANADA)
        val biased = bias?.let { lookupIn(geocoder, query, max, it) }.orEmpty()
        val results = biased.ifEmpty { lookupIn(geocoder, query, max, null) }
        return results.mapNotNull { a ->
            if (!a.hasLatitude() || !a.hasLongitude()) return@mapNotNull null
            Candidate(format(a), LatLng(a.latitude, a.longitude))
        }.distinctBy { it.address }
    }

    /** Address at [point], for "Add stop here" on the map. Null when the phone has no geocoder or nothing is found. */
    suspend fun reverse(point: LatLng): Candidate? {
        if (!available) return null
        val geocoder = Geocoder(context, Locale.CANADA)
        val found: List<Address> = withTimeoutOrNull(15_000) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                suspendCancellableCoroutine { cont ->
                    geocoder.getFromLocation(point.lat, point.lng, 1, object : Geocoder.GeocodeListener {
                        override fun onGeocode(addresses: MutableList<Address>) { if (cont.isActive) cont.resume(addresses.toList()) }
                        override fun onError(errorMessage: String?) { if (cont.isActive) cont.resume(emptyList()) }
                    })
                }
            } else {
                withContext(Dispatchers.IO) {
                    @Suppress("DEPRECATION")
                    runCatching { geocoder.getFromLocation(point.lat, point.lng, 1) }.getOrNull().orEmpty()
                }
            }
        }.orEmpty()
        // Keep the spot the driver pressed, not the geocoder's centre of the address.
        return found.firstOrNull()?.let { Candidate(format(it), point) }
    }

    private suspend fun lookupIn(geocoder: Geocoder, query: String, max: Int, bias: LatLng?): List<Address> {
        val box = bias?.let { doubleArrayOf(it.lat - 0.75, it.lng - 1.1, it.lat + 0.75, it.lng + 1.1) }
        return withTimeoutOrNull(15_000) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                suspendCancellableCoroutine { cont ->
                    val listener = object : Geocoder.GeocodeListener {
                        override fun onGeocode(addresses: MutableList<Address>) {
                            if (cont.isActive) cont.resume(addresses.toList())
                        }

                        override fun onError(errorMessage: String?) {
                            if (cont.isActive) cont.resume(emptyList())
                        }
                    }
                    if (box != null) {
                        geocoder.getFromLocationName(query, max, box[0], box[1], box[2], box[3], listener)
                    } else {
                        geocoder.getFromLocationName(query, max, listener)
                    }
                }
            } else {
                withContext(Dispatchers.IO) {
                    runCatching {
                        @Suppress("DEPRECATION")
                        if (box != null) {
                            geocoder.getFromLocationName(query, max, box[0], box[1], box[2], box[3])
                        } else {
                            geocoder.getFromLocationName(query, max)
                        }
                    }.getOrNull().orEmpty()
                }
            }
        }.orEmpty()
    }

    private fun format(a: Address): String {
        val line = (0..a.maxAddressLineIndex).mapNotNull { a.getAddressLine(it) }.joinToString(", ")
        return line.ifBlank {
            listOfNotNull(
                listOfNotNull(a.subThoroughfare, a.thoroughfare).joinToString(" ").ifBlank { null },
                a.locality, a.adminArea, a.postalCode,
            ).joinToString(", ")
        }
    }
}
