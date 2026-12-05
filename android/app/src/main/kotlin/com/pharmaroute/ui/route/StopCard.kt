package com.pharmaroute.ui.route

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pharmaroute.data.Sources
import com.pharmaroute.data.Stop
import com.pharmaroute.route.Pin
import com.pharmaroute.route.Priority
import com.pharmaroute.ui.common.Format
import com.pharmaroute.ui.theme.Badges

/** Callbacks for a stop card. */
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
)

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun StopCard(
    stop: Stop,
    isNext: Boolean,
    actions: StopActions,
    dragHandle: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    var pinMenuOpen by remember { mutableStateOf(false) }
    val emergency = stop.priority == Priority.EMERGENCY

    Card(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(onClick = { actions.edit(stop) }, onLongClick = { pinMenuOpen = true }),
        colors = CardDefaults.cardColors(
            containerColor = when {
                emergency -> MaterialTheme.colorScheme.errorContainer
                isNext -> MaterialTheme.colorScheme.primaryContainer
                else -> MaterialTheme.colorScheme.surfaceContainer
            },
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isNext) 3.dp else 1.dp),
    ) {
        Column(Modifier.padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                SequenceBadge(stop.sequence, emergency)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    stop.label?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        stop.address,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    stop.legDurationSeconds?.let { secs ->
                        Text(
                            "${Format.duration(secs)} · ${Format.distance(stop.legDistanceMeters ?: 0)} from previous",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                dragHandle()
                Box {
                    IconButton(onClick = { menuOpen = true }) { Icon(Icons.Default.MoreVert, "More actions") }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        if (stop.phone != null) {
                            MenuItem("Call", Icons.Default.Call) { menuOpen = false; actions.call(stop) }
                            MenuItem("Text \"on my way\"", Icons.AutoMirrored.Filled.Message) { menuOpen = false; actions.text(stop) }
                        }
                        actions.navigateWaze?.let { waze ->
                            MenuItem("Navigate with Waze", Icons.Default.Navigation) { menuOpen = false; waze(stop) }
                        }
                        MenuItem("Edit", Icons.Default.Edit) { menuOpen = false; actions.edit(stop) }
                        MenuItem("Pin / priority…", Icons.Default.DragHandle) { menuOpen = false; pinMenuOpen = true }
                        HorizontalDivider()
                        MenuItem("Delete", Icons.Default.Delete) { menuOpen = false; actions.delete(stop) }
                    }
                    PinMenu(stop, pinMenuOpen, onDismiss = { pinMenuOpen = false }, actions)
                }
            }

            val badges = badgesFor(stop)
            if (badges.isNotEmpty()) {
                FlowRow(
                    Modifier.padding(top = 6.dp, start = 52.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) { badges.forEach { (text, color, icon) -> Badge(text, color, icon) } }
            }
            stop.notes?.takeIf { it.isNotBlank() }?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp, start = 52.dp, end = 8.dp),
                )
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp, end = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = { actions.navigate(stop) },
                    modifier = Modifier.weight(1.2f).heightIn(min = 52.dp),
                ) {
                    Icon(Icons.Default.Navigation, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Go")
                }
                OutlinedButton(
                    onClick = { actions.complete(stop) },
                    modifier = Modifier.weight(1.4f).heightIn(min = 52.dp),
                ) {
                    Icon(Icons.Default.Check, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Done", maxLines = 1)
                }
                OutlinedButton(
                    onClick = { actions.fail(stop) },
                    modifier = Modifier.weight(1.2f).heightIn(min = 52.dp),
                ) {
                    Icon(Icons.Default.Close, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Fail", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun PinMenu(stop: Stop, expanded: Boolean, onDismiss: () -> Unit, actions: StopActions) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (stop.pin != Pin.FIRST) DropdownMenuItem(text = { Text("Set as First") }, onClick = { onDismiss(); actions.setPin(stop, Pin.FIRST) })
        if (stop.pin != Pin.LAST) DropdownMenuItem(text = { Text("Set as Last") }, onClick = { onDismiss(); actions.setPin(stop, Pin.LAST) })
        if (stop.pin != Pin.NONE) DropdownMenuItem(text = { Text("Clear pin") }, onClick = { onDismiss(); actions.setPin(stop, Pin.NONE) })
        if (stop.priority == Priority.EMERGENCY) {
            DropdownMenuItem(text = { Text("Remove Emergency") }, onClick = { onDismiss(); actions.setEmergency(stop, false) })
        } else {
            DropdownMenuItem(text = { Text("Mark Emergency") }, onClick = { onDismiss(); actions.setEmergency(stop, true) })
        }
    }
}

@Composable
private fun MenuItem(text: String, icon: ImageVector, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(text) }, leadingIcon = { Icon(icon, null) }, onClick = onClick)
}

@Composable
fun SequenceBadge(sequence: Int?, emergency: Boolean) {
    Box(
        Modifier.size(40.dp).background(
            if (emergency) Badges.emergency else MaterialTheme.colorScheme.primary,
            CircleShape,
        ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            sequence?.toString() ?: "–",
            color = if (emergency) Color.White else MaterialTheme.colorScheme.onPrimary,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

private data class BadgeSpec(val text: String, val color: Color, val icon: ImageVector?)

private fun badgesFor(stop: Stop): List<BadgeSpec> = buildList {
    if (stop.priority == Priority.EMERGENCY) add(BadgeSpec("EMERGENCY", Badges.emergency, null))
    if (stop.pin == Pin.FIRST) add(BadgeSpec("FIRST", Badges.first, null))
    if (stop.pin == Pin.LAST) add(BadgeSpec("LAST", Badges.last, null))
    if (stop.refrigerated) add(BadgeSpec("Fridge", Badges.fridge, Icons.Default.AcUnit))
    if (stop.requiresSignature) add(BadgeSpec("Signature", Badges.signature, Icons.Default.Draw))
    stop.codAmountCents?.takeIf { it > 0 }?.let { add(BadgeSpec("Collect ${Format.money(it)}", Badges.cod, Icons.Default.Payments)) }
    if (!stop.hasLocation) add(BadgeSpec("Not on map", Badges.emergency, Icons.Default.LocationOff))
    if (stop.source == Sources.DISCORD) add(BadgeSpec("Discord", Color(0xFF5865F2), null))
}

@Composable
private fun Badge(text: String, color: Color, icon: ImageVector?) {
    Row(
        Modifier.background(color, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(text, color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
    }
}
