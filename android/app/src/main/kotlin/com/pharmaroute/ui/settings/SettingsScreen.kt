package com.pharmaroute.ui.settings

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Store
import androidx.compose.material.icons.rounded.Traffic
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.pharmaroute.platform.BuiltInMapsKey
import com.pharmaroute.platform.AddressSuggestion
import com.pharmaroute.AppContainer
import com.pharmaroute.BuildConfig
import com.pharmaroute.data.AppSettings
import com.pharmaroute.data.StartMode
import com.pharmaroute.data.ThemeMode
import com.pharmaroute.platform.AndroidKeyHeaders
import com.pharmaroute.platform.OkHttpPost
import com.pharmaroute.route.GoogleRoutesClient
import com.pharmaroute.route.LatLng
import com.pharmaroute.sync.SyncWorker
import com.pharmaroute.ui.components.PRSheet
import com.pharmaroute.ui.components.AccentPill
import com.pharmaroute.ui.components.FormField
import com.pharmaroute.ui.components.GroupCard
import com.pharmaroute.ui.components.GroupRow
import com.pharmaroute.ui.components.IconBadge
import com.pharmaroute.ui.components.LargeTitleScaffold
import com.pharmaroute.ui.components.LinkButton
import com.pharmaroute.ui.components.PrimaryButton
import com.pharmaroute.ui.components.RowDivider
import com.pharmaroute.ui.components.SectionHeader
import com.pharmaroute.ui.components.Segmented
import com.pharmaroute.ui.components.SwitchRow
import com.pharmaroute.ui.components.tick
import com.pharmaroute.ui.theme.Accent
import com.pharmaroute.ui.theme.PRColors
import com.pharmaroute.ui.theme.PRShapes
import com.pharmaroute.ui.theme.PRType
import com.pharmaroute.ui.theme.Spacing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Result of a "test" action: null while idle, [ok] decides Mint or Coral. */
data class TestResult(val ok: Boolean, val text: String)

data class SettingsUi(
    val keyTest: TestResult? = null,
    val connectionTest: TestResult? = null,
    val testing: Boolean = false,
    val pharmacyMessage: String? = null,
)

class SettingsViewModel(private val container: AppContainer, private val appContext: Context) : ViewModel() {
    /** True when this build has a key compiled in, so routing works without the user entering one. */
    val hasBuiltInKey = BuiltInMapsKey.get(appContext) != null
    val settings = container.settings.settings
    private val _ui = MutableStateFlow(SettingsUi())
    val ui = _ui.asStateFlow()

    /** Switches and choices apply immediately, iOS style. */
    fun update(transform: (AppSettings) -> AppSettings) {
        container.settings.update(transform)
        SyncWorker.schedulePeriodic(appContext, container.settings.current.botConfigured)
    }

    fun savePharmacy(address: String) {
        viewModelScope.launch {
            if (address.isBlank()) {
                update { it.copy(pharmacyAddress = "", pharmacyLat = null, pharmacyLng = null) }
                _ui.update { it.copy(pharmacyMessage = null) }
                return@launch
            }
            val match = container.geocoder.lookup(address).firstOrNull()
            if (match == null) {
                update { it.copy(pharmacyAddress = address, pharmacyLat = null, pharmacyLng = null) }
                _ui.update { it.copy(pharmacyMessage = "Address not found on the map. Check it.") }
            } else {
                update { it.copy(pharmacyAddress = match.address, pharmacyLat = match.location.lat, pharmacyLng = match.location.lng) }
                _ui.update { it.copy(pharmacyMessage = null) }
            }
        }
    }

    /** Address suggestions while typing the pharmacy address (empty when Places is unavailable). */
    suspend fun suggestPharmacy(text: String): List<AddressSuggestion> =
        if (text.trim().length < 3) emptyList() else container.places.suggest(text.trim(), container.settings.current.pharmacy)

    /** The pharmacy was picked from the suggestions: use Google's address and location. */
    fun pickPharmacy(s: AddressSuggestion) {
        viewModelScope.launch {
            val place = container.places.resolve(s) ?: return@launch savePharmacy(s.full)
            update { it.copy(pharmacyAddress = place.address, pharmacyLat = place.location.lat, pharmacyLng = place.location.lng) }
            _ui.update { it.copy(pharmacyMessage = null) }
        }
    }

    /** One small Routes API request (no waypoints, cheapest tier) to check the key and its restrictions. */
    fun testKey() {
        val key = BuiltInMapsKey.effective(appContext, container.settings.current.mapsApiKey) ?: return
        viewModelScope.launch {
            _ui.update { it.copy(testing = true, keyTest = null) }
            val result = try {
                val client = GoogleRoutesClient(OkHttpPost(), key, extraHeaders = AndroidKeyHeaders.build(appContext))
                val from = container.settings.current.pharmacy ?: LatLng(53.5461, -113.4938)
                client.computeRoute(from, LatLng(from.lat + 0.01, from.lng + 0.01), emptyList(), optimize = false)
                TestResult(true, "Key works")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                TestResult(false, e.message ?: "Failed")
            }
            _ui.update { it.copy(testing = false, keyTest = result) }
        }
    }

    fun testConnection() {
        val s = container.settings.current
        if (!s.botUrl.startsWith("https://")) {
            _ui.update { it.copy(connectionTest = TestResult(false, "URL must start with https://")) }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(testing = true, connectionTest = null) }
            val result = container.sync.testConnection(s.botUrl, s.botToken)
            _ui.update { it.copy(testing = false, connectionTest = TestResult(result == "Connected", if (result == "Connected") "Connected" else result.removePrefix("Failed: ").let { m -> "Failed: $m" })) }
        }
    }
}

/** Which text setting is open in the edit sheet. */
private enum class Editing(val title: String, val label: String, val secret: Boolean = false, val keyboard: KeyboardType = KeyboardType.Text) {
    ApiKey("Google Maps API key", "API key", secret = true),
    Pharmacy("Pharmacy address", "Address"),
    BotUrl("Server URL", "https://…", keyboard = KeyboardType.Uri),
    BotToken("API token", "Token", secret = true),
}

@Composable
fun SettingsScreen(vm: SettingsViewModel) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val ui by vm.ui.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current
    var editing by remember { mutableStateOf<Editing?>(null) }

    LargeTitleScaffold(title = "Settings") { padding ->
        Column(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()).verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.screen).padding(bottom = Spacing.xxl),
        ) {
            AccountSection()

            SectionHeader("Appearance", Modifier.padding(start = 0.dp))
            GroupCard {
                GroupRow("Theme", subtitle = "System follows your phone's setting", leading = { IconBadge(Icons.Rounded.DarkMode, Accent.Grape) })
                Segmented(
                    options = listOf(ThemeMode.SYSTEM, ThemeMode.LIGHT, ThemeMode.DARK),
                    selected = s.themeMode,
                    label = {
                        when (it) {
                            ThemeMode.SYSTEM -> "System"
                            ThemeMode.LIGHT -> "Light"
                            ThemeMode.DARK -> "Dark"
                        }
                    },
                    onSelect = { mode -> haptics.tick(); vm.update { it.copy(themeMode = mode) } },
                    modifier = Modifier.fillMaxWidth().padding(start = Spacing.l, end = Spacing.l, bottom = Spacing.m),
                )
            }

            SectionHeader("Route", Modifier.padding(start = 0.dp))
            GroupCard {
                GroupRow("Start point", leading = { IconBadge(Icons.Rounded.MyLocation, Accent.Sky) })
                Segmented(
                    options = listOf(StartMode.CURRENT_LOCATION, StartMode.PHARMACY),
                    selected = s.startMode,
                    label = { if (it == StartMode.CURRENT_LOCATION) "My location" else "Pharmacy" },
                    onSelect = { mode -> haptics.tick(); vm.update { it.copy(startMode = mode) } },
                    modifier = Modifier.fillMaxWidth().padding(start = Spacing.l, end = Spacing.l, bottom = Spacing.m),
                )
                RowDivider()
                NavRow("Pharmacy", s.pharmacyAddress.ifBlank { "Not set" }, Icons.Rounded.Store, Accent.Grape) { editing = Editing.Pharmacy }
                ui.pharmacyMessage?.let { Text(it, style = PRType.Caption.copy(color = PRColors.WarningInk), modifier = Modifier.padding(start = Spacing.l, bottom = Spacing.s)) }
                RowDivider()
                SwitchRow("Return to pharmacy", s.returnToPharmacy, { v -> vm.update { it.copy(returnToPharmacy = v) } }, leading = { IconBadge(Icons.Rounded.Undo, Accent.Grape) })
                RowDivider()
                SwitchRow("Avoid tolls", s.avoidTolls, { v -> vm.update { it.copy(avoidTolls = v) } }, leading = { IconBadge(Icons.Rounded.Payments, Accent.Sunshine) })
                RowDivider()
                SwitchRow("Avoid highways", s.avoidHighways, { v -> vm.update { it.copy(avoidHighways = v) } }, leading = { IconBadge(Icons.Rounded.Bolt, Accent.Sunshine) })
                RowDivider()
                SwitchRow(
                    "Traffic-aware routing",
                    s.trafficAware,
                    { v -> vm.update { it.copy(trafficAware = v) } },
                    subtitle = "Uses a higher-cost API tier",
                    leading = { IconBadge(Icons.Rounded.Traffic, Accent.Coral) },
                )
                RowDivider()
                SwitchRow("Offer Waze", s.offerWaze, { v -> vm.update { it.copy(offerWaze = v) } }, leading = { IconBadge(Icons.Rounded.Navigation, Accent.Sky) })
            }

            SectionHeader("Google Maps", Modifier.padding(start = 0.dp))
            GroupCard {
                NavRow("API key", keyLabel(s.mapsApiKey, vm.hasBuiltInKey), Icons.Rounded.Key, Accent.Sky) { editing = Editing.ApiKey }
                if (s.mapsApiKey.isNotBlank() || vm.hasBuiltInKey) {
                    RowDivider()
                    GroupRow(
                        "Test key",
                        onClick = if (ui.testing) null else ({ vm.testKey() }),
                        titleColor = PRColors.SkyInk,
                        trailing = { ui.keyTest?.let { ResultPill(it) } },
                    )
                }
            }
            Text(
                "Optional. Without a key, routes use a free straight-line estimate. Stored encrypted on this phone.",
                style = PRType.Caption,
                modifier = Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s),
            )

            SectionHeader("Discord", Modifier.padding(start = 0.dp))
            GroupCard {
                NavRow("Server URL", s.botUrl.ifBlank { "Not set" }, Icons.Rounded.Link, Accent.Grape) { editing = Editing.BotUrl }
                RowDivider()
                NavRow("Token", mask(s.botToken), Icons.Rounded.Lock, Accent.Grape) { editing = Editing.BotToken }
                if (s.botConfigured) {
                    RowDivider()
                    GroupRow(
                        "Test connection",
                        onClick = if (ui.testing) null else ({ vm.testConnection() }),
                        titleColor = PRColors.SkyInk,
                        trailing = { ui.connectionTest?.let { ResultPill(it) } },
                    )
                }
            }

            SectionHeader("About", Modifier.padding(start = 0.dp))
            GroupCard {
                GroupRow("Version", leading = { IconBadge(Icons.Rounded.Info, Accent.Sky) }, trailing = { Text(BuildConfig.VERSION_NAME, style = PRType.Body.copy(color = PRColors.TextSecondaryAccessible)) })
                RowDivider()
                GroupRow("Privacy", subtitle = "Only bag labels are sent to Discord. Stops stay on this phone.", leading = { IconBadge(Icons.Rounded.Forum, Accent.Mint) })
            }
        }
    }

    editing?.let { field ->
        val initial = when (field) {
            Editing.ApiKey -> s.mapsApiKey
            Editing.Pharmacy -> s.pharmacyAddress
            Editing.BotUrl -> s.botUrl
            Editing.BotToken -> s.botToken
        }
        EditSheet(
            field,
            initial,
            onDismiss = { editing = null },
            suggest = if (field == Editing.Pharmacy) vm::suggestPharmacy else null,
            onPick = { editing = null; vm.pickPharmacy(it) },
        ) { value ->
            editing = null
            when (field) {
                Editing.ApiKey -> vm.update { it.copy(mapsApiKey = value) }
                Editing.Pharmacy -> vm.savePharmacy(value)
                Editing.BotUrl -> vm.update { it.copy(botUrl = value) }
                Editing.BotToken -> vm.update { it.copy(botToken = value) }
            }
        }
    }
}

private fun mask(secret: String) = if (secret.isBlank()) "Not set" else "••••" + secret.takeLast(4)

/** The user's own key (masked) if set; otherwise "Built in" when the app ships with one. */
private fun keyLabel(userKey: String, hasBuiltIn: Boolean) = when {
    userKey.isNotBlank() -> mask(userKey)
    hasBuiltIn -> "Built in"
    else -> "Not set"
}

@Composable
private fun NavRow(title: String, value: String, icon: ImageVector, accent: Accent, onClick: () -> Unit) {
    GroupRow(
        title,
        subtitle = value,
        onClick = onClick,
        leading = { IconBadge(icon, accent) },
        trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = PRColors.TextSecondary) },
    )
}

@Composable
private fun ResultPill(r: TestResult) {
    if (r.ok) AccentPill(r.text, Accent.Mint) else AccentPill(r.text.take(40), Accent.Coral)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditSheet(
    field: Editing,
    initial: String,
    onDismiss: () -> Unit,
    suggest: (suspend (String) -> List<AddressSuggestion>)? = null,
    onPick: (AddressSuggestion) -> Unit = {},
    onSave: (String) -> Unit,
) {
    var value by remember { mutableStateOf(initial) }
    var suggestions by remember { mutableStateOf(emptyList<AddressSuggestion>()) }
    if (suggest != null) LaunchedEffect(value) {
        if (value == initial) return@LaunchedEffect
        kotlinx.coroutines.delay(300) // wait for a pause in typing
        suggestions = suggest(value)
    }
    PRSheet(onDismiss) {
        Column(Modifier.padding(horizontal = Spacing.screen).padding(bottom = Spacing.xl).imePadding().navigationBarsPadding()) {
            Text(field.title, style = PRType.Title, modifier = Modifier.padding(bottom = Spacing.m))
            GroupCard {
                FormField(field.label, value, { value = it }, secret = field.secret, keyboardOptions = KeyboardOptions(keyboardType = field.keyboard))
                suggestions.forEach { sug ->
                    RowDivider()
                    GroupRow(
                        sug.main,
                        subtitle = sug.secondary.ifBlank { null },
                        leading = { Icon(Icons.Rounded.Place, contentDescription = null, tint = PRColors.TextSecondary) },
                        onClick = { onPick(sug) },
                    )
                }
            }
            Spacer(Modifier.height(Spacing.l))
            PrimaryButton("Save", onClick = { onSave(value.trim()) })
            LinkButton("Cancel", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
        }
    }
}

