package com.pharmaroute.account

import android.content.Context
import androidx.core.content.edit
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.pharmaroute.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Who is signed in. Kept on the phone only; used for the greeting and to tie the Drive backup to an account. */
data class GoogleAccount(
    val id: String,
    val name: String,
    val givenName: String?,
    val email: String,
)

class AccountStore(context: Context) {
    private val prefs = context.getSharedPreferences("account", Context.MODE_PRIVATE)
    private val _account = MutableStateFlow(read())
    val account: StateFlow<GoogleAccount?> = _account.asStateFlow()

    fun set(account: GoogleAccount?) {
        prefs.edit {
            if (account == null) {
                clear()
            } else {
                putString("id", account.id)
                putString("name", account.name)
                putString("givenName", account.givenName)
                putString("email", account.email)
            }
        }
        _account.value = read()
    }

    private fun read(): GoogleAccount? {
        val id = prefs.getString("id", null) ?: return null
        return GoogleAccount(
            id = id,
            name = prefs.getString("name", null).orEmpty(),
            givenName = prefs.getString("givenName", null),
            email = prefs.getString("email", null).orEmpty(),
        )
    }
}

sealed interface SignInResult {
    data class Success(val account: GoogleAccount) : SignInResult
    data object Cancelled : SignInResult
    data class Failed(val message: String) : SignInResult
}

/** "Sign in with Google" through Credential Manager. Identity only: nothing is sent to a PharmaRoute server. */
object GoogleAuthClient {
    val isConfigured: Boolean get() = BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotBlank()

    /** [activityContext] must be an Activity so the account picker can show. */
    suspend fun signIn(activityContext: Context): SignInResult {
        if (!isConfigured) return SignInResult.Failed("Google sign-in isn't set up in this build yet.")
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(serverClientId = BuildConfig.GOOGLE_WEB_CLIENT_ID).build())
            .build()
        return try {
            val credential = CredentialManager.create(activityContext).getCredential(activityContext, request).credential
            if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val google = GoogleIdTokenCredential.createFrom(credential.data)
                val email = google.email.orEmpty()
                SignInResult.Success(
                    GoogleAccount(
                        id = google.uniqueId?.takeIf { it.isNotBlank() } ?: email,
                        name = google.displayName?.takeIf { it.isNotBlank() } ?: email,
                        givenName = google.givenName,
                        email = email,
                    ),
                )
            } else {
                SignInResult.Failed("Please choose a Google account.")
            }
        } catch (_: GetCredentialCancellationException) {
            SignInResult.Cancelled
        } catch (_: NoCredentialException) {
            SignInResult.Failed("No Google account is on this phone. Add one in the phone's Settings first.")
        } catch (_: GoogleIdTokenParsingException) {
            SignInResult.Failed("Google sent back something unexpected. Please try again.")
        } catch (_: GetCredentialException) {
            SignInResult.Failed("Couldn't reach Google. Check your connection and try again.")
        }
    }

    suspend fun signOut(context: Context) {
        runCatching { CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest()) }
    }
}
