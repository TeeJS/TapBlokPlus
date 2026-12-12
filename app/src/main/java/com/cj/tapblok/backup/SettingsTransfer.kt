package com.cj.tapblok.backup

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import androidx.room.withTransaction
import com.cj.tapblok.AppMonitoringService
import com.cj.tapblok.AppSettings
import com.cj.tapblok.BuildConfig
import com.cj.tapblok.ScheduleManager
import com.cj.tapblok.SessionState
import com.cj.tapblok.database.AppDatabase
import com.cj.tapblok.isServiceRunning
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The Android half of export/import: where the snapshot comes from and where it goes. */
object SettingsTransfer {

    /** Far larger than any real export; stops a mistaken pick of a huge file being read whole. */
    private const val MAX_FILE_BYTES = 2 * 1024 * 1024

    /**
     * Import is locked exactly when the rules editor is locked. Otherwise "import a file with
     * looser limits" would be a way around a running session.
     */
    fun isSessionActive(context: Context): Boolean =
        isServiceRunning(context, AppMonitoringService::class.java) ||
            SessionState.isMonitoringActive(context)

    suspend fun snapshot(context: Context): SettingsSnapshot = withContext(Dispatchers.IO) {
        val db = AppDatabase.getDatabase(context)
        SettingsSnapshot(
            exportedAtMs = System.currentTimeMillis(),
            appVersionCode = BuildConfig.VERSION_CODE,
            settings = SettingsFile.pickSettings(AppSettings.prefs(context).all),
            groups = db.appGroupDao().getAll(),
            apps = db.blockedAppDao().getAllBlockedAppsList()
        )
    }

    /** @return false when the file could not be written. */
    suspend fun exportTo(context: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            val text = SettingsFile.encode(snapshot(context))
            // "wt" truncates: picking an existing, longer file must not leave its tail behind
            val stream = context.contentResolver.openOutputStream(uri, "wt") ?: return@withContext false
            stream.use { it.write(text.toByteArray(Charsets.UTF_8)) }
            true
        } catch (e: Exception) {
            false
        }
    }

    suspend fun readFrom(context: Context, uri: Uri): DecodeResult = withContext(Dispatchers.IO) {
        try {
            val stream = context.contentResolver.openInputStream(uri)
                ?: return@withContext DecodeResult.Refused("That file could not be opened. Nothing was changed.")
            val bytes = stream.use { input ->
                val buffer = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                while (true) {
                    val n = input.read(chunk)
                    if (n < 0) break
                    buffer.write(chunk, 0, n)
                    if (buffer.size() > MAX_FILE_BYTES) {
                        return@withContext DecodeResult.Refused(SettingsFile.NOT_OURS)
                    }
                }
                buffer.toByteArray()
            }
            SettingsFile.decode(String(bytes, Charsets.UTF_8))
        } catch (e: Exception) {
            DecodeResult.Refused("That file could not be read. Nothing was changed.")
        }
    }

    /**
     * Replaces the blocked apps, groups, limits and settings with the snapshot's.
     *
     * The `usage` table is not touched: time already used today, and any cooldown in
     * progress, stay exactly as they were. An app or group that keeps its id keeps its
     * counters.
     *
     * @return false, having changed nothing, when a session is active.
     */
    suspend fun apply(context: Context, snapshot: SettingsSnapshot): Boolean = withContext(Dispatchers.IO) {
        if (isSessionActive(context)) return@withContext false

        val db = AppDatabase.getDatabase(context)
        db.withTransaction {
            db.blockedAppDao().deleteAll()
            db.appGroupDao().deleteAll()
            snapshot.groups.forEach { db.appGroupDao().upsert(it) }
            db.blockedAppDao().insertAll(snapshot.apps)
        }

        // Every travelling key is removed first, so a setting absent from the file falls back
        // to its default rather than keeping this phone's old value: the result equals the file.
        AppSettings.prefs(context).edit(commit = true) {
            SettingsFile.KEYS.keys.forEach { remove(it) }
            for ((key, value) in SettingsFile.pickSettings(snapshot.settings)) {
                when (value) {
                    is Boolean -> putBoolean(key, value)
                    is Int -> putInt(key, value)
                    is String -> putString(key, value)
                }
            }
        }

        // Alarms follow the imported schedule. Not startIfInWindow: on a new phone the
        // permissions a session needs may not be granted yet; the next start alarm handles it.
        ScheduleManager.reschedule(context)
        true
    }
}
