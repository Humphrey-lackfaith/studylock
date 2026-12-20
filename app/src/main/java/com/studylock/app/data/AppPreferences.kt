package com.studylock.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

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

data class FocusSettings(
    val studyMinutes: Int = 45,
    val breakMinutes: Int = 10,
    val strictMode: Boolean = true,
    val strictPhrase: String = "确认放弃本轮专注",
    val whitelistedPackages: Set<String> = emptySet(),
    val alertMode: String = AlertMode.STRONG_VIBRATE,
    val customRingtonePath: String = "",
    val customRingtoneName: String = ""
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
            customRingtoneName = prefs[KEY_CUSTOM_RINGTONE_NAME] ?: ""
        )
    }

    suspend fun getSettings(): FocusSettings = settingsFlow.first()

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
            if (current.contains(packageName)) {
                current.remove(packageName)
            } else {
                current.add(packageName)
            }
            prefs[KEY_WHITELIST] = current
        }
    }
}
