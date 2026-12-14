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
import com.example.domain.IngredientCatalog
import com.example.domain.IngredientChoice
import com.example.domain.TasteProfile
import com.example.domain.TasteProfiler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "wasfati_settings")

data class AppSettings(
    val geminiApiKey: String = "",
    val geminiModel: String = DEFAULT_GEMINI_MODEL,
    val periodicUpdateEnabled: Boolean = true,
    val lastUpdateCheckMillis: Long = 0L,
    val latestKnownTag: String = "",
    val notifiedTag: String = "",
    val notificationPermissionAsked: Boolean = false,
    /** Optional video extractor server (cobalt-compatible, or a URL with {url} in it). */
    val videoExtractorEndpoint: String = "",
    /** Weekly grocery budget for "ميزانية المقاضي"; 0 = not set. */
    val weeklyBudget: Double = 0.0,
    val currency: String = "ر.س",
    /** Daily calorie target per person shown in "جدول الوجبات"; 0 = not set. */
    val dailyCalorieTarget: Int = 0,
    /** Kitchen tools the user has (ApplianceDetector ids); empty = not set, no filtering. */
    val ownedAppliances: Set<String> = emptySet()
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
        val TASTE_PROFILE = stringPreferencesKey("taste_profile_v1")
        val CUSTOM_CATALOG = stringPreferencesKey("custom_catalog_items_v1")
        val VIDEO_EXTRACTOR_ENDPOINT = stringPreferencesKey("video_extractor_endpoint")
        val SHARED_MEDIA_INDEX = stringPreferencesKey("shared_media_index_v1")
        val WEEKLY_BUDGET = stringPreferencesKey("weekly_budget")
        val CURRENCY = stringPreferencesKey("currency")
        val DAILY_CALORIES = intPreferencesKey("daily_calorie_target")
        val APPLIANCES = stringSetPreferencesKey("owned_appliances")
        val PRICE_MEMORY = stringPreferencesKey("price_memory_v1")
    }

    /** "ملف ذائقتك", kept only on this device. */
    val tasteProfile: Flow<TasteProfile> =
        context.dataStore.data.map { TasteProfiler.decode(it[Keys.TASTE_PROFILE]) }

    /** Applies [change] to the stored taste profile in one step. */
    suspend fun updateTasteProfile(change: (TasteProfile) -> TasteProfile) {
        context.dataStore.edit { prefs ->
            val current = TasteProfiler.decode(prefs[Keys.TASTE_PROFILE])
            prefs[Keys.TASTE_PROFILE] = TasteProfiler.encode(change(current))
        }
    }

    suspend fun resetTasteProfile() {
        context.dataStore.edit { it.remove(Keys.TASTE_PROFILE) }
    }

    /** Ingredients and store items the user added to the picker (by hand or with the AI lookup). */
    val customCatalogItems: Flow<List<IngredientChoice>> =
        context.dataStore.data.map { decodeCustomItems(it[Keys.CUSTOM_CATALOG]) }

    suspend fun addCustomCatalogItem(item: IngredientChoice) {
        context.dataStore.edit { prefs ->
            val items = decodeCustomItems(prefs[Keys.CUSTOM_CATALOG]).filterNot { it.id == item.id } + item
            prefs[Keys.CUSTOM_CATALOG] = encodeCustomItems(items.takeLast(300))
        }
    }

    suspend fun removeCustomCatalogItem(id: String) {
        context.dataStore.edit { prefs ->
            val items = decodeCustomItems(prefs[Keys.CUSTOM_CATALOG]).filterNot { it.id == id }
            prefs[Keys.CUSTOM_CATALOG] = encodeCustomItems(items)
        }
    }

    private fun encodeCustomItems(items: List<IngredientChoice>): String = JSONArray().apply {
        items.forEach { item ->
            put(JSONObject().apply {
                put("id", item.id)
                put("nameAr", item.nameAr)
                put("sectionAr", item.sectionAr)
                put("keywords", JSONArray(item.keywords))
            })
        }
    }.toString()

    private fun decodeCustomItems(text: String?): List<IngredientChoice> {
        if (text.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(text)
            (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                val name = o.optString("nameAr").trim()
                if (name.isBlank()) return@mapNotNull null
                val keywords = o.optJSONArray("keywords")?.let { k -> (0 until k.length()).map { k.optString(it) } }.orEmpty()
                IngredientCatalog.customItem(name, keywords, o.optString("sectionAr"))
                    .copy(id = o.optString("id").ifBlank { IngredientCatalog.customItem(name).id })
            }
        } catch (_: Exception) {
            emptyList()
        }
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
            notificationPermissionAsked = prefs[Keys.NOTIFICATION_PERMISSION_ASKED] ?: false,
            videoExtractorEndpoint = prefs[Keys.VIDEO_EXTRACTOR_ENDPOINT] ?: "",
            weeklyBudget = prefs[Keys.WEEKLY_BUDGET]?.toDoubleOrNull() ?: 0.0,
            currency = prefs[Keys.CURRENCY]?.takeIf { it.isNotBlank() } ?: "ر.س",
            dailyCalorieTarget = prefs[Keys.DAILY_CALORIES] ?: 0,
            ownedAppliances = prefs[Keys.APPLIANCES] ?: emptySet()
        )
    }

    suspend fun saveBudget(weekly: Double, currency: String) {
        context.dataStore.edit {
            it[Keys.WEEKLY_BUDGET] = weekly.coerceAtLeast(0.0).toString()
            it[Keys.CURRENCY] = currency.trim().ifBlank { "ر.س" }.take(8)
        }
    }

    suspend fun saveDailyCalorieTarget(kcal: Int) {
        context.dataStore.edit { it[Keys.DAILY_CALORIES] = kcal.coerceIn(0, 10_000) }
    }

    suspend fun saveOwnedAppliances(ids: Set<String>) {
        context.dataStore.edit { it[Keys.APPLIANCES] = ids }
    }

    /** Prices the user typed, per item key, reused as the default next time. */
    val priceMemoryFlow: Flow<Map<String, com.example.domain.PriceEstimator.Remembered>> =
        context.dataStore.data.map { decodePrices(it[Keys.PRICE_MEMORY]) }

    suspend fun rememberPrice(key: String, remembered: com.example.domain.PriceEstimator.Remembered) {
        context.dataStore.edit { prefs ->
            val map = decodePrices(prefs[Keys.PRICE_MEMORY]).toMutableMap()
            map[key] = remembered
            prefs[Keys.PRICE_MEMORY] = JSONObject().apply {
                map.entries.toList().takeLast(400).forEach { (k, v) ->
                    put(k, JSONObject().put("u", v.unit).put("p", v.pricePerUnit))
                }
            }.toString()
        }
    }

    private fun decodePrices(text: String?): Map<String, com.example.domain.PriceEstimator.Remembered> {
        if (text.isNullOrBlank()) return emptyMap()
        return runCatching {
            val o = JSONObject(text)
            o.keys().asSequence().associateWith { k ->
                val v = o.getJSONObject(k)
                com.example.domain.PriceEstimator.Remembered(v.getString("u"), v.getDouble("p"))
            }
        }.getOrDefault(emptyMap())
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

    suspend fun saveVideoExtractorEndpoint(endpoint: String) {
        context.dataStore.edit { prefs -> prefs[Keys.VIDEO_EXTRACTOR_ENDPOINT] = endpoint.trim() }
    }

    /** Recipe saved from a shared video file, by the file's fingerprint. */
    suspend fun recipeForSharedMedia(fingerprint: String): Long? =
        decodeIndex(context.dataStore.data.first()[Keys.SHARED_MEDIA_INDEX])[fingerprint]

    suspend fun rememberSharedMedia(fingerprint: String, recipeId: Long) {
        context.dataStore.edit { prefs ->
            // The newest few hundred are enough to catch the same video shared twice.
            val index = decodeIndex(prefs[Keys.SHARED_MEDIA_INDEX]).toMutableMap()
            index.remove(fingerprint)
            index[fingerprint] = recipeId
            val kept = index.entries.toList().takeLast(400)
            prefs[Keys.SHARED_MEDIA_INDEX] = JSONObject().apply { kept.forEach { put(it.key, it.value) } }.toString()
        }
    }

    private fun decodeIndex(text: String?): LinkedHashMap<String, Long> {
        val out = LinkedHashMap<String, Long>()
        if (text.isNullOrBlank()) return out
        try {
            val o = JSONObject(text)
            o.keys().forEach { k -> out[k] = o.optLong(k) }
        } catch (_: Exception) {
        }
        return out
    }
}
