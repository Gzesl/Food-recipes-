package com.example.data.preferences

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
        const val DEFAULT_GEMINI_MODEL = "gemini-3.5-flash-lite"

        /** Tried in order when the chosen model is busy, retired or unavailable. */
        val FALLBACK_GEMINI_MODELS = listOf(
            "gemini-3.5-flash-lite",
            "gemini-3.5-flash",
            "gemini-flash-lite-latest",
            "gemini-flash-latest"
        )

        /** Models offered in Settings. */
        val SELECTABLE_GEMINI_MODELS = listOf("gemini-3.5-flash-lite", "gemini-3.5-flash")

        private val RETIRED_MODEL_PREFIXES = listOf("gemini-1.", "gemini-2.0", "gemini-2.5", "gemini-pro")

        /** Saved models from older versions that Google no longer serves to new users. */
        fun isRetiredModel(model: String): Boolean {
            val m = model.trim().lowercase()
            return m.isBlank() || RETIRED_MODEL_PREFIXES.any { m.startsWith(it) }
        }

        fun effectiveModel(saved: String?): String =
            saved?.trim()?.takeUnless { isRetiredModel(it) } ?: DEFAULT_GEMINI_MODEL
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
        val BUILTIN_SUGGESTIONS_VERSION = intPreferencesKey("builtin_suggestions_version")
        val COOK_NOW_SELECTION = stringSetPreferencesKey("cook_now_selection")
        val COOK_NOW_ASSUME_STAPLES = booleanPreferencesKey("cook_now_assume_staples")
    }

    /** Ingredients picked in "وش أقدر أطبخ؟" (catalog ids). */
    val cookNowSelection: Flow<Set<String>> =
        context.dataStore.data.map { it[Keys.COOK_NOW_SELECTION] ?: emptySet() }

    /** Whether salt, water, oil and common spices count as always available. */
    val cookNowAssumeStaples: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.COOK_NOW_ASSUME_STAPLES] ?: true }

    suspend fun saveCookNowSelection(ids: Set<String>) {
        context.dataStore.edit { it[Keys.COOK_NOW_SELECTION] = ids }
    }

    suspend fun setCookNowAssumeStaples(enabled: Boolean) {
        context.dataStore.edit { it[Keys.COOK_NOW_ASSUME_STAPLES] = enabled }
    }

    suspend fun builtInSuggestionsVersion(): Int =
        context.dataStore.data.map { it[Keys.BUILTIN_SUGGESTIONS_VERSION] ?: 0 }.first()

    suspend fun setBuiltInSuggestionsVersion(version: Int) {
        context.dataStore.edit { it[Keys.BUILTIN_SUGGESTIONS_VERSION] = version }
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            geminiApiKey = prefs[Keys.GEMINI_API_KEY] ?: "",
            geminiModel = AppSettings.effectiveModel(prefs[Keys.GEMINI_MODEL]),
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
            prefs[Keys.GEMINI_MODEL] = AppSettings.effectiveModel(model)
        }
    }

    /** Replaces a retired saved model (e.g. gemini-2.5-flash) with the current default. */
    suspend fun migrateRetiredGeminiModel() {
        context.dataStore.edit { prefs ->
            val saved = prefs[Keys.GEMINI_MODEL]
            if (saved != null && AppSettings.isRetiredModel(saved)) {
                prefs[Keys.GEMINI_MODEL] = AppSettings.DEFAULT_GEMINI_MODEL
            }
        }
    }

    /** Stores the model that actually answered after an automatic fallback. */
    suspend fun saveGeminiModel(model: String) {
        if (AppSettings.isRetiredModel(model)) return
        context.dataStore.edit { prefs -> prefs[Keys.GEMINI_MODEL] = model.trim() }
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
