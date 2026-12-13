package com.example.domain

import kotlin.math.roundToInt

/**
 * Rough calories and protein per serving from the ingredient list, using a small offline table.
 * Only shown when most of the recipe's weight-bearing ingredients are recognised.
 */
object NutritionEstimator {

    data class Item(val name: String, val quantity: Double, val unit: String)

    data class Estimate(val caloriesPerServing: Int, val proteinPerServing: Int, val coverage: Double)

    private data class Food(
        val keys: List<String>,
        val kcal100: Double,
        val protein100: Double,
        /** Grams in one piece (حبة), when that makes sense. */
        val pieceGrams: Double = 100.0,
        /** Grams in one cup. */
        val cupGrams: Double = 200.0
    )

    private val FOODS = listOf(
        Food(listOf("صدر دجاج", "صدور دجاج"), 165.0, 31.0, pieceGrams = 200.0),
        Food(listOf("دجاج", "فراخ"), 215.0, 25.0, pieceGrams = 1200.0),
        Food(listOf("لحم مفروم", "لحم بقري مفروم"), 250.0, 26.0),
        Food(listOf("لحم", "لحمه", "غنم", "عجل"), 230.0, 26.0),
        Food(listOf("سمك", "فيليه سمك", "سلمون", "هامور"), 160.0, 22.0, pieceGrams = 250.0),
        Food(listOf("روبيان", "جمبري"), 100.0, 24.0, pieceGrams = 15.0),
        Food(listOf("تونه"), 130.0, 28.0, pieceGrams = 140.0),
        Food(listOf("بيض", "بيضه"), 145.0, 13.0, pieceGrams = 55.0),
        Food(listOf("ارز", "رز"), 360.0, 7.0, cupGrams = 190.0),
        Food(listOf("معكرونه", "مكرونه", "باستا", "سباغيتي"), 360.0, 12.0, cupGrams = 100.0),
        Food(listOf("برغل"), 340.0, 12.0, cupGrams = 140.0),
        Food(listOf("طحين", "دقيق"), 364.0, 10.0, cupGrams = 125.0),
        Food(listOf("شوفان"), 380.0, 13.0, cupGrams = 90.0),
        Food(listOf("عدس"), 350.0, 25.0, cupGrams = 190.0),
        Food(listOf("حمص"), 360.0, 19.0, cupGrams = 165.0),
        Food(listOf("فول"), 110.0, 8.0, pieceGrams = 400.0, cupGrams = 170.0),
        Food(listOf("خبز", "تورتيلا", "صامولي"), 270.0, 9.0, pieceGrams = 60.0),
        Food(listOf("بطاطس", "بطاطا"), 77.0, 2.0, pieceGrams = 170.0, cupGrams = 150.0),
        Food(listOf("بصل"), 40.0, 1.1, pieceGrams = 110.0, cupGrams = 160.0),
        Food(listOf("طماطم", "بندوره"), 18.0, 0.9, pieceGrams = 120.0, cupGrams = 180.0),
        Food(listOf("جزر"), 41.0, 0.9, pieceGrams = 60.0, cupGrams = 128.0),
        Food(listOf("كوسه", "باذنجان", "فلفل رومي", "خيار", "ملفوف", "قرنبيط", "بروكلي"), 25.0, 1.2, pieceGrams = 200.0, cupGrams = 100.0),
        Food(listOf("فطر", "مشروم"), 22.0, 3.0, pieceGrams = 20.0, cupGrams = 70.0),
        Food(listOf("ذره", "بازلاء"), 85.0, 4.0, cupGrams = 150.0),
        Food(listOf("حليب"), 60.0, 3.3, cupGrams = 245.0),
        Food(listOf("زبادي", "لبن"), 60.0, 3.5, pieceGrams = 170.0, cupGrams = 245.0),
        Food(listOf("قشطه", "كريمه طبخ", "كريمه"), 300.0, 2.5, pieceGrams = 170.0, cupGrams = 240.0),
        Food(listOf("جبن", "جبنه", "موزاريلا", "شيدر"), 330.0, 23.0, pieceGrams = 30.0, cupGrams = 110.0),
        Food(listOf("زبده"), 717.0, 0.9, cupGrams = 227.0),
        Food(listOf("سمن"), 880.0, 0.0, cupGrams = 205.0),
        Food(listOf("زيت"), 884.0, 0.0, cupGrams = 218.0),
        Food(listOf("سكر"), 387.0, 0.0, cupGrams = 200.0),
        Food(listOf("عسل"), 304.0, 0.3, cupGrams = 340.0),
        Food(listOf("تمر"), 280.0, 2.5, pieceGrams = 8.0, cupGrams = 150.0),
        Food(listOf("مكسرات", "لوز", "كاجو", "فستق", "جوز"), 600.0, 20.0, pieceGrams = 1.5, cupGrams = 140.0),
        Food(listOf("طحينه"), 595.0, 17.0, cupGrams = 240.0),
        Food(listOf("شوكولاته"), 540.0, 6.0, pieceGrams = 100.0, cupGrams = 170.0)
    )

    /** Seasonings and liquids that add little and should not count against coverage. */
    private val NEGLIGIBLE = listOf(
        "ملح", "فلفل اسود", "بهارات", "كمون", "كركم", "بابريكا", "قرفه", "هيل", "زعفران", "ماء", "مويه",
        "ثوم", "زنجبيل", "بقدونس", "كزبره", "نعناع", "شبت", "ليمون", "خل", "صويا", "مرق", "ماجي",
        "خميره", "بيكنج", "فانيلا", "شطه", "فلفل حار", "ورق غار", "كاري", "ثلج"
    )

    fun estimate(items: List<Item>, servings: Int): Estimate? {
        if (items.isEmpty() || servings <= 0) return null
        var kcal = 0.0
        var protein = 0.0
        var counted = 0
        var relevant = 0
        for (item in items) {
            val name = RecipeQualityCheck.fold(item.name)
            val food = FOODS.firstOrNull { f -> f.keys.any { k -> name.contains(k) } }
            if (food == null && NEGLIGIBLE.any { name.contains(it) }) continue
            relevant++
            if (food == null) continue
            val grams = grams(item.quantity, item.unit, food) ?: continue
            kcal += food.kcal100 * grams / 100.0
            protein += food.protein100 * grams / 100.0
            counted++
        }
        if (counted == 0) return null
        val coverage = counted.toDouble() / relevant.coerceAtLeast(1)
        if (coverage < 0.6) return null
        return Estimate(
            caloriesPerServing = (kcal / servings).roundToInt(),
            proteinPerServing = (protein / servings).roundToInt(),
            coverage = coverage
        )
    }

    private fun grams(quantity: Double, unit: String, food: Food): Double? {
        if (quantity <= 0.0) return null
        return when (IngredientNormalizer.normalizeUnit(unit)) {
            "جم" -> quantity
            "كجم" -> quantity * 1000
            "مل" -> quantity * food.cupGrams / 240.0
            "لتر" -> quantity * 1000 * food.cupGrams / 240.0
            "كوب" -> quantity * food.cupGrams
            "ملعقة كبيرة" -> quantity * food.cupGrams / 16.0
            "ملعقة صغيرة" -> quantity * food.cupGrams / 48.0
            "حبة", "فص" -> quantity * food.pieceGrams
            "علبة" -> quantity * 400.0
            "رشة" -> 0.0
            else -> null
        }
    }
}
