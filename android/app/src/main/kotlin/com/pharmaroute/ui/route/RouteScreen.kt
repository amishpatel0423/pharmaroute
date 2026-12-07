package com.pharmaroute.ui.route

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.pharmaroute.data.Stop
import com.pharmaroute.platform.MapsLauncher
import com.pharmaroute.ui.common.Format
import com.pharmaroute.ui.components.AccentPill
import com.pharmaroute.ui.components.EmptyState
import com.pharmaroute.ui.components.IconBadge
import com.pharmaroute.ui.components.LargeTitleScaffold
import com.pharmaroute.ui.components.LinkButton
import com.pharmaroute.ui.components.PRCard
import com.pharmaroute.ui.components.Pill
import com.pharmaroute.ui.components.PrimaryButton
import com.pharmaroute.ui.components.SecondaryButton
import com.pharmaroute.ui.components.SectionHeader
import com.pharmaroute.ui.components.tick
import com.pharmaroute.ui.theme.Accent
import com.pharmaroute.ui.theme.LocalReduceMotion
import com.pharmaroute.ui.theme.PRColors
import com.pharmaroute.ui.theme.PRShapes
import com.pharmaroute.ui.theme.PRType
import com.pharmaroute.ui.theme.Spacing
import kotlinx.coroutines.delay
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import java.io.File

private const val POLL_INTERVAL_MS = 120_000L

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RouteScreen(
    vm: RouteViewModel,
    signatureDir: File,
    onAddStop: () -> Unit,
    onBulkAdd: () -> Unit,
    onEditStop: (String) -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current
    val reduceMotion = LocalReduceMotion.current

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

    // The first pending stop gets the big "Next up" card; the rest are grouped rows.
    val next = state.pending.firstOrNull()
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

    LargeTitleScaffold(
        title = "Route",
        actions = {
            if (state.settings.botConfigured) {
                IconButton(onClick = { vm.refresh() }) {
                    if (state.syncing) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = PRColors.SkyInk)
                    else Icon(Icons.Rounded.Sync, "Sync with Discord", tint = PRColors.SkyInk)
                }
            }
            IconButton(onClick = { preview = vm.previewChunks() }, enabled = state.pending.isNotEmpty()) {
                Icon(Icons.Rounded.Map, "Preview whole route in Google Maps", tint = if (state.pending.isNotEmpty()) PRColors.SkyInk else PRColors.TextSecondary)
            }
            IconButton(onClick = onBulkAdd) { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, "Paste addresses", tint = PRColors.SkyInk) }
            IconButton(onClick = onAddStop) { Icon(Icons.Rounded.Add, "Add stop", tint = PRColors.SkyInk) }
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.syncing,
            onRefresh = { vm.refresh() },
            modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, bottom = Spacing.xxl),
                verticalArrangement = Arrangement.spacedBy(0.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (state.total == 0) {
                    item(key = "empty") {
                        EmptyState(
                            title = "No stops yet",
                            message = "Add addresses or paste a list to plan your route.",
                            action = {
                                Spacer(Modifier.height(Spacing.s))
                                PrimaryButton("Add stops", onClick = onAddStop, icon = Icons.Rounded.Add)
                                LinkButton("Paste a list", onClick = onBulkAdd)
                            },
                        )
                    }
                    return@LazyColumn
                }

                item(key = "summary") { SummaryCard(state, reduceMotion) }

                item(key = "buttons") {
                    Column(Modifier.padding(top = Spacing.cardGap)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                            PrimaryButton(
                                if (state.completed.isEmpty()) "Start" else "Next stop",
                                onClick = { vm.navigateNext() },
                                enabled = state.pending.isNotEmpty(),
                                icon = Icons.Rounded.Navigation,
                                modifier = Modifier.weight(1.2f),
                            )
                            SecondaryButton(
                                "Optimize",
                                onClick = { haptics.tick(); vm.optimize() },
                                enabled = !state.optimizing && state.pending.isNotEmpty(),
                                modifier = Modifier.weight(1f),
                                icon = {
                                    if (state.optimizing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = PRColors.SkyInk)
                                    else Icon(Icons.Rounded.AutoFixHigh, null, tint = PRColors.SkyInk, modifier = Modifier.size(20.dp))
                                },
                            )
                        }
                        StatusPills(state)
                    }
                }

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

                state.arrivalPrompt?.let { stop ->
                    item(key = "arrival") {
                        Banner(
                            icon = Icons.Rounded.TouchApp,
                            accent = Accent.Sky,
                            text = "Arrived at #${stop.sequence ?: "?"}${stop.label?.let { " ($it)" } ?: ""}?",
                            primary = "Delivered" to { flow.start(stop, vm) },
                            secondary = "Failed" to { flow.failFor = stop },
                            tertiary = "Not yet" to { vm.dismissArrival() },
                        )
                    }
                }

                if (next != null) {
                    item(key = "next-header") { SectionHeader("Next up", Modifier.padding(start = 0.dp)) }
                    item(key = "next-${next.id}") {
                        Box(if (reduceMotion) Modifier else Modifier.animateItem()) {
                            NextUpCard(next, actions, onOpen = { detailFor = next.id })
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
                                onOpen = { detailFor = stop.id },
                                onLongPress = { sheetFor = stop.id },
                                dragHandle = {
                                    DragHandle(Modifier.draggableHandle(onDragStopped = { vm.reorder(listOfNotNull(next?.id) + rest.map { it.id }) }))
                                },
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
}

@Composable
private fun SummaryCard(state: RouteUiState, reduceMotion: Boolean) {
    val progress = if (state.total == 0) 0f else state.delivered.toFloat() / state.total
    val animated by animateFloatAsState(progress, animationSpec = if (reduceMotion) snap() else tween(600), label = "progress")
    PRCard {
        Text("${state.total} stop${if (state.total == 1) "" else "s"}", style = PRType.Title)
        val parts = buildList {
            if (state.hasEstimate) {
                add(Format.duration(state.remainingSeconds))
                add(Format.distance(state.remainingMeters))
            }
            add("${state.delivered} delivered")
            if (state.failed > 0) add("${state.failed} failed")
        }
        Text(parts.joinToString(" · "), style = PRType.Caption)
        Box(
            Modifier.padding(top = Spacing.m).fillMaxWidth().height(6.dp).clip(PRShapes.Pill).background(PRColors.Divider),
        ) {
            Box(Modifier.fillMaxWidth(animated).height(6.dp).clip(PRShapes.Pill).background(PRColors.Mint))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatusPills(state: RouteUiState) {
    val pills = buildList<@Composable () -> Unit> {
        if (state.meta.offline && state.meta.lastOptimizedAt != null) add { Pill("Straight-line estimate", icon = Icons.Rounded.CloudOff, background = PRColors.SurfaceHigh) }
        if (state.meta.manuallyOrdered) add { Pill("Manual order", background = PRColors.SurfaceHigh) }
        if (state.meta.dirty && state.pending.isNotEmpty() && state.meta.lastOptimizedAt != null) add { AccentPill("Route changed · optimize", Accent.Sky) }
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
    PRCard(modifier = Modifier.padding(top = Spacing.cardGap)) {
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
