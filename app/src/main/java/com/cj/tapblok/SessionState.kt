package com.cj.tapblok

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * The state of the session that is running right now: whether one is in force, how many
 * breaks are left, how many times a blocked app was opened.
 *
 * It lives in its own file so that `app_prefs` holds nothing but the user's configuration.
 * `app_prefs` is backed up and copied to a new phone; this file is listed in neither
 * `data_extraction_rules.xml` nor `backup_rules.xml`, so a session running on the old phone
 * never arrives on the new one as "a session is active" with no service behind it.
 */
object SessionState {
    const val PREFS_NAME = "session_state"

    const val KEY_MONITORING_ACTIVE = "monitoring_active"
    const val KEY_BREAKS_REMAINING = "breaks_remaining"
    const val KEY_BLOCKED_APP_ATTEMPTS = "blocked_app_attempts"

    private val LEGACY_KEYS = listOf(KEY_MONITORING_ACTIVE, KEY_BREAKS_REMAINING, KEY_BLOCKED_APP_ATTEMPTS)

    @Volatile
    private var migrated = false

    fun prefs(context: Context): SharedPreferences {
        val state = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!migrated) migrateFromAppPrefs(context, state)
        return state
    }

    fun isMonitoringActive(context: Context): Boolean =
        prefs(context).getBoolean(KEY_MONITORING_ACTIVE, false)

    /**
     * Builds up to versionCode 8 kept these keys in `app_prefs`. Move them once, so an
     * update in the middle of a session keeps that session, then delete the originals so
     * they can never ride along in a backup.
     */
    @Synchronized
    private fun migrateFromAppPrefs(context: Context, state: SharedPreferences) {
        if (migrated) return
        val legacy = AppSettings.prefs(context)
        if (LEGACY_KEYS.any { legacy.contains(it) }) {
            // commit, not apply: the copy must be on disk before the originals are removed
            state.edit(commit = true) {
                if (legacy.contains(KEY_MONITORING_ACTIVE) && !state.contains(KEY_MONITORING_ACTIVE)) {
                    putBoolean(KEY_MONITORING_ACTIVE, legacy.getBoolean(KEY_MONITORING_ACTIVE, false))
                }
                if (legacy.contains(KEY_BREAKS_REMAINING) && !state.contains(KEY_BREAKS_REMAINING)) {
                    putInt(KEY_BREAKS_REMAINING, legacy.getInt(KEY_BREAKS_REMAINING, 0))
                }
                if (legacy.contains(KEY_BLOCKED_APP_ATTEMPTS) && !state.contains(KEY_BLOCKED_APP_ATTEMPTS)) {
                    putInt(KEY_BLOCKED_APP_ATTEMPTS, legacy.getInt(KEY_BLOCKED_APP_ATTEMPTS, 0))
                }
            }
            legacy.edit(commit = true) { LEGACY_KEYS.forEach { remove(it) } }
        }
        migrated = true
    }
}
