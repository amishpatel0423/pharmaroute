package com.pharmaroute.ui.route

import android.content.Context
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.Dash
import com.google.android.gms.maps.model.Gap
import com.google.android.gms.maps.model.JointType
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.android.gms.maps.model.RoundCap
import com.google.maps.android.PolyUtil
import com.google.maps.android.compose.CameraPositionState
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapType
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.MarkerComposable
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberUpdatedMarkerState
import com.pharmaroute.R
import com.pharmaroute.data.RouteGeometry
import com.pharmaroute.data.Stop
import com.pharmaroute.map.MarkerKind
import com.pharmaroute.map.RouteGeometryLogic
import com.pharmaroute.route.LatLng
import com.pharmaroute.ui.theme.PRColors
import com.pharmaroute.ui.theme.PRType
import com.google.android.gms.maps.model.LatLng as GLatLng


/** True when this build has a Maps SDK key (MAPS_API_KEY in local.properties or the CI secret). */
fun mapsKeyConfigured(context: Context): Boolean = com.pharmaroute.platform.BuiltInMapsKey.get(context) != null

fun LatLng.toGoogle() = GLatLng(lat, lng)
fun GLatLng.toRoute() = LatLng(latitude, longitude)
private fun Stop.position(): GLatLng? = if (hasLocation) GLatLng(lat!!, lng!!) else null

/** Everything the map draws, derived from the route state. */
data class MapModel(
    val stops: List<Stop>,
    val nextId: String?,
    val geometry: List<RouteGeometry>,
    val routeChanged: Boolean,
    val pharmacy: LatLng?,
) {
    /** Every point the camera should show for "Fit route". */
    fun bounds(): LatLngBounds? {
        val points = stops.mapNotNull { it.position() } +
            geometry.firstOrNull()?.let { r -> listOfNotNull(if (r.fromLat != null && r.fromLng != null) GLatLng(r.fromLat, r.fromLng) else null) }.orEmpty()
        if (points.isEmpty()) return null
        return LatLngBounds.builder().apply { points.forEach { include(it) } }.build()
    }
}

/** Moves the camera to show the whole route. Map padding already keeps it clear of the sheet. */
suspend fun CameraPositionState.fitRoute(model: MapModel, paddingPx: Int, animate: Boolean = true) {
    val bounds = model.bounds() ?: return
    val update = if (bounds.northeast == bounds.southwest) {
        CameraUpdateFactory.newLatLngZoom(bounds.center, 15f)
    } else {
        CameraUpdateFactory.newLatLngBounds(bounds, paddingPx)
    }
    runCatching { if (animate) animate(update, 700) else move(update) }
}

@Composable
fun RouteMap(
    model: MapModel,
    cameraState: CameraPositionState,
    darkTheme: Boolean,
    satellite: Boolean,
    reduceMotion: Boolean,
    myLocationEnabled: Boolean,
    contentPadding: PaddingValues,
    droppedPin: GLatLng?,
    onMarkerClick: (Stop) -> Unit,
    onLongPress: (GLatLng) -> Unit,
    onLoaded: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val style = remember(darkTheme) {
        MapStyleOptions.loadRawResourceStyle(context, if (darkTheme) R.raw.map_style_dark else R.raw.map_style_light)
    }
    GoogleMap(
        modifier = modifier,
        cameraPositionState = cameraState,
        // Satellite uses the hybrid type so street names stay readable; the custom style only fits the plain map.
        properties = MapProperties(
            isMyLocationEnabled = myLocationEnabled,
            mapType = if (satellite) MapType.HYBRID else MapType.NORMAL,
            mapStyleOptions = if (satellite) null else style,
            isBuildingEnabled = false,
        ),
        uiSettings = MapUiSettings(
            compassEnabled = false,
            mapToolbarEnabled = false,
            myLocationButtonEnabled = false,
            zoomControlsEnabled = false,
            indoorLevelPickerEnabled = false,
            tiltGesturesEnabled = false,
        ),
        contentPadding = contentPadding,
        onMapLongClick = onLongPress,
        onMapLoaded = onLoaded,
    ) {
        RouteLines(model)
        model.pharmacy?.let { PharmacyMarker(it.toGoogle()) }
        val byId = model.stops.associateBy { it.id }
        // Done stops first so the pending ones draw on top.
        model.stops.sortedBy { if (it.id == model.nextId) 2 else if (RouteGeometryLogic.markerKind(it) in DONE) 0 else 1 }.forEach { stop ->
            val pos = stop.position() ?: return@forEach
            StopMarker(byId[stop.id] ?: stop, pos, isNext = stop.id == model.nextId, reduceMotion = reduceMotion, onClick = { onMarkerClick(stop) })
        }
        droppedPin?.let { DroppedPin(it) }
    }
}

private val DONE = setOf(MarkerKind.DELIVERED, MarkerKind.FAILED)

@Composable
private fun RouteLines(model: MapModel) {
    if (model.geometry.isEmpty()) return
    val density = LocalDensity.current
    val width = with(density) { 6.dp.toPx() }
    val outline = with(density) { 10.dp.toPx() } // 2dp white each side
    val dash = with(density) { listOf(Dash(10.dp.toPx()), Gap(8.dp.toPx())) }
    val byId = model.stops.associateBy { it.id }
    // After an undo or reorder the line no longer matches: draw the old one faded.
    val alpha = if (model.routeChanged) 0.4f else 1f

    model.geometry.forEach { row ->
        val to = row.toStopId?.let { byId[it]?.position() } ?: if (row.toStopId == null) model.pharmacy?.toGoogle() else null
        val points: List<GLatLng> = row.polyline?.let { runCatching { PolyUtil.decode(it) }.getOrNull() }
            ?: run {
                val from = if (row.fromLat != null && row.fromLng != null) GLatLng(row.fromLat, row.fromLng) else null
                if (from != null && to != null) listOf(from, to) else emptyList()
            }
        if (points.size < 2) return@forEach
        val straight = row.polyline == null
        val done = RouteGeometryLogic.segmentDone(row, byId)
        val color = (if (done) PRColors.Divider else PRColors.Sky).copy(alpha = alpha)
        val z = if (done) 1f else 2f
        Polyline(
            points = points, color = Color.White.copy(alpha = alpha), width = outline, zIndex = z,
            startCap = RoundCap(), endCap = RoundCap(), jointType = JointType.ROUND,
            pattern = if (straight) dash else null,
        )
        Polyline(
            points = points, color = color, width = width, zIndex = z + 0.5f,
            startCap = RoundCap(), endCap = RoundCap(), jointType = JointType.ROUND,
            pattern = if (straight) dash else null,
        )
    }
}

@Composable
private fun StopMarker(stop: Stop, position: GLatLng, isNext: Boolean, reduceMotion: Boolean, onClick: () -> Unit) {
    val kind = RouteGeometryLogic.markerKind(stop)
    val number = stop.sequence?.toString() ?: "–"
    // Soft pulse on the next stop, redrawn in a few steps (markers are bitmaps). Off with reduce motion.
    val pulse = if (isNext && !reduceMotion) {
        val t = rememberInfiniteTransition(label = "pulse")
        val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Restart), label = "p")
        (p * 8).toInt() / 8f
    } else {
        0f
    }
    val state = rememberUpdatedMarkerState(position)
    MarkerComposable(
        stop.id, kind, isNext, number, pulse,
        state = state,
        anchor = Offset(0.5f, 0.5f),
        zIndex = if (isNext) 10f else if (kind in DONE) 3f else 5f,
        title = "Stop $number",
        onClick = { onClick(); true },
    ) {
        MarkerContent(kind, number, isNext, pulse)
    }
}

/** Marker look by state: see the route-map spec. */
@Composable
fun MarkerContent(kind: MarkerKind, number: String, isNext: Boolean, pulse: Float = 0f) {
    val size: Dp = if (isNext) 48.dp else 36.dp
    val halo = if (isNext) 72.dp else size
    Box(Modifier.size(halo), contentAlignment = Alignment.Center) {
        if (isNext && pulse > 0f) {
            val ring = kindColor(kind)
            Box(
                Modifier.size(size + (halo - size) * pulse).clip(CircleShape).background(ring.copy(alpha = 0.35f * (1f - pulse))),
            )
        }
        when (kind) {
            MarkerKind.DELIVERED -> Box(
                Modifier.size(24.dp).alpha(0.6f).clip(CircleShape).background(Color(0xFF8E8E93)).border(2.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(16.dp)) }

            MarkerKind.EMERGENCY -> Box(
                Modifier.size(size).clip(CircleShape).background(PRColors.Coral).border(2.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Text("!", style = PRType.Headline.copy(color = Color.White, fontWeight = FontWeight.Black)) }

            MarkerKind.FAILED -> Box(
                Modifier.size(size).clip(CircleShape).background(Color.White).border(3.dp, PRColors.Warning, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Close, null, tint = PRColors.Warning, modifier = Modifier.size(20.dp)) }

            MarkerKind.NORMAL, MarkerKind.PINNED -> Box(
                Modifier.size(size).clip(CircleShape).background(Color.White).border(if (isNext) 4.dp else 3.dp, kindColor(kind), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    number,
                    style = (if (isNext) PRType.Headline else PRType.Caption).copy(color = Color(0xFF1C1C1E), fontWeight = FontWeight.Bold),
                )
            }
        }
    }
}

private fun kindColor(kind: MarkerKind): Color = when (kind) {
    MarkerKind.NORMAL -> PRColors.Sky
    MarkerKind.EMERGENCY -> PRColors.Coral
    MarkerKind.PINNED -> PRColors.Grape
    MarkerKind.DELIVERED -> Color(0xFF8E8E93)
    MarkerKind.FAILED -> PRColors.Warning
}

@Composable
private fun PharmacyMarker(position: GLatLng) {
    MarkerComposable("pharmacy", state = rememberUpdatedMarkerState(position), anchor = Offset(0.5f, 0.5f), zIndex = 4f, title = "Pharmacy") {
        Box(
            Modifier.size(30.dp).clip(CircleShape).background(Color(0xFF1C1C1E)).border(2.dp, Color.White, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Storefront, "Pharmacy", tint = Color.White, modifier = Modifier.size(16.dp)) }
    }
}

@Composable
private fun DroppedPin(position: GLatLng) {
    MarkerComposable("dropped", state = rememberUpdatedMarkerState(position), anchor = Offset(0.5f, 1f), zIndex = 20f) {
        Icon(Icons.Rounded.Place, null, tint = PRColors.Coral, modifier = Modifier.size(40.dp))
    }
}

