package com.pharmaroute.car

import android.content.Intent
import android.net.Uri
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import com.pharmaroute.data.Stop
import com.pharmaroute.data.StopStatus
import com.pharmaroute.route.Priority
import com.pharmaroute.ui.common.Format

/** Pending stops in route order, the same order the phone shows. */
internal fun List<Stop>.pendingInOrder(): List<Stop> =
    filter { it.status == StopStatus.PENDING }
        .sortedWith(compareBy<Stop, Int?>(nullsLast()) { it.sequence }.thenBy { it.createdAt })

internal fun Stop.carNumber(): String = sequence?.toString() ?: "–"

internal fun Stop.carTitle(): String {
    val name = label?.takeIf { it.isNotBlank() }
    return if (name != null) "${carNumber()} · $name" else "Stop ${carNumber()}"
}

/** Short flags for the second line: "Emergency · Fridge · Signature · $12.00". */
internal fun Stop.carFlags(): String? = buildList {
    if (priority == Priority.EMERGENCY) add("Emergency")
    if (refrigerated) add("Fridge")
    if (requiresSignature) add("Signature")
    codAmountCents?.let { add("Collect ${Format.money(it)}") }
}.takeIf { it.isNotEmpty() }?.joinToString(" · ")

/** Hands off to the car's navigation app (Google Maps or Waze on the car screen). */
internal fun CarContext.navigateTo(stop: Stop): Boolean {
    val q = if (stop.lat != null && stop.lng != null) "${stop.lat},${stop.lng}" else Uri.encode(stop.address)
    return runCatching {
        startCarApp(Intent(CarContext.ACTION_NAVIGATE, Uri.parse("geo:0,0?q=$q")))
    }.isSuccess.also { ok ->
        if (!ok) CarToast.makeText(this, "No navigation app on the car screen", CarToast.LENGTH_LONG).show()
    }
}

internal fun CarContext.callPhone(phone: String) {
    runCatching { startCarApp(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(phone)}"))) }
        .onFailure { CarToast.makeText(this, "Can't place calls from the car screen", CarToast.LENGTH_LONG).show() }
}
