package com.example.domain

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToLong

/** Scales ingredient quantities to a new number of servings and rounds them the way cooks write them. */
object ServingScaler {

    fun factor(baseServings: Int, servings: Int): Double =
        if (baseServings <= 0 || servings <= 0) 1.0 else servings.toDouble() / baseServings

    fun scale(quantity: Double, factor: Double, unit: String): Double {
        if (quantity <= 0.0) return quantity
        if (abs(factor - 1.0) < 1e-9) return quantity
        return friendlyRound(quantity * factor, unit)
    }

    /** Rounds to steps that make sense for the unit: whole grams, half pieces, quarter cups. */
    fun friendlyRound(quantity: Double, unit: String): Double {
        if (quantity <= 0.0) return 0.0
        val step = when (IngredientNormalizer.normalizeUnit(unit)) {
            "جم", "مل" -> when {
                quantity >= 1000 -> 50.0
                quantity >= 500 -> 25.0
                quantity >= 20 -> 5.0
                else -> 1.0
            }
            "كجم", "لتر" -> if (quantity >= 2) 0.25 else 0.05
            "كوب", "ملعقة كبيرة", "ملعقة صغيرة" -> 0.25
            "رشة" -> 1.0
            else -> 0.5 // pieces, cloves, cans, bunches
        }
        val rounded = (quantity / step).roundToLong() * step
        return if (rounded <= 0.0) step else rounded
    }

    /** "1½", "¾", "250" — fractions shown as cooks write them. */
    fun format(quantity: Double): String {
        if (quantity <= 0.0) return "0"
        val whole = floor(quantity).toLong()
        val frac = quantity - whole
        val symbol = FRACTIONS.firstOrNull { abs(it.first - frac) < 0.02 }?.second
        return when {
            frac < 0.02 -> whole.toString()
            frac > 0.98 -> (whole + 1).toString()
            symbol != null -> if (whole == 0L) symbol else "$whole$symbol"
            else -> IngredientNormalizer.formatQuantity(quantity)
        }
    }

    private val FRACTIONS = listOf(
        0.25 to "¼", 0.5 to "½", 0.75 to "¾", 1.0 / 3 to "⅓", 2.0 / 3 to "⅔"
    )
}
