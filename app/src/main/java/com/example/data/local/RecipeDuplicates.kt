package com.example.data.local

import com.example.data.media.RecipeImageStore
import com.example.domain.DedupeCandidate
import com.example.domain.RecipeDeduplicator
import org.json.JSONArray

fun recipeSteps(json: String): List<String> = try {
    val arr = JSONArray(json)
    (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
} catch (_: Exception) {
    emptyList()
}

fun hasRealPhoto(thumbnailUri: String): Boolean =
    thumbnailUri.isNotBlank() && !RecipeImageStore.isNoPhoto(thumbnailUri)

fun dedupeCandidate(recipe: RecipeEntity, ingredients: List<RecipeIngredientEntity>): DedupeCandidate =
    DedupeCandidate(
        id = recipe.id,
        title = recipe.titleAr,
        ingredients = ingredients.sortedBy { it.sortOrder }.map { it.normalizedKey.ifBlank { it.nameAr } },
        steps = recipeSteps(recipe.stepsJson),
        sourceUrl = recipe.sourceUrl,
        sourcePostId = recipe.sourcePostId,
        isSuggested = recipe.isSuggested,
        hasPhoto = hasRealPhoto(recipe.thumbnailUri),
        isFavorite = recipe.isFavorite,
        cookedCount = recipe.cookedCount,
        estimatedCount = ingredients.count { it.isEstimated }
    )

fun RecipeWithIngredients.toDedupeCandidate(): DedupeCandidate = dedupeCandidate(recipe, ingredients)

/** Content only: the photo and the user's history don't decide which text is clearer. */
private fun contentScore(recipe: RecipeEntity, ingredients: List<RecipeIngredientEntity>): Double =
    RecipeDeduplicator.completeness(
        dedupeCandidate(
            recipe.copy(thumbnailUri = "", isFavorite = false, cookedCount = 0, sourceUrl = ""),
            ingredients
        )
    )

/**
 * [incoming] is a copy of [existing]. Keeps the existing recipe (its id, photo and media) and
 * takes the incoming ingredients and steps only when they are fuller. Favorite and cooked
 * count are carried over either way.
 */
suspend fun RecipeDao.mergeDuplicateInto(
    existing: RecipeWithIngredients,
    incoming: RecipeEntity,
    incomingIngredients: List<RecipeIngredientEntity>
) {
    val old = existing.recipe
    val keepHistory = old.copy(
        isFavorite = old.isFavorite || incoming.isFavorite,
        cookedCount = maxOf(old.cookedCount, incoming.cookedCount),
        createdAt = minOf(old.createdAt, incoming.createdAt),
        sourceUrl = old.sourceUrl.ifBlank { incoming.sourceUrl },
        sourcePostId = old.sourcePostId.ifBlank { incoming.sourcePostId },
        dishNameEn = old.dishNameEn.ifBlank { incoming.dishNameEn }
    )
    val richer = incomingIngredients.isNotEmpty() &&
        contentScore(incoming, incomingIngredients) > contentScore(old, existing.ingredients) + 1.0
    if (richer) {
        replaceRecipeContent(
            incoming.copy(
                id = old.id,
                thumbnailUri = old.thumbnailUri,
                isSuggested = old.isSuggested,
                isFavorite = keepHistory.isFavorite,
                cookedCount = keepHistory.cookedCount,
                createdAt = keepHistory.createdAt,
                sourceUrl = keepHistory.sourceUrl,
                sourcePostId = keepHistory.sourcePostId,
                dishNameEn = incoming.dishNameEn.ifBlank { old.dishNameEn }
            ),
            incomingIngredients
        )
    } else if (keepHistory != old) {
        updateRecipe(keepHistory)
    }
}
