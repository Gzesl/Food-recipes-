package com.example.data.backup

import android.content.Context
import android.net.Uri
import com.example.data.local.AppDatabase
import com.example.data.local.PantryItemEntity
import com.example.data.local.RecipeEntity
import com.example.data.local.RecipeIngredientEntity
import com.example.data.local.ShoppingItemEntity
import com.example.data.local.dedupeCandidate
import com.example.data.local.mergeDuplicateInto
import com.example.data.local.toDedupeCandidate
import com.example.domain.RecipeDeduplicator
import com.example.domain.HalalSanitizer
import com.example.domain.IngredientNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class BackupRestoreResult(
    val recipesCount: Int,
    val pantryCount: Int,
    val shoppingCount: Int,
    /** Copies of recipes that were left out or merged instead of being saved twice. */
    val duplicatesSkipped: Int = 0
)

class BackupManager(
    private val context: Context,
    private val db: AppDatabase
) {

    suspend fun exportToUri(uri: Uri): BackupRestoreResult = withContext(Dispatchers.IO) {
        val all = db.recipeDao().getAllSnapshot()
        // A backup holds one copy of each recipe: the most complete one.
        val extraCopies = RecipeDeduplicator.groups(all.map { it.toDedupeCandidate() })
            .flatMap { group -> group.remove.map { it.id } }
            .toSet()
        val recipes = all.filter { it.recipe.id !in extraCopies }
        val pantry = db.pantryDao().getAllPantrySnapshot()
        val shopping = db.shoppingDao().getAllShoppingSnapshot()

        val root = JSONObject().apply {
            put("app", "WasfatiHalal")
            put("version", 1)
            put("exportedAt", System.currentTimeMillis())

            put("recipes", JSONArray().apply {
                recipes.forEach { rw ->
                    put(JSONObject().apply {
                        val r = rw.recipe
                        put("titleAr", r.titleAr)
                        put("summaryAr", r.summaryAr)
                        put("sourcePlatform", r.sourcePlatform)
                        put("sourceUrl", r.sourceUrl)
                        put("sourcePostId", r.sourcePostId)
                        put("sourceLanguage", r.sourceLanguage)
                        put("difficultyScore", r.difficultyScore)
                        put("difficultyLabelAr", r.difficultyLabelAr)
                        put("prepTimeMinutes", r.prepTimeMinutes)
                        put("cookTimeMinutes", r.cookTimeMinutes)
                        put("totalTimeMinutes", r.totalTimeMinutes)
                        put("servings", r.servings)
                        put("hasEstimatedQuantities", r.hasEstimatedQuantities)
                        put("hasHalalSubstitutions", r.hasHalalSubstitutions)
                        put("halalSubstitutionSummaryAr", r.halalSubstitutionSummaryAr)
                        put("stepsJson", r.stepsJson)
                        put("substitutionsJson", r.substitutionsJson)
                        put("extractedVisualText", r.extractedVisualText)
                        put("cookedCount", r.cookedCount)
                        put("isFavorite", r.isFavorite)
                        put("isVerified", r.isVerified)
                        put("completedStepsJson", r.completedStepsJson)
                        put("createdAt", r.createdAt)
                        put("isSuggested", r.isSuggested)
                        put("dishNameEn", r.dishNameEn)
                        put("ingredients", JSONArray().apply {
                            rw.ingredients.sortedBy { it.sortOrder }.forEach { ing ->
                                put(JSONObject().apply {
                                    put("nameAr", ing.nameAr)
                                    put("normalizedKey", ing.normalizedKey)
                                    put("quantity", ing.quantity)
                                    put("unit", ing.unit)
                                    put("isEstimated", ing.isEstimated)
                                    if (ing.section.isNotBlank()) put("section", ing.section)
                                    put("halalNote", ing.halalNote)
                                })
                            }
                        })
                    })
                }
            })

            put("pantry", JSONArray().apply {
                pantry.forEach { p ->
                    put(JSONObject().apply {
                        put("nameAr", p.nameAr)
                        put("normalizedKey", p.normalizedKey)
                        put("quantity", p.quantity)
                        put("unit", p.unit)
                        put("status", p.status)
                        put("updatedAt", p.updatedAt)
                    })
                }
            })

            put("shopping", JSONArray().apply {
                shopping.forEach { s ->
                    put(JSONObject().apply {
                        put("nameAr", s.nameAr)
                        put("normalizedKey", s.normalizedKey)
                        put("quantity", s.quantity)
                        put("unit", s.unit)
                        put("recipeTitleAr", s.recipeTitleAr)
                        put("isPurchased", s.isPurchased)
                        put("halalNote", s.halalNote)
                        put("createdAt", s.createdAt)
                    })
                }
            })
        }

        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(root.toString(2).toByteArray(Charsets.UTF_8))
        } ?: error("تعذر فتح ملف التصدير.")

        BackupRestoreResult(recipes.size, pantry.size, shopping.size, extraCopies.size)
    }

    suspend fun importFromUri(uri: Uri): BackupRestoreResult = withContext(Dispatchers.IO) {
        val raw = context.contentResolver.openInputStream(uri)?.use {
            it.bufferedReader(Charsets.UTF_8).readText()
        } ?: error("تعذر قراءة ملف النسخة الاحتياطية.")

        val root = JSONObject(raw)
        val recipesArr = root.optJSONArray("recipes") ?: JSONArray()
        var importedRecipes = 0
        var duplicates = 0
        val dao = db.recipeDao()
        // Recipes already on the phone plus those restored so far, so a backup that holds
        // the same recipe twice doesn't add it twice either.
        val known = dao.getAllSnapshot().map { it.toDedupeCandidate() }.toMutableList()
        for (i in 0 until recipesArr.length()) {
            val obj = recipesArr.optJSONObject(i) ?: continue
            val sourcePostId = obj.optString("sourcePostId", "")
            val sourceUrl = obj.optString("sourceUrl", "")

            val recipe = RecipeEntity(
                titleAr = obj.optString("titleAr", "وصفة مستعادة"),
                summaryAr = obj.optString("summaryAr", ""),
                sourcePlatform = obj.optString("sourcePlatform", "يدوي"),
                sourceUrl = sourceUrl,
                sourcePostId = sourcePostId,
                sourceLanguage = obj.optString("sourceLanguage", "العربية"),
                difficultyScore = obj.optInt("difficultyScore", 3).coerceIn(1, 10),
                difficultyLabelAr = obj.optString("difficultyLabelAr", "سهل"),
                prepTimeMinutes = obj.optInt("prepTimeMinutes", 10),
                cookTimeMinutes = obj.optInt("cookTimeMinutes", 15),
                totalTimeMinutes = obj.optInt("totalTimeMinutes", 25),
                servings = obj.optInt("servings", 2),
                hasEstimatedQuantities = obj.optBoolean("hasEstimatedQuantities", false),
                hasHalalSubstitutions = obj.optBoolean("hasHalalSubstitutions", false),
                halalSubstitutionSummaryAr = obj.optString("halalSubstitutionSummaryAr", ""),
                stepsJson = obj.optString("stepsJson", "[]"),
                substitutionsJson = obj.optString("substitutionsJson", "[]"),
                extractedVisualText = obj.optString("extractedVisualText", ""),
                cookedCount = obj.optInt("cookedCount", 0),
                isFavorite = obj.optBoolean("isFavorite", false),
                createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                isSuggested = obj.optBoolean("isSuggested", false),
                dishNameEn = obj.optString("dishNameEn", ""),
                isVerified = obj.optBoolean("isVerified", false),
                completedStepsJson = obj.optString("completedStepsJson", "[]")
            )
            val ingArr = obj.optJSONArray("ingredients") ?: JSONArray()
            val ingredients = mutableListOf<RecipeIngredientEntity>()
            for (j in 0 until ingArr.length()) {
                val ingObj = ingArr.optJSONObject(j) ?: continue
                val sanitized = HalalSanitizer.sanitizeIngredient(
                    ingObj.optString("nameAr"),
                    ingObj.optString("halalNote", "")
                )
                ingredients.add(
                    RecipeIngredientEntity(
                        recipeId = 0L,
                        nameAr = sanitized.nameAr,
                        normalizedKey = sanitized.normalizedKey,
                        quantity = ingObj.optDouble("quantity", 1.0),
                        unit = IngredientNormalizer.normalizeUnit(ingObj.optString("unit", "حبة")),
                        isEstimated = ingObj.optBoolean("isEstimated", false),
                        halalNote = sanitized.halalNote,
                        sortOrder = j,
                        section = ingObj.optString("section", "")
                    )
                )
            }
            val match = RecipeDeduplicator.findMatch(dedupeCandidate(recipe, ingredients), known)
            if (match != null) {
                dao.getRecipeById(match.id)?.let { existing ->
                    dao.mergeDuplicateInto(existing, recipe, ingredients)
                    dao.getRecipeById(match.id)?.let { merged ->
                        known[known.indexOfFirst { it.id == match.id }] = merged.toDedupeCandidate()
                    }
                }
                duplicates++
                continue
            }
            val newId = dao.insertRecipeWithIngredients(recipe, ingredients)
            known.add(dedupeCandidate(recipe.copy(id = newId), ingredients))
            importedRecipes++
        }

        val pantryArr = root.optJSONArray("pantry") ?: JSONArray()
        var importedPantry = 0
        for (i in 0 until pantryArr.length()) {
            val obj = pantryArr.optJSONObject(i) ?: continue
            val name = obj.optString("nameAr").trim()
            if (name.isBlank()) continue
            val key = IngredientNormalizer.normalizeKey(obj.optString("normalizedKey").ifBlank { name })
            val qty = obj.optDouble("quantity", 1.0)
            val unit = IngredientNormalizer.normalizeUnit(obj.optString("unit", "حبة"))
            val existing = db.pantryDao().findByNormalizedKey(key)
            if (existing == null) {
                db.pantryDao().upsertPantryItem(
                    PantryItemEntity(
                        nameAr = name,
                        normalizedKey = key,
                        quantity = qty,
                        unit = unit,
                        status = IngredientNormalizer.computeStatus(qty, unit)
                    )
                )
                importedPantry++
            }
        }

        val shoppingArr = root.optJSONArray("shopping") ?: JSONArray()
        var importedShopping = 0
        for (i in 0 until shoppingArr.length()) {
            val obj = shoppingArr.optJSONObject(i) ?: continue
            val rawName = obj.optString("nameAr").trim()
            if (rawName.isBlank()) continue
            val sanitized = HalalSanitizer.sanitizeIngredient(rawName, obj.optString("halalNote", ""))
            if (HalalSanitizer.isExplicitlyNonHalal(sanitized.nameAr)) continue
            db.shoppingDao().insertShoppingItem(
                ShoppingItemEntity(
                    nameAr = sanitized.nameAr,
                    normalizedKey = sanitized.normalizedKey,
                    quantity = obj.optDouble("quantity", 1.0),
                    unit = IngredientNormalizer.normalizeUnit(obj.optString("unit", "حبة")),
                    recipeTitleAr = obj.optString("recipeTitleAr", ""),
                    isPurchased = obj.optBoolean("isPurchased", false),
                    halalNote = sanitized.halalNote
                )
            )
            importedShopping++
        }

        BackupRestoreResult(importedRecipes, importedPantry, importedShopping, duplicates)
    }
}
