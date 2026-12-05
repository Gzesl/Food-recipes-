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
    val githubOwner: String = DEFAULT_GITHUB_OWNER,
    val githubRepo: String = DEFAULT_GITHUB_REPO,
    val periodicUpdateEnabled: Boolean = true,
    val lastUpdateCheckMillis: Long = 0L,
    val latestKnownTag: String = "",
    val latestReleaseUrl: String = ""
) {
    companion object {
        const val DEFAULT_GEMINI_MODEL = "gemini-2.5-flash"
        const val FALLBACK_GEMINI_MODEL = "gemini-2.5-flash-lite"
        const val DEFAULT_GITHUB_OWNER = "saadalharby96"
        const val DEFAULT_GITHUB_REPO = "wasfati-halal"
    }
}

class SettingsStore(private val context: Context) {

    private object Keys {
        val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
        val GEMINI_MODEL = stringPreferencesKey("gemini_model")
        val GITHUB_OWNER = stringPreferencesKey("github_owner")
        val GITHUB_REPO = stringPreferencesKey("github_repo")
        val PERIODIC_UPDATE = booleanPreferencesKey("periodic_update_enabled")
        val LAST_UPDATE_CHECK = longPreferencesKey("last_update_check_millis")
        val LATEST_KNOWN_TAG = stringPreferencesKey("latest_known_tag")
        val LATEST_RELEASE_URL = stringPreferencesKey("latest_release_url")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            geminiApiKey = prefs[Keys.GEMINI_API_KEY] ?: "",
            geminiModel = prefs[Keys.GEMINI_MODEL]?.ifBlank { AppSettings.DEFAULT_GEMINI_MODEL }
                ?: AppSettings.DEFAULT_GEMINI_MODEL,
            githubOwner = prefs[Keys.GITHUB_OWNER]?.ifBlank { AppSettings.DEFAULT_GITHUB_OWNER }
                ?: AppSettings.DEFAULT_GITHUB_OWNER,
            githubRepo = prefs[Keys.GITHUB_REPO]?.ifBlank { AppSettings.DEFAULT_GITHUB_REPO }
                ?: AppSettings.DEFAULT_GITHUB_REPO,
            periodicUpdateEnabled = prefs[Keys.PERIODIC_UPDATE] ?: true,
            lastUpdateCheckMillis = prefs[Keys.LAST_UPDATE_CHECK] ?: 0L,
            latestKnownTag = prefs[Keys.LATEST_KNOWN_TAG] ?: "",
            latestReleaseUrl = prefs[Keys.LATEST_RELEASE_URL] ?: ""
        )
    }

    suspend fun getSnapshot(): AppSettings = settingsFlow.first()

    suspend fun saveGeminiConfig(apiKey: String, model: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.GEMINI_API_KEY] = apiKey.trim()
            prefs[Keys.GEMINI_MODEL] = model.trim().ifBlank { AppSettings.DEFAULT_GEMINI_MODEL }
        }
    }

    suspend fun saveUpdateRepoConfig(owner: String, repo: String, periodicEnabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.GITHUB_OWNER] = owner.trim().ifBlank { AppSettings.DEFAULT_GITHUB_OWNER }
            prefs[Keys.GITHUB_REPO] = repo.trim().ifBlank { AppSettings.DEFAULT_GITHUB_REPO }
            prefs[Keys.PERIODIC_UPDATE] = periodicEnabled
        }
    }

    suspend fun recordUpdateCheck(tag: String, url: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LAST_UPDATE_CHECK] = System.currentTimeMillis()
            if (tag.isNotBlank()) prefs[Keys.LATEST_KNOWN_TAG] = tag
            if (url.isNotBlank()) prefs[Keys.LATEST_RELEASE_URL] = url
        }
    }
}
