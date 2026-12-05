package com.pharmaroute.ui.route

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.pharmaroute.data.Stop
import com.pharmaroute.data.StopStatus
import com.pharmaroute.platform.MapsLauncher
import com.pharmaroute.ui.common.Format
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import java.io.File

private const val POLL_INTERVAL_MS = 120_000L
private const val UNDO_WINDOW_MS = 8_000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RouteScreen(
    vm: RouteViewModel,
    signatureDir: File,
    onAddStop: () -> Unit,
    onBulkAdd: () -> Unit,
    onEditStop: (String) -> Unit,
    onSettings: () -> Unit,
    onSummary: () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // Snackbars: "Delivered #3 · UNDO" stays for 8 seconds.
    LaunchedEffect(vm) {
        vm.events.collect { msg ->
            scope.launch {
                snackbar.currentSnackbarData?.dismiss()
                val result = withTimeoutOrNull(UNDO_WINDOW_MS) {
                    snackbar.showSnackbar(msg.text, msg.actionLabel, withDismissAction = true, duration = SnackbarDuration.Indefinite)
                }
                if (result == SnackbarResult.ActionPerformed) {
                    when (val a = msg.action) {
                        is UiAction.Undo -> vm.undo(a.stopId)
                        UiAction.Reoptimize -> vm.optimize()
                        null -> Unit
                    }
                }
            }
        }
    }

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

    var failFor by remember { mutableStateOf<Stop?>(null) }
    var signFor by remember { mutableStateOf<Stop?>(null) }
    var codFor by remember { mutableStateOf<Stop?>(null) }
    var deleteFor by remember { mutableStateOf<Stop?>(null) }
    var preview by remember { mutableStateOf<List<MapsLauncher.PreviewChunk>?>(null) }
    var completedOpen by rememberSaveable { mutableStateOf(false) }

    /** Complete flow: signature pad first if required, COD confirmation if there is money to collect. */
    fun startComplete(stop: Stop) {
        when {
            stop.requiresSignature -> signFor = stop
            (stop.codAmountCents ?: 0) > 0 -> codFor = stop
            else -> vm.complete(stop)
        }
    }

    val wazeEnabled = state.settings.offerWaze
    val actions = remember(vm, wazeEnabled) {
        StopActions(
            navigate = { vm.navigate(it) },
            navigateWaze = if (wazeEnabled) ({ vm.navigate(it, waze = true) }) else null,
            call = vm::call,
            text = vm::textOnMyWay,
            complete = { startComplete(it) },
            fail = { failFor = it },
            edit = { onEditStop(it.id) },
            delete = { deleteFor = it },
            setPin = vm::setPin,
            setEmergency = vm::setEmergency,
        )
    }

    // Local copy for drag-to-reorder so drags feel instant; committed when the drag ends.
    var order by remember(state.pending) { mutableStateOf(state.pending) }
    val listState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        val fromIndex = order.indexOfFirst { it.id == from.key }
        val toIndex = order.indexOfFirst { it.id == to.key }
        if (fromIndex >= 0 && toIndex >= 0) {
            order = order.toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("PharmaRoute") },
                actions = {
                    if (state.settings.botConfigured) {
                        IconButton(onClick = { vm.refresh() }) {
                            if (state.syncing) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                            else Icon(Icons.Default.Sync, "Sync with Discord")
                        }
                    }
                    IconButton(onClick = { preview = vm.previewChunks() }, enabled = state.pending.isNotEmpty()) {
                        Icon(Icons.Default.Map, "Preview whole route in Google Maps")
                    }
                    IconButton(onClick = onBulkAdd) { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, "Bulk add") }
                    IconButton(onClick = onSummary) { Icon(Icons.Default.Assessment, "Day summary") }
                    IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "Settings") }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAddStop,
                icon = { Icon(Icons.Default.Add, null) },
                text = { Text("Add stop") },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.syncing,
            onRefresh = { vm.refresh() },
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(key = "header") { RouteHeader(state) }

                if (state.meta.emergencyAlert && state.pending.isNotEmpty()) {
                    item(key = "emergency") {
                        Banner(
                            icon = Icons.Default.Warning,
                            text = "New EMERGENCY stop added. Re-optimize to deliver it first.",
                            primary = "Re-optimize" to { vm.optimize() },
                            secondary = "Dismiss" to { vm.dismissEmergencyAlert() },
                            error = true,
                        )
                    }
                }

                state.arrivalPrompt?.let { stop ->
                    item(key = "arrival") {
                        Banner(
                            icon = Icons.Default.TouchApp,
                            text = "Arrived at #${stop.sequence ?: "?"}${stop.label?.let { " ($it)" } ?: ""}?",
                            primary = "Delivered" to { startComplete(stop) },
                            secondary = "Failed" to { failFor = stop },
                            tertiary = "Not yet" to { vm.dismissArrival() },
                        )
                    }
                }

                if (state.total == 0) {
                    item(key = "empty") { EmptyState(onAddStop, onBulkAdd) }
                } else {
                    item(key = "buttons") {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = vm::optimize,
                                enabled = !state.optimizing && state.pending.isNotEmpty(),
                                modifier = Modifier.weight(1f).heightIn(min = 60.dp),
                            ) {
                                if (state.optimizing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                else Icon(Icons.Default.AutoFixHigh, null)
                                Spacer(Modifier.width(8.dp))
                                Text("Optimize")
                            }
                            Button(
                                onClick = { vm.navigateNext() },
                                enabled = state.pending.isNotEmpty(),
                                modifier = Modifier.weight(1.3f).heightIn(min = 60.dp),
                            ) {
                                Icon(Icons.Default.Navigation, null)
                                Spacer(Modifier.width(8.dp))
                                Text(if (state.completed.isEmpty()) "Start" else "Next stop", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                items(order, key = { it.id }) { stop ->
                    ReorderableItem(reorderState, key = stop.id) { isDragging ->
                        StopCard(
                            stop = stop,
                            isNext = stop.id == order.firstOrNull()?.id,
                            actions = actions,
                            dragHandle = {
                                IconButton(
                                    onClick = {},
                                    modifier = Modifier.draggableHandle(onDragStopped = { vm.reorder(order.map { it.id }) }),
                                ) { Icon(Icons.Default.DragHandle, "Drag to reorder") }
                            },
                            modifier = if (isDragging) Modifier.padding(horizontal = 4.dp) else Modifier,
                        )
                    }
                }

                if (state.completed.isNotEmpty()) {
                    item(key = "completed-header") {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { completedOpen = !completedOpen }.padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "Completed (${state.completed.size})",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(if (completedOpen) Icons.Default.ExpandLess else Icons.Default.ExpandMore, if (completedOpen) "Collapse" else "Expand")
                        }
                    }
                    if (completedOpen) {
                        items(state.completed, key = { "done-${it.id}" }) { stop ->
                            CompletedRow(stop, onUndo = { vm.undo(stop.id) }, onRetry = { vm.retry(stop.id) })
                        }
                    }
                }
            }
        }
    }

    failFor?.let { stop ->
        FailDialog(stop, onDismiss = { failFor = null }) { reason, text ->
            failFor = null
            vm.fail(stop, reason, text)
        }
    }
    codFor?.let { stop ->
        CodDialog(stop, onDismiss = { codFor = null }) {
            codFor = null
            vm.complete(stop)
        }
    }
    signFor?.let { stop ->
        SignatureDialog(stop, signatureDir, onDismiss = { signFor = null }) { path ->
            signFor = null
            vm.complete(stop, path)
        }
    }
    deleteFor?.let { stop ->
        ConfirmDialog(
            title = "Delete stop #${stop.sequence ?: "?"}?",
            text = stop.address,
            confirm = "Delete",
            onDismiss = { deleteFor = null },
        ) {
            deleteFor = null
            vm.delete(stop)
        }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RouteHeader(state: RouteUiState) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(
                "${state.total} stops · ${state.delivered} delivered · ${state.pending.size} left" +
                    if (state.failed > 0) " · ${state.failed} failed" else "",
                style = MaterialTheme.typography.titleMedium,
            )
            if (state.hasEstimate) {
                Text(
                    "≈ ${Format.duration(state.remainingSeconds)} · ${Format.distance(state.remainingMeters)} remaining" +
                        if (state.settings.returnToPharmacy && state.meta.returnLegMeters != null) " (incl. return)" else "",
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            val chips = buildList {
                if (state.meta.offline && state.meta.lastOptimizedAt != null) add("Straight-line estimate (offline)" to Icons.Default.CloudOff)
                if (state.meta.manuallyOrdered) add("Manually ordered" to Icons.Default.DragHandle)
                if (state.meta.dirty && state.pending.isNotEmpty() && state.meta.lastOptimizedAt != null) add("Route changed: optimize again" to Icons.Default.AutoFixHigh)
                if (state.meta.lastOptimizedAt == null && state.pending.size > 1) add("Not optimized yet" to Icons.Default.AutoFixHigh)
                if (state.outboxCount > 0) add("${state.outboxCount} update(s) waiting to send" to Icons.Default.Sync)
                if (state.settings.botConfigured && state.meta.lastSyncError != null) add("Discord: ${state.meta.lastSyncError}" to Icons.Default.Warning)
            }
            if (chips.isNotEmpty()) {
                FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    chips.forEach { (label, icon) ->
                        AssistChip(
                            onClick = {},
                            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = { Icon(icon, null, Modifier.size(AssistChipDefaults.IconSize)) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Banner(
    icon: ImageVector,
    text: String,
    primary: Pair<String, () -> Unit>,
    secondary: Pair<String, () -> Unit>,
    tertiary: Pair<String, () -> Unit>? = null,
    error: Boolean = false,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.tertiaryContainer,
        ),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null)
                Spacer(Modifier.width(10.dp))
                Text(text, style = MaterialTheme.typography.titleMedium)
            }
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = primary.second, modifier = Modifier.heightIn(min = 52.dp)) { Text(primary.first) }
                OutlinedButton(onClick = secondary.second, modifier = Modifier.heightIn(min = 52.dp)) { Text(secondary.first) }
                tertiary?.let { TextButton(onClick = it.second, modifier = Modifier.heightIn(min = 52.dp)) { Text(it.first) } }
            }
        }
    }
}

@Composable
private fun CompletedRow(stop: Stop, onUndo: () -> Unit, onRetry: () -> Unit) {
    val delivered = stop.status == StopStatus.DELIVERED
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "${if (delivered) "✅" else "⚠️"} #${stop.sequence ?: "?"} ${stop.label ?: ""}",
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(stop.address, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                Text(
                    (if (delivered) "Delivered" else "Failed: ${stop.failReason ?: ""}") +
                        (stop.completedAt?.let { " · ${Format.time(it)}" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (delivered) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                )
            }
            if (!delivered) TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) { Text("Retry") }
            TextButton(onClick = onUndo, modifier = Modifier.heightIn(min = 48.dp)) { Text("Undo") }
        }
    }
}

@Composable
private fun EmptyState(onAddStop: () -> Unit, onBulkAdd: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(top = 48.dp, start = 24.dp, end = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Default.Map, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(12.dp))
        Text("No stops yet", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Add today's deliveries one at a time, or paste a list of addresses.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = onAddStop, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Add a stop") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onBulkAdd, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Paste a list") }
    }
}
