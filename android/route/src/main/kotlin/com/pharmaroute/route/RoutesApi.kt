package com.pharmaroute.route

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Minimal HTTP abstraction so this module stays free of Android and HTTP-library dependencies. */
fun interface HttpPost {
    suspend fun post(url: String, headers: Map<String, String>, body: String): HttpResponse
}

data class HttpResponse(val code: Int, val body: String)

class RoutesApiException(message: String, val httpCode: Int? = null) : Exception(message)

data class RoutesOptions(
    val trafficAware: Boolean = false,
    val avoidTolls: Boolean = false,
    val avoidHighways: Boolean = false,
)

data class ComputeRouteResult(
    /** Optimized order of the intermediates, as indexes into the request's intermediates. */
    val optimizedIndex: List<Int>,
    val distanceMeters: Long,
    val durationSeconds: Long,
    val legs: List<Leg>,
    /** Whole-route encoded polyline, when requested. */
    val polyline: String? = null,
)

interface RoutesClient {
    suspend fun computeRoute(
        origin: LatLng,
        destination: LatLng,
        intermediates: List<LatLng>,
        optimize: Boolean,
    ): ComputeRouteResult
}

object RoutesJson {
    const val URL = "https://routes.googleapis.com/directions/v2:computeRoutes"

    /** Request only what we use: the field mask decides the billing tier. */
    const val FIELD_MASK =
        "routes.optimizedIntermediateWaypointIndex,routes.duration,routes.distanceMeters," +
            "routes.legs.duration,routes.legs.distanceMeters," +
            // Road geometry for the in-app map. Same request, so no extra billable call.
            "routes.polyline.encodedPolyline,routes.legs.polyline.encodedPolyline"

    const val MAX_INTERMEDIATES = 25

    private val json = Json { ignoreUnknownKeys = true }

    fun buildRequest(
        origin: LatLng,
        destination: LatLng,
        intermediates: List<LatLng>,
        optimize: Boolean,
        options: RoutesOptions,
    ): String {
        require(intermediates.size <= MAX_INTERMEDIATES) { "At most $MAX_INTERMEDIATES intermediates per request" }
        val body = buildJsonObject {
            put("origin", waypoint(origin))
            put("destination", waypoint(destination))
            if (intermediates.isNotEmpty()) put("intermediates", JsonArray(intermediates.map { waypoint(it) }))
            put("travelMode", "DRIVE")
            put("routingPreference", if (options.trafficAware) "TRAFFIC_AWARE" else "TRAFFIC_UNAWARE")
            // Waypoint optimization only makes sense with two or more intermediates.
            if (optimize && intermediates.size >= 2) put("optimizeWaypointOrder", true)
            if (options.avoidTolls || options.avoidHighways) {
                putJsonObject("routeModifiers") {
                    put("avoidTolls", options.avoidTolls)
                    put("avoidHighways", options.avoidHighways)
                }
            }
        }
        return body.toString()
    }

    private fun waypoint(p: LatLng): JsonObject = buildJsonObject {
        putJsonObject("location") {
            putJsonObject("latLng") {
                put("latitude", p.lat)
                put("longitude", p.lng)
            }
        }
    }

    /** Parses a computeRoutes response. [intermediateCount] is used to validate the optimized order. */
    fun parseResponse(body: String, intermediateCount: Int): ComputeRouteResult {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }
            .getOrElse { throw RoutesApiException("Unreadable response from Routes API") }
        val routes = root["routes"]?.jsonArray
        if (routes.isNullOrEmpty()) throw RoutesApiException("No drivable route found between these stops")
        val route = routes[0].jsonObject

        val legs = route["legs"]?.jsonArray?.map { leg ->
            val o = leg.jsonObject
            Leg(
                o.long("distanceMeters"),
                parseDuration(o["duration"]?.jsonPrimitive?.contentOrNull),
                o.polyline(),
            )
        }.orEmpty()

        val raw = route["optimizedIntermediateWaypointIndex"]?.jsonArray?.mapNotNull { it.jsonPrimitive.intOrNull }
        val identity = (0 until intermediateCount).toList()
        val order = if (raw != null && raw.sorted() == identity) raw else identity

        return ComputeRouteResult(
            optimizedIndex = order,
            polyline = route.polyline(),
            distanceMeters = route.long("distanceMeters"),
            durationSeconds = parseDuration(route["duration"]?.jsonPrimitive?.contentOrNull),
            legs = legs,
        )
    }

    /** Parses an error body like {"error":{"code":403,"message":"...","status":"PERMISSION_DENIED"}}. */
    fun parseError(body: String): String? = runCatching {
        val err = json.parseToJsonElement(body).jsonObject["error"]?.jsonObject ?: return null
        val status = err["status"]?.jsonPrimitive?.contentOrNull
        val message = err["message"]?.jsonPrimitive?.contentOrNull
        listOfNotNull(status, message).joinToString(": ").ifBlank { null }
    }.getOrNull()

    /** Durations are protobuf strings such as "1234s" or "12.5s". */
    fun parseDuration(value: String?): Long {
        if (value.isNullOrBlank()) return 0
        return value.removeSuffix("s").toDoubleOrNull()?.toLong() ?: 0
    }

    private fun JsonObject.polyline(): String? =
        (this["polyline"] as? JsonObject)?.get("encodedPolyline")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }

    private fun JsonObject.long(key: String): Long =
        (this[key] as? JsonPrimitive)?.let { it.longOrNull ?: it.contentOrNull?.toLongOrNull() } ?: 0
}

class GoogleRoutesClient(
    private val http: HttpPost,
    private val apiKey: String,
    private val options: RoutesOptions = RoutesOptions(),
    /** X-Android-Package / X-Android-Cert, needed when the key is restricted to the Android app. */
    private val extraHeaders: Map<String, String> = emptyMap(),
) : RoutesClient {

    override suspend fun computeRoute(
        origin: LatLng,
        destination: LatLng,
        intermediates: List<LatLng>,
        optimize: Boolean,
    ): ComputeRouteResult {
        val headers = buildMap {
            put("Content-Type", "application/json")
            put("X-Goog-Api-Key", apiKey)
            put("X-Goog-FieldMask", RoutesJson.FIELD_MASK)
            putAll(extraHeaders)
        }
        val body = RoutesJson.buildRequest(origin, destination, intermediates, optimize, options)
        val response = http.post(RoutesJson.URL, headers, body)
        if (response.code !in 200..299) {
            val detail = RoutesJson.parseError(response.body) ?: "HTTP ${response.code}"
            throw RoutesApiException("Routes API error: $detail", response.code)
        }
        return RoutesJson.parseResponse(response.body, intermediates.size)
    }
}
