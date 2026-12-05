package com.pharmaroute.ui.settings

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.pharmaroute.AppContainer
import com.pharmaroute.data.AppSettings
import com.pharmaroute.data.StartMode
import com.pharmaroute.sync.SyncWorker
import com.pharmaroute.ui.route.ConfirmDialog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUi(
    val draft: AppSettings,
    val pharmacyStatus: String? = null,
    val connectionStatus: String? = null,
    val busy: Boolean = false,
    val savedMessage: String? = null,
)

class SettingsViewModel(private val container: AppContainer, private val appContext: Context) : ViewModel() {
    private val _state = MutableStateFlow(SettingsUi(container.settings.current))
    val state = _state.asStateFlow()

    fun edit(transform: (AppSettings) -> AppSettings) = _state.update { it.copy(draft = transform(it.draft), savedMessage = null) }

    fun save() {
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            var draft = _state.value.draft
            var pharmacyStatus: String? = null
            val previous = container.settings.current
            if (draft.pharmacyAddress.isBlank()) {
                draft = draft.copy(pharmacyLat = null, pharmacyLng = null)
            } else if (draft.pharmacyAddress != previous.pharmacyAddress || draft.pharmacy == null) {
                val match = container.geocoder.lookup(draft.pharmacyAddress).firstOrNull()
                if (match == null) {
                    pharmacyStatus = "Pharmacy address not found. Check it and save again."
                    draft = draft.copy(pharmacyLat = null, pharmacyLng = null)
                } else {
                    draft = draft.copy(pharmacyAddress = match.address, pharmacyLat = match.location.lat, pharmacyLng = match.location.lng)
                    pharmacyStatus = "Pharmacy found: ${match.address}"
                }
            }
            container.settings.update { draft }
            SyncWorker.schedulePeriodic(appContext, draft.botConfigured)
            _state.update { SettingsUi(container.settings.current, pharmacyStatus, it.connectionStatus, savedMessage = "Saved") }
        }
    }

    fun testConnection() {
        val d = _state.value.draft
        if (!d.botUrl.startsWith("https://")) {
            _state.update { it.copy(connectionStatus = "The server URL must start with https://") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true, connectionStatus = "Testing…") }
            val result = container.sync.testConnection(d.botUrl, d.botToken)
            _state.update { it.copy(busy = false, connectionStatus = result) }
        }
    }

    fun clearDay() {
        viewModelScope.launch {
            container.repo.clearDay()
            _state.update { it.copy(savedMessage = "Day cleared: stops, signatures and events deleted") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: SettingsViewModel, onBack: () -> Unit) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val d = ui.draft
    var showKey by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Section("Route optimization")
            OutlinedTextField(
                value = d.mapsApiKey,
                onValueChange = { v -> vm.edit { it.copy(mapsApiKey = v) } },
                label = { Text("Google Maps API key (Routes API)") },
                supportingText = { Text("Optional. Without a key, routes use a free straight-line estimate. Stored encrypted.") },
                singleLine = true,
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showKey = !showKey }) {
                        Icon(if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility, if (showKey) "Hide" else "Show")
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Text("Start route from", style = MaterialTheme.typography.labelLarge)
            Choice("My current location", d.startMode == StartMode.CURRENT_LOCATION) { vm.edit { it.copy(startMode = StartMode.CURRENT_LOCATION) } }
            Choice("The pharmacy", d.startMode == StartMode.PHARMACY) { vm.edit { it.copy(startMode = StartMode.PHARMACY) } }
            OutlinedTextField(
                value = d.pharmacyAddress,
                onValueChange = { v -> vm.edit { it.copy(pharmacyAddress = v, pharmacyLat = null, pharmacyLng = null) } },
                label = { Text("Pharmacy address") },
                supportingText = { Text(ui.pharmacyStatus ?: if (d.pharmacy != null) "Located on map" else "Also used to bias address search to your area") },
                modifier = Modifier.fillMaxWidth(),
            )
            Toggle("Return to pharmacy at end", d.returnToPharmacy) { v -> vm.edit { it.copy(returnToPharmacy = v) } }
            Toggle("Avoid tolls", d.avoidTolls) { v -> vm.edit { it.copy(avoidTolls = v) } }
            Toggle("Avoid highways", d.avoidHighways) { v -> vm.edit { it.copy(avoidHighways = v) } }
            Toggle("Use live traffic (costs more per request)", d.trafficAware) { v -> vm.edit { it.copy(trafficAware = v) } }
            Toggle("Offer Waze as well as Google Maps", d.offerWaze) { v -> vm.edit { it.copy(offerWaze = v) } }

            HorizontalDivider()
            Section("Discord bot")
            OutlinedTextField(
                value = d.botUrl,
                onValueChange = { v -> vm.edit { it.copy(botUrl = v) } },
                label = { Text("Server URL") },
                placeholder = { Text("https://pharmaroute.example.com") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = d.botToken,
                onValueChange = { v -> vm.edit { it.copy(botToken = v) } },
                label = { Text("API token") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedButton(
                onClick = vm::testConnection,
                enabled = !ui.busy && d.botUrl.isNotBlank() && d.botToken.isNotBlank(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text("Test connection") }
            ui.connectionStatus?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }

            Button(onClick = vm::save, enabled = !ui.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Save settings") }
            ui.savedMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary) }

            HorizontalDivider()
            Section("End of day")
            Text("Clear day deletes all stops, signatures and the event log from this phone. Settings are kept.")
            Button(
                onClick = { confirmClear = true },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) { Text("Clear day") }
        }
    }

    if (confirmClear) {
        ConfirmDialog(
            title = "Clear the whole day?",
            text = "All stops, signatures and events on this phone will be deleted. Export the day summary first if you need it.",
            confirm = "Clear day",
            onDismiss = { confirmClear = false },
        ) {
            confirmClear = false
            vm.clearDay()
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun Toggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).selectable(selected = checked, onClick = { onChange(!checked) }, role = Role.Switch),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected = selected, onClick = onClick, role = Role.RadioButton),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
    }
}
