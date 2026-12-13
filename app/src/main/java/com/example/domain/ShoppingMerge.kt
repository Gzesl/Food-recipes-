package com.example.domain

import kotlin.math.max

/**
 * Combines what several recipes need into one shopping list: the same item from different
 * recipes becomes one line with the quantities added up, and what the pantry already holds is
 * taken off.
 */
object ShoppingMerge {

    data class Need(
        val key: String,
        val name: String,
        val quantity: Double,
        val unit: String,
        val recipeTitle: String,
        val halalNote: String = ""
    )

    data class Stock(val key: String, val quantity: Double, val unit: String)

    data class Line(
        val key: String,
        val name: String,
        val quantity: Double,
        val unit: String,
        val recipeTitles: List<String>,
        val halalNote: String
    )

    fun merge(needs: List<Need>, pantry: List<Stock>): List<Line> {
        val lines = mutableListOf<Line>()
        for (need in needs) {
            if (need.quantity <= 0.0) continue
            val unit = IngredientNormalizer.normalizeUnit(need.unit)
            val index = lines.indexOfFirst { l ->
                l.key == need.key && IngredientNormalizer.convertQuantity(need.quantity, unit, l.unit) != null
            }
            if (index >= 0) {
                val line = lines[index]
                val add = IngredientNormalizer.convertQuantity(need.quantity, unit, line.unit) ?: 0.0
                lines[index] = line.copy(
                    quantity = line.quantity + add,
                    recipeTitles = (line.recipeTitles + need.recipeTitle).distinct(),
                    halalNote = line.halalNote.ifBlank { need.halalNote }
                )
            } else {
                lines += Line(need.key, need.name, need.quantity, unit, listOf(need.recipeTitle), need.halalNote)
            }
        }

        val stockByKey = pantry.groupBy { it.key }
        return lines.mapNotNull { line ->
            var remaining = line.quantity
            var anyStock = false
            for (s in stockByKey[line.key].orEmpty()) {
                if (s.quantity <= 0.0) continue
                anyStock = true
                val have = IngredientNormalizer.convertQuantity(s.quantity, s.unit, line.unit)
                remaining = if (have == null) {
                    // Can't compare units (e.g. pieces vs grams): a pinch is covered, the rest is still bought.
                    if (line.unit == "رشة") 0.0 else remaining
                } else {
                    max(0.0, remaining - have)
                }
            }
            if (anyStock && line.unit == "رشة") remaining = 0.0
            if (remaining <= 0.009) null else line.copy(quantity = ServingScaler.friendlyRound(remaining, line.unit))
        }
    }
}
