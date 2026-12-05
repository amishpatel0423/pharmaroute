package com.pharmaroute.platform

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.pharmaroute.data.Stop

/** Hands navigation off to Google Maps (free: no API calls). */
object MapsLauncher {
    private const val MAPS_PACKAGE = "com.google.android.apps.maps"

    /** Max waypoints per Google Maps link; with origin and destination that is 10 stops per link. */
    const val WAYPOINTS_PER_LINK = 9
    const val STOPS_PER_LINK = WAYPOINTS_PER_LINK + 1

    private fun Stop.destination(): String =
        if (lat != null && lng != null) "$lat,$lng" else address

    private fun Stop.navQuery(): String =
        if (lat != null && lng != null) "$lat,$lng" else Uri.encode(address)

    /** Turn-by-turn navigation to one stop. Returns false if nothing could handle it. */
    fun navigate(context: Context, stop: Stop): Boolean {
        val nav = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${stop.navQuery()}&mode=d"))
            .setPackage(MAPS_PACKAGE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (start(context, nav)) return true
        val web = Uri.parse("https://www.google.com/maps/dir/").buildUpon()
            .appendQueryParameter("api", "1")
            .appendQueryParameter("destination", stop.destination())
            .appendQueryParameter("travelmode", "driving")
            .appendQueryParameter("dir_action", "navigate")
            .build()
        return start(context, Intent(Intent.ACTION_VIEW, web).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun navigateWaze(context: Context, stop: Stop): Boolean {
        val uri = if (stop.lat != null && stop.lng != null) {
            "https://waze.com/ul?ll=${stop.lat},${stop.lng}&navigate=yes"
        } else {
            "https://waze.com/ul?q=${Uri.encode(stop.address)}&navigate=yes"
        }
        return start(context, Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** One chunk of the route preview: stops [fromIndex]..[toIndex] (1-based, inclusive) and its link. */
    data class PreviewChunk(val fromIndex: Int, val toIndex: Int, val uri: Uri)

    /**
     * Splits the ordered stops into Google Maps links of up to 10 stops each. The first link starts
     * from the phone's location; each next link starts at the previous link's last stop.
     */
    fun previewChunks(stops: List<Stop>): List<PreviewChunk> {
        val out = mutableListOf<PreviewChunk>()
        var i = 0
        while (i < stops.size) {
            val chunk = stops.subList(i, minOf(i + STOPS_PER_LINK, stops.size))
            val b = Uri.parse("https://www.google.com/maps/dir/").buildUpon().appendQueryParameter("api", "1")
            if (i > 0) b.appendQueryParameter("origin", stops[i - 1].destination())
            b.appendQueryParameter("destination", chunk.last().destination())
            if (chunk.size > 1) b.appendQueryParameter("waypoints", chunk.dropLast(1).joinToString("|") { it.destination() })
            b.appendQueryParameter("travelmode", "driving")
            out += PreviewChunk(i + 1, i + chunk.size, b.build())
            i += chunk.size
        }
        return out
    }

    fun open(context: Context, uri: Uri): Boolean =
        start(context, Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    fun dial(context: Context, phone: String): Boolean =
        start(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(phone)}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    fun textOnMyWay(context: Context, phone: String): Boolean {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(phone)}"))
            .putExtra("sms_body", "Hi, this is your pharmacy delivery driver. I'm on my way with your delivery.")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return start(context, intent)
    }

    private fun start(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        false
    }
}
