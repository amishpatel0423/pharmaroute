package com.pharmaroute.car

import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarLocation
import androidx.car.app.model.Distance
import androidx.car.app.model.DistanceSpan
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Metadata
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Place
import androidx.car.app.model.PlaceListMapTemplate
import androidx.car.app.model.PlaceMarker
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import android.text.Spannable
import android.text.SpannableString
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.pharmaroute.appContainer
import com.pharmaroute.data.FailReason
import com.pharmaroute.data.Stop
import com.pharmaroute.data.StopStatus
import com.pharmaroute.route.Priority
import kotlinx.coroutines.launch

/** Base: keeps [stops] in step with the database and redraws when it changes. */
abstract class StopsScreen(carContext: CarContext) : Screen(carContext) {
    protected val container = carContext.appContainer
    protected var stops: List<Stop>? = null
        private set

    init {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                container.repo.stops.collect {
                    stops = it
                    onStopsChanged()
                    invalidate()
                }
            }
        }
    }

    protected open fun onStopsChanged() {}

    protected fun toast(text: String) = CarToast.makeText(carContext, text, CarToast.LENGTH_SHORT).show()
}

/** Home: remaining stops in route order, with numbered pins on the map. */
class RouteListScreen(carContext: CarContext) : StopsScreen(carContext) {
    override fun onGetTemplate(): Template {
        val all = stops
        val builder = PlaceListMapTemplate.Builder().setHeaderAction(Action.APP_ICON)
        if (all == null) return builder.setTitle("Route").setLoading(true).build()

        val pending = all.pendingInOrder()
        val delivered = all.count { it.status == StopStatus.DELIVERED }
        builder.setTitle(if (pending.isEmpty()) "Route" else "${pending.size} left · $delivered delivered")

        val list = ItemList.Builder().setNoItemsMessage(
            if (all.isEmpty()) "No stops yet. Add them on your phone." else "All stops done",
        )
        pending.take(placeListLimit()).forEachIndexed { index, stop ->
            val meters = stop.legDistanceMeters ?: pending.getOrNull(index - 1)?.let { straightLineMeters(it, stop) }
            list.addItem(stopRow(stop, isNext = index == 0, meters) { screenManager.push(StopScreen(carContext, stop.id)) })
        }
        return builder.setItemList(list.build()).build()
    }

    private fun placeListLimit(): Int = runCatching {
        if (carContext.carAppApiLevel >= 2) {
            carContext.getCarService(ConstraintManager::class.java)
                .getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_PLACE_LIST)
        } else {
            6
        }
    }.getOrDefault(6)

    private fun stopRow(stop: Stop, isNext: Boolean, meters: Long?, onClick: () -> Unit): Row {
        val row = Row.Builder()
            .setTitle(if (isNext) "Next: ${stop.carTitle()}" else stop.carTitle())
            .setOnClickListener(onClick)
        // Map lists need a distance on each row ("2.3 km · address"); a row without one is shown as browsable.
        if (meters != null) {
            val text = SpannableString("  · ${stop.address}")
            val km = Distance.create(meters / 1000.0, Distance.UNIT_KILOMETERS_P1)
            text.setSpan(DistanceSpan.create(km), 0, 1, Spannable.SPAN_INCLUSIVE_INCLUSIVE)
            row.addText(text)
        } else {
            row.addText(stop.address).setBrowsable(true)
        }
        stop.carFlags()?.let { row.addText(it) }
        if (stop.lat != null && stop.lng != null) {
            val marker = PlaceMarker.Builder()
                .setLabel(stop.carNumber().take(3))
                .setColor(if (stop.priority == Priority.EMERGENCY) CarColor.RED else CarColor.BLUE)
                .build()
            row.setMetadata(
                Metadata.Builder().setPlace(Place.Builder(CarLocation.create(stop.lat, stop.lng)).setMarker(marker).build()).build(),
            )
        }
        return row.build()
    }
}

/** One stop: address and notes, Navigate, Delivered, Couldn't deliver. */
class StopScreen(carContext: CarContext, private val stopId: String) : StopsScreen(carContext) {
    private val stop: Stop? get() = stops?.firstOrNull { it.id == stopId }

    override fun onStopsChanged() {
        // Finished on the phone while this was open: go back to the list.
        val s = stops ?: return
        if (s.none { it.id == stopId && it.status == StopStatus.PENDING }) screenManager.popToRoot()
    }

    override fun onGetTemplate(): Template {
        val stop = stop
        if (stop == null) {
            return PaneTemplate.Builder(Pane.Builder().setLoading(true).build()).setHeaderAction(Action.BACK).setTitle("Stop").build()
        }
        val pane = Pane.Builder()
        pane.addRow(Row.Builder().setTitle(stop.address).apply { stop.carFlags()?.let { addText(it) } }.build())
        stop.notes?.takeIf { it.isNotBlank() }?.let { pane.addRow(Row.Builder().setTitle("Notes").addText(it).build()) }
        if (stop.requiresSignature) {
            pane.addRow(Row.Builder().setTitle("Signature needed").addText("Mark this one delivered on your phone").build())
        }

        pane.addAction(
            Action.Builder().setTitle("Navigate").setBackgroundColor(CarColor.BLUE).setOnClickListener {
                if (carContext.navigateTo(stop)) lifecycleScope.launch { container.repo.setNavigating(stop.id) }
            }.build(),
        )
        if (!stop.requiresSignature) {
            pane.addAction(
                Action.Builder().setTitle(stop.codAmountCents?.let { "Delivered, got ${com.pharmaroute.ui.common.Format.money(it)}" } ?: "Delivered").setBackgroundColor(CarColor.GREEN).setOnClickListener {
                    lifecycleScope.launch {
                        container.repo.complete(stop.id, container.location.lastKnown())
                        toast("Delivered #${stop.carNumber()}")
                    }
                }.build(),
            )
        }

        val strip = ActionStrip.Builder().addAction(
            Action.Builder().setTitle("Couldn't deliver").setOnClickListener {
                screenManager.push(FailReasonScreen(carContext, stop.id))
            }.build(),
        )
        stop.phone?.takeIf { it.isNotBlank() }?.let { phone ->
            strip.addAction(Action.Builder().setTitle("Call").setOnClickListener { carContext.callPhone(phone) }.build())
        }

        return PaneTemplate.Builder(pane.build())
            .setTitle(stop.carTitle())
            .setHeaderAction(Action.BACK)
            .setActionStrip(strip.build())
            .build()
    }
}

/** Why it couldn't be delivered. "Other" needs typing, so it stays on the phone. */
class FailReasonScreen(carContext: CarContext, private val stopId: String) : StopsScreen(carContext) {
    override fun onGetTemplate(): Template {
        val list = ItemList.Builder()
        FailReason.entries.filter { it != FailReason.OTHER }.forEach { reason ->
            list.addItem(
                Row.Builder().setTitle(reason.label).setOnClickListener {
                    lifecycleScope.launch {
                        val stop = container.repo.stop(stopId)
                        container.repo.fail(stopId, reason, null, container.location.lastKnown())
                        toast("Failed #${stop?.carNumber() ?: "?"}: ${reason.label}")
                        screenManager.popToRoot()
                    }
                }.build(),
            )
        }
        return ListTemplate.Builder().setTitle("Couldn't deliver").setHeaderAction(Action.BACK).setSingleList(list.build()).build()
    }
}

/** Straight-line distance between two stops, for rows with no drive distance from the last optimize. */
private fun straightLineMeters(a: Stop, b: Stop): Long? {
    if (a.lat == null || a.lng == null || b.lat == null || b.lng == null) return null
    val out = FloatArray(1)
    android.location.Location.distanceBetween(a.lat, a.lng, b.lat, b.lng, out)
    return out[0].toLong()
}
