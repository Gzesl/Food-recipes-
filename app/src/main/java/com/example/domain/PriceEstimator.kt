package com.example.domain

/**
 * Rough, offline shopping prices so "ميزانية المقاضي" works without any service. The user's own
 * prices always win: once a price is typed for an item it is remembered per unit and reused.
 * Default prices are typical Gulf supermarket prices and only meant as a starting estimate.
 */
object PriceEstimator {

    /** A price the user typed, kept per unit of that item. */
    data class Remembered(val unit: String, val pricePerUnit: Double)

    private data class Price(
        val words: List<String>,
        /** Per kilogram (or litre for liquids). */
        val perKg: Double,
        /** Per piece, when sold by the piece; null to use [pieceGrams]. */
        val perPiece: Double? = null,
        val pieceGrams: Double = 100.0
    )

    private val TABLE = listOf(
        Price(listOf("صدر دجاج", "فيليه دجاج"), 32.0),
        Price(listOf("دجاج"), 22.0, perPiece = 20.0),
        Price(listOf("لحم بقري مفروم", "لحم مفروم"), 45.0),
        Price(listOf("لحم غنم", "لحم ضان", "لحم خروف"), 60.0),
        Price(listOf("لحم"), 50.0),
        Price(listOf("سمك", "فيليه سمك", "سلمون"), 45.0),
        Price(listOf("روبيان", "جمبري"), 55.0),
        Price(listOf("ارز"), 8.0),
        Price(listOf("معكرونه", "مكرونه", "باستا", "سباغيتي", "اسباجتي"), 9.0),
        Price(listOf("دقيق", "طحين"), 4.0),
        Price(listOf("سكر"), 5.0),
        Price(listOf("ملح"), 3.0),
        Price(listOf("زيت زيتون"), 35.0),
        Price(listOf("زيت"), 9.0),
        Price(listOf("زبده"), 40.0),
        Price(listOf("حليب"), 6.0),
        Price(listOf("لبن", "زبادي"), 8.0),
        Price(listOf("كريمه", "قشطه"), 22.0),
        Price(listOf("جبن", "جبنه", "موزاريلا", "شيدر", "بارميزان"), 40.0),
        Price(listOf("بيض"), 30.0, perPiece = 0.8),
        Price(listOf("بصل"), 4.0, pieceGrams = 150.0),
        Price(listOf("ثوم"), 15.0, pieceGrams = 5.0),
        Price(listOf("طماطم"), 5.0, pieceGrams = 120.0),
        Price(listOf("صلصه طماطم", "معجون طماطم"), 12.0),
        Price(listOf("بطاطس", "بطاطا"), 4.0, pieceGrams = 180.0),
        Price(listOf("جزر"), 4.0, pieceGrams = 90.0),
        Price(listOf("خيار"), 6.0, pieceGrams = 120.0),
        Price(listOf("فلفل رومي", "فلفل حلو"), 10.0, pieceGrams = 150.0),
        Price(listOf("ليمون"), 8.0, pieceGrams = 80.0),
        Price(listOf("بقدونس", "كزبره", "نعناع", "شبت"), 20.0, perPiece = 1.5),
        Price(listOf("خبز", "توست"), 10.0, perPiece = 1.0),
        Price(listOf("بقسماط", "بانكو"), 20.0),
        Price(listOf("عسل"), 60.0),
        Price(listOf("فطر", "مشروم"), 25.0),
        Price(listOf("بهارات", "كمون", "كركم", "بابريكا", "شطه", "فلفل اسود", "قرفه", "هيل", "كاري"), 60.0),
        Price(listOf("ماء"), 1.0)
    )

    private fun fold(s: String) = IngredientConsolidator.fold(s)

    /** Grams (or ml) in an amount, or null for units that aren't a weight or volume. */
    private fun grams(quantity: Double, unit: String): Double? =
        IngredientNormalizer.convertQuantity(quantity, unit, "جم")
            ?: IngredientNormalizer.convertQuantity(quantity, unit, "مل")

    /** The estimated cost of [quantity] [unit] of an item, or null when there's nothing to go on. */
    fun estimate(
        key: String,
        name: String,
        quantity: Double,
        unit: String,
        memory: Map<String, Remembered> = emptyMap()
    ): Double? {
        if (quantity <= 0.0) return null
        val normUnit = IngredientNormalizer.normalizeUnit(unit)
        memory[key]?.let { r ->
            val inRememberedUnit = IngredientNormalizer.convertQuantity(quantity, normUnit, r.unit)
            if (inRememberedUnit != null) return round(inRememberedUnit * r.pricePerUnit)
        }
        if (normUnit == "رشة") return 0.0
        val folded = fold(name)
        val price = TABLE.firstOrNull { p -> p.words.any { folded.contains(it) } } ?: return null
        val g = grams(quantity, normUnit)
        return round(
            when {
                g != null -> g / 1000.0 * price.perKg
                price.perPiece != null -> quantity * price.perPiece
                else -> quantity * price.pieceGrams / 1000.0 * price.perKg
            }
        )
    }

    /** What to remember when the user types [total] for [quantity] [unit]. */
    fun remember(total: Double, quantity: Double, unit: String): Remembered? {
        if (total <= 0.0 || quantity <= 0.0) return null
        return Remembered(IngredientNormalizer.normalizeUnit(unit), total / quantity)
    }

    private fun round(v: Double) = Math.round(v * 4.0) / 4.0

    /** "12.5" without trailing zeros. */
    fun format(v: Double): String =
        if (v == Math.floor(v)) v.toLong().toString() else String.format(java.util.Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')
}

/** Spotting the kitchen tools a recipe needs, from its steps. */
object ApplianceDetector {

    data class Appliance(val id: String, val label: String, val words: List<String>)

    val ALL = listOf(
        Appliance("oven", "فرن", listOf("فرن", "الفرن", "اخبز", "اخبزي", "اخبزيه", "شوي في الفرن", "حمّر في الفرن")),
        Appliance("airfryer", "قلاية هوائية", listOf("قلايه هوائيه", "القلايه الهوائيه", "اير فراير", "air fryer")),
        Appliance("microwave", "مايكرويف", listOf("مايكرويف", "ميكرويف", "الميكروويف", "ميكروويف")),
        Appliance("pressure", "قدر ضغط", listOf("قدر ضغط", "طنجره ضغط", "حله ضغط", "قدر الضغط", "طنجره الضغط")),
        Appliance("blender", "خلاط / محضرة طعام", listOf("خلاط", "الخلاط", "محضره", "محضره الطعام", "اخلط في الخلاط", "اطحن في")),
        Appliance("grill", "شواية", listOf("شوايه", "الشوايه", "على الفحم", "جريل", "شواية"))
    )

    /** Ids of the tools the steps mention. */
    fun required(steps: List<String>): Set<String> {
        val text = steps.joinToString(" ") { IngredientConsolidator.fold(it) }
        return ALL.filter { a -> a.words.any { text.contains(IngredientConsolidator.fold(it)) } }.map { it.id }.toSet()
    }

    /** Tools the recipe needs that the user hasn't got. An empty [owned] means "not set": nothing is missing. */
    fun missing(steps: List<String>, owned: Set<String>): List<Appliance> {
        if (owned.isEmpty()) return emptyList()
        val need = required(steps)
        return ALL.filter { it.id in need && it.id !in owned }
    }
}
