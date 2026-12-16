package com.bloomcode.ide.data

import android.content.Context
import androidx.work.*
import com.bloomcode.ide.BloomApp
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

/**
 * Automatic Google Drive backup. Scheduled with a delay and REPLACE, so a burst of changes (or many app pauses) only
 * produces one upload. Needs the user to have signed in and granted Drive access once; never includes secrets.
 */
class BackupWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val c = (applicationContext as BloomApp).container
        if (!GoogleSync.available || !c.backupPrefs.autoGoogle || c.profiles.active.googleEmail.isEmpty()) return Result.success()
        return try {
            val auth = GoogleSync.authorize(applicationContext)
            if (auth !is DriveAuth.Token) { c.backupPrefs.lastError = "Google needs you to approve Drive access again. Open Profile and tap Back up now."; return Result.success() }
            val out = ByteArrayOutputStream()
            BackupManager(applicationContext, c).write(out, null)
            val r = GoogleSync.upload(auth.value, out.toByteArray())
            c.backupPrefs.lastGoogle = System.currentTimeMillis(); c.backupPrefs.lastError = ""
            Result.success()
        } catch (e: GoogleException) { c.backupPrefs.lastError = e.message ?: "Backup failed"; Result.success() }
        catch (e: java.io.IOException) { Result.retry() }
        catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { c.backupPrefs.lastError = "Backup failed: ${e.javaClass.simpleName}"; Result.success() }
    }

    companion object {
        fun schedule(ctx: Context, delayMinutes: Long = 2) {
            val req = OneTimeWorkRequestBuilder<BackupWorker>().setInitialDelay(delayMinutes, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
            WorkManager.getInstance(ctx.applicationContext).enqueueUniqueWork("google_backup", ExistingWorkPolicy.REPLACE, req)
        }
    }
}

/** Backup bookkeeping, per device (not part of the backup itself). */
class BackupPrefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("bloomcode_backup", Context.MODE_PRIVATE)
    var autoGoogle: Boolean get() = sp.getBoolean("auto_google", true); set(v) { sp.edit().putBoolean("auto_google", v).apply() }
    var lastGoogle: Long get() = sp.getLong("last_google", 0L); set(v) { sp.edit().putLong("last_google", v).apply() }
    var lastLocal: Long get() = sp.getLong("last_local", 0L); set(v) { sp.edit().putLong("last_local", v).apply() }
    var lastError: String get() = sp.getString("last_error", "") ?: ""; set(v) { sp.edit().putString("last_error", v).apply() }
    var welcomeDone: Boolean get() = sp.getBoolean("welcome_done", false); set(v) { sp.edit().putBoolean("welcome_done", v).apply() }
    var tutorialDone: Boolean get() = sp.getBoolean("tutorial_done", false); set(v) { sp.edit().putBoolean("tutorial_done", v).apply() }
}
