package com.pharmaroute.ui.route

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Satellite
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.maps.android.compose.rememberCameraPositionState
import com.pharmaroute.data.Stop
import com.pharmaroute.platform.AddressGeocoder
import com.pharmaroute.platform.MapsLauncher
import com.pharmaroute.ui.common.Format
import com.pharmaroute.ui.components.AccentPill
import com.pharmaroute.ui.components.EmptyState
import com.pharmaroute.ui.components.GroupCard
import com.pharmaroute.ui.components.GroupRow
import com.pharmaroute.ui.components.IconBadge
import com.pharmaroute.ui.components.LinkButton
import com.pharmaroute.ui.components.PRCard
import com.pharmaroute.ui.components.PRSheet
import com.pharmaroute.ui.components.Pill
import com.pharmaroute.ui.components.PrimaryButton
import com.pharmaroute.ui.components.RowDivider
import com.pharmaroute.ui.components.SectionHeader
import com.pharmaroute.ui.components.SheetContent
import com.pharmaroute.ui.components.groupFill
import com.pharmaroute.ui.components.tick
import com.pharmaroute.ui.theme.Accent
import com.pharmaroute.ui.theme.LocalReduceMotion
import com.pharmaroute.ui.theme.PRColors
import com.pharmaroute.ui.theme.PRShapes
import com.pharmaroute.ui.theme.PRType
import com.pharmaroute.ui.theme.Spacing
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

private const val POLL_INTERVAL_MS = 120_000L
private const val TOAST_MS = 3_500L

/**
 * Complete / fail flows shared by the Route tab: signature pad first if required, COD confirmation
 * if there is money to collect, reason sheet for failures.
 */
class CompletionFlow {
    var failFor by mutableStateOf<Stop?>(null)
    var signFor by mutableStateOf<Stop?>(null)
    var codFor by mutableStateOf<Stop?>(null)

    fun start(stop: Stop, vm: RouteViewModel) {
        when {
            stop.requiresSignature -> signFor = stop
            (stop.codAmountCents ?: 0) > 0 -> codFor = stop
            else -> vm.complete(stop)
        }
    }
}

@Composable
fun CompletionDialogs(flow: CompletionFlow, vm: RouteViewModel, signatureDir: File) {
    flow.failFor?.let { stop ->
        FailDialog(stop, onDismiss = { flow.failFor = null }) { reason, text ->
            flow.failFor = null
            vm.fail(stop, reason, text)
        }
    }
    flow.codFor?.let { stop ->
        CodDialog(stop, onDismiss = { flow.codFor = null }) {
            flow.codFor = null
            vm.complete(stop)
        }
    }
    flow.signFor?.let { stop ->
        SignatureDialog(stop, signatureDir, onDismiss = { flow.signFor = null }) { path ->
            flow.signFor = null
            vm.complete(stop, path)
        }
    }
}

/**
 * Route tab, Apple Maps style: the whole route on a full-screen map, with the stop list in a
 * three-position sheet over it (Peek: summary and Start; Half: next stop; Full: every stop).
 */
@Composable
fun RouteScreen(
    vm: RouteViewModel,
    signatureDir: File,
    onAddStop: () -> Unit,
    onAddStopAt: (AddressGeocoder.Candidate) -> Unit,
    onBulkAdd: () -> Unit,
    onEditStop: (String) -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val model by vm.mapModel.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current
    val reduceMotion = LocalReduceMotion.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val hasMapKey = remember { mapsKeyConfigured(context) }
    val dark = isSystemInDarkTheme()

    // "Arrived at #3?" when the driver comes back from Google Maps.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.onResume() }

    // Pull Discord stops on open and every 2 minutes while this screen is visible.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                vm.refresh(silent = true)
                delay(POLL_INTERVAL_MS)
            }
        }
    }

    val flow = remember { CompletionFlow() }
    var detailFor by remember { mutableStateOf<String?>(null) }
    var sheetFor by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<List<MapsLauncher.PreviewChunk>?>(null) }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var addMenu by remember { mutableStateOf(false) }
    var droppedPin by remember { mutableStateOf<com.google.android.gms.maps.model.LatLng?>(null) }
    var droppedAddress by remember { mutableStateOf<AddressGeocoder.Candidate?>(null) }
    var droppedLooking by remember { mutableStateOf(false) }
    var toast by remember { mutableStateOf<String?>(null) }
    var askLocation by remember { mutableStateOf(false) }
    var hasLocation by remember { mutableStateOf(vm.hasLocationPermission()) }
    var mapLoaded by remember { mutableStateOf(false) }
    // Map / satellite choice is remembered between launches.
    val mapPrefs = remember { context.getSharedPreferences("map", android.content.Context.MODE_PRIVATE) }
    var satellite by remember { mutableStateOf(mapPrefs.getBoolean("satellite", false)) }

    val cameraState = rememberCameraPositionState()
    val fitPaddingPx = with(density) { 48.dp.roundToPx() }

    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        hasLocation = result.values.any { it }
        if (hasLocation) scope.launch { vm.myLocation()?.let { cameraState.animate(CameraUpdateFactory.newLatLngZoom(it.toGoogle(), 15f), 600) } }
    }

    val wazeEnabled = state.settings.offerWaze
    val actions = remember(vm, wazeEnabled) {
        StopActions(
            navigate = { vm.navigate(it) },
            navigateWaze = if (wazeEnabled) ({ vm.navigate(it, waze = true) }) else null,
            call = vm::call,
            text = vm::textOnMyWay,
            complete = { flow.start(it, vm) },
            fail = { flow.failFor = it },
            edit = { onEditStop(it.id) },
            delete = vm::delete,
            setPin = vm::setPin,
            setEmergency = vm::setEmergency,
            setFlags = vm::setFlags,
        )
    }

    val next = state.pending.firstOrNull()
    val selected = selectedId?.let { id -> state.pending.firstOrNull { it.id == id } }
    // Local copy of the rest for drag-to-reorder; committed when the drag ends.
    var rest by remember(state.pending) { mutableStateOf(state.pending.drop(1)) }
    val listState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        val fromIndex = rest.indexOfFirst { it.id == from.key }
        val toIndex = rest.indexOfFirst { it.id == to.key }
        if (fromIndex >= 0 && toIndex >= 0) {
            rest = rest.toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
            haptics.tick()
        }
    }

    val sheetState = remember { AnchoredDraggableState(SheetStop.Half) }
    // At Peek only the top of the list shows, so it must be the summary, not wherever the list was scrolled to.
    LaunchedEffect(sheetState.settledValue) {
        if (sheetState.settledValue == SheetStop.Peek) listState.animateScrollToItem(0)
    }

    fun focusOn(stop: Stop) {
        if (!stop.hasLocation) return
        scope.launch {
            runCatching {
                cameraState.animate(CameraUpdateFactory.newLatLngZoom(com.google.android.gms.maps.model.LatLng(stop.lat!!, stop.lng!!), 15f), 600)
            }
        }
    }

    fun select(stop: Stop) {
        selectedId = stop.id
        scope.launch {
            sheetState.animateTo(SheetStop.Half)
            listState.animateScrollToItem(0)
        }
        focusOn(stop)
    }

    // After Optimize: fit the whole route, open the sheet at Half the first time, show the toast pill.
    LaunchedEffect(vm) {
        vm.mapEvents.collect { e ->
            when (e) {
                is MapEvent.Optimized -> {
                    selectedId = null
                    if (e.firstTime) sheetState.animateTo(SheetStop.Half)
                    toast = e.toast
                    if (mapLoaded) cameraState.fitRoute(vm.mapModel.value, fitPaddingPx)
                }
            }
        }
    }
    LaunchedEffect(toast) {
        if (toast != null) {
            delay(TOAST_MS)
            toast = null
        }
    }
    // Back from Google Maps ("Arrived?"): drop the sheet to Peek so the map and the prompt both show.
    LaunchedEffect(state.arrivalPrompt?.id) {
        if (state.arrivalPrompt != null) sheetState.animateTo(SheetStop.Peek)
    }
    // On Delivered, pan to the new next stop.
    var lastNextId by remember { mutableStateOf(model.nextId) }
    LaunchedEffect(model.nextId, mapLoaded) {
        val id = model.nextId
        if (mapLoaded && id != null && lastNextId != null && id != lastNextId) {
            state.pending.firstOrNull { it.id == id }?.let { focusOn(it) }
        }
        lastNextId = id
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(PRColors.Background)) {
        val containerPx = constraints.maxHeight.toFloat()
        val statusTopPx = WindowInsets.statusBars.getTop(density).toFloat()
        val fullTopPx = statusTopPx + with(density) { 8.dp.toPx() }
        var peekPx by remember { mutableFloatStateOf(with(density) { 180.dp.toPx() }) }
        LaunchedEffect(containerPx, peekPx, fullTopPx) {
            sheetState.updateAnchors(sheetAnchors(containerPx, fullTopPx, peekPx), sheetState.targetValue)
        }
        val sheetTopPx = sheetState.offset.takeUnless { it.isNaN() } ?: (containerPx * 0.48f)
        val halfPx = sheetState.anchors.positionOf(SheetStop.Half).takeUnless { it.isNaN() } ?: (containerPx * 0.48f)
        // Map padding follows the settled sheet (not every drag frame), never more than Half.
        val settledTopPx = sheetState.anchors.positionOf(sheetState.settledValue).takeUnless { it.isNaN() } ?: halfPx
        val mapBottomPadding = with(density) { (containerPx - maxOf(settledTopPx, halfPx)).coerceAtLeast(0f).toDp() }
        val headerHeight = 64.dp
        val mapTopPadding = with(density) { statusTopPx.toDp() } + headerHeight

        // --- Map (or "Map unavailable") ---
        if (hasMapKey) {
            RouteMap(
                model = model,
                cameraState = cameraState,
                darkTheme = dark,
                satellite = satellite,
                reduceMotion = reduceMotion,
                myLocationEnabled = hasLocation,
                contentPadding = PaddingValues(top = mapTopPadding, bottom = mapBottomPadding),
                droppedPin = droppedPin,
                onMarkerClick = { stop ->
                    haptics.tick()
                    if (stop.status == com.pharmaroute.data.StopStatus.PENDING) select(stop)
                },
                onLongPress = { point ->
                    haptics.tick()
                    droppedPin = point
                    droppedAddress = null
                    droppedLooking = true
                    scope.launch {
                        droppedAddress = vm.addressAt(point.toRoute())
                        droppedLooking = false
                    }
                },
                onLoaded = {
                    mapLoaded = true
                    scope.launch { cameraState.fitRoute(model, fitPaddingPx, animate = false) }
                },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                Modifier.fillMaxWidth().height(with(density) { sheetTopPx.toDp() }).padding(top = mapTopPadding),
                contentAlignment = Alignment.Center,
            ) {
                EmptyState(title = "Map unavailable", message = "Add a Maps key to this build to see the route here. See the README.")
            }
        }

        // --- Floating header ---
        Row(
            Modifier.statusBarsPadding().padding(horizontal = Spacing.m, vertical = Spacing.s).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            Row(
                Modifier.weight(1f).height(48.dp).floating(PRShapes.Card).background(PRColors.Surface).padding(horizontal = Spacing.l),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Route", style = PRType.Headline, modifier = Modifier.weight(1f))
                if (state.total > 0) {
                    Text("${state.delivered}/${state.total}", style = PRType.Caption)
                }
            }
            if (state.settings.botConfigured) {
                MapButton(Icons.Rounded.Sync, "Sync with Discord", busy = state.syncing) { vm.refresh() }
            }
            MapButton(Icons.Rounded.Add, "Add stop") { addMenu = true }
            MapButton(
                Icons.Rounded.AutoFixHigh, "Optimize", busy = state.optimizing,
                enabled = state.pending.isNotEmpty(),
            ) { haptics.tick(); vm.optimize() }
        }

        // --- Map pills and toast ---
        Column(
            Modifier.statusBarsPadding().padding(top = headerHeight + Spacing.xs).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            AnimatedVisibility(toast != null, enter = fadeIn(), exit = fadeOut()) {
                Pill(toast.orEmpty(), background = PRColors.TextPrimary, contentColor = PRColors.Surface, modifier = Modifier.floating(PRShapes.Pill))
            }
            if (hasMapKey && model.routeChanged && state.pending.isNotEmpty()) {
                AccentPill(
                    "Route changed · Re-optimize", Accent.Sky, icon = Icons.Rounded.Refresh,
                    modifier = Modifier.floating(PRShapes.Pill).clickable(onClickLabel = "Re-optimize") { haptics.tick(); vm.optimize() },
                )
            } else if (hasMapKey && state.meta.offline && state.meta.lastOptimizedAt != null && state.pending.isNotEmpty()) {
                Pill("Straight-line estimate", icon = Icons.Rounded.CloudOff, background = PRColors.SurfaceHigh, modifier = Modifier.floating(PRShapes.Pill))
            }
        }

        // --- Map buttons on the right, riding above the sheet ---
        if (hasMapKey) {
            val buttonsBottom = sheetTopPx - with(density) { Spacing.m.toPx() }
            val buttonsTop = buttonsBottom - with(density) { (44.dp * 3 + Spacing.s * 2).toPx() }
            if (buttonsTop > fullTopPx + with(density) { (headerHeight + 48.dp).toPx() }) {
                Column(
                    Modifier.align(Alignment.TopEnd).offset { IntOffset(0, buttonsTop.roundToInt()) }.padding(end = Spacing.m),
                    verticalArrangement = Arrangement.spacedBy(Spacing.s),
                ) {
                    MapButton(
                        if (satellite) Icons.Rounded.Map else Icons.Rounded.Satellite,
                        if (satellite) "Show map view" else "Show satellite view",
                    ) {
                        haptics.tick()
                        satellite = !satellite
                        mapPrefs.edit().putBoolean("satellite", satellite).apply()
                    }
                    MapButton(Icons.Rounded.MyLocation, "My location") {
                        if (vm.hasLocationPermission()) {
                            hasLocation = true
                            scope.launch { vm.myLocation()?.let { cameraState.animate(CameraUpdateFactory.newLatLngZoom(it.toGoogle(), 15f), 600) } }
                        } else {
                            askLocation = true
                        }
                    }
                    MapButton(Icons.Rounded.FitScreen, "Fit route") { scope.launch { cameraState.fitRoute(model, fitPaddingPx) } }
                }
            }
        }

        // --- The sheet ---
        RouteSheet(state = sheetState, height = with(density) { (containerPx - fullTopPx).toDp() }) {
            SheetContent {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, bottom = Spacing.xxl),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item(key = "peek") {
                        Column(Modifier.onSizeChanged { peekPx = it.height + with(density) { (19.dp + Spacing.l).toPx() } }) {
                            if (state.total == 0) {
                                EmptyState(
                                    title = "No stops yet",
                                    message = "Add addresses or paste a list to plan your route. Long-press the map to add a stop there.",
                                    action = {
                                        Spacer(Modifier.height(Spacing.s))
                                        PrimaryButton("Add stops", onClick = onAddStop, icon = Icons.Rounded.Add)
                                        LinkButton("Paste a list", onClick = onBulkAdd)
                                    },
                                )
                            } else {
                                PeekSummary(state, reduceMotion)
                                state.arrivalPrompt?.let { stop ->
                                    Banner(
                                        icon = Icons.Rounded.TouchApp,
                                        accent = Accent.Sky,
                                        text = "Arrived at #${stop.sequence ?: "?"}${stop.label?.let { " ($it)" } ?: ""}?",
                                        primary = "Delivered" to { flow.start(stop, vm) },
                                        secondary = "Failed" to { flow.failFor = stop },
                                        tertiary = "Not yet" to { vm.dismissArrival() },
                                    )
                                }
                                Spacer(Modifier.height(Spacing.m))
                                PrimaryButton(
                                    if (state.completed.isEmpty()) "Start" else "Next stop",
                                    onClick = { vm.navigateNext() },
                                    enabled = state.pending.isNotEmpty(),
                                    icon = Icons.Rounded.Navigation,
                                )
                            }
                        }
                    }
                    if (state.total == 0) return@LazyColumn

                    item(key = "pills") { StatusPills(state, showMapPills = !hasMapKey, routeChanged = model.routeChanged) }

                    if (state.meta.emergencyAlert && state.pending.isNotEmpty()) {
                        item(key = "emergency") {
                            Banner(
                                icon = Icons.Rounded.Warning,
                                accent = Accent.Coral,
                                text = "New emergency stop added. Re-optimize to deliver it first.",
                                primary = "Re-optimize" to { vm.optimize() },
                                secondary = "Dismiss" to { vm.dismissEmergencyAlert() },
                            )
                        }
                    }

                    // Half: the selected stop (tapped on the map or in the list), else the next stop.
                    val focus = selected ?: next
                    if (focus != null) {
                        item(key = "focus-header") {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                SectionHeader(if (selected != null && selected.id != next?.id) "Stop #${selected.sequence ?: "?"}" else "Next up", Modifier.weight(1f).padding(start = 0.dp))
                                if (selected != null) {
                                    IconButton(onClick = { selectedId = null }) { Icon(Icons.Rounded.Close, "Clear selection", tint = PRColors.TextSecondary) }
                                }
                            }
                        }
                        item(key = "focus-${focus.id}") {
                            Box(if (reduceMotion) Modifier else Modifier.animateItem()) {
                                NextUpCard(focus, actions, onOpen = { detailFor = focus.id })
                            }
                        }
                    }

                    if (rest.isNotEmpty()) {
                        item(key = "rest-header") { SectionHeader("Up next", Modifier.padding(start = 0.dp)) }
                        itemsIndexed(rest, key = { _, s -> s.id }) { index, stop ->
                            ReorderableItem(reorderState, key = stop.id, animateItemModifier = if (reduceMotion) Modifier else Modifier.animateItem()) { _ ->
                                StopRow(
                                    stop = stop,
                                    shape = groupShape(index, rest.size),
                                    showDivider = index < rest.lastIndex,
                                    actions = actions,
                                    onOpen = { select(stop) },
                                    onLongPress = { sheetFor = stop.id },
                                    highlighted = stop.id == selectedId,
                                    dragHandle = {
                                        DragHandle(Modifier.draggableHandle(onDragStopped = { vm.reorder(listOfNotNull(next?.id) + rest.map { it.id }) }))
                                    },
                                )
                            }
                        }
                    }

                    if (state.pending.isNotEmpty()) {
                        item(key = "preview") {
                            LinkButton(
                                "Open the whole route in Google Maps",
                                onClick = { preview = vm.previewChunks() },
                                modifier = Modifier.fillMaxWidth().padding(top = Spacing.m),
                            )
                        }
                    }
                }
            }
        }
    }

    CompletionDialogs(flow, vm, signatureDir)
    detailFor?.let { id ->
        state.pending.firstOrNull { it.id == id }?.let { stop -> StopDetailSheet(stop, actions, onDismiss = { detailFor = null }) }
            ?: run { detailFor = null }
    }
    sheetFor?.let { id ->
        state.pending.firstOrNull { it.id == id }?.let { stop -> StopActionSheet(stop, actions, onDismiss = { sheetFor = null }) }
            ?: run { sheetFor = null }
    }
    preview?.let { chunks ->
        if (chunks.size == 1) {
            LaunchedEffect(chunks) {
                vm.openPreview(chunks.first())
                preview = null
            }
        } else {
            PreviewDialog(chunks, onDismiss = { preview = null }) { vm.openPreview(it) }
        }
    }
    if (addMenu) {
        PRSheet(onDismiss = { addMenu = false }) {
            Column(Modifier.padding(horizontal = Spacing.screen).padding(bottom = Spacing.xl)) {
                GroupCard {
                    GroupRow("Add a stop", leading = { IconBadge(Icons.Rounded.Add, Accent.Sky) }, onClick = { addMenu = false; onAddStop() })
                    RowDivider(startIndent = Spacing.l + 32.dp + Spacing.m)
                    GroupRow("Paste addresses", leading = { IconBadge(Icons.AutoMirrored.Rounded.PlaylistAdd, Accent.Sky) }, onClick = { addMenu = false; onBulkAdd() })
                }
                Text(
                    "Tip: long-press the map to add a stop at that spot.",
                    style = PRType.Caption,
                    modifier = Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s),
                )
            }
        }
    }
    droppedPin?.let { point ->
        PRSheet(onDismiss = { droppedPin = null }) {
            Column(Modifier.padding(horizontal = Spacing.screen).padding(bottom = Spacing.xl)) {
                Text("Add stop here?", style = PRType.Title)
                Text(
                    when {
                        droppedLooking -> "Looking up the address…"
                        droppedAddress != null -> droppedAddress!!.address
                        else -> "No address found for this spot. You can type one on the next screen."
                    },
                    style = PRType.Body.copy(color = PRColors.TextSecondaryAccessible),
                    modifier = Modifier.padding(top = Spacing.xs, bottom = Spacing.l),
                )
                PrimaryButton(
                    "Add stop here",
                    enabled = !droppedLooking,
                    icon = Icons.Rounded.Add,
                    onClick = {
                        val candidate = droppedAddress ?: AddressGeocoder.Candidate(
                            String.format(Locale.US, "%.5f, %.5f", point.latitude, point.longitude),
                            point.toRoute(),
                        )
                        droppedPin = null
                        onAddStopAt(candidate)
                    },
                )
                LinkButton("Cancel", onClick = { droppedPin = null }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
    if (askLocation) {
        PRSheet(onDismiss = { askLocation = false }) {
            Column(Modifier.padding(horizontal = Spacing.screen).padding(bottom = Spacing.xl), horizontalAlignment = Alignment.CenterHorizontally) {
                IconBadge(Icons.Rounded.MyLocation, Accent.Sky, size = 56.dp)
                Text("Show where you are", style = PRType.Title, modifier = Modifier.padding(top = Spacing.m))
                Text(
                    "PharmaRoute uses your location to show you on the map and to start the route from where you are. It stays on this phone.",
                    style = PRType.Body.copy(color = PRColors.TextSecondaryAccessible),
                    modifier = Modifier.padding(vertical = Spacing.m),
                )
                PrimaryButton("Allow location", onClick = {
                    askLocation = false
                    locationLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                })
                LinkButton("Not now", onClick = { askLocation = false }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

/** White floating control over the map, with a very soft shadow. */
private fun Modifier.floating(shape: androidx.compose.ui.graphics.Shape): Modifier = this
    .shadow(8.dp, shape, clip = false, ambientColor = Color.Black.copy(alpha = 0.10f), spotColor = Color.Black.copy(alpha = 0.16f))
    .clip(shape)

/** 44dp round white button with a Sky icon, Apple Maps style. */
@Composable
private fun MapButton(icon: ImageVector, label: String, enabled: Boolean = true, busy: Boolean = false, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        enabled = enabled && !busy,
        modifier = Modifier.size(44.dp).floating(CircleShape).background(PRColors.Surface),
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = PRColors.SkyInk)
        } else {
            Icon(icon, contentDescription = label, tint = if (enabled) PRColors.SkyInk else PRColors.TextSecondary)
        }
    }
}

/** Peek row: "8 stops · 42 min · 23.4 km" and progress. */
@Composable
private fun PeekSummary(state: RouteUiState, reduceMotion: Boolean) {
    val progress = if (state.total == 0) 0f else state.delivered.toFloat() / state.total
    val animated by animateFloatAsState(progress, animationSpec = if (reduceMotion) snap() else tween(600), label = "progress")
    val parts = buildList {
        add("${state.pending.size} stop${if (state.pending.size == 1) "" else "s"}")
        if (state.hasEstimate) {
            add(Format.duration(state.remainingSeconds))
            add(Format.distance(state.remainingMeters))
        }
    }
    Text(parts.joinToString(" · "), style = PRType.Title, maxLines = 1, overflow = TextOverflow.Ellipsis)
    val done = buildList {
        add("${state.delivered} delivered")
        if (state.failed > 0) add("${state.failed} failed")
    }
    Text(done.joinToString(" · "), style = PRType.Caption)
    Box(Modifier.padding(top = Spacing.s).fillMaxWidth().height(6.dp).clip(PRShapes.Pill).background(PRColors.Divider)) {
        Box(Modifier.fillMaxWidth(animated).height(6.dp).clip(PRShapes.Pill).background(PRColors.Mint))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatusPills(state: RouteUiState, showMapPills: Boolean, routeChanged: Boolean) {
    val pills = buildList<@Composable () -> Unit> {
        if (showMapPills && state.meta.offline && state.meta.lastOptimizedAt != null) add { Pill("Straight-line estimate", icon = Icons.Rounded.CloudOff, background = PRColors.SurfaceHigh) }
        if (state.meta.manuallyOrdered) add { Pill("Manual order", background = PRColors.SurfaceHigh) }
        if (showMapPills && state.pending.isNotEmpty() && (routeChanged || (state.meta.dirty && state.meta.lastOptimizedAt != null))) add { AccentPill("Route changed · Re-optimize", Accent.Sky) }
        if (state.meta.lastOptimizedAt == null && state.pending.size > 1) add { AccentPill("Not optimized yet", Accent.Sky) }
        if (state.outboxCount > 0) add { Pill("${state.outboxCount} update(s) waiting to send", icon = Icons.Rounded.Sync, background = PRColors.SurfaceHigh) }
        if (state.settings.botConfigured && state.meta.lastSyncError != null) add { AccentPill("Discord: ${state.meta.lastSyncError}", Accent.Coral) }
    }
    if (pills.isEmpty()) return
    FlowRow(
        Modifier.padding(top = Spacing.m),
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) { pills.forEach { it() } }
}

@Composable
private fun Banner(
    icon: ImageVector,
    accent: Accent,
    text: String,
    primary: Pair<String, () -> Unit>,
    secondary: Pair<String, () -> Unit>,
    tertiary: Pair<String, () -> Unit>? = null,
) {
    PRCard(modifier = Modifier.padding(top = Spacing.cardGap), color = groupFill()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            IconBadge(icon, accent)
            Text(text, style = PRType.Headline, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(Spacing.m))
        PrimaryButton(primary.first, onClick = primary.second, accent = if (accent == Accent.Coral) Accent.Sky else Accent.Mint)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            LinkButton(secondary.first, onClick = secondary.second, color = if (accent == Accent.Sky) PRColors.WarningInk else PRColors.SkyInk)
            tertiary?.let { LinkButton(it.first, onClick = it.second) }
        }
    }
}
