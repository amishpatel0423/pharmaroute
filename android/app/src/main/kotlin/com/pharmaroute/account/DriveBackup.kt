package com.pharmaroute.account

import android.app.PendingIntent
import android.content.Context
import androidx.core.content.edit
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.pharmaroute.appContainer
import com.pharmaroute.data.AppDatabase
import com.pharmaroute.data.SettingsStore
import com.pharmaroute.data.StopRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.util.concurrent.TimeUnit

data class DriveStatus(val lastBackupAt: Long? = null, val error: String? = null)

sealed interface DriveResult {
    /** [restored] is how many history records a restore added. */
    data class Done(val restored: Int = 0) : DriveResult
    data class NeedsConsent(val intent: PendingIntent) : DriveResult
    data class Failed(val message: String, val retryable: Boolean) : DriveResult
}

/**
 * Keeps the delivery history in the signed-in user's Google Drive, in the hidden app folder only
 * PharmaRoute can see. The phone stays the main copy, so the app works offline; Drive is what a
 * new phone restores from after signing in.
 */
class DriveBackup(
    context: Context,
    private val accounts: AccountStore,
    private val settings: SettingsStore,
    private val repo: StopRepository,
    private val authorizer: DriveAuthorizer = DriveAuthorizer(context),
    private val api: DriveApi = DriveApi(),
) {
    private val prefs = context.getSharedPreferences("drive_backup", Context.MODE_PRIVATE)
    private val mutex = Mutex()
    private val _status = MutableStateFlow(read())
    val status: StateFlow<DriveStatus> = _status.asStateFlow()

    fun tokenFromConsent(data: android.content.Intent?) = authorizer.tokenFromConsent(data)

    /** Uploads this phone's history, replacing the Drive copy. */
    suspend fun backUp(token: String? = null): DriveResult = mutex.withLock {
        val account = accounts.account.value ?: return DriveResult.Done()
        val result = withDrive(token) { t ->
            val content = BackupCodec.encode(
                BackupCodec.build(account, settings.current, repo.historyList(), repo.allStops(), System.currentTimeMillis()),
            )
            val existing = api.find(t, FILE_NAME)
            api.upload(t, FILE_NAME, existing?.id, content)
        }
        record(result)
        result.toResult { DriveResult.Done() }
    }

    /** Brings the Drive history (and, on a fresh phone, the settings) onto this phone. Safe to run twice. */
    suspend fun restore(token: String? = null): DriveResult = mutex.withLock {
        val result = withDrive(token) { t ->
            val file = api.find(t, FILE_NAME) ?: return@withDrive 0
            val backup = BackupCodec.decode(api.download(t, file.id))
            val rows = BackupCodec.recordsToRestore(backup, repo.allStops().map { it.id }.toSet())
            val before = repo.historyList().size
            repo.addHistory(rows)
            settings.update { BackupCodec.restoreSettings(it, backup) }
            repo.historyList().size - before
        }
        if (result !is Outcome.Ok) record(result)
        result.toResult { DriveResult.Done(restored = it) }
    }

    fun clearStatus() {
        prefs.edit { clear() }
        _status.value = read()
    }

    private sealed interface Outcome<out T> {
        data class Ok<T>(val value: T) : Outcome<T>
        data class Consent(val intent: PendingIntent) : Outcome<Nothing>
        data class Error(val message: String, val retryable: Boolean) : Outcome<Nothing>
    }

    private fun <T> Outcome<T>.toResult(ok: (T) -> DriveResult): DriveResult = when (this) {
        is Outcome.Ok -> ok(value)
        is Outcome.Consent -> DriveResult.NeedsConsent(intent)
        is Outcome.Error -> DriveResult.Failed(message, retryable)
    }

    private fun record(outcome: Outcome<*>) {
        prefs.edit {
            when (outcome) {
                is Outcome.Ok -> {
                    putLong(KEY_LAST, System.currentTimeMillis())
                    remove(KEY_ERROR)
                }
                is Outcome.Consent -> putString(KEY_ERROR, "Tap Back up now to let PharmaRoute use Google Drive.")
                is Outcome.Error -> if (!outcome.retryable) putString(KEY_ERROR, outcome.message)
            }
        }
        _status.value = read()
    }

    /** Runs [block] with a Drive token, asking Google again once if the token was rejected. */
    private suspend fun <T> withDrive(token: String?, block: suspend (String) -> T): Outcome<T> {
        var current = token
        repeat(2) { attempt ->
            val t = current ?: when (val access = authorizer.authorize()) {
                is DriveAccess.Granted -> access.token
                is DriveAccess.NeedsConsent -> return Outcome.Consent(access.intent)
                is DriveAccess.Failed -> return Outcome.Error(access.message, retryable = true)
            }
            try {
                return Outcome.Ok(block(t))
            } catch (_: DriveUnauthorizedException) {
                authorizer.invalidate(t)
                current = null
                if (attempt == 1) return Outcome.Error("Google Drive turned down PharmaRoute's access.", retryable = false)
            } catch (e: BackupFormatException) {
                return Outcome.Error(e.message ?: "The Drive backup couldn't be read.", retryable = false)
            } catch (_: IOException) {
                return Outcome.Error("Couldn't reach Google Drive. Check your connection.", retryable = true)
            }
        }
        return Outcome.Error("Couldn't reach Google Drive.", retryable = true)
    }

    private fun read() = DriveStatus(
        lastBackupAt = prefs.getLong(KEY_LAST, 0L).takeIf { it > 0 },
        error = prefs.getString(KEY_ERROR, null),
    )

    private companion object {
        const val FILE_NAME = "pharmaroute-backup.json"
        const val KEY_LAST = "last_backup_at"
        const val KEY_ERROR = "last_error"
    }
}

/** Uploads the Drive backup in the background when there's a connection. */
class DriveBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val drive = applicationContext.appContainer.drive
        return when (val result = drive.backUp()) {
            is DriveResult.Done, is DriveResult.NeedsConsent -> Result.success()
            is DriveResult.Failed -> if (result.retryable && runAttemptCount < 8) Result.retry() else Result.success()
        }
    }

    companion object {
        private const val WORK_NAME = "drive-backup"

        /** A backup a little after data changes, so a burst of deliveries becomes one upload. */
        fun schedule(context: Context, delayMinutes: Long = 2) {
            val request = OneTimeWorkRequestBuilder<DriveBackupWorker>()
                .setInitialDelay(delayMinutes, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request)
        }

        fun cancel(context: Context) = WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)

        /** While someone is signed in, schedules a backup whenever stops or history change. Never returns. */
        suspend fun watch(context: Context, accounts: AccountStore, db: AppDatabase) {
            accounts.account.map { it != null }.distinctUntilChanged().collectLatest { signedIn ->
                if (!signedIn) return@collectLatest
                db.invalidationTracker.createFlow("stops", "delivery_history").drop(1).collect { schedule(context) }
            }
        }
    }
}
