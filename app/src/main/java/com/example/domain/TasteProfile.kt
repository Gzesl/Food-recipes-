package com.example.domain

import com.example.data.local.RecipeWithIngredients
import kotlin.math.abs
import kotlin.math.sqrt

/** Things the user does that say something about their taste, and how much each one counts. */
enum class TasteEvent(val weight: Double) {
    OPENED(1.0),
    READ_FULL(2.0),
    IMPORTED(3.0),
    SAVED(4.0),
    COOKED(5.0),
    SELECTED_INGREDIENT(1.0),
    DISMISSED(-2.0)
}

/**
 * "ملف ذائقتك": a small, local-only picture of what the user likes, built from what they open,
 * read, save, import and cook. Nothing leaves the device except as a short hint in AI prompts.
 *
 * [weights] maps taste keys (catalog ids such as "chicken_wings", protein groups such as
 * "group:chicken", or "raw:<name>" for unknown ingredients) to a score.
 */
data class TasteProfile(
    val weights: Map<String, Double> = emptyMap(),
    val avoided: Set<String> = emptySet(),
    val difficultySum: Double = 0.0,
    val difficultyCount: Int = 0,
    val eventCount: Int = 0
) {
    val preferredDifficulty: Double?
        get() = if (difficultyCount >= 2) difficultySum / difficultyCount else null

    /** Enough signal to start tailoring suggestions. */
    val isLearned: Boolean get() = eventCount >= 3 && weights.values.any { it > 0 }
}

object TasteProfiler {

    private const val MAX_KEYS = 160
    private const val DECAY = 0.985
    private const val GROUP_PREFIX = "group:"
    private const val RAW_PREFIX = "raw:"

    private val GROUP_LABELS = mapOf("chicken" to "دجاج", "meat" to "لحم", "fish" to "سمك")

    /** What an ingredient tells about taste. Staples (salt, oil, spices) and water tell nothing. */
    fun tasteKeys(ingredientName: String): Set<String> {
        if (IngredientCatalog.isAlwaysAvailable(ingredientName)) return emptySet()
        val options = IngredientCatalog.satisfyingChoices(ingredientName)
        if (options.isEmpty()) {
            val folded = IngredientCatalog.fold(ingredientName).take(30)
            return if (folded.length >= 2) setOf(RAW_PREFIX + folded) else emptySet()
        }
        val items = options.mapNotNull { IngredientCatalog.byId(it) }
        if (items.isNotEmpty() && items.all { it.isStaple }) return emptySet()
        val group = items.firstNotNullOfOrNull { it.group }
        if (group != null) {
            return buildSet {
                add(GROUP_PREFIX + group)
                if (options.size == 1) add(options.first())
            }
        }
        return items.filterNot { it.isStaple }.map { it.id }.toSet()
    }

    fun keysForRecipe(recipe: RecipeWithIngredients): Set<String> =
        recipe.ingredients.flatMap { tasteKeys(it.nameAr) }.toSet()

    /** Adds one event about a recipe (opened, saved, cooked...). */
    fun record(profile: TasteProfile, event: TasteEvent, ingredientNames: List<String>, difficulty: Int? = null): TasteProfile {
        val keys = ingredientNames.flatMap { tasteKeys(it) }.toSet()
        if (keys.isEmpty() && difficulty == null) return profile
        val updated = decayed(profile.weights).toMutableMap()
        // Spread the weight so a 15-ingredient recipe does not count 15 times more than a simple one.
        val share = if (keys.isEmpty()) 0.0 else event.weight / sqrt(keys.size.toDouble())
        keys.forEach { key -> updated[key] = (updated[key] ?: 0.0) + share }
        val countsForDifficulty = difficulty != null && event.weight >= TasteEvent.IMPORTED.weight
        return profile.copy(
            weights = trimmed(updated),
            difficultySum = profile.difficultySum + if (countsForDifficulty) difficulty!!.toDouble() else 0.0,
            difficultyCount = profile.difficultyCount + if (countsForDifficulty) 1 else 0,
            eventCount = profile.eventCount + 1
        )
    }

    /** The user ticked an ingredient in "وش أقدر أطبخ؟". */
    fun recordIngredientChoice(profile: TasteProfile, choiceId: String): TasteProfile {
        val item = IngredientCatalog.byId(choiceId) ?: return profile
        if (item.isStaple) return profile
        val keys = buildSet {
            add(choiceId)
            item.group?.let { add(GROUP_PREFIX + it) }
        }
        val updated = decayed(profile.weights).toMutableMap()
        keys.forEach { updated[it] = (updated[it] ?: 0.0) + TasteEvent.SELECTED_INGREDIENT.weight / keys.size }
        return profile.copy(weights = trimmed(updated), eventCount = profile.eventCount + 1)
    }

    /** Adds or removes an ingredient the user never wants suggested. */
    fun toggleAvoided(profile: TasteProfile, choiceId: String): TasteProfile {
        val avoided = if (choiceId in profile.avoided) profile.avoided - choiceId else profile.avoided + choiceId
        return profile.copy(avoided = avoided)
    }

    /** Whether a recipe uses something the user avoids. */
    fun usesAvoided(profile: TasteProfile, recipe: RecipeWithIngredients): Boolean {
        if (profile.avoided.isEmpty()) return false
        return recipe.ingredients.any { ing ->
            val keys = tasteKeys(ing.nameAr) + IngredientCatalog.satisfyingChoices(ing.nameAr)
            keys.any { it in profile.avoided }
        }
    }

    /** Higher is a better fit. Recipes with avoided ingredients get no score at all. */
    fun score(profile: TasteProfile, recipe: RecipeWithIngredients): Double? {
        if (usesAvoided(profile, recipe)) return null
        val keys = keysForRecipe(recipe)
        if (keys.isEmpty()) return 0.0
        val sum = keys.sumOf { profile.weights[it] ?: 0.0 }
        var score = sum / sqrt(keys.size.toDouble())
        profile.preferredDifficulty?.let { preferred ->
            score -= abs(recipe.recipe.difficultyScore - preferred) * 0.15
        }
        return score
    }

    /** The best-fitting recipes, best first; empty until the profile has learned something. */
    fun forYou(profile: TasteProfile, recipes: List<RecipeWithIngredients>, limit: Int = 8): List<RecipeWithIngredients> {
        if (!profile.isLearned) return emptyList()
        return recipes.mapNotNull { r -> score(profile, r)?.takeIf { it > 0.0 }?.let { r to it } }
            .sortedWith(compareByDescending<Pair<RecipeWithIngredients, Double>> { it.second }
                .thenBy { it.first.recipe.difficultyScore })
            .take(limit)
            .map { it.first }
    }

    /** The user's favourite ingredients, most liked first, as Arabic names. */
    fun topLiked(profile: TasteProfile, limit: Int = 8): List<String> =
        profile.weights.entries
            .filter { it.value > 0.5 && it.key !in profile.avoided }
            .sortedByDescending { it.value }
            .map { displayName(it.key) }
            .distinct()
            .take(limit)

    fun displayName(key: String): String = when {
        key.startsWith(GROUP_PREFIX) -> GROUP_LABELS[key.removePrefix(GROUP_PREFIX)] ?: key.removePrefix(GROUP_PREFIX)
        key.startsWith(RAW_PREFIX) -> key.removePrefix(RAW_PREFIX)
        else -> IngredientCatalog.byId(key)?.nameAr ?: key
    }

    /** A short Arabic note for AI prompts, or "" when nothing is known yet. */
    fun promptHint(profile: TasteProfile): String {
        val liked = topLiked(profile, 10)
        val avoided = profile.avoided.map { displayName(it) }
        if (liked.isEmpty() && avoided.isEmpty()) return ""
        return buildString {
            if (liked.isNotEmpty() && profile.isLearned) append("يفضّل المستخدم أطباقاً فيها: ${liked.joinToString("، ")}.")
            profile.preferredDifficulty?.let {
                if (isNotEmpty()) append(' ')
                append(
                    when {
                        it <= 3.5 -> "ويميل إلى الوصفات السهلة والسريعة."
                        it <= 6.5 -> "ويميل إلى الوصفات متوسطة الصعوبة."
                        else -> "ولا يمانع الوصفات المتقنة الصعبة."
                    }
                )
            }
            if (avoided.isNotEmpty()) {
                if (isNotEmpty()) append(' ')
                append("لا تستخدم أبداً هذه المكونات لأنه يتجنبها: ${avoided.joinToString("، ")}.")
            }
        }
    }

    private fun decayed(weights: Map<String, Double>): Map<String, Double> =
        weights.mapValues { it.value * DECAY }.filterValues { abs(it) > 0.05 }

    private fun trimmed(weights: Map<String, Double>): Map<String, Double> =
        if (weights.size <= MAX_KEYS) weights
        else weights.entries.sortedByDescending { abs(it.value) }.take(MAX_KEYS).associate { it.key to it.value }

    // ---- Storage: plain text lines, so it needs no JSON library ----

    fun encode(profile: TasteProfile): String = buildString {
        appendLine("n\t${profile.eventCount}")
        appendLine("d\t${profile.difficultySum}\t${profile.difficultyCount}")
        profile.weights.forEach { (k, v) -> appendLine("w\t${clean(k)}\t$v") }
        profile.avoided.forEach { appendLine("a\t${clean(it)}") }
    }

    fun decode(text: String?): TasteProfile {
        if (text.isNullOrBlank()) return TasteProfile()
        val weights = LinkedHashMap<String, Double>()
        val avoided = LinkedHashSet<String>()
        var events = 0
        var dSum = 0.0
        var dCount = 0
        text.lineSequence().forEach { line ->
            val parts = line.split('\t')
            when (parts.firstOrNull()) {
                "n" -> events = parts.getOrNull(1)?.toIntOrNull() ?: events
                "d" -> {
                    dSum = parts.getOrNull(1)?.toDoubleOrNull() ?: 0.0
                    dCount = parts.getOrNull(2)?.toIntOrNull() ?: 0
                }
                "w" -> {
                    val key = parts.getOrNull(1).orEmpty()
                    val value = parts.getOrNull(2)?.toDoubleOrNull()
                    if (key.isNotBlank() && value != null && value.isFinite()) weights[key] = value
                }
                "a" -> parts.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { avoided += it }
            }
        }
        return TasteProfile(weights, avoided, dSum, dCount, events)
    }

    private fun clean(key: String) = key.replace('\t', ' ').replace('\n', ' ')
}
