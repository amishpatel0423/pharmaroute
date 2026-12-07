package com.pharmaroute.ui.route

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.LocationOff
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pharmaroute.data.Sources
import com.pharmaroute.data.Stop
import com.pharmaroute.route.Pin
import com.pharmaroute.route.Priority
import com.pharmaroute.ui.common.Format
import com.pharmaroute.ui.components.PRSheet
import com.pharmaroute.ui.components.AccentPill
import com.pharmaroute.ui.components.ConfirmDialog
import com.pharmaroute.ui.components.GroupCard
import com.pharmaroute.ui.components.GroupRow
import com.pharmaroute.ui.components.LocalInSheet
import com.pharmaroute.ui.components.groupFill
import com.pharmaroute.ui.components.IconBadge
import com.pharmaroute.ui.components.LinkButton
import com.pharmaroute.ui.components.PRCard
import com.pharmaroute.ui.components.PrimaryButton
import com.pharmaroute.ui.components.RowDivider
import com.pharmaroute.ui.components.Segmented
import com.pharmaroute.ui.components.SwitchRow
import com.pharmaroute.ui.components.confirm
import com.pharmaroute.ui.components.minTouchTarget
import com.pharmaroute.ui.components.tick
import com.pharmaroute.ui.theme.Accent
import com.pharmaroute.ui.theme.PRColors
import com.pharmaroute.ui.theme.PRShapes
import com.pharmaroute.ui.theme.PRType
import com.pharmaroute.ui.theme.Spacing

/** Callbacks for stop views. */
class StopActions(
    val navigate: (Stop) -> Unit,
    val navigateWaze: ((Stop) -> Unit)?,
    val call: (Stop) -> Unit,
    val text: (Stop) -> Unit,
    val complete: (Stop) -> Unit,
    val fail: (Stop) -> Unit,
    val edit: (Stop) -> Unit,
    val delete: (Stop) -> Unit,
    val setPin: (Stop, Pin) -> Unit,
    val setEmergency: (Stop, Boolean) -> Unit,
    val setFlags: (Stop, Boolean, Boolean) -> Unit,
)

// --- Tags ---

/** Pill tags for a stop, using the accent meanings from the redesign spec. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StopTags(stop: Stop, modifier: Modifier = Modifier) {
    val tags = tagsFor(stop)
    if (tags.isEmpty()) return
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        tags.forEach { (text, accent, icon) -> AccentPill(text, accent, icon = icon) }
    }
}

private data class Tag(val text: String, val accent: Accent, val icon: ImageVector?)

private fun tagsFor(stop: Stop): List<Tag> = buildList {
    if (stop.priority == Priority.EMERGENCY) add(Tag("Emergency", Accent.Coral, Icons.Rounded.PriorityHigh))
    if (stop.pin == Pin.FIRST) add(Tag("First", Accent.Grape, null))
    if (stop.pin == Pin.LAST) add(Tag("Last", Accent.Grape, null))
    if (stop.refrigerated) add(Tag("Fridge", Accent.Sky, Icons.Rounded.AcUnit))
    if (stop.requiresSignature) add(Tag("Signature", Accent.Sunshine, Icons.Rounded.Draw))
    stop.codAmountCents?.takeIf { it > 0 }?.let { add(Tag(Format.money(it), Accent.Sunshine, null)) }
    if (!stop.hasLocation) add(Tag("Not on map", Accent.Coral, Icons.Rounded.LocationOff))
    if (stop.source == Sources.DISCORD) add(Tag("Discord", Accent.Grape, Icons.Rounded.Forum))
}

// --- Number badges ---

/** Numbered circle (Sky tint, Sky ink), or a Coral badge for emergencies. */
@Composable
fun StopBadge(stop: Stop, size: Dp = 32.dp) {
    if (stop.priority == Priority.EMERGENCY) {
        IconBadge(Icons.Rounded.PriorityHigh, Accent.Coral, size = size)
    } else {
        Box(Modifier.size(size).clip(CircleShape).background(Accent.Sky.tint), contentAlignment = Alignment.Center) {
            Text(
                stop.sequence?.toString() ?: "–",
                style = (if (size > 36.dp) PRType.Headline else PRType.Caption).copy(color = PRColors.SkyInk, fontWeight = FontWeight.Bold),
            )
        }
    }
}

// --- Next up card ---

@Composable
fun NextUpCard(stop: Stop, actions: StopActions, onOpen: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    PRCard(onClick = onOpen, onClickLabel = "Stop details", color = groupFill()) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            StopBadge(stop, size = 44.dp)
            Column(Modifier.weight(1f)) {
                Text(stop.address, style = PRType.Headline, maxLines = 3, overflow = TextOverflow.Ellipsis)
                val detail = listOfNotNull(stop.label?.takeIf { it.isNotBlank() }, stop.notes?.takeIf { it.isNotBlank() })
                if (detail.isNotEmpty()) Text(detail.joinToString(" · "), style = PRType.Caption, maxLines = 2, overflow = TextOverflow.Ellipsis)
                stop.legDurationSeconds?.let {
                    Text("${Format.duration(it)} · ${Format.distance(stop.legDistanceMeters ?: 0)} away", style = PRType.Caption)
                }
            }
        }
        StopTags(stop, Modifier.padding(top = Spacing.m))
        Row(Modifier.padding(top = Spacing.m), horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            RoundAction(Icons.Rounded.Navigation, "Navigate", enabled = true) { actions.navigate(stop) }
            RoundAction(Icons.Rounded.Call, "Call", enabled = stop.phone != null) { actions.call(stop) }
            RoundAction(Icons.Rounded.Sms, "Text on my way", enabled = stop.phone != null) { actions.text(stop) }
        }
        Spacer(Modifier.height(Spacing.m))
        PrimaryButton("Delivered", onClick = { haptics.confirm(); actions.complete(stop) }, accent = Accent.Mint, icon = Icons.Rounded.Check)
        LinkButton("Couldn't deliver", onClick = { actions.fail(stop) }, color = PRColors.WarningInk, modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}

@Composable
private fun RoundAction(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(56.dp).clip(CircleShape).background(if (enabled) Accent.Sky.tint else if (LocalInSheet.current) PRColors.Surface else PRColors.Background),
    ) {
        Icon(icon, contentDescription = label, tint = if (enabled) PRColors.SkyInk else PRColors.TextSecondary)
    }
}

// --- Grouped rows ---

/** Shape of a row inside a visually grouped card made of separate list items. */
fun groupShape(index: Int, count: Int): Shape {
    val r = 20.dp
    return when {
        count == 1 -> PRShapes.Card
        index == 0 -> RoundedCornerShape(topStart = r, topEnd = r)
        index == count - 1 -> RoundedCornerShape(bottomStart = r, bottomEnd = r)
        else -> RoundedCornerShape(0.dp)
    }
}

/**
 * One stop as an iOS grouped row. Swipe right = Delivered (Mint), swipe left = Failed (Warning).
 * Tap opens the detail sheet; long-press opens the action sheet.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun StopRow(
    stop: Stop,
    shape: Shape,
    showDivider: Boolean,
    actions: StopActions,
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
    dragHandle: @Composable () -> Unit,
    highlighted: Boolean = false,
) {
    val haptics = LocalHapticFeedback.current
    val swipe = rememberSwipeToDismissBoxState()
    val scope = rememberCoroutineScope()
    SwipeToDismissBox(
        state = swipe,
        modifier = Modifier.clip(shape),
        backgroundContent = { SwipeBackground(swipe.dismissDirection) },
        onDismiss = { value ->
            when (value) {
                SwipeToDismissBoxValue.StartToEnd -> { haptics.confirm(); actions.complete(stop) }
                SwipeToDismissBoxValue.EndToStart -> actions.fail(stop)
                SwipeToDismissBoxValue.Settled -> Unit
            }
            scope.launch { swipe.snapTo(SwipeToDismissBoxValue.Settled) }
        },
    ) {
        Column(Modifier.background(groupFill()).background(if (highlighted) Accent.Sky.tint else Color.Transparent).combinedClickable(onClick = onOpen, onLongClick = { haptics.tick(); onLongPress() })) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = Spacing.l, end = 4.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.m),
            ) {
                StopBadge(stop)
                Column(Modifier.weight(1f)) {
                    Text(stop.address, style = PRType.Body, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val sub = listOfNotNull(stop.label?.takeIf { it.isNotBlank() }, stop.notes?.takeIf { it.isNotBlank() })
                    if (sub.isNotEmpty()) Text(sub.joinToString(" · "), style = PRType.Caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    StopTags(stop, Modifier.padding(top = 4.dp))
                }
                dragHandle()
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = PRColors.TextSecondary)
            }
            if (showDivider) RowDivider(startIndent = Spacing.l + 32.dp + Spacing.m)
        }
    }
}

@Composable
private fun SwipeBackground(direction: SwipeToDismissBoxValue) {
    val (accent, icon, label, align) = when (direction) {
        SwipeToDismissBoxValue.StartToEnd -> Quad(Accent.Mint, Icons.Rounded.Check, "Delivered", Alignment.CenterStart)
        SwipeToDismissBoxValue.EndToStart -> Quad(null, Icons.Rounded.Close, "Failed", Alignment.CenterEnd)
        SwipeToDismissBoxValue.Settled -> return
    }
    val bg = accent?.color ?: PRColors.Warning
    Box(Modifier.fillMaxSize().background(bg).padding(horizontal = Spacing.xl), contentAlignment = align) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, contentDescription = null, tint = PRColors.OnBright)
            Text(label, style = PRType.Headline.copy(color = PRColors.OnBright))
        }
    }
}

private data class Quad(val a: Accent?, val b: ImageVector, val c: String, val d: Alignment)

@Composable
fun DragHandle(modifier: Modifier) {
    Icon(
        Icons.Rounded.DragIndicator,
        contentDescription = "Drag to reorder",
        tint = PRColors.TextSecondary,
        modifier = modifier.minTouchTarget().padding(12.dp),
    )
}

// --- Sheets ---

/** iOS-style action sheet opened by long-press. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StopActionSheet(stop: Stop, actions: StopActions, onDismiss: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    var confirmDelete by remember { mutableStateOf(false) }
    PRSheet(onDismiss) {
        Column(Modifier.padding(horizontal = Spacing.screen).padding(bottom = Spacing.xl).navigationBarsPadding()) {
            Text(stop.address, style = PRType.Caption, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(Spacing.s))
            GroupCard {
                fun act(f: () -> Unit) = { haptics.tick(); f(); onDismiss() }
                if (stop.pin != Pin.FIRST) { GroupRow("Set as first", onClick = act { actions.setPin(stop, Pin.FIRST) }, titleColor = PRColors.SkyInk); RowDivider() }
                if (stop.pin != Pin.LAST) { GroupRow("Set as last", onClick = act { actions.setPin(stop, Pin.LAST) }, titleColor = PRColors.SkyInk); RowDivider() }
                if (stop.priority == Priority.EMERGENCY) {
                    GroupRow("Remove emergency", onClick = act { actions.setEmergency(stop, false) }, titleColor = PRColors.SkyInk)
                } else {
                    GroupRow("Mark emergency", onClick = act { actions.setEmergency(stop, true) }, titleColor = PRColors.SkyInk)
                }
                if (stop.pin != Pin.NONE) { RowDivider(); GroupRow("Clear pin", onClick = act { actions.setPin(stop, Pin.NONE) }, titleColor = PRColors.SkyInk) }
                RowDivider()
                GroupRow("Delete", onClick = { confirmDelete = true }, titleColor = PRColors.CoralInk)
            }
            Spacer(Modifier.height(Spacing.s))
            GroupCard { GroupRow("Cancel", onClick = onDismiss, titleColor = PRColors.SkyInk) }
        }
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete stop #${stop.sequence ?: "?"}?",
            message = stop.address,
            confirmLabel = "Delete",
            onConfirm = { confirmDelete = false; onDismiss(); actions.delete(stop) },
            onDismiss = { confirmDelete = false },
        )
    }
}

/** Stop detail sheet: details, toggles, pin control, Navigate / Edit / Delete. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StopDetailSheet(stop: Stop, actions: StopActions, onDismiss: () -> Unit) {
    val haptics: HapticFeedback = LocalHapticFeedback.current
    var confirmDelete by remember { mutableStateOf(false) }
    PRSheet(onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Spacing.screen).padding(bottom = Spacing.xl).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                StopBadge(stop, size = 40.dp)
                Text(stop.label?.takeIf { it.isNotBlank() } ?: "Stop #${stop.sequence ?: "?"}", style = PRType.Title)
            }
            Row(Modifier.padding(top = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Place, contentDescription = null, tint = PRColors.TextSecondary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stop.address, style = PRType.Caption)
            }
            StopTags(stop, Modifier.padding(top = Spacing.s))

            Spacer(Modifier.height(Spacing.l))
            GroupCard {
                GroupRow("Label", trailing = { Text(stop.label ?: "None", style = PRType.Body.copy(color = PRColors.TextSecondaryAccessible)) })
                RowDivider()
                GroupRow(
                    "Phone",
                    onClick = if (stop.phone != null) ({ actions.call(stop) }) else null,
                    trailing = { Text(stop.phone ?: "None", style = PRType.Body.copy(color = if (stop.phone != null) PRColors.SkyInk else PRColors.TextSecondaryAccessible)) },
                )
                RowDivider()
                GroupRow("Notes", subtitle = stop.notes?.takeIf { it.isNotBlank() } ?: "None")
            }

            Spacer(Modifier.height(Spacing.m))
            GroupCard {
                SwitchRow("Emergency", stop.priority == Priority.EMERGENCY, { haptics.tick(); actions.setEmergency(stop, it) })
                RowDivider()
                SwitchRow("Signature required", stop.requiresSignature, { actions.setFlags(stop, it, stop.refrigerated) })
                RowDivider()
                SwitchRow("Fridge", stop.refrigerated, { actions.setFlags(stop, stop.requiresSignature, it) })
            }

            Spacer(Modifier.height(Spacing.m))
            Segmented(
                options = listOf(Pin.NONE, Pin.FIRST, Pin.LAST),
                selected = stop.pin,
                label = { when (it) { Pin.NONE -> "None"; Pin.FIRST -> "First"; Pin.LAST -> "Last" } },
                onSelect = { haptics.tick(); actions.setPin(stop, it) },
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(Spacing.l))
            PrimaryButton("Navigate", onClick = { onDismiss(); actions.navigate(stop) }, icon = Icons.Rounded.Navigation)
            actions.navigateWaze?.let { waze ->
                LinkButton("Navigate with Waze", onClick = { onDismiss(); waze(stop) }, modifier = Modifier.align(Alignment.CenterHorizontally))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                LinkButton("Edit", onClick = { onDismiss(); actions.edit(stop) })
                LinkButton("Delete", onClick = { confirmDelete = true }, color = PRColors.CoralInk)
            }
        }
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete stop #${stop.sequence ?: "?"}?",
            message = stop.address,
            confirmLabel = "Delete",
            onConfirm = { confirmDelete = false; onDismiss(); actions.delete(stop) },
            onDismiss = { confirmDelete = false },
        )
    }
}

