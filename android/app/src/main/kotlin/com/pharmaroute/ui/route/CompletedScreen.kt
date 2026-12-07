package com.pharmaroute.ui.route

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pharmaroute.data.StopStatus
import com.pharmaroute.ui.common.Format
import com.pharmaroute.ui.components.EmptyState
import com.pharmaroute.ui.components.GroupRow
import com.pharmaroute.ui.components.IconBadge
import com.pharmaroute.ui.components.LargeTitleScaffold
import com.pharmaroute.ui.components.LinkButton
import com.pharmaroute.ui.components.RowDivider
import com.pharmaroute.ui.components.Segmented
import com.pharmaroute.ui.components.tick
import com.pharmaroute.ui.theme.Accent
import com.pharmaroute.ui.theme.PRColors
import com.pharmaroute.ui.theme.Spacing
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column

@Composable
fun CompletedScreen(vm: RouteViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current
    var showFailed by rememberSaveable { mutableStateOf(false) }
    val rows = state.completed.filter { (it.status == StopStatus.FAILED) == showFailed }

    LargeTitleScaffold(title = "Completed") { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, top = padding.calculateTopPadding(), bottom = Spacing.xxl),
            verticalArrangement = Arrangement.spacedBy(0.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "segmented") {
                Segmented(
                    options = listOf(false, true),
                    selected = showFailed,
                    label = { if (it) "Failed (${state.failed})" else "Delivered (${state.delivered})" },
                    onSelect = { haptics.tick(); showFailed = it },
                    modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.l),
                )
            }
            if (rows.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        title = if (showFailed) "No failed stops" else "Nothing delivered yet",
                        message = if (showFailed) "Stops you couldn't deliver show up here, with Retry." else "Delivered stops show up here. Tap Undo if you marked one by mistake.",
                    )
                }
            }
            itemsIndexed(rows, key = { _, s -> s.id }) { index, stop ->
                val delivered = stop.status == StopStatus.DELIVERED
                Column(Modifier.clip(groupShape(index, rows.size)).background(PRColors.Surface).animateItem()) {
                    GroupRow(
                        title = stop.address,
                        subtitle = listOfNotNull(
                            stop.label?.takeIf { it.isNotBlank() },
                            stop.completedAt?.let { Format.time(it) },
                            stop.failReason.takeIf { !delivered },
                        ).joinToString(" · "),
                        leading = {
                            if (delivered) IconBadge(Icons.Rounded.Check, Accent.Mint)
                            else WarningBadge()
                        },
                        trailing = {
                            if (!delivered) LinkButton("Retry", onClick = { haptics.tick(); vm.retry(stop.id) })
                            LinkButton("Undo", onClick = { haptics.tick(); vm.undo(stop.id) })
                        },
                    )
                    if (index < rows.lastIndex) RowDivider(startIndent = Spacing.l + 32.dp + Spacing.m)
                }
            }
        }
    }
}

@Composable
private fun WarningBadge() {
    Box(Modifier.size(32.dp).clip(CircleShape).background(PRColors.Warning.copy(alpha = PRColors.TINT_ALPHA)), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.PriorityHigh, contentDescription = "Failed", tint = PRColors.WarningInk, modifier = Modifier.size(18.dp))
    }
}
