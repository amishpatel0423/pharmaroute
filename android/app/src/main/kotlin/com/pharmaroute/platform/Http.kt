package com.pharmaroute.platform

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.pharmaroute.route.HttpPost
import com.pharmaroute.route.HttpResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

object Http {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .build()

    val JSON = "application/json; charset=utf-8".toMediaType()
}

/** OkHttp implementation of the route module's HTTP abstraction. */
class OkHttpPost(private val client: OkHttpClient = Http.client) : HttpPost {
    override suspend fun post(url: String, headers: Map<String, String>, body: String): HttpResponse =
        withContext(Dispatchers.IO) {
            val request = Request.Builder().url(url).apply {
                headers.forEach { (k, v) -> if (!k.equals("Content-Type", true)) header(k, v) }
            }.post(body.toRequestBody(Http.JSON)).build()
            client.newCall(request).execute().use { HttpResponse(it.code, it.body?.string().orEmpty()) }
        }
}

/**
 * Headers that let a Maps API key restricted to "Android apps" accept requests from this app.
 * The certificate SHA-1 is read from the installed APK at runtime, so debug and release builds
 * each send their own.
 */
object AndroidKeyHeaders {
    fun build(context: Context): Map<String, String> {
        val sha1 = signingSha1(context) ?: return mapOf("X-Android-Package" to context.packageName)
        return mapOf("X-Android-Package" to context.packageName, "X-Android-Cert" to sha1)
    }

    @Suppress("DEPRECATION")
    private fun signingSha1(context: Context): String? = runCatching {
        val pm = context.packageManager
        val cert = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo
                ?: return null
            (if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory).firstOrNull()
        } else {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures?.firstOrNull()
        } ?: return null
        MessageDigest.getInstance("SHA-1").digest(cert.toByteArray()).joinToString("") { "%02X".format(it) }
    }.getOrNull()
}
