package com.pharmaroute.account

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed interface DriveAccess {
    data class Granted(val token: String) : DriveAccess
    /** The user must approve Drive access first: launch [intent] from an Activity. */
    data class NeedsConsent(val intent: PendingIntent) : DriveAccess
    data class Failed(val message: String) : DriveAccess
}

/** Gets a token for the hidden Drive app folder (drive.appdata) through Google Identity Services. */
class DriveAuthorizer(private val context: Context) {
    private val client get() = Identity.getAuthorizationClient(context)

    suspend fun authorize(): DriveAccess {
        val request = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(DRIVE_APPDATA_SCOPE))).build()
        return try {
            val result = client.authorize(request).await()
            val intent = result.pendingIntent
            val token = result.accessToken
            when {
                result.hasResolution() && intent != null -> DriveAccess.NeedsConsent(intent)
                token != null -> DriveAccess.Granted(token)
                else -> DriveAccess.Failed("Google didn't grant Drive access.")
            }
        } catch (_: Exception) {
            DriveAccess.Failed("Couldn't reach Google. Check your connection and try again.")
        }
    }

    fun tokenFromConsent(data: Intent?): String? = runCatching { client.getAuthorizationResultFromIntent(data).accessToken }.getOrNull()

    suspend fun invalidate(token: String) {
        withContext(Dispatchers.IO) { runCatching { GoogleAuthUtil.clearToken(context, token) } }
    }

    private suspend fun Task<AuthorizationResult>.await(): AuthorizationResult = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { cont.resume(it) }
        addOnFailureListener { cont.resumeWithException(it) }
    }

    companion object {
        const val DRIVE_APPDATA_SCOPE = "https://www.googleapis.com/auth/drive.appdata"
    }
}

data class DriveFile(val id: String, val modifiedAt: Long)

class DriveUnauthorizedException : IOException("Drive access expired")

/** Reads and writes files in the user's hidden Drive app folder over the Drive v3 REST API. */
class DriveApi {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun find(token: String, name: String): DriveFile? {
        val query = URLEncoder.encode("name = '$name' and trashed = false", "UTF-8")
        val body = request(token, "GET", "$API/files?spaces=appDataFolder&q=$query&orderBy=modifiedTime%20desc&fields=files(id,modifiedTime)")
        return json.parseToJsonElement(body).jsonObject["files"]?.jsonArray.orEmpty().firstOrNull()?.jsonObject?.toDriveFile()
    }

    suspend fun download(token: String, fileId: String): String = request(token, "GET", "$API/files/$fileId?alt=media")

    /** Creates [name], or overwrites [existingId] when given. */
    suspend fun upload(token: String, name: String, existingId: String?, content: String): DriveFile {
        val boundary = "pharmaroute-${System.nanoTime()}"
        val metadata = if (existingId == null) """{"name":"$name","parents":["appDataFolder"]}""" else """{"name":"$name"}"""
        val multipart = buildString {
            append("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$metadata\r\n")
            append("--$boundary\r\nContent-Type: application/json\r\n\r\n$content\r\n")
            append("--$boundary--")
        }
        val url = if (existingId == null) "$UPLOAD/files" else "$UPLOAD/files/$existingId"
        val body = request(
            token,
            if (existingId == null) "POST" else "PATCH",
            "$url?uploadType=multipart&fields=id,modifiedTime",
            multipart.encodeToByteArray(),
            "multipart/related; boundary=$boundary",
        )
        return json.parseToJsonElement(body).jsonObject.toDriveFile()
    }

    private fun JsonObject.toDriveFile() = DriveFile(
        id = getValue("id").jsonPrimitive.content,
        modifiedAt = this["modifiedTime"]?.jsonPrimitive?.content?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: 0L,
    )

    private suspend fun request(token: String, method: String, url: String, body: ByteArray? = null, contentType: String? = null): String =
        withContext(Dispatchers.IO) {
            val connection = URL(url).openConnection() as HttpURLConnection
            try {
                // HttpURLConnection has no PATCH; Google accepts the override header.
                connection.requestMethod = if (method == "PATCH") "POST" else method
                if (method == "PATCH") connection.setRequestProperty("X-HTTP-Method-Override", "PATCH")
                connection.setRequestProperty("Authorization", "Bearer $token")
                connection.connectTimeout = 15_000
                connection.readTimeout = 30_000
                if (body != null) {
                    connection.doOutput = true
                    contentType?.let { connection.setRequestProperty("Content-Type", it) }
                    connection.setFixedLengthStreamingMode(body.size)
                    connection.outputStream.use { it.write(body) }
                }
                val code = connection.responseCode
                if (code == 401) throw DriveUnauthorizedException()
                if (code !in 200..299) {
                    val error = connection.errorStream?.use { it.readBytes().decodeToString() }.orEmpty()
                    throw IOException("Drive returned $code ${error.take(200)}")
                }
                connection.inputStream.use { it.readBytes().decodeToString() }
            } finally {
                connection.disconnect()
            }
        }

    private companion object {
        const val API = "https://www.googleapis.com/drive/v3"
        const val UPLOAD = "https://www.googleapis.com/upload/drive/v3"
    }
}
