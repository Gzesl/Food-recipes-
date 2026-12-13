package com.example

import android.app.Application
import com.example.data.preferences.SettingsStore
import com.example.data.repository.RecipeRepository
import com.example.data.updater.UpdateCheckWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class WasfatiApp : Application() {

    lateinit var repository: RecipeRepository
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        repository = RecipeRepository(this)
        UpdateCheckWorker.ensureChannel(this)
        appScope.launch {
            // Drop saved videos of recipes that no longer exist, before any new import starts.
            runCatching { repository.pruneRecipeMedia() }
            runCatching { repository.relinkAllMedia() }
            val store = SettingsStore(this@WasfatiApp)
            store.migrateRetiredGeminiModel()
            val settings = store.getSnapshot()
            runCatching {
                UpdateCheckWorker.schedulePeriodicChecks(this@WasfatiApp, settings.periodicUpdateEnabled)
            }
            // Starter "وصفات مقترحة" and photos for recipes that have none yet.
            runCatching { repository.ensureBuiltInSuggestions() }
            runCatching { repository.fillMissingDishPhotos() }
            // One-time tidy of ingredient lists saved before merging was added.
            val prefs = getSharedPreferences("maintenance", MODE_PRIVATE)
            if (prefs.getInt("ingredient_cleanup", 0) < 1) {
                runCatching { repository.consolidateAllIngredients() }
                    .onSuccess { prefs.edit().putInt("ingredient_cleanup", 1).apply() }
            }
        }
    }
}
