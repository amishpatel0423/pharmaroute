package com.pharmaroute.ui.summary

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.pharmaroute.AppContainer
import com.pharmaroute.summary.DaySummary
import com.pharmaroute.summary.DaySummaryCalc
import com.pharmaroute.ui.common.Format
import com.pharmaroute.ui.components.ConfirmDialog
import com.pharmaroute.ui.components.GroupCard
import com.pharmaroute.ui.components.GroupRow
import com.pharmaroute.ui.components.LargeTitleScaffold
import com.pharmaroute.ui.components.LinkButton
import com.pharmaroute.ui.components.PRCard
import com.pharmaroute.ui.components.PrimaryButton
import com.pharmaroute.ui.components.RowDivider
import com.pharmaroute.ui.theme.PRColors
import com.pharmaroute.ui.theme.PRType
import com.pharmaroute.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

class SummaryViewModel(private val container: AppContainer) : ViewModel() {
    val summary = combine(container.repo.stops, container.repo.events) { stops, events -> DaySummaryCalc.compute(stops, events) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun exportCsv(context: Context) {
        viewModelScope.launch {
            val csv = DaySummaryCalc.csv(container.repo.allStops())
            val file = withContext(Dispatchers.IO) {
                val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                dir.listFiles()?.forEach { it.delete() } // keep only the latest export
                File(dir, "pharmaroute-${LocalDate.now()}.csv").apply { writeText(csv) }
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            val send = Intent(Intent.ACTION_SEND)
                .setType("text/csv")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .putExtra(Intent.EXTRA_SUBJECT, "PharmaRoute day summary ${LocalDate.now()}")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(send, "Export day summary"))
        }
    }

    fun clearDay() {
        viewModelScope.launch { container.repo.clearDay() }
    }
}

@Composable
fun SummaryScreen(vm: SummaryViewModel) {
    val summary by vm.summary.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmClear by remember { mutableStateOf(false) }

    LargeTitleScaffold(title = "Today") { padding ->
        val s = summary ?: return@LargeTitleScaffold
        Column(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()).verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.screen).padding(bottom = Spacing.xxl),
            verticalArrangement = Arrangement.spacedBy(Spacing.cardGap),
        ) {
            StatGrid(s)
            GroupCard {
                GroupRow("Started", trailing = { Value(s.startedAt?.let { Format.time(it) } ?: "–") })
                RowDivider()
                GroupRow("Finished", trailing = { Value(s.endedAt?.let { Format.time(it) } ?: "–") })
                RowDivider()
                GroupRow("Cash collected", trailing = { Value(Format.money(s.codCollectedCents)) })
                if (s.codOutstandingCents > 0) {
                    RowDivider()
                    GroupRow("Cash not collected", trailing = { Value(Format.money(s.codOutstandingCents), PRColors.WarningInk) })
                }
                if (s.pending > 0) {
                    RowDivider()
                    GroupRow("Still on route", trailing = { Value(s.pending.toString()) })
                }
            }
            Spacer(Modifier.height(Spacing.s))
            PrimaryButton("Export CSV", onClick = { vm.exportCsv(context) }, icon = Icons.Rounded.IosShare)
            Text(
                "The CSV includes addresses. Share it only through your pharmacy's approved channels.",
                style = PRType.Caption,
                modifier = Modifier.padding(horizontal = Spacing.l),
            )
            LinkButton("Clear day", onClick = { confirmClear = true }, color = PRColors.CoralInk, modifier = Modifier.align(Alignment.CenterHorizontally))
        }
    }

    if (confirmClear) {
        ConfirmDialog(
            title = "Clear the whole day?",
            message = "All stops, signatures and events on this phone will be deleted. Export the CSV first if you need it.",
            confirmLabel = "Clear day",
            onConfirm = { confirmClear = false; vm.clearDay() },
            onDismiss = { confirmClear = false },
        )
    }
}

@Composable
private fun StatGrid(s: DaySummary) {
    val onRoute = if (s.startedAt != null && s.endedAt != null && s.endedAt > s.startedAt) Format.duration((s.endedAt - s.startedAt) / 1000) else "–"
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.cardGap)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.cardGap)) {
            StatCard("Delivered", s.delivered.toString(), PRColors.MintInk, Modifier.weight(1f))
            StatCard("Failed", s.failed.toString(), PRColors.WarningInk, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.cardGap)) {
            StatCard("Distance", Format.distance(s.distanceMeters), PRColors.TextPrimary, Modifier.weight(1f))
            StatCard("Time on route", onRoute, PRColors.TextPrimary, Modifier.weight(1f))
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, color: Color, modifier: Modifier) {
    PRCard(modifier = modifier) {
        Text(value, style = PRType.LargeTitle.copy(color = color), maxLines = 1)
        Text(label, style = PRType.Caption)
    }
}

@Composable
private fun Value(text: String, color: Color = PRColors.TextSecondaryAccessible) {
    Text(text, style = PRType.Body.copy(color = color))
}

