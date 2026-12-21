package com.example.domain

/**
 * Reads a recipe pasted from an Instagram/TikTok caption or comment, offline: the title, the
 * ingredient groups as the author wrote them ("CHICKEN", "PASTA & SAUCE"…) and the steps.
 * Amounts are taken exactly as written; nothing is estimated.
 */
object CaptionParser {

    data class Line(val section: String, val name: String, val quantity: Double, val unit: String, val hasAmount: Boolean)

    data class Parsed(val title: String, val ingredients: List<Line>, val steps: List<String>) {
        val sections: List<String> get() = ingredients.map { it.section }.filter { it.isNotBlank() }.distinct()
        val looksLikeRecipe: Boolean get() = ingredients.size >= 2
    }

    private val BULLET = Regex("^[\\s\\-–—•·*▪▫◦●○✓✔☑️➤►▶→✅🔸🔹⭐️]+")
    private val STEP_NUMBER = Regex("^(?:step\\s*)?\\d{1,2}\\s*[.)\\-:]\\s+", RegexOption.IGNORE_CASE)
    private val EMOJI = Regex("[\\x{1F000}-\\x{1FAFF}\\x{2600}-\\x{27BF}\\x{FE0F}\\x{200D}]")
    private val AMOUNT = Regex(
        "^((?:\\d+[\\d.,/٫]*|[٠-٩۰-۹]+[٠-٩۰-۹.,/٫]*)(?:\\s+\\d+/\\d+)?\\s*[½⅓⅔¼¾⅛]?|[½⅓⅔¼¾⅛])" +
            "(?:\\s*(?:-|–|to|الى|إلى)\\s*\\d+[\\d.,/]*)?\\s*"
    )

    private val INGREDIENT_HEADERS = setOf("ingredients", "ingredient", "المكونات", "المقادير", "مكونات", "مقادير", "you will need", "what you need")
    private val STEP_HEADERS = setOf(
        "instructions", "method", "directions", "steps", "how to make", "how to", "preparation", "recipe",
        "الطريقة", "طريقة التحضير", "طريقه التحضير", "التحضير", "الخطوات", "طريقة العمل", "طريقه العمل"
    )

    /** Units as written in captions, mapped to the app's units. Longest first. */
    private val UNITS = listOf(
        "tablespoons" to "ملعقة كبيرة", "tablespoon" to "ملعقة كبيرة", "tbsps" to "ملعقة كبيرة", "tbsp" to "ملعقة كبيرة", "tbs" to "ملعقة كبيرة", "Tbsp" to "ملعقة كبيرة",
        "teaspoons" to "ملعقة صغيرة", "teaspoon" to "ملعقة صغيرة", "tsps" to "ملعقة صغيرة", "tsp" to "ملعقة صغيرة",
        "cups" to "كوب", "cup" to "كوب", "c." to "كوب",
        "kilograms" to "كجم", "kilogram" to "كجم", "kg" to "كجم",
        "grams" to "جم", "gram" to "جم", "gr" to "جم", "g" to "جم",
        "millilitres" to "مل", "milliliters" to "مل", "ml" to "مل",
        "litres" to "لتر", "liters" to "لتر", "litre" to "لتر", "liter" to "لتر", "l" to "لتر",
        "ounces" to "جم:28.35", "ounce" to "جم:28.35", "oz" to "جم:28.35",
        "pounds" to "جم:453.6", "pound" to "جم:453.6", "lbs" to "جم:453.6", "lb" to "جم:453.6",
        "cloves" to "فص", "clove" to "فص", "pinch" to "رشة", "dash" to "رشة",
        "cans" to "علبة", "can" to "علبة", "tins" to "علبة", "tin" to "علبة",
        "bunch" to "حزمة", "pieces" to "حبة", "piece" to "حبة", "pcs" to "حبة",
        "ملاعق كبيرة" to "ملعقة كبيرة", "ملعقة كبيرة" to "ملعقة كبيرة", "ملعقه كبيره" to "ملعقة كبيرة", "م.ك" to "ملعقة كبيرة", "م ك" to "ملعقة كبيرة",
        "ملاعق صغيرة" to "ملعقة صغيرة", "ملعقة صغيرة" to "ملعقة صغيرة", "ملعقه صغيره" to "ملعقة صغيرة", "م.ص" to "ملعقة صغيرة", "م ص" to "ملعقة صغيرة",
        "ملعقة" to "ملعقة كبيرة", "ملاعق" to "ملعقة كبيرة",
        "أكواب" to "كوب", "اكواب" to "كوب", "كوب" to "كوب", "كاسات" to "كوب", "كاس" to "كوب",
        "كيلو" to "كجم", "كجم" to "كجم", "غرام" to "جم", "جرام" to "جم", "جم" to "جم", "غ" to "جم",
        "مل" to "مل", "لتر" to "لتر", "فصوص" to "فص", "فص" to "فص", "حبات" to "حبة", "حبة" to "حبة", "حبه" to "حبة",
        "علب" to "علبة", "علبة" to "علبة", "رشة" to "رشة", "رشه" to "رشة", "حزمة" to "حزمة", "ربطة" to "حزمة"
    )

    /** Common English group names, translated word by word. */
    private val SECTION_WORDS = mapOf(
        "chicken" to "الدجاج", "beef" to "اللحم", "meat" to "اللحم", "lamb" to "لحم الغنم", "fish" to "السمك",
        "shrimp" to "الروبيان", "pasta" to "المكرونة", "noodles" to "النودلز", "rice" to "الأرز", "sauce" to "الصلصة",
        "seasoning" to "بهارات", "seasonings" to "بهارات", "spices" to "بهارات", "spice" to "بهارات", "mix" to "خلطة",
        "marinade" to "التتبيلة", "dressing" to "الصوص", "topping" to "الإضافات", "toppings" to "الإضافات",
        "garnish" to "التزيين", "breading" to "التغليف", "coating" to "التغليف", "crust" to "الطبقة المقرمشة",
        "filling" to "الحشوة", "stuffing" to "الحشوة", "dough" to "العجينة", "batter" to "الخليط", "glaze" to "الصوص اللامع",
        "salad" to "السلطة", "veggies" to "الخضار", "vegetables" to "الخضار", "base" to "القاعدة", "cream" to "الكريمة",
        "frosting" to "الكريمة", "syrup" to "الشيرة", "soup" to "الشوربة", "potatoes" to "البطاطس", "bread" to "الخبز",
        "hot" to "الحار", "honey" to "العسل", "garlic" to "الثوم", "butter" to "الزبدة", "cheese" to "الجبن",
        "nashville" to "ناشفيل", "bowl" to "الطبق", "assembly" to "التجميع", "serving" to "للتقديم", "other" to "أخرى"
    )

    fun parse(text: String): Parsed {
        val rawLines = text.replace("\r", "").split('\n').map { it.trim() }
        var section = ""
        var inSteps = false
        var title = ""
        val ingredients = mutableListOf<Line>()
        val steps = mutableListOf<String>()

        for (raw in rawLines) {
            if (raw.isBlank()) continue
            val noEmoji = EMOJI.replace(raw, " ").trim()
            if (noEmoji.isBlank()) continue
            // Hashtag and mention lines carry no recipe.
            if (noEmoji.split(Regex("\\s+")).all { it.startsWith("#") || it.startsWith("@") }) continue
            val header = headerOf(noEmoji)
            if (header != null) {
                val folded = IngredientConsolidator.fold(header).lowercase()
                val stepHeaders = STEP_HEADERS.map { IngredientConsolidator.fold(it) }
                when {
                    folded in stepHeaders || stepHeaders.any { folded.startsWith(it) && folded.length <= it.length + 3 } -> inSteps = true
                    folded in INGREDIENT_HEADERS.map { IngredientConsolidator.fold(it) } -> { inSteps = false; section = "" }
                    else -> { inSteps = false; section = translateSection(header) }
                }
                continue
            }
            val stripped = BULLET.replace(noEmoji, "").trim()
            if (stripped.isBlank()) continue
            val numberedStep = STEP_NUMBER.containsMatchIn(stripped)
            if (inSteps || (numberedStep && stripped.length > 40)) {
                steps += STEP_NUMBER.replace(stripped, "").trim()
                continue
            }
            val line = ingredientOf(stripped, section)
            if (line != null && (line.hasAmount || noEmoji != stripped || section.isNotBlank() || ingredients.isNotEmpty())) {
                // A long sentence without an amount is prose, not an ingredient.
                if (!line.hasAmount && stripped.split(' ').size > 6) {
                    if (title.isBlank() && ingredients.isEmpty()) title = stripped.take(60) else if (ingredients.isNotEmpty()) steps += stripped
                    continue
                }
                ingredients += line
            } else if (title.isBlank() && ingredients.isEmpty()) {
                title = stripped.trimEnd(':', '!', '.').take(60)
            }
        }
        return Parsed(title, ingredients, steps)
    }

    /** "CHICKEN:", "Pasta & Sauce:", "For the sauce", "الصلصة:" → the header text; null for an ordinary line. */
    private fun headerOf(line: String): String? {
        val body = BULLET.replace(line, "").trim()
        if (body.isEmpty() || body.length > 40) return null
        if (AMOUNT.containsMatchIn(body) && body.first().isDigit()) return null
        val endsWithColon = body.endsWith(":") || body.endsWith("：")
        val text = body.trimEnd(':', '：', '-', ' ').trim()
        if (text.isEmpty()) return null
        val latin = text.filter { it.isLetter() }
        val allCaps = latin.isNotEmpty() && latin.all { it in 'A'..'Z' } && latin.length >= 3
        val forThe = text.lowercase().startsWith("for the ")
        return if (endsWithColon || allCaps || forThe) text else null
    }

    fun translateSection(header: String): String {
        var t = header.trim().trimEnd(':').trim()
        val lower = t.lowercase()
        if (t.any { it in '\u0600'..'\u06FF' }) {
            // Already Arabic: "للصلصة" → "الصلصة".
            return if (t.startsWith("لل")) "ال" + t.drop(2) else t
        }
        t = lower.removePrefix("for the ").removePrefix("for ").replace("&", " and ").replace("+", " and ")
        val parts = t.split(Regex("\\s+and\\s+|,")).map { it.trim() }.filter { it.isNotEmpty() }
        val translated = parts.map { part ->
            val words = part.split(Regex("\\s+")).filter { it.isNotBlank() }
            val mapped = words.map { SECTION_WORDS[it] }
            if (mapped.all { it != null }) {
                // "sauce seasonings" → "بهارات الصلصة": the describing word comes first in Arabic.
                mapped.filterNotNull().reversed().joinToString(" ")
            } else part.replaceFirstChar { it.uppercase() }
        }
        return translated.joinToString(" و")
    }

    private fun ingredientOf(text: String, section: String): Line? {
        var rest = text.trimEnd('.', ',', '،', ';')
        var quantity = 0.0
        var hasAmount = false
        val m = AMOUNT.find(rest)
        if (m != null && m.range.first == 0) {
            val amountText = m.groupValues[1].trim()
            QuantityParser.parse(amountText)?.let { quantity = it; hasAmount = true }
            rest = rest.substring(m.range.last + 1).trim()
        }
        var unit = ""
        var factor = 1.0
        if (hasAmount) {
            val lower = rest.lowercase()
            for ((word, mapped) in UNITS) {
                val w = word.lowercase()
                if (lower == w || lower.startsWith("$w ") || lower.startsWith("$w.") || lower.startsWith("$w,")) {
                    val parts = mapped.split(':')
                    unit = parts[0]
                    factor = parts.getOrNull(1)?.toDoubleOrNull() ?: 1.0
                    rest = rest.substring(word.length).trimStart('.', ',', ' ')
                    break
                }
            }
            rest = rest.removePrefix("of ").removePrefix("من ").trim()
        }
        // "(about 500g)" and similar asides stay out of the name.
        val name = rest.replace(Regex("\\s*\\([^)]*\\)"), "").trim().trimEnd(',', '،')
        if (name.isBlank() || name.length > 80) return null
        return Line(
            section = section,
            name = name,
            quantity = if (hasAmount) quantity * factor else 1.0,
            unit = when {
                unit.isNotBlank() -> unit
                hasAmount -> "حبة"
                else -> "رشة"
            },
            hasAmount = hasAmount
        )
    }
}
