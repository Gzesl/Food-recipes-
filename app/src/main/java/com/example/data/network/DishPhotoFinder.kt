package com.example.data.network

import com.example.data.media.RecipeImageStore
import com.example.domain.IngredientCatalog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Finds a real photo for a dish from free sources that need no key:
 * 1. TheMealDB, by the dish's English name;
 * 2. the dish's Wikipedia article (English, then Arabic);
 * 3. a TheMealDB dish built around the recipe's main ingredient (e.g. a chicken dish), so the
 *    card still shows real food instead of an illustration.
 * Returns null when nothing fits.
 */
class DishPhotoFinder(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()
) {

    suspend fun findPhotoUrl(
        dishNameEn: String,
        titleAr: String = "",
        ingredientNames: List<String> = emptyList()
    ): String? = withContext(Dispatchers.IO) {
        if (dishNameEn.isNotBlank()) {
            mealDbByName(dishNameEn.trim())?.let { return@withContext it }
            wikipedia("en", dishNameEn.trim())?.let { return@withContext it }
        }
        if (titleAr.isNotBlank()) wikipedia("ar", titleAr.trim())?.let { return@withContext it }
        val ingredient = mainMealDbIngredient(titleAr, ingredientNames)
        if (ingredient != null) mealDbByIngredient(ingredient, seed = titleAr.ifBlank { dishNameEn })?.let { return@withContext it }
        if (isDessert(titleAr)) mealDbByCategory("Dessert", seed = titleAr)?.let { return@withContext it }
        null
    }

    // ---- TheMealDB ----

    private fun mealDbByName(name: String): String? {
        val json = getJson("$MEALDB/search.php?s=${enc(name)}") ?: return null
        val meals = json.optJSONArray("meals") ?: return null
        val wanted = tokens(name)
        if (wanted.isEmpty()) return null
        for (i in 0 until meals.length()) {
            val meal = meals.optJSONObject(i) ?: continue
            val title = meal.optString("strMeal")
            if (!isAcceptableMeal(meal)) continue
            val have = tokens(title)
            // Same dish, not just a dish that shares one word ("Chicken ..." for "Chicken tikka").
            if (have.containsAll(wanted) || (wanted.containsAll(have) && have.size >= 2)) {
                meal.optString("strMealThumb").takeIf { it.startsWith("https://") }?.let { return it }
            }
        }
        return null
    }

    private fun mealDbByIngredient(ingredient: String, seed: String): String? {
        val json = getJson("$MEALDB/filter.php?i=${enc(ingredient)}") ?: return null
        return pickFromList(json, seed)
    }

    private fun mealDbByCategory(category: String, seed: String): String? {
        val json = getJson("$MEALDB/filter.php?c=${enc(category)}") ?: return null
        return pickFromList(json, seed)
    }

    /** The same recipe always gets the same photo from a list. */
    private fun pickFromList(json: JSONObject, seed: String): String? {
        val meals = json.optJSONArray("meals") ?: return null
        val candidates = (0 until meals.length()).mapNotNull { meals.optJSONObject(it) }
            .filter { isAcceptableMeal(it) }
            .mapNotNull { it.optString("strMealThumb").takeIf { url -> url.startsWith("https://") } }
        if (candidates.isEmpty()) return null
        return candidates[abs(seed.hashCode()) % candidates.size]
    }

    /** Never show a photo of a dish that is obviously not Halal. */
    private fun isAcceptableMeal(meal: JSONObject): Boolean {
        val text = (meal.optString("strMeal") + " " + meal.optString("strCategory")).lowercase()
        return NON_HALAL_WORDS.none { Regex("\\b$it\\b").containsMatchIn(text) }
    }

    private fun mainMealDbIngredient(titleAr: String, ingredientNames: List<String>): String? {
        val candidates = listOf(titleAr) + ingredientNames
        for (name in candidates) {
            if (name.isBlank()) continue
            val ids = IngredientCatalog.satisfyingChoices(name)
            for ((prefix, ingredient) in INGREDIENT_PHOTO_MAP) {
                if (ids.any { it == prefix || it.startsWith("${prefix}_") }) return ingredient
            }
        }
        return null
    }

    private fun isDessert(titleAr: String): Boolean {
        val f = IngredientCatalog.fold(titleAr)
        return DESSERT_WORDS.any { f.contains(it) }
    }

    // ---- Wikipedia ----

    private fun wikipedia(lang: String, title: String): String? {
        val encoded = URLEncoder.encode(title.replace(' ', '_'), "UTF-8").replace("+", "_")
        val json = getJson("https://$lang.wikipedia.org/api/rest_v1/page/summary/$encoded?redirect=true") ?: return null
        if (json.optString("type") == "disambiguation") return null
        val thumb = json.optJSONObject("thumbnail")?.optString("source").orEmpty()
        val originalObj = json.optJSONObject("originalimage")
        val original = originalObj?.optString("source").orEmpty()
        val originalWidth = originalObj?.optInt("width", 0) ?: 0
        // Drawings, maps and logos are not dish photos.
        if (original.endsWith(".svg", ignoreCase = true)) return null
        return when {
            original.isNotBlank() && originalWidth in 1..1600 -> original
            thumb.isNotBlank() -> thumb.replace(Regex("/\\d+px-"), "/800px-")
            else -> original.ifBlank { null }
        }
    }

    // ---- Helpers ----

    private fun getJson(url: String): JSONObject? = try {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", RecipeImageStore.USER_AGENT)
            .header("Accept", "application/json")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) null
            else response.body?.string()?.takeIf { it.isNotBlank() }?.let { JSONObject(it) }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun tokens(s: String): Set<String> =
        s.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length > 2 && it !in STOP_WORDS }.toSet()

    private companion object {
        const val MEALDB = "https://www.themealdb.com/api/json/v1/1"

        val STOP_WORDS = setOf("and", "with", "the", "food", "dish")

        val NON_HALAL_WORDS = listOf(
            "pork", "bacon", "ham", "prosciutto", "pancetta", "chorizo", "salami", "pepperoni",
            "wine", "beer", "ale", "stout", "rum", "brandy", "whisky", "whiskey", "vodka", "sake", "mirin", "cider"
        )

        /** Catalog id (or id prefix) to TheMealDB ingredient name, most specific first. */
        val INGREDIENT_PHOTO_MAP = listOf(
            "chicken_breast" to "Chicken Breast",
            "chicken_thigh" to "Chicken Thighs",
            "chicken_wings" to "Chicken",
            "chicken" to "Chicken",
            "frozen_nuggets" to "Chicken",
            "frozen_zinger" to "Chicken",
            "frozen_strips" to "Chicken",
            "frozen_mashab" to "Chicken",
            "frozen_breaded_burger" to "Chicken",
            "frozen_chicken_shawarma" to "Chicken",
            "meat_minced" to "Minced Beef",
            "frozen_beef_burger" to "Minced Beef",
            "frozen_kofta" to "Minced Beef",
            "frozen_kebab" to "Minced Beef",
            "meat" to "Beef",
            "fish_fillet" to "Salmon",
            "fish" to "Salmon",
            "shrimp" to "King Prawns",
            "tuna" to "Tuna",
            "pasta" to "Spaghetti",
            "noodles" to "Rice Noodles",
            "eggs" to "Eggs",
            "lentils" to "Lentils",
            "chickpeas" to "Chickpeas",
            "rice" to "Rice",
            "eggplant" to "Aubergine",
            "potato" to "Potatoes",
            "frozen_fries" to "Potatoes",
            "mushroom" to "Mushrooms",
            "spinach" to "Spinach"
        )

        val DESSERT_WORDS = listOf("حلى", "حلا", "كيك", "كعك", "بسبوس", "كناف", "مهلبي", "بودينغ", "لقيمات", "رز بحليب", "حلويات")
    }
}
