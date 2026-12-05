package com.pharmaroute.ui.bulk

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.pharmaroute.AppContainer
import com.pharmaroute.data.Stop
import com.pharmaroute.platform.AddressGeocoder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BulkAddScreen(vm: BulkAddViewModel, onDone: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(s.done) { if (s.done) onDone() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Bulk add") },
                navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (s.lines.isEmpty()) {
                Text("Paste or type one address per line.", style = MaterialTheme.typography.bodyLarge)
                OutlinedTextField(
                    value = s.text,
                    onValueChange = vm::setText,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    placeholder = { Text("10234 104 St NW, Edmonton\n8882 170 St NW, Edmonton") },
                )
                Button(
                    onClick = vm::check,
                    enabled = s.text.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                ) { Text("Check addresses") }
            } else {
                if (s.working) LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth())
                s.message?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
                Text(
                    "${s.found} found" + if (s.failed > 0) " · ${s.failed} not found (edit and check again)" else "",
                    style = MaterialTheme.typography.titleMedium,
                )
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(s.lines) { i, line ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            when {
                                !line.checked -> CircularProgressIndicator(Modifier.width(24.dp), strokeWidth = 2.dp)
                                line.match != null -> Icon(Icons.Default.CheckCircle, "Found", tint = MaterialTheme.colorScheme.primary)
                                else -> Icon(Icons.Default.Error, "Not found", tint = MaterialTheme.colorScheme.error)
                            }
                            Spacer(Modifier.width(10.dp))
                            if (line.match != null) {
                                Column(Modifier.weight(1f)) {
                                    Text(line.match.address, style = MaterialTheme.typography.bodyLarge)
                                    if (!line.match.address.startsWith(line.input, ignoreCase = true)) {
                                        Text("You typed: ${line.input}", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            } else {
                                OutlinedTextField(
                                    value = line.input,
                                    onValueChange = { vm.editLine(i, it) },
                                    isError = line.checked,
                                    modifier = Modifier.weight(1f),
                                    singleLine = true,
                                )
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (s.failed > 0) {
                        OutlinedButton(onClick = vm::check, enabled = !s.working, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
                            Text("Check again")
                        }
                    }
                    Button(
                        onClick = vm::addFound,
                        enabled = !s.working && s.found > 0,
                        modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                    ) { Text("Add ${s.found} stop${if (s.found == 1) "" else "s"}") }
                }
            }
        }
    }
}
