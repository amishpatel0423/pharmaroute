package com.pharmaroute.sync

import com.pharmaroute.platform.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

@Serializable
data class RemoteStop(
    val id: Long,
    val address: String,
    val label: String? = null,
    val notes: String? = null,
    val emergency: Boolean = false,
    val first: Boolean = false,
    val last: Boolean = false,
    @SerialName("created_at") val createdAt: Long = 0,
)

@Serializable
private data class StopsResponse(val stops: List<RemoteStop> = emptyList())

@Serializable
private data class AckRequest(val ids: List<Long>)

class BotApiException(message: String) : IOException(message)

/** Client for the companion Discord bot's HTTP API. HTTPS only (Android blocks cleartext). */
class BotApi(baseUrl: String, private val token: String, private val client: OkHttpClient = Http.client) {
    private val base = baseUrl.trim().trimEnd('/')
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun health(): String = call(Request.Builder().url(url("/health")).get().build())

    suspend fun fetchStops(): List<RemoteStop> {
        val body = call(Request.Builder().url(url("/api/stops")).get().build())
        return json.decodeFromString(StopsResponse.serializer(), body).stops
    }

    suspend fun ack(ids: List<Long>) {
        if (ids.isEmpty()) return
        val body = json.encodeToString(AckRequest.serializer(), AckRequest(ids))
        call(Request.Builder().url(url("/api/stops/ack")).post(body.toRequestBody(Http.JSON)).build())
    }

    suspend fun postEvent(payloadJson: String) {
        call(Request.Builder().url(url("/api/events")).post(payloadJson.toRequestBody(Http.JSON)).build())
    }

    private fun url(path: String) = (base + path).toHttpUrlOrNull()
        ?: throw BotApiException("Server URL is not valid. Use https://your-server")

    private suspend fun call(request: Request): String = withContext(Dispatchers.IO) {
        val authed = request.newBuilder().header("Authorization", "Bearer $token").build()
        client.newCall(authed).execute().use { r ->
            val body = r.body?.string().orEmpty()
            when {
                r.isSuccessful -> body
                r.code == 401 || r.code == 403 -> throw BotApiException("Server rejected the token (${r.code})")
                else -> throw BotApiException("Server error ${r.code}")
            }
        }
    }
}
