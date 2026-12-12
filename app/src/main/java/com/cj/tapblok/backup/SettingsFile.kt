package com.cj.tapblok.backup

import com.cj.tapblok.database.AppGroup
import com.cj.tapblok.database.BlockedApp
import com.cj.tapblok.database.TagUnlockMode
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class SettingType { BOOL, INT, STRING }

/**
 * Everything the user configured, and nothing about what they have used.
 *
 * Usage counters, cooldowns and the running session are deliberately absent: a settings
 * file that could carry them would be a way to hand yourself a fresh budget.
 */
data class SettingsSnapshot(
    val exportedAtMs: Long,
    val appVersionCode: Int,
    /** Key → Boolean, Int or String, exactly as stored in `app_prefs`. */
    val settings: Map<String, Any>,
    val groups: List<AppGroup>,
    val apps: List<BlockedApp>
)

sealed interface DecodeResult {
    data class Ok(val snapshot: SettingsSnapshot) : DecodeResult

    /** [message] is written for the user and shown as-is. */
    data class Refused(val message: String) : DecodeResult
}

/**
 * Reads and writes the export file. No Android classes, so the whole format is unit-tested
 * on the JVM.
 */
object SettingsFile {
    const val FORMAT_VERSION = 1
    private const val MAGIC = "tapblokplus-settings"

    const val NOT_OURS = "This is not a TapBlokPlus settings file. Nothing was changed."
    const val TOO_NEW = "This file was made by a newer version of TapBlokPlus. " +
        "Update TapBlokPlus on this phone, then import it again. Nothing was changed."

    private fun damaged(why: String) =
        DecodeResult.Refused("This settings file is damaged ($why). Nothing was changed.")

    /**
     * The settings that travel. A key not listed here is never exported and never imported —
     * which is what keeps session state out even if it were ever written to `app_prefs` again.
     * String values match `AppSettings.KEY_*`; a test pins the two together.
     */
    val KEYS: Map<String, SettingType> = linkedMapOf(
        "default_session_minutes" to SettingType.INT,
        "default_daily_minutes" to SettingType.INT,
        "default_reset_minutes" to SettingType.INT,
        "default_tag_unlock_mode" to SettingType.STRING,
        "default_grace_minutes" to SettingType.INT,
        "daily_reset_minutes" to SettingType.INT,
        "strict_mode_enabled" to SettingType.BOOL,
        "geofence_enabled" to SettingType.BOOL,
        "home_lat" to SettingType.STRING,
        "home_lon" to SettingType.STRING,
        "home_radius_metres" to SettingType.INT,
        "home_radius_unit" to SettingType.STRING,
        "home_radius_feet" to SettingType.INT,
        "override_enabled" to SettingType.BOOL,
        "override_seconds" to SettingType.INT,
        "breaks_allowed" to SettingType.INT,
        "schedule_enabled" to SettingType.BOOL,
        "schedule_start_minutes" to SettingType.INT,
        "schedule_stop_enabled" to SettingType.BOOL,
        "schedule_stop_minutes" to SettingType.INT,
        "schedule_days" to SettingType.INT,
        "usage_notice_enabled" to SettingType.BOOL,
        "usage_notice_interval_minutes" to SettingType.INT,
        "usage_notice_show_daily" to SettingType.BOOL,
        "external_automation_enabled" to SettingType.BOOL,
        "qr_token" to SettingType.STRING
    )

    private val MINUTE_OF_DAY_KEYS = setOf("daily_reset_minutes", "schedule_start_minutes", "schedule_stop_minutes")

    /** Narrows a raw `SharedPreferences.getAll()` map to the settings that travel. */
    fun pickSettings(all: Map<String, *>): Map<String, Any> {
        val picked = linkedMapOf<String, Any>()
        for ((key, type) in KEYS) {
            val value = all[key] ?: continue
            val matches = when (type) {
                SettingType.BOOL -> value is Boolean
                SettingType.INT -> value is Int
                SettingType.STRING -> value is String
            }
            if (matches) picked[key] = value
        }
        return picked
    }

    fun encode(snapshot: SettingsSnapshot): String {
        val settings = JSONObject()
        for ((key, value) in pickSettings(snapshot.settings)) settings.put(key, value)

        val groups = JSONArray()
        for (g in snapshot.groups) {
            groups.put(JSONObject().apply {
                put("groupId", g.groupId)
                put("name", g.name)
                putRules(g.sessionMinutes, g.dailyMinutes, g.resetMinutes, g.tagUnlockMode, g.graceMinutes)
            })
        }

        val apps = JSONArray()
        for (a in snapshot.apps) {
            apps.put(JSONObject().apply {
                put("packageName", a.packageName)
                a.groupId?.let { put("groupId", it) }
                putRules(a.sessionMinutes, a.dailyMinutes, a.resetMinutes, a.tagUnlockMode, a.graceMinutes)
            })
        }

        return JSONObject().apply {
            put("file", MAGIC)
            put("formatVersion", FORMAT_VERSION)
            put("exportedAt", snapshot.exportedAtMs)
            put("appVersionCode", snapshot.appVersionCode)
            put("settings", settings)
            put("groups", groups)
            put("apps", apps)
        }.toString(2)
    }

    /** A null rule means "inherit", so it is simply left out of the file. */
    private fun JSONObject.putRules(
        session: Int?, daily: Int?, reset: Int?, mode: TagUnlockMode?, grace: Int?
    ) {
        session?.let { put("sessionMinutes", it) }
        daily?.let { put("dailyMinutes", it) }
        reset?.let { put("resetMinutes", it) }
        mode?.let { put("tagUnlockMode", it.name) }
        grace?.let { put("graceMinutes", it) }
    }

    /**
     * Validates the whole file before returning anything, so a caller that gets [DecodeResult.Ok]
     * can apply it without a half-way failure.
     */
    fun decode(text: String): DecodeResult {
        val root = try {
            JSONObject(text)
        } catch (e: JSONException) {
            return DecodeResult.Refused(NOT_OURS)
        }
        if (root.opt("file") != MAGIC) return DecodeResult.Refused(NOT_OURS)

        val version = root.opt("formatVersion") as? Int ?: return damaged("no format version")
        if (version > FORMAT_VERSION) return DecodeResult.Refused(TOO_NEW)
        if (version < 1) return damaged("bad format version")

        val settingsJson = root.optJSONObject("settings") ?: return damaged("no settings")
        val groupsJson = root.optJSONArray("groups") ?: return damaged("no groups list")
        val appsJson = root.optJSONArray("apps") ?: return damaged("no apps list")

        return try {
            val settings = readSettings(settingsJson)
            val groups = (0 until groupsJson.length()).map { readGroup(groupsJson.getJSONObject(it)) }
            val groupIds = groups.map { it.groupId }.toSet()
            if (groupIds.size != groups.size) throw Bad("a group is listed twice")

            val apps = (0 until appsJson.length()).map { readApp(appsJson.getJSONObject(it)) }
            if (apps.map { it.packageName }.toSet().size != apps.size) throw Bad("an app is listed twice")
            apps.firstOrNull { it.groupId != null && it.groupId !in groupIds }?.let {
                throw Bad("${it.packageName} points at a group that is not in the file")
            }

            DecodeResult.Ok(
                SettingsSnapshot(
                    exportedAtMs = (root.opt("exportedAt") as? Number)?.toLong() ?: 0L,
                    appVersionCode = root.opt("appVersionCode") as? Int ?: 0,
                    settings = settings,
                    groups = groups,
                    apps = apps
                )
            )
        } catch (e: Bad) {
            damaged(e.message ?: "unreadable")
        } catch (e: JSONException) {
            damaged("unreadable entry")
        }
    }

    private class Bad(message: String) : Exception(message)

    private fun readSettings(json: JSONObject): Map<String, Any> {
        val out = linkedMapOf<String, Any>()
        for ((key, type) in KEYS) {
            if (!json.has(key) || json.isNull(key)) continue
            val value = json.get(key)
            when (type) {
                SettingType.BOOL -> if (value !is Boolean) throw Bad("$key is not on/off")
                SettingType.INT -> {
                    if (value !is Int || value < 0) throw Bad("$key is not a whole number")
                    if (key in MINUTE_OF_DAY_KEYS && value >= 24 * 60) throw Bad("$key is not a time of day")
                    if (key == "schedule_days" && value > 0b1111111) throw Bad("$key is not a set of weekdays")
                }
                SettingType.STRING -> {
                    if (value !is String) throw Bad("$key is not text")
                    when (key) {
                        "default_tag_unlock_mode" -> readMode(value)
                        "home_radius_unit" -> if (value != "m" && value != "ft") throw Bad("$key is not metres or feet")
                        "home_lat" -> if (value.toDoubleOrNull()?.let { it in -90.0..90.0 } != true) throw Bad("$key is not a latitude")
                        "home_lon" -> if (value.toDoubleOrNull()?.let { it in -180.0..180.0 } != true) throw Bad("$key is not a longitude")
                    }
                }
            }
            out[key] = value
        }
        return out
    }

    private fun readGroup(json: JSONObject) = AppGroup(
        groupId = json.text("groupId"),
        name = json.text("name"),
        sessionMinutes = json.minutes("sessionMinutes"),
        dailyMinutes = json.minutes("dailyMinutes"),
        resetMinutes = json.minutes("resetMinutes"),
        tagUnlockMode = json.mode(),
        graceMinutes = json.minutes("graceMinutes")
    )

    private fun readApp(json: JSONObject) = BlockedApp(
        packageName = json.text("packageName"),
        groupId = if (json.has("groupId") && !json.isNull("groupId")) json.text("groupId") else null,
        sessionMinutes = json.minutes("sessionMinutes"),
        dailyMinutes = json.minutes("dailyMinutes"),
        resetMinutes = json.minutes("resetMinutes"),
        tagUnlockMode = json.mode(),
        graceMinutes = json.minutes("graceMinutes")
    )

    private fun JSONObject.text(key: String): String {
        val value = opt(key) as? String
        if (value.isNullOrBlank()) throw Bad("an entry has no $key")
        return value
    }

    private fun JSONObject.minutes(key: String): Int? {
        if (!has(key) || isNull(key)) return null
        val value = get(key)
        if (value !is Int || value < 0) throw Bad("$key is not a whole number")
        return value
    }

    private fun JSONObject.mode(): TagUnlockMode? {
        if (!has("tagUnlockMode") || isNull("tagUnlockMode")) return null
        return readMode(get("tagUnlockMode") as? String ?: throw Bad("tagUnlockMode is not text"))
    }

    private fun readMode(name: String): TagUnlockMode =
        TagUnlockMode.entries.firstOrNull { it.name == name } ?: throw Bad("unknown tag mode $name")

    /** "tapblokplus-settings-2026-12-11.json" */
    fun fileName(nowMs: Long): String =
        "tapblokplus-settings-" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs)) + ".json"

    /** "12 apps, 2 groups, exported 11 Dec 2026" — what the import confirmation shows. */
    fun describe(snapshot: SettingsSnapshot): String {
        val apps = snapshot.apps.size.let { if (it == 1) "1 app" else "$it apps" }
        val groups = snapshot.groups.size.let { if (it == 1) "1 group" else "$it groups" }
        val date = if (snapshot.exportedAtMs > 0) {
            ", exported " + SimpleDateFormat("d MMM yyyy", Locale.US).format(Date(snapshot.exportedAtMs))
        } else ""
        return "$apps, $groups$date"
    }
}
