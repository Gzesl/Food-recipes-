package com.example.domain

import com.example.data.local.RecipeIngredientEntity

/**
 * Keeps a recipe's ingredient list short and clean: one row per real ingredient.
 *
 * Extraction often lists the same thing once per stage ("زيت للقلي", "زيت لزيت ناشفيل",
 * "زيت ساخن") or as near-variants ("بابريكا" / "بابريكا مدخنة"). This tidies each name,
 * maps known variants onto one family, and adds the quantities together.
 */
object IngredientConsolidator {

    private val DIACRITICS = Regex("[ً-ٰٟـ]")
    private val PARENTHESES = Regex("[(\\[][^)\\]]*[)\\]]")
    private val SPACES = Regex("\\s+")

    /** Common slips in extracted names, compared after folding. */
    private val TYPOS = mapOf(
        "سحر بني" to "سكر بني",
        "سحر" to "سكر",
        "سكر بنى" to "سكر بني",
        "فلفل اسوط" to "فلفل اسود",
        "كمونن" to "كمون",
        "بابركا" to "بابريكا",
        "بابريكه" to "بابريكا",
        "بقصماط" to "بقسماط"
    )

    /** Words that only say what an ingredient is for, or its temperature: dropped when not the first word. */
    private val NOISE_WORDS = setOf(
        "ساخن", "ساخنه", "الساخن", "الساخنه", "بارد", "بارده", "البارد", "البارده",
        "دافئ", "دافيء", "الدافئ", "فاتر", "اختياري", "حسب", "الرغبه", "الذوق", "الحاجه",
        "مطحون", "مطحونه", "المطحون", "المطحونه", "ناعم", "ناعمه"
    )

    /** "لـX" purposes ("لدجاج", "لزيت") that mark a stage, not a different ingredient. */
    private val PURPOSE_NOUNS = setOf(
        "دجاج", "زيت", "صوص", "صلصه", "تتبيله", "تتبيل", "تغطيه", "قلي", "زينه", "تزيين",
        "تقديم", "عجينه", "عجين", "حشوه", "حشو", "خلطه", "مكرونه", "معكرونه", "باستا",
        "سلطه", "رش", "دهن", "طبخ", "شوي", "تحمير", "لحم", "ارز", "خبز", "سمك", "بطاطس"
    )

    private data class Family(val display: String, val matches: (String) -> Boolean)

    private val FAMILIES = listOf(
        Family("بابريكا") { it.contains("بابريكا") || it.contains("فلفل احمر حلو") },
        Family("شطة") {
            it.contains("شطه") || it.contains("كايين") || it.contains("تشيلي") || it.contains("شيلي") ||
                it == "فلفل حار" || it == "فلفل احمر حار" || it == "بودره فلفل حار" || it == "فلفل حار بودره" ||
                it.contains("رقائق فلفل") || it.contains("فلفل حار مجفف")
        },
        Family("فلفل أسود") { it.startsWith("فلفل اسود") },
        Family("زيت نباتي") { k ->
            k.startsWith("زيت") && listOf("زيتون", "سمسم", "جوز الهند", "افوكادو", "كمأ", "ترافل").none { k.contains(it) }
        },
        Family("زيت زيتون") { it.startsWith("زيت زيتون") },
        Family("ماء") { it == "ماء" || it == "مويه" || it == "مياه" || it == "ماء مغلي" },
        Family("دقيق") { it == "طحين" || it == "دقيق" || it.startsWith("طحين متعدد") || it.startsWith("دقيق متعدد") || it == "طحين ابيض" || it == "دقيق ابيض" },
        Family("زبدة") { it == "زبده" || it.startsWith("زبده غير مملحه") || it.startsWith("زبده مملحه") },
        Family("بقسماط") { it.startsWith("بقسماط") || it.startsWith("فتات خبز") || it.startsWith("بانكو") },
        Family("ثوم بودرة") { it == "ثوم بودره" || it == "بودره ثوم" || it == "مسحوق ثوم" || it == "ثوم مجفف" },
        Family("بصل بودرة") { it == "بصل بودره" || it == "بودره بصل" || it == "مسحوق بصل" },
        Family("كريمة طبخ") { it == "كريمه طبخ" || it == "كريمه طبخ ثقيله" || it == "كريمه ثقيله" || it == "قشطه طبخ" }
    )

    /** Arabic folding used for comparison only. */
    fun fold(raw: String): String {
        var s = DIACRITICS.replace(raw.lowercase(), "")
        s = s.replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
            .replace('ة', 'ه').replace('ى', 'ي').replace('ؤ', 'و').replace('ئ', 'ي')
        s = s.replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
        return SPACES.replace(s, " ").trim()
    }

    /** A tidy display name: no brackets, no stage suffix ("للقلي", "لزيت ناشفيل"), typos fixed. */
    fun cleanName(raw: String): String {
        val base = SPACES.replace(PARENTHESES.replace(DIACRITICS.replace(raw, ""), " "), " ")
            .replace("ـ", "").trim().trim('-', '–', ':', '،', ',')
        val words = base.split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return raw.trim()
        val kept = mutableListOf<String>()
        for ((i, w) in words.withIndex()) {
            val f = fold(w)
            if (i > 0) {
                // Everything from a purpose word onwards ("للدجاج", "لزيت ناشفيل", "من أجل…") is a stage label.
                if (f.startsWith("لل") && f.length >= 4) break
                if (f.startsWith("ل") && f.drop(1) in PURPOSE_NOUNS) break
                if (f == "من" && i + 1 < words.size && fold(words[i + 1]).startsWith("اجل")) break
                if (f in NOISE_WORDS) continue
            }
            kept += w
        }
        val cleaned = kept.joinToString(" ").ifBlank { words.first() }
        val typo = TYPOS[fold(cleaned)]
        return typo ?: cleaned
    }

    /** The key two rows must share to be merged. */
    fun mergeKey(raw: String): String {
        val cleaned = fold(cleanName(raw))
        familyOf(cleaned)?.let { return "family:" + it.display }
        return IngredientNormalizer.normalizeKey(cleaned)
    }

    private fun familyOf(folded: String): Family? = FAMILIES.firstOrNull { it.matches(folded) }

    fun displayName(raw: String): String {
        val cleaned = cleanName(raw)
        return familyOf(fold(cleaned))?.display ?: cleaned
    }

    /**
     * One row per ingredient, in first-seen order. Quantities in compatible units are added;
     * "to taste" amounts (0) don't change the total. A merged row is estimated if any part was.
     */
    fun consolidate(ingredients: List<RecipeIngredientEntity>): List<RecipeIngredientEntity> {
        if (ingredients.isEmpty()) return ingredients
        val groups = LinkedHashMap<String, MutableList<RecipeIngredientEntity>>()
        for (ing in ingredients) {
            if (ing.nameAr.isBlank()) continue
            // Rows are merged within their own group ("الدجاج", "الصلصة"), never across groups.
            groups.getOrPut(ing.section.trim() + "|" + mergeKey(ing.nameAr)) { mutableListOf() } += ing
        }
        return groups.values.map { group -> mergeGroup(group) }
    }

    private fun mergeGroup(group: List<RecipeIngredientEntity>): RecipeIngredientEntity {
        val first = group.first()
        val name = displayName(first.nameAr)
        if (group.size == 1) {
            return first.copy(nameAr = name, normalizedKey = IngredientNormalizer.normalizeKey(name))
        }
        // The unit of the largest measured part leads; others are converted into it when possible.
        val measured = group.filter { it.quantity > 0.0 }
        val lead = measured.maxByOrNull { part ->
            IngredientNormalizer.convertQuantity(part.quantity, part.unit, "مل")
                ?: IngredientNormalizer.convertQuantity(part.quantity, part.unit, "جم")
                ?: part.quantity
        } ?: first
        var total = 0.0
        for (part in measured) {
            val converted = IngredientNormalizer.convertQuantity(part.quantity, part.unit, lead.unit)
            // Same name with an incompatible unit (2 حبة + 100 جم): the lead amount stands for it.
            if (converted != null) total += converted
        }
        var unit = lead.unit
        if (total > 0.0) {
            val (q, u) = tidyUnit(total, unit)
            total = ServingScaler.friendlyRound(q, u)
            unit = u
        }
        val notes = group.map { it.halalNote.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(" • ")
        return first.copy(
            nameAr = name,
            normalizedKey = IngredientNormalizer.normalizeKey(name),
            quantity = if (measured.isEmpty()) first.quantity else total,
            unit = unit,
            isEstimated = group.any { it.isEstimated },
            halalNote = notes
        )
    }

    /** 3 tsp → 1 tbsp, 16 tbsp → 1 cup, 1000 g → 1 kg: the way cooks would write the total. */
    private fun tidyUnit(quantity: Double, unit: String): Pair<Double, String> {
        return when (IngredientNormalizer.normalizeUnit(unit)) {
            "ملعقة صغيرة" -> if (quantity >= 3.0) tidyUnit(quantity / 3.0, "ملعقة كبيرة") else quantity to unit
            "ملعقة كبيرة" -> if (quantity >= 16.0) (quantity / 16.0) to "كوب" else quantity to unit
            "جم" -> if (quantity >= 1000.0) (quantity / 1000.0) to "كجم" else quantity to unit
            "مل" -> if (quantity >= 1000.0) (quantity / 1000.0) to "لتر" else quantity to unit
            else -> quantity to unit
        }
    }

    /** True when cleaning would change the list (fewer rows, or tidier names). */
    fun wouldChange(ingredients: List<RecipeIngredientEntity>): Boolean {
        val out = consolidate(ingredients)
        if (out.size != ingredients.size) return true
        return out.zip(ingredients).any { (a, b) -> a.nameAr != b.nameAr.trim() }
    }
}
