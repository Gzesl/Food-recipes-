package com.example.domain

import com.example.data.local.PantryItemEntity
import com.example.data.local.PantryStatus
import com.example.data.local.RecipeIngredientEntity
import com.example.data.local.RecipeWithIngredients
import kotlin.math.abs
import kotlin.math.max

object IngredientNormalizer {

    private val DIACRITICS_REGEX = Regex("[\u064B-\u065F\u0670]")
    private val PUNCTUATION_REGEX = Regex("[^\\p{L}\\p{N}\\s]")
    private val MULTISPACE_REGEX = Regex("\\s+")

    private val DESCRIPTOR_WORDS = setOf(
        "طازج", "طازجه", "مفروم", "مفرومه", "مقطع", "مقطعه", "شرائح", "مبشور", "مبشوره",
        "مهروس", "مهروسه", "ناعم", "ناعمه", "خشن", "خشنه", "كبير", "كبيره", "صغير", "صغيره",
        "متوسط", "متوسطه", "مغسول", "منخول", "مسلوق", "محمص", "حلال", "عضوي", "بكر", "ممتاز"
    )

    private val CANONICAL_SYNONYMS = mapOf(
        "رز" to "ارز",
        "ارز بسمتي" to "ارز",
        "ارز مصري" to "ارز",
        "صدور دجاج" to "صدر دجاج",
        "فيليه دجاج" to "صدر دجاج",
        "فخذ دجاج" to "دجاج",
        "افخاذ دجاج" to "دجاج",
        "بصل ابيض" to "بصل",
        "بصل احمر" to "بصل",
        "فصوص ثوم" to "ثوم",
        "فص ثوم" to "ثوم",
        "سن ثوم" to "ثوم",
        "حبات طماطم" to "طماطم",
        "بندوره" to "طماطم",
        "زيت زيتون بكر" to "زيت زيتون",
        "ملح بحري" to "ملح",
        "ملح طعام" to "ملح",
        "سكر ابيض" to "سكر",
        "سكر ناعم" to "سكر",
        "بيضه" to "بيض",
        "بيضات" to "بيض",
        "لحم مفروم بقري" to "لحم بقري مفروم",
        "لحم عجل مفروم" to "لحم بقري مفروم",
        "معجون طماطم" to "صلصه طماطم",
        "رب بندوره" to "صلصه طماطم",
        "كزبرا" to "كزبره",
        "بقدونس مفروم" to "بقدونس"
    )

    fun normalizeKey(rawName: String): String {
        var s = rawName.trim().lowercase()
        s = DIACRITICS_REGEX.replace(s, "")
        s = s.replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ة', 'ه')
            .replace('ى', 'ي')
            .replace('ؤ', 'و')
            .replace('ئ', 'ي')
        s = PUNCTUATION_REGEX.replace(s, " ")
        val tokens = MULTISPACE_REGEX.split(s.trim())
            .filter { it.isNotBlank() }
            .map { token ->
                if (token.startsWith("ال") && token.length > 3) token.removePrefix("ال") else token
            }
            .filterNot { it in DESCRIPTOR_WORDS }
        val joined = tokens.joinToString(" ").trim()
        if (joined.isBlank()) return rawName.trim().lowercase()
        return CANONICAL_SYNONYMS[joined] ?: joined
    }

    fun normalizeUnit(rawUnit: String): String {
        val u = rawUnit.trim().lowercase()
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('ة', 'ه')
        return when {
            u in setOf("g", "gm", "gram", "grams", "جم", "غ", "جرام", "غرام") -> "جم"
            u in setOf("kg", "kilogram", "كجم", "كغ", "كيلو", "كيلوغرام", "كيلوجرام") -> "كجم"
            u in setOf("ml", "milliliter", "مل", "مليلتر", "ملل") -> "مل"
            u in setOf("l", "liter", "litre", "لتر", "ليتر") -> "لتر"
            u in setOf("tbsp", "tablespoon", "ملعقه كبيره", "م ك", "م.ك", "ملعقه طعام") -> "ملعقة كبيرة"
            u in setOf("tsp", "teaspoon", "ملعقه صغيره", "م ص", "م.ص", "ملعقه شاي") -> "ملعقة صغيرة"
            u in setOf("cup", "cups", "كوب", "اكواب", "كاس", "كاسه") -> "كوب"
            u in setOf("piece", "pieces", "pcs", "حبه", "حبات", "عدد", "قطعه", "قطع") -> "حبة"
            u in setOf("clove", "cloves", "فص", "فصوص") -> "فص"
            u in setOf("pinch", "dash", "رشه", "قليل", "حسب الرغبه") -> "رشة"
            u in setOf("can", "tin", "علبه", "عبوه") -> "علبة"
            u in setOf("bunch", "حزمه", "ضمه", "ربطه") -> "حزمة"
            u.isBlank() -> "حبة"
            else -> rawUnit.trim()
        }
    }

    /**
     * Converts quantity from [fromUnit] into [toUnit] if they share a physical dimension
     * (weight: جم/كجم, volume: مل/لتر/ملعقة صغيرة/ملعقة كبيرة/كوب).
     * Returns null if units are incompatible (e.g., حبة vs جم).
     */
    fun convertQuantity(quantity: Double, fromUnit: String, toUnit: String): Double? {
        val f = normalizeUnit(fromUnit)
        val t = normalizeUnit(toUnit)
        if (f == t) return quantity

        val weightToGrams = mapOf("جم" to 1.0, "كجم" to 1000.0)
        val fWeight = weightToGrams[f]
        val tWeight = weightToGrams[t]
        if (fWeight != null && tWeight != null) {
            return (quantity * fWeight) / tWeight
        }

        val volumeToMl = mapOf(
            "مل" to 1.0,
            "لتر" to 1000.0,
            "ملعقة صغيرة" to 5.0,
            "ملعقة كبيرة" to 15.0,
            "كوب" to 240.0
        )
        val fVol = volumeToMl[f]
        val tVol = volumeToMl[t]
        if (fVol != null && tVol != null) {
            return (quantity * fVol) / tVol
        }

        return null
    }

    fun formatQuantity(qty: Double): String {
        if (qty <= 0.0) return "0"
        val rounded = (qty * 100.0).toLong() / 100.0
        return if (abs(rounded - rounded.toLong()) < 0.01) {
            rounded.toLong().toString()
        } else {
            rounded.toString().trimEnd('0').trimEnd('.')
        }
    }

    fun computeStatus(quantity: Double, unit: String): String {
        if (quantity <= 0.001) return PantryStatus.OUT
        val u = normalizeUnit(unit)
        val low = when (u) {
            "جم" -> quantity <= 50.0
            "كجم" -> quantity <= 0.2
            "مل" -> quantity <= 50.0
            "لتر" -> quantity <= 0.2
            "كوب" -> quantity <= 0.5
            "ملعقة كبيرة", "ملعقة صغيرة" -> quantity <= 2.0
            else -> quantity <= 1.0
        }
        return if (low) PantryStatus.LOW else PantryStatus.AVAILABLE
    }
}

enum class StockMatchLevel {
    AVAILABLE,
    PARTIAL,
    MISSING
}

data class IngredientStockMatch(
    val ingredient: RecipeIngredientEntity,
    val level: StockMatchLevel,
    val availableQuantityInIngredientUnit: Double,
    val missingQuantityInIngredientUnit: Double,
    val pantryItem: PantryItemEntity?
)

data class RecipePantryMatch(
    val recipeId: Long,
    val availableCount: Int,
    val partialCount: Int,
    val missingCount: Int,
    val totalCount: Int,
    val readinessRatio: Float,
    val ingredientMatches: List<IngredientStockMatch>
)

object PantryMatcher {

    fun evaluateRecipe(
        recipeWithIngredients: RecipeWithIngredients,
        pantryItems: List<PantryItemEntity>
    ): RecipePantryMatch {
        val pantryByKey = pantryItems.associateBy { it.normalizedKey }
        val matches = recipeWithIngredients.ingredients
            .sortedBy { it.sortOrder }
            .map { ing ->
                val key = ing.normalizedKey.ifBlank { IngredientNormalizer.normalizeKey(ing.nameAr) }
                val pantry = pantryByKey[key]
                if (pantry == null || pantry.quantity <= 0.001 || pantry.status == PantryStatus.OUT) {
                    IngredientStockMatch(
                        ingredient = ing,
                        level = StockMatchLevel.MISSING,
                        availableQuantityInIngredientUnit = 0.0,
                        missingQuantityInIngredientUnit = ing.quantity,
                        pantryItem = pantry
                    )
                } else {
                    val converted = IngredientNormalizer.convertQuantity(
                        quantity = pantry.quantity,
                        fromUnit = pantry.unit,
                        toUnit = ing.unit
                    )
                    if (converted == null) {
                        // Incompatible units (e.g., رشة vs جم or حبة vs كوب): treat as available if non-empty
                        if (ing.unit == "رشة" || ing.quantity <= 0.0) {
                            IngredientStockMatch(
                                ingredient = ing,
                                level = StockMatchLevel.AVAILABLE,
                                availableQuantityInIngredientUnit = ing.quantity,
                                missingQuantityInIngredientUnit = 0.0,
                                pantryItem = pantry
                            )
                        } else {
                            IngredientStockMatch(
                                ingredient = ing,
                                level = StockMatchLevel.PARTIAL,
                                availableQuantityInIngredientUnit = 0.0,
                                missingQuantityInIngredientUnit = ing.quantity,
                                pantryItem = pantry
                            )
                        }
                    } else if (converted + 0.01 >= ing.quantity) {
                        IngredientStockMatch(
                            ingredient = ing,
                            level = StockMatchLevel.AVAILABLE,
                            availableQuantityInIngredientUnit = converted,
                            missingQuantityInIngredientUnit = 0.0,
                            pantryItem = pantry
                        )
                    } else {
                        val missing = max(0.0, ing.quantity - converted)
                        IngredientStockMatch(
                            ingredient = ing,
                            level = StockMatchLevel.PARTIAL,
                            availableQuantityInIngredientUnit = converted,
                            missingQuantityInIngredientUnit = missing,
                            pantryItem = pantry
                        )
                    }
                }
            }

        val available = matches.count { it.level == StockMatchLevel.AVAILABLE }
        val partial = matches.count { it.level == StockMatchLevel.PARTIAL }
        val missing = matches.count { it.level == StockMatchLevel.MISSING }
        val total = matches.size
        val ratio = if (total == 0) 0f else (available + partial * 0.5f) / total.toFloat()

        return RecipePantryMatch(
            recipeId = recipeWithIngredients.recipe.id,
            availableCount = available,
            partialCount = partial,
            missingCount = missing,
            totalCount = total,
            readinessRatio = ratio,
            ingredientMatches = matches
        )
    }
}
