package com.studylock.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDateTime
import java.time.LocalTime

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "studylock_prefs")

object AlertMode {
    const val STRONG_VIBRATE = "STRONG_VIBRATE"
    const val SOUND_ONLY = "SOUND_ONLY"
    const val SOUND_AND_VIBRATE = "SOUND_AND_VIBRATE"
    const val ALARM_CONTINUOUS = "ALARM_CONTINUOUS"

    val all = listOf(
        STRONG_VIBRATE to "强震动（静音）",
        SOUND_ONLY to "单独铃声",
        SOUND_AND_VIBRATE to "铃声 + 震动",
        ALARM_CONTINUOUS to "闹钟持续提醒"
    )

    fun usesSound(mode: String): Boolean = mode != STRONG_VIBRATE
}

@Serializable
data class SleepNightStat(
    val nightDate: String, // YYYY-MM-DD of the evening
    val blockedCount: Int = 0,
    val emergencyUnlockCount: Int = 0,
    val skippedEarly: Boolean = false
)

data class SleepLockSettings(
    val enabled: Boolean = false,
    val bedHour: Int = 23,
    val bedMinute: Int = 30,
    val wakeHour: Int = 7,
    val wakeMinute: Int = 0,
    val hardcoreMode: Boolean = true,
    val sleepWhitelistPackages: Set<String> = emptySet(),
    val tempUnlockUntilWallMs: Long = 0L,
    val skipTonightKey: String = ""
) {
    val bedTimeLabel: String get() = "%02d:%02d".format(bedHour, bedMinute)
    val wakeTimeLabel: String get() = "%02d:%02d".format(wakeHour, wakeMinute)

    fun isInSleepWindow(now: LocalDateTime = LocalDateTime.now()): Boolean {
        val current = now.toLocalTime()
        val bed = LocalTime.of(bedHour, bedMinute)
        val wake = LocalTime.of(wakeHour, wakeMinute)
        return if (bed.isAfter(wake)) {
            // Overnight window, e.g., 23:30 -> 07:00
            !current.isBefore(bed) || current.isBefore(wake)
        } else if (bed.isBefore(wake)) {
            // Same-day window, e.g., 00:30 -> 07:00
            !current.isBefore(bed) && current.isBefore(wake)
        } else {
            false
        }
    }

    fun currentNightKey(now: LocalDateTime = LocalDateTime.now()): String {
        val current = now.toLocalTime()
        val bed = LocalTime.of(bedHour, bedMinute)
        val wake = LocalTime.of(wakeHour, wakeMinute)
        return if (bed.isAfter(wake) && current.isBefore(wake)) {
            now.toLocalDate().minusDays(1).toString()
        } else {
            now.toLocalDate().toString()
        }
    }

    fun nextWakeDateTime(now: LocalDateTime = LocalDateTime.now()): LocalDateTime {
        val wake = LocalTime.of(wakeHour, wakeMinute)
        val todayWake = now.toLocalDate().atTime(wake)
        return if (todayWake.isAfter(now)) todayWake else todayWake.plusDays(1)
    }

    fun nextBedDateTime(now: LocalDateTime = LocalDateTime.now()): LocalDateTime {
        val bed = LocalTime.of(bedHour, bedMinute)
        val todayBed = now.toLocalDate().atTime(bed)
        return if (todayBed.isAfter(now)) todayBed else todayBed.plusDays(1)
    }
}

data class FocusSettings(
    val studyMinutes: Int = 45,
    val breakMinutes: Int = 10,
    val strictMode: Boolean = true,
    val strictPhrase: String = "确认放弃本轮专注",
    val whitelistedPackages: Set<String> = emptySet(),
    val alertMode: String = AlertMode.STRONG_VIBRATE,
    val customRingtonePath: String = "",
    val customRingtoneName: String = "",
    val sleepLock: SleepLockSettings = SleepLockSettings()
)

class AppPreferences(private val context: Context) {
    companion object {
        private val KEY_STUDY_MINUTES = intPreferencesKey("study_minutes")
        private val KEY_BREAK_MINUTES = intPreferencesKey("break_minutes")
        private val KEY_STRICT_MODE = booleanPreferencesKey("strict_mode")
        private val KEY_STRICT_PHRASE = stringPreferencesKey("strict_phrase")
        private val KEY_WHITELIST = stringSetPreferencesKey("whitelist_packages")
        private val KEY_ALERT_MODE = stringPreferencesKey("alert_mode")
        private val KEY_CUSTOM_RINGTONE_PATH = stringPreferencesKey("custom_ringtone_path")
        private val KEY_CUSTOM_RINGTONE_NAME = stringPreferencesKey("custom_ringtone_name")
        private val KEY_SEEDED = booleanPreferencesKey("seeded_default_plan_v1")

        // SleepLock keys
        private val KEY_SLEEP_ENABLED = booleanPreferencesKey("sleep_lock_enabled")
        private val KEY_SLEEP_BED_HOUR = intPreferencesKey("sleep_bed_hour")
        private val KEY_SLEEP_BED_MINUTE = intPreferencesKey("sleep_bed_minute")
        private val KEY_SLEEP_WAKE_HOUR = intPreferencesKey("sleep_wake_hour")
        private val KEY_SLEEP_WAKE_MINUTE = intPreferencesKey("sleep_wake_minute")
        private val KEY_SLEEP_HARDCORE = booleanPreferencesKey("sleep_hardcore_mode")
        private val KEY_SLEEP_WHITELIST = stringSetPreferencesKey("sleep_whitelist_packages")
        private val KEY_SLEEP_TEMP_UNLOCK_UNTIL = longPreferencesKey("sleep_temp_unlock_until")
        private val KEY_SLEEP_SKIP_TONIGHT_KEY = stringPreferencesKey("sleep_skip_tonight_key")
        private val KEY_SLEEP_STATS_JSON = stringPreferencesKey("sleep_stats_json")

        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    }

    val settingsFlow: Flow<FocusSettings> = context.dataStore.data.map { prefs ->
        FocusSettings(
            studyMinutes = prefs[KEY_STUDY_MINUTES] ?: 45,
            breakMinutes = prefs[KEY_BREAK_MINUTES] ?: 10,
            strictMode = prefs[KEY_STRICT_MODE] ?: true,
            strictPhrase = prefs[KEY_STRICT_PHRASE] ?: "确认放弃本轮专注",
            whitelistedPackages = prefs[KEY_WHITELIST] ?: emptySet(),
            alertMode = prefs[KEY_ALERT_MODE] ?: AlertMode.STRONG_VIBRATE,
            customRingtonePath = prefs[KEY_CUSTOM_RINGTONE_PATH] ?: "",
            customRingtoneName = prefs[KEY_CUSTOM_RINGTONE_NAME] ?: "",
            sleepLock = SleepLockSettings(
                enabled = prefs[KEY_SLEEP_ENABLED] ?: false,
                bedHour = prefs[KEY_SLEEP_BED_HOUR] ?: 23,
                bedMinute = prefs[KEY_SLEEP_BED_MINUTE] ?: 30,
                wakeHour = prefs[KEY_SLEEP_WAKE_HOUR] ?: 7,
                wakeMinute = prefs[KEY_SLEEP_WAKE_MINUTE] ?: 0,
                hardcoreMode = prefs[KEY_SLEEP_HARDCORE] ?: true,
                sleepWhitelistPackages = prefs[KEY_SLEEP_WHITELIST] ?: emptySet(),
                tempUnlockUntilWallMs = prefs[KEY_SLEEP_TEMP_UNLOCK_UNTIL] ?: 0L,
                skipTonightKey = prefs[KEY_SLEEP_SKIP_TONIGHT_KEY] ?: ""
            )
        )
    }

    val sleepStatsFlow: Flow<Map<String, SleepNightStat>> = context.dataStore.data.map { prefs ->
        val raw = prefs[KEY_SLEEP_STATS_JSON].orEmpty()
        if (raw.isBlank()) emptyMap()
        else runCatching { json.decodeFromString<Map<String, SleepNightStat>>(raw) }.getOrDefault(emptyMap())
    }

    suspend fun getSettings(): FocusSettings = settingsFlow.first()

    suspend fun getSleepStats(): Map<String, SleepNightStat> = sleepStatsFlow.first()

    suspend fun isSeeded(): Boolean = context.dataStore.data.map { it[KEY_SEEDED] ?: false }.first()

    suspend fun markSeeded() {
        context.dataStore.edit { it[KEY_SEEDED] = true }
    }

    suspend fun updateTimerDurations(studyMinutes: Int, breakMinutes: Int) {
        context.dataStore.edit {
            it[KEY_STUDY_MINUTES] = studyMinutes.coerceIn(1, 240)
            it[KEY_BREAK_MINUTES] = breakMinutes.coerceIn(1, 60)
        }
    }

    suspend fun updateStrictMode(enabled: Boolean) {
        context.dataStore.edit { it[KEY_STRICT_MODE] = enabled }
    }

    suspend fun updateAlertMode(mode: String) {
        context.dataStore.edit { it[KEY_ALERT_MODE] = mode }
    }

    suspend fun updateCustomRingtone(path: String, displayName: String) {
        context.dataStore.edit {
            it[KEY_CUSTOM_RINGTONE_PATH] = path
            it[KEY_CUSTOM_RINGTONE_NAME] = displayName
        }
    }

    suspend fun clearCustomRingtone() {
        context.dataStore.edit {
            it[KEY_CUSTOM_RINGTONE_PATH] = ""
            it[KEY_CUSTOM_RINGTONE_NAME] = ""
        }
    }

    suspend fun updateWhitelist(packages: Set<String>) {
        context.dataStore.edit { it[KEY_WHITELIST] = packages }
    }

    suspend fun toggleWhitelistPackage(packageName: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[KEY_WHITELIST]?.toMutableSet() ?: mutableSetOf()
            if (current.contains(packageName)) current.remove(packageName) else current.add(packageName)
            prefs[KEY_WHITELIST] = current
        }
    }

    // SleepLock mutators
    suspend fun updateSleepLockEnabled(enabled: Boolean) {
        context.dataStore.edit {
            it[KEY_SLEEP_ENABLED] = enabled
            if (!enabled) {
                it[KEY_SLEEP_TEMP_UNLOCK_UNTIL] = 0L
            }
        }
    }

    suspend fun updateSleepSchedule(bedHour: Int, bedMinute: Int, wakeHour: Int, wakeMinute: Int) {
        context.dataStore.edit {
            it[KEY_SLEEP_BED_HOUR] = bedHour.coerceIn(0, 23)
            it[KEY_SLEEP_BED_MINUTE] = bedMinute.coerceIn(0, 59)
            it[KEY_SLEEP_WAKE_HOUR] = wakeHour.coerceIn(0, 23)
            it[KEY_SLEEP_WAKE_MINUTE] = wakeMinute.coerceIn(0, 59)
        }
    }

    suspend fun updateSleepHardcoreMode(hardcore: Boolean) {
        context.dataStore.edit { it[KEY_SLEEP_HARDCORE] = hardcore }
    }

    suspend fun toggleSleepWhitelistPackage(packageName: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[KEY_SLEEP_WHITELIST]?.toMutableSet() ?: mutableSetOf()
            if (current.contains(packageName)) current.remove(packageName) else current.add(packageName)
            prefs[KEY_SLEEP_WHITELIST] = current
        }
    }

    suspend fun setSleepTempUnlockUntil(untilWallMs: Long) {
        context.dataStore.edit { it[KEY_SLEEP_TEMP_UNLOCK_UNTIL] = untilWallMs }
    }

    suspend fun setSkipTonightKey(nightKey: String) {
        context.dataStore.edit { it[KEY_SLEEP_SKIP_TONIGHT_KEY] = nightKey }
    }

    suspend fun recordSleepEvent(
        nightKey: String,
        addBlocked: Int = 0,
        addEmergencyUnlock: Int = 0,
        markSkippedEarly: Boolean = false
    ) {
        context.dataStore.edit { prefs ->
            val raw = prefs[KEY_SLEEP_STATS_JSON].orEmpty()
            val map = if (raw.isBlank()) mutableMapOf()
            else runCatching {
                json.decodeFromString<Map<String, SleepNightStat>>(raw).toMutableMap()
            }.getOrDefault(mutableMapOf())

            val existing = map[nightKey] ?: SleepNightStat(nightDate = nightKey)
            map[nightKey] = existing.copy(
                blockedCount = existing.blockedCount + addBlocked,
                emergencyUnlockCount = existing.emergencyUnlockCount + addEmergencyUnlock,
                skippedEarly = existing.skippedEarly || markSkippedEarly
            )
            // Keep latest 60 nights
            val trimmed = map.entries.sortedByDescending { it.key }.take(60).associate { it.key to it.value }
            prefs[KEY_SLEEP_STATS_JSON] = json.encodeToString(trimmed)
        }
    }
}
