package com.pharmaroute.ui.edit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pharmaroute.route.Pin

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditStopScreen(vm: EditStopViewModel, onDone: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(s.saved) { if (s.saved) onDone() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (s.isNew) "Add stop" else "Edit stop") },
                navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = s.address,
                onValueChange = vm::setAddress,
                label = { Text("Address") },
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                trailingIcon = {
                    if (s.searching) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    else IconButton(onClick = vm::lookup) { Icon(Icons.Default.Search, "Check address") }
                },
                supportingText = s.addressError?.let { { Text(it, color = MaterialTheme.colorScheme.error) } },
            )

            if (s.confirmed != null) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("Found on map", style = MaterialTheme.typography.labelLarge)
                            Text(s.confirmed!!.address, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            } else if (s.candidates.isNotEmpty()) {
                Text("Pick the right address:", style = MaterialTheme.typography.labelLarge)
                s.candidates.forEach { c ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp)
                            .selectable(selected = false, onClick = { vm.confirm(c) }, role = Role.RadioButton),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = false, onClick = null)
                        Spacer(Modifier.width(10.dp))
                        Text(c.address, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            } else if (s.address.isNotBlank()) {
                OutlinedButton(onClick = vm::lookup, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !s.searching) {
                    Text("Check address on map")
                }
            }

            OutlinedTextField(
                value = s.label,
                onValueChange = vm::setLabel,
                label = { Text("Label (optional)") },
                placeholder = { Text("Bag 14") },
                supportingText = { Text("Bag number or initials only. Never a patient name: labels appear in Discord.") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = s.phone,
                onValueChange = vm::setPhone,
                label = { Text("Phone (optional)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = s.notes,
                onValueChange = vm::setNotes,
                label = { Text("Notes (optional)") },
                placeholder = { Text("Gate code, buzz #, leave with concierge") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )

            Text("Order", style = MaterialTheme.typography.labelLarge)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                val options = listOf(Pin.NONE to "Optimized", Pin.FIRST to "First", Pin.LAST to "Last")
                options.forEachIndexed { i, (pin, label) ->
                    SegmentedButton(
                        selected = s.pin == pin,
                        onClick = { vm.setPin(pin) },
                        shape = SegmentedButtonDefaults.itemShape(i, options.size),
                        enabled = !(pin == Pin.LAST && s.emergency),
                    ) { Text(label) }
                }
            }

            ToggleRow("Emergency (deliver first)", s.emergency, vm::setEmergency)
            ToggleRow("Signature required", s.signature, vm::setSignature)
            ToggleRow("Refrigerated", s.fridge, vm::setFridge)
            OutlinedTextField(
                value = s.cod,
                onValueChange = vm::setCod,
                label = { Text("Collect payment (optional)") },
                placeholder = { Text("0.00") },
                prefix = { Text("$") },
                singleLine = true,
                isError = s.codError,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )

            s.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge) }

            Button(
                onClick = vm::save,
                enabled = !s.saving,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) { Text(if (s.isNew) "Add stop" else "Save") }
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).selectable(selected = checked, onClick = { onChange(!checked) }, role = Role.Switch),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}
