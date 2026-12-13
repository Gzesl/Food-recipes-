package com.example.domain

/**
 * Cross-checks a recipe's ingredient list against its preparation steps, so mistakes from
 * automatic extraction stand out: an item the steps use but the list forgot, a listed item the
 * steps never mention, and quantities that were estimated rather than read from the source.
 */
object RecipeQualityCheck {

    data class Ingredient(val name: String, val isEstimated: Boolean)

    data class Report(
        /** Listed ingredients whose quantity was estimated. */
        val estimated: List<String>,
        /** Common ingredients named in the steps but absent from the list. */
        val missingFromList: List<String>,
        /** Listed ingredients the steps never mention. */
        val unusedInSteps: List<String>,
        /** For each step index, the missing ingredients it names. */
        val missingByStep: Map<Int, List<String>>
    ) {
        val issueCount: Int get() = estimated.size + missingFromList.size + unusedInSteps.size
        val isClean: Boolean get() = issueCount == 0
    }

    fun check(ingredients: List<Ingredient>, steps: List<String>): Report {
        val estimated = ingredients.filter { it.isEstimated }.map { it.name }

        val stepTokens = steps.map { tokens(it) }
        val allStepTokens = stepTokens.flatten().toSet()
        val listedTokens = ingredients.map { ing -> significantTokens(ing.name) }
        val allListedTokens = listedTokens.flatten().toSet()

        // Items listed but never used: none of their meaningful words appear in any step.
        val unused = if (steps.isEmpty()) emptyList() else ingredients.filterIndexed { i, ing ->
            val words = listedTokens[i]
            words.isNotEmpty() && !isPantryBasic(ing.name) && words.none { w -> mentioned(w, allStepTokens) }
        }.map { it.name }

        // Items used but not listed: a known ingredient word in the steps with no listed match.
        val missingByStep = linkedMapOf<Int, List<String>>()
        val missing = linkedSetOf<String>()
        stepTokens.forEachIndexed { index, tokensInStep ->
            val found = KNOWN.filter { (key, _) ->
                val keyWords = key.split(' ')
                keyWords.all { w -> namedInStep(w, tokensInStep) } &&
                    keyWords.none { w -> mentioned(w, allListedTokens) || allListedTokens.any { it.startsWith(w) || w.startsWith(it) && it.length >= 3 } }
            }.map { it.value }
            // Prefer the longer name when both "زيت" and "زيت زيتون" match.
            val pruned = found.filter { name -> found.none { other -> other != name && other.contains(name) } }
            if (pruned.isNotEmpty()) {
                missingByStep[index] = pruned
                missing.addAll(pruned)
            }
        }

        return Report(
            estimated = estimated,
            missingFromList = missing.toList(),
            unusedInSteps = unused,
            missingByStep = missingByStep
        )
    }

    /**
     * Whether a saved recipe looks incomplete enough to be worth completing: very few
     * ingredients or steps, steps that are too short to cook from, or items the steps use but the
     * list lacks.
     */
    fun needsCompletion(ingredientCount: Int, steps: List<String>, report: Report): Boolean =
        ingredientCount < MIN_INGREDIENTS ||
            steps.size < MIN_STEPS ||
            steps.sumOf { it.length } < MIN_STEP_CHARS ||
            report.missingFromList.isNotEmpty() ||
            report.unusedInSteps.size >= 2

    private const val MIN_INGREDIENTS = 4
    private const val MIN_STEPS = 4
    private const val MIN_STEP_CHARS = 140

    // ---- text folding ----

    private val DIACRITICS = Regex("[ً-ٰٟـ]")
    private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")

    fun fold(text: String): String = DIACRITICS.replace(text.lowercase(), "")
        .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
        .replace('ة', 'ه').replace('ى', 'ي').replace('ؤ', 'و').replace('ئ', 'ي')

    /** Step words with common attached prefixes removed ("والبصل" -> "بصل"). */
    private fun tokens(text: String): Set<String> {
        val out = HashSet<String>()
        NON_WORD.split(fold(text)).filter { it.isNotBlank() }.forEach { raw ->
            out.add(raw)
            stripPrefixes(raw).forEach { out.add(it) }
        }
        return out
    }

    private fun stripPrefixes(word: String): List<String> {
        val variants = mutableListOf<String>()
        var w = word
        for (p in listOf("و", "ف")) if (w.length > 3 && w.startsWith(p)) { w = w.substring(1); variants.add(w) }
        for (p in listOf("بال", "كال", "لل", "ال", "ب", "ل", "ك")) {
            if (w.length > p.length + 2 && w.startsWith(p)) { variants.add(w.substring(p.length)); break }
        }
        return variants
    }

    private fun significantTokens(name: String): List<String> =
        NON_WORD.split(fold(name))
            .map { if (it.startsWith("ال") && it.length > 4) it.substring(2) else it }
            .filter { it.length >= 3 && it !in DESCRIPTORS }

    /** True if [word] (or its plural/feminine form) appears among [tokens]. */
    private fun mentioned(word: String, tokens: Set<String>): Boolean {
        if (word in tokens) return true
        if (word.length < 3) return false
        return tokens.any { t ->
            t.length >= 3 && (t.startsWith(word) && t.length - word.length <= 3 ||
                word.startsWith(t) && word.length - t.length <= 2 && t.length >= 4)
        }
    }

    /** A known ingredient word written in a step, allowing only a short ending ("طماطم" -> "الطماطمة"). */
    private fun namedInStep(word: String, tokens: Set<String>): Boolean =
        tokens.any { t -> t == word || (word.length >= 3 && t.startsWith(word) && t.length - word.length <= 2) }

    private fun isPantryBasic(name: String): Boolean {
        val f = fold(name)
        return BASICS.any { f.contains(it) }
    }

    /** Things often listed "to taste" and fine to leave out of the steps. */
    private val BASICS = listOf("ملح", "فلفل اسود", "ماء", "مويه", "ثلج", "زيت للقلي")

    private val DESCRIPTORS = setOf(
        "طازج", "طازجه", "مفروم", "مفرومه", "مقطع", "مقطعه", "شرائح", "مبشور", "مبشوره", "مهروس",
        "ناعم", "ناعمه", "كبير", "كبيره", "صغير", "صغيره", "متوسط", "متوسطه", "حلال", "حسب", "الرغبه",
        "مكعبات", "حبات", "حبه", "كوب", "ملعقه", "ملاعق", "جرام", "غرام"
    )

    /** Folded keyword -> display name, for ingredients worth flagging when the list misses them. */
    private val KNOWN: Map<String, String> = listOf(
        "بصل" to "بصل", "ثوم" to "ثوم", "طماطم" to "طماطم", "بندوره" to "طماطم",
        "بطاطس" to "بطاطس", "بطاطا" to "بطاطس", "جزر" to "جزر", "كوسه" to "كوسة", "باذنجان" to "باذنجان",
        "فلفل رومي" to "فلفل رومي", "فلفل حار" to "فلفل حار", "خيار" to "خيار", "خس" to "خس",
        "ليمون" to "ليمون", "بقدونس" to "بقدونس", "كزبره" to "كزبرة", "نعناع" to "نعناع", "شبت" to "شبت",
        "زنجبيل" to "زنجبيل", "فطر" to "فطر", "مشروم" to "فطر", "ذره" to "ذرة", "بازلاء" to "بازلاء",
        "دجاج" to "دجاج", "لحم" to "لحم", "سمك" to "سمك", "روبيان" to "روبيان", "جمبري" to "روبيان",
        "بيض" to "بيض", "حليب" to "حليب", "لبن" to "لبن", "زبادي" to "زبادي", "قشطه" to "قشطة",
        "كريمه" to "كريمة", "زبده" to "زبدة", "سمن" to "سمن", "جبن" to "جبن", "جبنه" to "جبن",
        "زيت زيتون" to "زيت زيتون", "زيت" to "زيت", "ارز" to "أرز", "رز" to "أرز",
        "طحين" to "طحين", "دقيق" to "طحين", "سكر" to "سكر", "عسل" to "عسل", "خميره" to "خميرة",
        "بيكنج باودر" to "بيكنج باودر", "نشا" to "نشا", "معكرونه" to "معكرونة", "مكرونه" to "معكرونة",
        "برغل" to "برغل", "عدس" to "عدس", "حمص" to "حمص", "فول" to "فول", "شوفان" to "شوفان",
        "كمون" to "كمون", "كركم" to "كركم", "بابريكا" to "بابريكا", "قرفه" to "قرفة", "هيل" to "هيل",
        "زعفران" to "زعفران", "بهارات" to "بهارات", "كاري" to "كاري", "شطه" to "شطة",
        "معجون طماطم" to "معجون طماطم", "صلصه" to "صلصة", "مرق" to "مرق", "ماجي" to "مرق",
        "خل" to "خل", "صويا" to "صويا", "طحينه" to "طحينة", "مايونيز" to "مايونيز", "كاتشب" to "كاتشب",
        "بقسماط" to "بقسماط", "بانكو" to "بانكو", "فتات الخبز" to "بقسماط",
        "بارميزان" to "جبن بارميزان", "موزاريلا" to "جبن موزاريلا", "شيدر" to "جبن شيدر",
        "شوكولاته" to "شوكولاتة", "كاكاو" to "كاكاو", "فانيلا" to "فانيلا", "تمر" to "تمر"
    ).toMap()
}
