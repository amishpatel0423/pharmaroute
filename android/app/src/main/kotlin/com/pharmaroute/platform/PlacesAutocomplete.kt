package com.pharmaroute.platform

import android.content.Context
import com.pharmaroute.route.LatLng
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.UUID

/** One "as you type" address suggestion, as Google Maps shows them: street on top, city below. */
data class AddressSuggestion(val placeId: String, val main: String, val secondary: String) {
    val full: String get() = if (secondary.isBlank()) main else "$main, $secondary"
}

/** Parsing for Places API (New) responses; kept free of Android so it can be unit tested. */
object PlacesJson {
    private val json = Json { ignoreUnknownKeys = true }

    fun suggestionsRequest(input: String, bias: LatLng?, sessionToken: String): String = buildJsonObject {
        put("input", input)
        put("sessionToken", sessionToken)
        putJsonArray("includedRegionCodes") { add(JsonPrimitive("ca")) }
        if (bias != null) putJsonObject("locationBias") {
            putJsonObject("circle") {
                putJsonObject("center") { put("latitude", bias.lat); put("longitude", bias.lng) }
                put("radius", 50_000.0)
            }
        }
    }.toString()

    fun suggestions(body: String): List<AddressSuggestion> {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return emptyList()
        val list = root["suggestions"] as? JsonArray ?: return emptyList()
        return list.mapNotNull { item ->
            val p = (item as? JsonObject)?.get("placePrediction") as? JsonObject ?: return@mapNotNull null
            val id = p.string("placeId") ?: return@mapNotNull null
            val structured = p["structuredFormat"] as? JsonObject
            val main = structured?.obj("mainText")?.string("text")
            val secondary = structured?.obj("secondaryText")?.string("text").orEmpty()
            val text = p.obj("text")?.string("text")
            AddressSuggestion(id, main ?: text ?: return@mapNotNull null, if (main != null) secondary else "")
        }
    }

    /** The place's formatted address and location, or null when either is missing. */
    fun details(body: String): AddressGeocoder.Candidate? {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val address = root.string("formattedAddress") ?: return null
        val loc = root.obj("location") ?: return null
        val lat = (loc["latitude"] as? JsonPrimitive)?.doubleOrNull ?: return null
        val lng = (loc["longitude"] as? JsonPrimitive)?.doubleOrNull ?: return null
        return AddressGeocoder.Candidate(address, LatLng(lat, lng))
    }

    private fun JsonObject.obj(key: String) = this[key] as? JsonObject
    private fun JsonObject.string(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
}

/**
 * Google Places address autocomplete, using the same key as routing. Requests in one typing
 * session share a token, so Google bills the session once it ends with [resolve].
 */
class PlacesAutocomplete(private val context: Context, private val userKey: () -> String) {
    private var sessionToken = UUID.randomUUID().toString()

    val available: Boolean get() = BuiltInMapsKey.effective(context, userKey()) != null

    /** Suggestions for [input]; empty when offline, the key is missing, or Google refuses. */
    suspend fun suggest(input: String, bias: LatLng?): List<AddressSuggestion> {
        val key = BuiltInMapsKey.effective(context, userKey()) ?: return emptyList()
        val body = PlacesJson.suggestionsRequest(input, bias, sessionToken)
        return call(key, Request.Builder().url("$BASE/places:autocomplete").post(body.toRequestBody(Http.JSON)))
            ?.let(PlacesJson::suggestions).orEmpty()
    }

    /** The address and map location of a picked suggestion; ends the billing session. */
    suspend fun resolve(s: AddressSuggestion): AddressGeocoder.Candidate? {
        val key = BuiltInMapsKey.effective(context, userKey()) ?: return null
        val url = "$BASE/places/${s.placeId}?sessionToken=$sessionToken"
        sessionToken = UUID.randomUUID().toString()
        return call(key, Request.Builder().url(url).get().header("X-Goog-FieldMask", "formattedAddress,location"))
            ?.let(PlacesJson::details)
    }

    private suspend fun call(key: String, builder: Request.Builder): String? = withContext(Dispatchers.IO) {
        runCatching {
            builder.header("X-Goog-Api-Key", key)
            AndroidKeyHeaders.build(context).forEach { (k, v) -> builder.header(k, v) }
            Http.client.newCall(builder.build()).execute().use { if (it.isSuccessful) it.body?.string() else null }
        }.getOrNull()
    }

    private companion object {
        const val BASE = "https://places.googleapis.com/v1"
    }
}
