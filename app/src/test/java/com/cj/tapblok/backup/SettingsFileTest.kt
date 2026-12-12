package com.cj.tapblok.backup

import com.cj.tapblok.AppSettings
import com.cj.tapblok.SessionState
import com.cj.tapblok.database.AppGroup
import com.cj.tapblok.database.BlockedApp
import com.cj.tapblok.database.TagUnlockMode
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsFileTest {

    private val fullSettings: Map<String, Any> = mapOf(
        AppSettings.KEY_DEFAULT_SESSION_MINUTES to 25,
        AppSettings.KEY_DEFAULT_DAILY_MINUTES to 90,
        AppSettings.KEY_DEFAULT_RESET_MINUTES to 120,
        AppSettings.KEY_DEFAULT_TAG_UNLOCK_MODE to "GRACE_WINDOW",
        AppSettings.KEY_DEFAULT_GRACE_MINUTES to 7,
        AppSettings.KEY_DAILY_RESET_MINUTES to 240,
        AppSettings.KEY_STRICT_MODE to true,
        AppSettings.KEY_GEOFENCE_ENABLED to true,
        AppSettings.KEY_HOME_LAT to "45.5231",
        AppSettings.KEY_HOME_LON to "-122.6765",
        AppSettings.KEY_HOME_RADIUS_M to 300,
        AppSettings.KEY_HOME_RADIUS_UNIT to "ft",
        AppSettings.KEY_HOME_RADIUS_FEET to 984,
        AppSettings.KEY_OVERRIDE_ENABLED to false,
        AppSettings.KEY_OVERRIDE_SECONDS to 900,
        AppSettings.KEY_BREAKS_ALLOWED to 0,
        AppSettings.KEY_SCHEDULE_ENABLED to true,
        AppSettings.KEY_SCHEDULE_START_MINUTES to 1320,
        AppSettings.KEY_SCHEDULE_STOP_ENABLED to true,
        AppSettings.KEY_SCHEDULE_STOP_MINUTES to 420,
        AppSettings.KEY_SCHEDULE_DAYS to 0b0011111,
        AppSettings.KEY_USAGE_NOTICE_ENABLED to true,
        AppSettings.KEY_USAGE_NOTICE_INTERVAL_MIN to 0,
        AppSettings.KEY_USAGE_NOTICE_DAILY to true,
        AppSettings.KEY_EXTERNAL_AUTOMATION to true,
        AppSettings.KEY_QR_TOKEN to "TAPBLOK:00112233445566778899aabbccddeeff"
    )

    private val groups = listOf(
        AppGroup(groupId = "g-1", name = "Short video", sessionMinutes = 25, resetMinutes = 90),
        AppGroup(groupId = "g-2", name = "News")
    )

    private val apps = listOf(
        BlockedApp(packageName = "com.youtube", groupId = "g-1"),
        BlockedApp(packageName = "com.instagram", groupId = "g-1"),
        BlockedApp(
            packageName = "com.reddit",
            sessionMinutes = 10,
            dailyMinutes = 0,
            resetMinutes = 60,
            tagUnlockMode = TagUnlockMode.GRACE_WINDOW,
            graceMinutes = 3
        ),
        BlockedApp(packageName = "com.plain")
    )

    private val snapshot = SettingsSnapshot(
        exportedAtMs = 1_797_000_000_000L,
        appVersionCode = 9,
        settings = fullSettings,
        groups = groups,
        apps = apps
    )

    private fun decodeOk(text: String): SettingsSnapshot {
        val result = SettingsFile.decode(text)
        assertTrue("expected Ok but got $result", result is DecodeResult.Ok)
        return (result as DecodeResult.Ok).snapshot
    }

    private fun refusal(text: String): String {
        val result = SettingsFile.decode(text)
        assertTrue("expected Refused but got $result", result is DecodeResult.Refused)
        return (result as DecodeResult.Refused).message
    }

    private fun edited(change: JSONObject.() -> Unit): String =
        JSONObject(SettingsFile.encode(snapshot)).apply(change).toString()

    @Test
    fun `export then import gives back identical apps groups limits and settings`() {
        assertEquals(snapshot, decodeOk(SettingsFile.encode(snapshot)))
    }

    @Test
    fun `every setting on the Settings screen travels`() {
        // If a new AppSettings key is added without adding it here and to SettingsFile.KEYS,
        // it would silently stay behind on the old phone.
        assertEquals(fullSettings.keys, SettingsFile.KEYS.keys)
        assertEquals(fullSettings, decodeOk(SettingsFile.encode(snapshot)).settings)
    }

    @Test
    fun `session state is never exported even if it is in the prefs map`() {
        val polluted = fullSettings + mapOf(
            SessionState.KEY_MONITORING_ACTIVE to true,
            SessionState.KEY_BREAKS_REMAINING to 2,
            SessionState.KEY_BLOCKED_APP_ATTEMPTS to 14,
            "last_event_timestamp" to 123L
        )
        val text = SettingsFile.encode(snapshot.copy(settings = SettingsFile.pickSettings(polluted)))

        assertFalse(text.contains(SessionState.KEY_MONITORING_ACTIVE))
        assertFalse(text.contains(SessionState.KEY_BREAKS_REMAINING))
        assertFalse(text.contains(SessionState.KEY_BLOCKED_APP_ATTEMPTS))
        assertFalse(text.contains("last_event_timestamp"))
    }

    @Test
    fun `session state smuggled into a file is ignored on import`() {
        val text = edited {
            getJSONObject("settings").put(SessionState.KEY_MONITORING_ACTIVE, true)
        }
        assertFalse(decodeOk(text).settings.containsKey(SessionState.KEY_MONITORING_ACTIVE))
    }

    @Test
    fun `a setting that was never changed is absent, not written as a default`() {
        val sparse = snapshot.copy(settings = mapOf(AppSettings.KEY_STRICT_MODE to true))
        assertEquals(mapOf<String, Any>(AppSettings.KEY_STRICT_MODE to true), decodeOk(SettingsFile.encode(sparse)).settings)
    }

    @Test
    fun `inherited rules stay inherited`() {
        val plain = decodeOk(SettingsFile.encode(snapshot)).apps.single { it.packageName == "com.plain" }
        assertEquals(BlockedApp(packageName = "com.plain"), plain)
    }

    @Test
    fun `an empty setup round-trips`() {
        val empty = snapshot.copy(settings = emptyMap(), groups = emptyList(), apps = emptyList())
        assertEquals(empty, decodeOk(SettingsFile.encode(empty)))
    }

    @Test
    fun `a file from a newer app version is refused`() {
        val message = refusal(edited { put("formatVersion", SettingsFile.FORMAT_VERSION + 1) })
        assertEquals(SettingsFile.TOO_NEW, message)
    }

    @Test
    fun `something that is not a settings file is refused`() {
        assertEquals(SettingsFile.NOT_OURS, refusal("hello"))
        assertEquals(SettingsFile.NOT_OURS, refusal(""))
        assertEquals(SettingsFile.NOT_OURS, refusal("{\"name\": \"some other json\"}"))
        assertEquals(SettingsFile.NOT_OURS, refusal("[1, 2, 3]"))
    }

    @Test
    fun `a truncated file is refused`() {
        val text = SettingsFile.encode(snapshot)
        assertEquals(SettingsFile.NOT_OURS, refusal(text.substring(0, text.length / 2)))
    }

    @Test
    fun `a file with a missing section is refused as damaged`() {
        assertTrue(refusal(edited { remove("apps") }).contains("damaged"))
        assertTrue(refusal(edited { remove("groups") }).contains("damaged"))
        assertTrue(refusal(edited { remove("settings") }).contains("damaged"))
    }

    @Test
    fun `a setting of the wrong type is refused`() {
        val message = refusal(edited { getJSONObject("settings").put(AppSettings.KEY_DEFAULT_SESSION_MINUTES, "lots") })
        assertTrue(message.contains("damaged"))
    }

    @Test
    fun `a negative limit is refused`() {
        assertTrue(refusal(edited { getJSONObject("settings").put(AppSettings.KEY_DEFAULT_DAILY_MINUTES, -1) }).contains("damaged"))
        assertTrue(refusal(edited { getJSONArray("apps").getJSONObject(2).put("sessionMinutes", -5) }).contains("damaged"))
    }

    @Test
    fun `an unknown tag mode is refused`() {
        assertTrue(refusal(edited { getJSONArray("apps").getJSONObject(2).put("tagUnlockMode", "FREE_FOR_ALL") }).contains("damaged"))
        assertTrue(refusal(edited { getJSONObject("settings").put(AppSettings.KEY_DEFAULT_TAG_UNLOCK_MODE, "NOPE") }).contains("damaged"))
    }

    @Test
    fun `an app pointing at a group that is not in the file is refused`() {
        val message = refusal(edited { getJSONArray("apps").getJSONObject(0).put("groupId", "g-missing") })
        assertTrue(message.contains("damaged"))
    }

    @Test
    fun `a duplicated app or group is refused`() {
        assertTrue(refusal(edited { getJSONArray("apps").put(JSONObject().put("packageName", "com.youtube")) }).contains("damaged"))
        assertTrue(refusal(edited { getJSONArray("groups").put(JSONObject().put("groupId", "g-1").put("name", "Again")) }).contains("damaged"))
    }

    @Test
    fun `an impossible home location or time of day is refused`() {
        assertTrue(refusal(edited { getJSONObject("settings").put(AppSettings.KEY_HOME_LAT, "123.0") }).contains("damaged"))
        assertTrue(refusal(edited { getJSONObject("settings").put(AppSettings.KEY_SCHEDULE_START_MINUTES, 1440) }).contains("damaged"))
    }

    @Test
    fun `every refusal says nothing was changed`() {
        listOf(
            refusal("hello"),
            refusal(edited { put("formatVersion", 99) }),
            refusal(edited { remove("apps") })
        ).forEach { assertTrue(it, it.endsWith("Nothing was changed.")) }
    }

    @Test
    fun `file name carries the export date`() {
        assertTrue(SettingsFile.fileName(1_797_000_000_000L).matches(Regex("tapblokplus-settings-\\d{4}-\\d{2}-\\d{2}\\.json")))
    }

    @Test
    fun `description counts apps and groups`() {
        assertTrue(SettingsFile.describe(snapshot).startsWith("4 apps, 2 groups, exported "))
        val one = snapshot.copy(apps = apps.take(1).map { it.copy(groupId = null) }, groups = groups.take(1), exportedAtMs = 0)
        assertEquals("1 app, 1 group", SettingsFile.describe(one))
    }
}
