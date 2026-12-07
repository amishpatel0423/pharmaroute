package com.pharmaroute.ui.settings

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pharmaroute.AppContainer
import com.pharmaroute.account.DriveBackupWorker
import com.pharmaroute.account.DriveResult
import com.pharmaroute.account.GoogleAuthClient
import com.pharmaroute.account.SignInResult
import com.pharmaroute.appContainer
import com.pharmaroute.ui.components.GroupCard
import com.pharmaroute.ui.components.GroupRow
import com.pharmaroute.ui.components.IconBadge
import com.pharmaroute.ui.components.RowDivider
import com.pharmaroute.ui.components.SectionHeader
import com.pharmaroute.ui.theme.Accent
import com.pharmaroute.ui.theme.PRColors
import com.pharmaroute.ui.theme.PRType
import com.pharmaroute.ui.theme.Spacing
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AccountUi(
    val busy: Boolean = false,
    val message: String? = null,
    val error: Boolean = false,
    /** Set when Google needs the user to approve Drive access; the screen launches it. */
    val consent: PendingIntent? = null,
)

/** What to do once the user approves Drive access. */
private enum class PendingDrive { RESTORE_THEN_BACKUP, BACKUP }

class AccountViewModel(private val container: AppContainer, private val appContext: Context) : ViewModel() {
    val account = container.accounts.account
    val drive = container.drive.status
    private val _ui = MutableStateFlow(AccountUi())
    val ui = _ui.asStateFlow()
    private var pending: PendingDrive? = null

    val signInAvailable get() = GoogleAuthClient.isConfigured

    fun signIn(activity: Context) {
        viewModelScope.launch {
            _ui.update { it.copy(busy = true, message = null, error = false) }
            when (val r = GoogleAuthClient.signIn(activity)) {
                is SignInResult.Success -> {
                    container.accounts.set(r.account)
                    // A returning user gets their history back; then this phone's data is saved to Drive.
                    runDrive(PendingDrive.RESTORE_THEN_BACKUP, token = null)
                }
                SignInResult.Cancelled -> _ui.update { it.copy(busy = false) }
                is SignInResult.Failed -> _ui.update { it.copy(busy = false, message = r.message, error = true) }
            }
        }
    }

    fun backUpNow() {
        viewModelScope.launch {
            _ui.update { it.copy(busy = true, message = null, error = false) }
            runDrive(PendingDrive.BACKUP, token = null)
        }
    }

    /** The result of Google's "allow Drive access" screen. */
    fun onConsent(data: Intent?) {
        val action = pending ?: return
        _ui.update { it.copy(consent = null) }
        val token = container.drive.tokenFromConsent(data)
        if (token == null) {
            _ui.update { it.copy(busy = false, message = "Drive backup is off until you allow access. Tap Back up now to try again.", error = true) }
            return
        }
        viewModelScope.launch { runDrive(action, token) }
    }

    fun signOut() {
        viewModelScope.launch {
            GoogleAuthClient.signOut(appContext)
            container.accounts.set(null)
            container.drive.clearStatus()
            DriveBackupWorker.cancel(appContext)
            _ui.value = AccountUi(message = "Signed out. Your deliveries stay on this phone.")
        }
    }

    private suspend fun runDrive(action: PendingDrive, token: String?) {
        var restored = 0
        if (action == PendingDrive.RESTORE_THEN_BACKUP) {
            when (val r = container.drive.restore(token)) {
                is DriveResult.Done -> restored = r.restored
                is DriveResult.NeedsConsent -> return askConsent(action, r.intent)
                is DriveResult.Failed -> return fail(r.message)
            }
        }
        when (val r = container.drive.backUp(token)) {
            is DriveResult.Done -> {
                val name = container.accounts.account.value?.let { it.givenName ?: it.name }.orEmpty()
                val text = when {
                    action == PendingDrive.BACKUP -> "Backed up to Google Drive"
                    restored > 0 -> "Welcome back, $name. Restored $restored past deliveries."
                    else -> "Signed in as $name. Your deliveries are backed up to Google Drive."
                }
                _ui.update { it.copy(busy = false, message = text, error = false) }
            }
            is DriveResult.NeedsConsent -> askConsent(action, r.intent)
            is DriveResult.Failed -> fail(r.message)
        }
    }

    private fun askConsent(action: PendingDrive, intent: PendingIntent) {
        pending = action
        _ui.update { it.copy(consent = intent) }
    }

    private fun fail(message: String) = _ui.update { it.copy(busy = false, message = message, error = true) }
}

/** "Account" group at the top of Settings: sign in with Google, Drive backup status, sign out. */
@Composable
fun AccountSection() {
    val context = LocalContext.current
    val vm = viewModel { AccountViewModel(context.appContainer, context.applicationContext) }
    val account by vm.account.collectAsStateWithLifecycle()
    val drive by vm.drive.collectAsStateWithLifecycle()
    val ui by vm.ui.collectAsStateWithLifecycle()

    val consentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        vm.onConsent(result.data)
    }
    LaunchedEffect(ui.consent) {
        ui.consent?.let { consentLauncher.launch(IntentSenderRequest.Builder(it.intentSender).build()) }
    }

    SectionHeader("Account", Modifier.padding(start = 0.dp, top = 0.dp))
    GroupCard {
        val a = account
        if (a == null) {
            GroupRow(
                "Sign in with Google",
                subtitle = if (vm.signInAvailable) "Keeps your delivery history in your Google Drive, so it follows you to a new phone"
                else "Not set up in this build",
                leading = { IconBadge(Icons.Rounded.Login, Accent.Sky) },
                titleColor = PRColors.SkyInk,
                onClick = if (ui.busy || !vm.signInAvailable) null else ({ vm.signIn(context) }),
            )
        } else {
            GroupRow(
                a.name,
                subtitle = a.email,
                leading = { Avatar(a.name) },
            )
            RowDivider()
            GroupRow(
                "Back up now",
                subtitle = drive.error ?: drive.lastBackupAt?.let { "Last backup " + DateUtils.getRelativeTimeSpanString(it).toString().lowercase() }
                    ?: "Backs up automatically after each delivery",
                leading = { IconBadge(Icons.Rounded.CloudUpload, Accent.Mint) },
                titleColor = PRColors.SkyInk,
                onClick = if (ui.busy) null else ({ vm.backUpNow() }),
            )
            RowDivider()
            GroupRow("Sign out", titleColor = PRColors.CoralInk, onClick = if (ui.busy) null else ({ vm.signOut() }))
        }
    }
    val message = when {
        ui.busy -> "Working…"
        else -> ui.message
    }
    message?.let {
        Text(
            it,
            style = PRType.Caption.copy(color = if (ui.error) PRColors.WarningInk else PRColors.TextSecondaryAccessible),
            modifier = Modifier.padding(start = Spacing.l, end = Spacing.l, top = Spacing.s),
        )
    }
}

@Composable
private fun Avatar(name: String) {
    Box(Modifier.size(32.dp).clip(CircleShape).background(Accent.Sky.color), contentAlignment = Alignment.Center) {
        Text(name.trim().take(1).uppercase(), style = PRType.Body.copy(color = Accent.Sky.onColor, fontWeight = FontWeight.SemiBold, fontSize = 15.sp))
    }
}
