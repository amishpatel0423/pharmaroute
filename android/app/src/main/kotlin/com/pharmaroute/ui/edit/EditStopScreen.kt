package com.pharmaroute.ui.edit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pharmaroute.route.Pin
import com.pharmaroute.ui.components.FormField
import com.pharmaroute.ui.components.GroupCard
import com.pharmaroute.ui.components.GroupRow
import com.pharmaroute.ui.components.LargeTitleScaffold
import com.pharmaroute.ui.components.PrimaryButton
import com.pharmaroute.ui.components.RowDivider
import com.pharmaroute.ui.components.SectionHeader
import com.pharmaroute.ui.components.Segmented
import com.pharmaroute.ui.components.SwitchRow
import com.pharmaroute.ui.components.tick
import com.pharmaroute.ui.theme.PRColors
import com.pharmaroute.ui.theme.PRType
import com.pharmaroute.ui.theme.Spacing

@Composable
fun EditStopScreen(vm: EditStopViewModel, onDone: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(s.saved) { if (s.saved) onDone() }

    LargeTitleScaffold(title = if (s.isNew) "Add stop" else "Edit stop", onBack = onDone) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()).imePadding()) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Spacing.screen).padding(bottom = Spacing.l),
            ) {
                SectionHeader("Address", Modifier.padding(start = 0.dp))
                GroupCard {
                    FormField(
                        label = "Address",
                        value = s.address,
                        onValueChange = vm::setAddress,
                        placeholder = "10220 104 Ave NW, Edmonton",
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { vm.lookup() }),
                        trailing = {
                            if (s.searching) {
                                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = PRColors.SkyInk)
                            } else {
                                IconButton(onClick = vm::lookup, enabled = s.address.isNotBlank()) {
                                    Icon(Icons.Rounded.Search, "Check address", tint = PRColors.SkyInk)
                                }
                            }
                        },
                    )
                    if (s.confirmed == null && s.suggestions.isNotEmpty()) {
                        s.suggestions.forEach { sug ->
                            RowDivider()
                            GroupRow(
                                sug.main,
                                subtitle = sug.secondary.ifBlank { null },
                                leading = { Icon(Icons.Rounded.Place, contentDescription = null, tint = PRColors.TextSecondary, modifier = Modifier.size(22.dp)) },
                                onClick = { vm.pick(sug) },
                            )
                        }
                        Text(
                            "Powered by Google",
                            style = PRType.Caption,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.l, vertical = Spacing.s),
                        )
                    }
                    s.confirmed?.let { c ->
                        RowDivider()
                        StatusLine(ok = true, text = "Found: ${c.address}")
                    }
                    s.addressError?.let {
                        RowDivider()
                        StatusLine(ok = false, text = it)
                    }
                    if (s.confirmed == null && s.candidates.isNotEmpty()) {
                        s.candidates.forEach { c ->
                            RowDivider()
                            GroupRow(c.address, subtitle = "Tap to use this address", onClick = { vm.confirm(c) }, titleColor = PRColors.SkyInk)
                        }
                    }
                }

                SectionHeader("Details", Modifier.padding(start = 0.dp))
                GroupCard {
                    FormField("Label", s.label, vm::setLabel, placeholder = "Bag 14 or initials. Never a name.")
                    RowDivider()
                    FormField("Phone", s.phone, vm::setPhone, placeholder = "Optional", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
                    RowDivider()
                    FormField("Notes", s.notes, vm::setNotes, placeholder = "Gate code, buzz #, leave with concierge", singleLine = false, minLines = 2)
                    RowDivider()
                    FormField(
                        "Cash to collect",
                        s.cod,
                        vm::setCod,
                        placeholder = "$0.00",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                    if (s.codError) {
                        RowDivider()
                        StatusLine(ok = false, text = "Enter an amount like 12.50")
                    }
                }
                Text(
                    "Labels appear in Discord, so use a bag number or initials only.",
                    style = PRType.Caption,
                    modifier = Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s),
                )

                SectionHeader("Options", Modifier.padding(start = 0.dp))
                GroupCard {
                    SwitchRow("Emergency", s.emergency, { haptics.tick(); vm.setEmergency(it) }, subtitle = "Delivered before everything else")
                    RowDivider()
                    SwitchRow("Signature required", s.signature, vm::setSignature)
                    RowDivider()
                    SwitchRow("Fridge", s.fridge, vm::setFridge)
                }
                Segmented(
                    options = listOf(Pin.NONE, Pin.FIRST, Pin.LAST),
                    selected = s.pin,
                    label = { when (it) { Pin.NONE -> "None"; Pin.FIRST -> "First"; Pin.LAST -> "Last" } },
                    onSelect = { haptics.tick(); vm.setPin(it) },
                    modifier = Modifier.fillMaxWidth().padding(top = Spacing.m),
                )
                s.error?.let { Text(it, style = PRType.Body.copy(color = PRColors.CoralInk), modifier = Modifier.padding(top = Spacing.m)) }
            }

            // Sticky save button.
            Column(Modifier.padding(horizontal = Spacing.screen, vertical = Spacing.m).navigationBarsPadding()) {
                PrimaryButton("Save stop", onClick = vm::save, enabled = !s.saving && s.canSave)
            }
        }
    }
}

@Composable
private fun StatusLine(ok: Boolean, text: String) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Spacing.l, vertical = Spacing.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        Icon(
            if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
            contentDescription = null,
            tint = if (ok) PRColors.MintInk else PRColors.WarningInk,
            modifier = Modifier.size(20.dp),
        )
        Text(text, style = PRType.Body.copy(color = if (ok) PRColors.TextPrimary else PRColors.WarningInk))
    }
}
