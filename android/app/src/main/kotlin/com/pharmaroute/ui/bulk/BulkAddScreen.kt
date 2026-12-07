package com.pharmaroute.ui.bulk

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.pharmaroute.AppContainer
import com.pharmaroute.data.Stop
import com.pharmaroute.platform.AddressGeocoder
import com.pharmaroute.ui.components.FormField
import com.pharmaroute.ui.components.LargeTitleScaffold
import com.pharmaroute.ui.components.LinkButton
import com.pharmaroute.ui.components.PRCard
import com.pharmaroute.ui.components.PrimaryButton
import com.pharmaroute.ui.components.RowDivider
import com.pharmaroute.ui.route.groupShape
import com.pharmaroute.ui.theme.PRColors
import com.pharmaroute.ui.theme.PRShapes
import com.pharmaroute.ui.theme.PRType
import com.pharmaroute.ui.theme.Spacing
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import androidx.compose.foundation.background

data class BulkLine(val input: String, val match: AddressGeocoder.Candidate? = null, val checked: Boolean = false)

data class BulkState(
    val text: String = "",
    val lines: List<BulkLine> = emptyList(),
    val working: Boolean = false,
    val progress: Float = 0f,
    val done: Boolean = false,
    val message: String? = null,
) {
    val found: Int get() = lines.count { it.match != null }
    val failed: Int get() = lines.count { it.checked && it.match == null }
}

class BulkAddViewModel(private val container: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(BulkState())
    val state = _state.asStateFlow()

    fun setText(t: String) = _state.update { it.copy(text = t) }

    fun editLine(index: Int, value: String) = _state.update { s ->
        s.copy(lines = s.lines.toMutableList().also { it[index] = BulkLine(value) })
    }

    /** Geocodes every line that is not resolved yet. */
    fun check() {
        val s = _state.value
        val lines = if (s.lines.isEmpty()) {
            s.text.lines().map { it.trim() }.filter { it.isNotBlank() }.distinct().map { BulkLine(it) }
        } else {
            s.lines
        }
        if (lines.isEmpty()) return
        viewModelScope.launch {
            _state.update { it.copy(lines = lines, working = true, progress = 0f, message = null) }
            val bias = container.settings.current.pharmacy
            val out = lines.toMutableList()
            lines.forEachIndexed { i, line ->
                if (line.match == null) {
                    val match = container.geocoder.lookup(line.input, bias, max = 1).firstOrNull()
                    out[i] = line.copy(match = match, checked = true)
                }
                _state.update { it.copy(lines = out.toList(), progress = (i + 1f) / lines.size) }
            }
            _state.update { it.copy(working = false) }
        }
    }

    fun addFound() {
        viewModelScope.launch {
            val found = _state.value.lines.filter { it.match != null }
            found.forEach { line ->
                val m = line.match!!
                container.repo.save(Stop(address = m.address, lat = m.location.lat, lng = m.location.lng))
            }
            val remaining = _state.value.lines.filter { it.match == null }
            if (remaining.isEmpty()) {
                _state.update { it.copy(done = true) }
            } else {
                _state.update {
                    it.copy(lines = remaining, message = "Added ${found.size}. Fix the ${remaining.size} below and check again.")
                }
            }
        }
    }

    fun reset() = _state.update { BulkState(text = it.lines.joinToString("\n") { l -> l.input }) }
}

@Composable
fun BulkAddScreen(vm: BulkAddViewModel, onDone: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(s.done) { if (s.done) onDone() }

    LargeTitleScaffold(title = "Paste addresses", onBack = onDone) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()).imePadding().padding(horizontal = Spacing.screen)) {
            if (s.lines.isEmpty()) {
                PRCard(modifier = Modifier.weight(1f)) {
                    BasicTextField(
                        value = s.text,
                        onValueChange = vm::setText,
                        textStyle = PRType.Body.copy(color = PRColors.TextPrimary),
                        cursorBrush = SolidColor(PRColors.Sky),
                        modifier = Modifier.fillMaxSize(),
                        decorationBox = { inner ->
                            Box {
                                if (s.text.isEmpty()) {
                                    Text("10220 104 Ave NW, Edmonton\n11211 82 Ave NW, Edmonton", style = PRType.Body.copy(color = PRColors.TextSecondary))
                                }
                                inner()
                            }
                        },
                    )
                }
                Text("One address per line", style = PRType.Caption, modifier = Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s))
                Column(Modifier.padding(vertical = Spacing.m).navigationBarsPadding()) {
                    PrimaryButton("Check addresses", onClick = vm::check, enabled = s.text.isNotBlank())
                }
            } else {
                if (s.working) {
                    LinearProgressIndicator(
                        progress = { s.progress },
                        color = PRColors.Sky,
                        trackColor = PRColors.Divider,
                        modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.m).clip(PRShapes.Pill),
                    )
                }
                s.message?.let { Text(it, style = PRType.Body, modifier = Modifier.padding(bottom = Spacing.s)) }
                Text(
                    "${s.found} found" + if (s.failed > 0) " · ${s.failed} not found. Tap one to fix it." else "",
                    style = PRType.Caption,
                    modifier = Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s),
                )
                LazyColumn(Modifier.weight(1f)) {
                    itemsIndexed(s.lines) { i, line ->
                        Column(Modifier.clip(groupShape(i, s.lines.size)).background(PRColors.Surface)) {
                            if (line.match != null || !line.checked) {
                                Row(
                                    Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = Spacing.l, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                                ) {
                                    if (!line.checked) {
                                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = PRColors.SkyInk)
                                    } else {
                                        Icon(Icons.Rounded.CheckCircle, "Found", tint = PRColors.MintInk)
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text(line.match?.address ?: line.input, style = PRType.Body)
                                        if (line.match != null && !line.match.address.startsWith(line.input, ignoreCase = true)) {
                                            Text("You typed: ${line.input}", style = PRType.Caption)
                                        }
                                    }
                                }
                            } else {
                                // Not found: editable in place.
                                FormField(
                                    label = "Not found. Edit and check again",
                                    value = line.input,
                                    onValueChange = { vm.editLine(i, it) },
                                    trailing = { Icon(Icons.Rounded.WarningAmber, "Not found", tint = PRColors.WarningInk) },
                                )
                            }
                            if (i < s.lines.lastIndex) RowDivider()
                        }
                    }
                }
                Column(Modifier.padding(vertical = Spacing.m).navigationBarsPadding()) {
                    PrimaryButton(
                        "Add ${s.found} stop${if (s.found == 1) "" else "s"}",
                        onClick = vm::addFound,
                        enabled = !s.working && s.found > 0,
                    )
                    if (s.failed > 0) LinkButton("Check again", onClick = vm::check, modifier = Modifier.align(Alignment.CenterHorizontally))
                }
            }
        }
    }
}
