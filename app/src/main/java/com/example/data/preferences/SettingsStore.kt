package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "wasfati_settings")

data class AppSettings(
    val geminiApiKey: String = "",
    val geminiModel: String = DEFAULT_GEMINI_MODEL,
    val periodicUpdateEnabled: Boolean = true,
    val lastUpdateCheckMillis: Long = 0L,
    val latestKnownTag: String = "",
    val notifiedTag: String = "",
    val notificationPermissionAsked: Boolean = false
) {
    companion object {
        const val DEFAULT_GEMINI_MODEL = "gemini-2.5-flash"
        const val FALLBACK_GEMINI_MODEL = "gemini-2.5-flash-lite"
    }
}

class SettingsStore(private val context: Context) {

    private object Keys {
        val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
        val GEMINI_MODEL = stringPreferencesKey("gemini_model")
        val PERIODIC_UPDATE = booleanPreferencesKey("periodic_update_enabled")
        val LAST_UPDATE_CHECK = longPreferencesKey("last_update_check_millis")
        val LATEST_KNOWN_TAG = stringPreferencesKey("latest_known_tag")
        val NOTIFIED_TAG = stringPreferencesKey("notified_update_tag")
        val NOTIFICATION_PERMISSION_ASKED = booleanPreferencesKey("notification_permission_asked")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            geminiApiKey = prefs[Keys.GEMINI_API_KEY] ?: "",
            geminiModel = prefs[Keys.GEMINI_MODEL]?.ifBlank { AppSettings.DEFAULT_GEMINI_MODEL }
                ?: AppSettings.DEFAULT_GEMINI_MODEL,
            periodicUpdateEnabled = prefs[Keys.PERIODIC_UPDATE] ?: true,
            lastUpdateCheckMillis = prefs[Keys.LAST_UPDATE_CHECK] ?: 0L,
            latestKnownTag = prefs[Keys.LATEST_KNOWN_TAG] ?: "",
            notifiedTag = prefs[Keys.NOTIFIED_TAG] ?: "",
            notificationPermissionAsked = prefs[Keys.NOTIFICATION_PERMISSION_ASKED] ?: false
        )
    }

    suspend fun getSnapshot(): AppSettings = settingsFlow.first()

    suspend fun saveGeminiConfig(apiKey: String, model: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.GEMINI_API_KEY] = apiKey.trim()
            prefs[Keys.GEMINI_MODEL] = model.trim().ifBlank { AppSettings.DEFAULT_GEMINI_MODEL }
        }
    }

    suspend fun setPeriodicUpdateEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs -> prefs[Keys.PERIODIC_UPDATE] = enabled }
    }

    /** Records a completed check; pass an empty [latestTag] when already up to date. */
    suspend fun recordUpdateCheck(latestTag: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LAST_UPDATE_CHECK] = System.currentTimeMillis()
            prefs[Keys.LATEST_KNOWN_TAG] = latestTag
        }
    }

    suspend fun recordNotifiedTag(tag: String) {
        context.dataStore.edit { prefs -> prefs[Keys.NOTIFIED_TAG] = tag }
    }

    suspend fun markNotificationPermissionAsked() {
        context.dataStore.edit { prefs -> prefs[Keys.NOTIFICATION_PERMISSION_ASKED] = true }
    }
}
