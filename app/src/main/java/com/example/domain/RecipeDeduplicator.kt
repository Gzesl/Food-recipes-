package com.example.domain

/**
 * What the duplicate check needs to know about a recipe, independent of Room.
 * [ingredients] are names or normalized keys; [steps] are the preparation steps.
 */
data class DedupeCandidate(
    val id: Long,
    val title: String,
    val ingredients: List<String>,
    val steps: List<String>,
    val sourceUrl: String = "",
    val sourcePostId: String = "",
    val isSuggested: Boolean = false,
    val hasPhoto: Boolean = false,
    val isFavorite: Boolean = false,
    val cookedCount: Int = 0,
    val estimatedCount: Int = 0
)

/** A set of copies of one recipe: [keep] is the most complete, [remove] the rest. */
data class DuplicateGroup(val keep: DedupeCandidate, val remove: List<DedupeCandidate>)

/**
 * Finds copies of the same recipe by comparing titles (ignoring filler words such as
 * "خلطة" or "سريع التحضير"), ingredients, preparation steps and the source link.
 */
object RecipeDeduplicator {

    /** Words that describe a recipe rather than name the dish. */
    private val FILLER = setOf(
        "خلطه", "خلطات", "سريع", "سريعه", "سريعا", "تحضير", "تحضيره", "سهل", "سهله", "طريقه",
        "عمل", "وصفه", "وصفات", "بطريقه", "لذيذ", "لذيذه", "شهي", "شهيه", "مثل", "مطاعم", "مطعم",
        "منزلي", "منزليه", "بيت", "بيتي", "بيتيه", "اسهل", "الذ", "احلي", "احلى", "اطيب", "طيب",
        "سر", "سرّ", "اصلي", "اصليه", "اصلية", "مميز", "مميزه", "رهيب", "رهيبه", "خطير", "خطيره",
        "جدا", "دقائق", "دقيقه", "بدون", "فرن", "من", "في", "علي", "على", "مع", "و", "او",
        "حلال", "best", "easy", "quick", "recipe", "the", "homemade", "simple", "how", "to", "make"
    )

    /** Diacritics and tatweel. */
    private val MARKS = Regex("[ً-ٰٟـ]")
    private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")
    private val ARABIC_DIGITS = "٠١٢٣٤٥٦٧٨٩"

    fun fold(text: String): String {
        val s = buildString {
            for (c in text.lowercase()) {
                val d = ARABIC_DIGITS.indexOf(c)
                append(
                    when {
                        d >= 0 -> '0' + d
                        c == 'أ' || c == 'إ' || c == 'آ' || c == 'ٱ' -> 'ا'
                        c == 'ة' -> 'ه'
                        c == 'ى' -> 'ي'
                        c == 'ؤ' -> 'و'
                        c == 'ئ' -> 'ي'
                        else -> c
                    }
                )
            }
        }.replace(MARKS, "").replace(NON_WORD, " ").trim()
        return s.split(' ').filter { it.isNotBlank() }.joinToString(" ") { stripArticle(it) }
    }

    private fun stripArticle(word: String): String = when {
        (word.startsWith("بال") || word.startsWith("وال") || word.startsWith("كال")) && word.length > 4 -> word.drop(3)
        word.startsWith("ال") && word.length > 3 -> word.drop(2)
        else -> word
    }

    fun titleTokens(title: String): Set<String> {
        val words = fold(title).split(' ').filter { it.isNotBlank() }
        val meaningful = words.filter { it !in FILLER && it.length > 1 && !it.all(Char::isDigit) }
        return (meaningful.ifEmpty { words }).toSet()
    }

    /** The dish name with filler words removed and spaces closed up. */
    fun titleKey(title: String): String = titleTokens(title).sorted().joinToString("")

    fun titleSimilarity(a: String, b: String): Double = titleSimilarity(titleTokens(a), titleTokens(b))

    private fun titleSimilarity(ta: Set<String>, tb: Set<String>): Double {
        if (ta.isEmpty() || tb.isEmpty()) return 0.0
        if (ta == tb) return 1.0
        val tokenScore = jaccard(ta, tb)
        val bigramScore = dice(bigrams(ta.sorted().joinToString("")), bigrams(tb.sorted().joinToString("")))
        // One title fully inside the other ("كبسة" vs "كبسة دجاج") counts as close.
        val contained = if (ta.containsAll(tb) || tb.containsAll(ta)) 0.8 else 0.0
        return maxOf(tokenScore, bigramScore, contained)
    }

    fun ingredientKeys(names: List<String>): Set<String> =
        names.map { fold(it) }.filter { it.isNotBlank() }.toSet()

    fun ingredientSimilarity(a: List<String>, b: List<String>): Double =
        ingredientSimilarity(ingredientKeys(a), ingredientKeys(b))

    private fun ingredientSimilarity(ka: Set<String>, kb: Set<String>): Double {
        if (ka.isEmpty() || kb.isEmpty()) return 0.0
        // Count near spellings ("طماطم" / "طماطم مفرومة") as the same ingredient.
        var shared = 0
        val pool = kb.toMutableSet()
        for (x in ka) {
            val match = pool.firstOrNull { y -> x == y || x.contains(y) || y.contains(x) }
            if (match != null) {
                shared++
                pool.remove(match)
            }
        }
        val union = ka.size + kb.size - shared
        return if (union == 0) 0.0 else shared.toDouble() / union
    }

    fun stepsSimilarity(a: List<String>, b: List<String>): Double =
        stepsSimilarity(stepWords(a), stepWords(b))

    private fun stepsSimilarity(wa: Set<String>, wb: Set<String>): Double =
        if (wa.isEmpty() || wb.isEmpty()) 0.0 else jaccard(wa, wb)

    private fun stepWords(steps: List<String>): Set<String> =
        steps.flatMap { fold(it).split(' ') }.filter { it.length > 2 }.toSet()

    fun normalizeUrl(url: String): String {
        val u = url.trim().lowercase()
        if (!u.startsWith("http")) return ""
        return u.substringBefore('#').substringBefore('?')
            .removePrefix("https://").removePrefix("http://")
            .removePrefix("www.").removePrefix("m.")
            .trimEnd('/')
    }

    /** A recipe with its words normalized once, so many comparisons stay fast. */
    private class Prepared(val c: DedupeCandidate) {
        val title = titleTokens(c.title)
        val ingredients = ingredientKeys(c.ingredients)
        val steps = stepWords(c.steps)
        val url = normalizeUrl(c.sourceUrl)
    }

    /** True when both are copies of the same recipe. */
    fun isDuplicate(a: DedupeCandidate, b: DedupeCandidate): Boolean = isDuplicate(Prepared(a), Prepared(b))

    private fun isDuplicate(a: Prepared, b: Prepared): Boolean {
        if (a.c.isSuggested != b.c.isSuggested) return false
        if (a.c.sourcePostId.isNotBlank() && a.c.sourcePostId == b.c.sourcePostId) return true
        if (a.url.isNotBlank() && a.url == b.url) return true
        val title = titleSimilarity(a.title, b.title)
        val ing = ingredientSimilarity(a.ingredients, b.ingredients)
        // Steps are only worth comparing when the titles or ingredients are already close.
        if (title < 0.6 && ing < 0.9) return false
        val steps = stepsSimilarity(a.steps, b.steps)
        val ingMissing = a.ingredients.isEmpty() || b.ingredients.isEmpty()
        return when {
            title >= 0.999 && (ing >= 0.4 || ingMissing) -> true
            title >= 0.85 && (ing >= 0.55 || (ingMissing && steps >= 0.5)) -> true
            title >= 0.6 && ing >= 0.7 && steps >= 0.4 -> true
            ing >= 0.9 && steps >= 0.75 && a.ingredients.size >= 3 -> true
            else -> false
        }
    }

    /** Higher means more complete: a dish photo, more ingredients, fuller steps. */
    fun completeness(c: DedupeCandidate): Double {
        val stepChars = c.steps.sumOf { it.length }
        return (if (c.hasPhoto) 30.0 else 0.0) +
            c.ingredients.size * 3.0 +
            c.steps.size * 2.0 +
            minOf(stepChars, 1500) / 100.0 -
            c.estimatedCount * 0.5 +
            (if (c.isFavorite) 2.0 else 0.0) +
            minOf(c.cookedCount, 5) * 0.5 +
            (if (c.sourceUrl.isNotBlank()) 0.5 else 0.0)
    }

    /** The existing recipe that [candidate] duplicates, if any. */
    fun findMatch(candidate: DedupeCandidate, existing: List<DedupeCandidate>): DedupeCandidate? {
        val p = Prepared(candidate)
        return existing.firstOrNull { it.id != candidate.id && isDuplicate(p, Prepared(it)) }
    }

    /** Groups copies of the same recipe; each group keeps its most complete copy. */
    fun groups(all: List<DedupeCandidate>): List<DuplicateGroup> {
        val prepared = all.map { Prepared(it) }
        val parent = IntArray(all.size) { it }
        fun find(x: Int): Int {
            var r = x
            while (parent[r] != r) r = parent[r]
            var c = x
            while (parent[c] != r) { val n = parent[c]; parent[c] = r; c = n }
            return r
        }
        for (i in all.indices) for (j in i + 1 until all.size) {
            if (find(i) == find(j)) continue
            if (isDuplicate(prepared[i], prepared[j])) parent[find(i)] = find(j)
        }
        return all.indices.groupBy { find(it) }.values
            .filter { it.size > 1 }
            .map { idx ->
                val members = idx.map { all[it] }
                val best = members.maxWith(compareBy<DedupeCandidate>({ completeness(it) }, { -it.id }))
                DuplicateGroup(best, members.filter { it.id != best.id })
            }
    }

    private fun <T> jaccard(a: Set<T>, b: Set<T>): Double {
        val inter = a.count { it in b }
        val union = a.size + b.size - inter
        return if (union == 0) 0.0 else inter.toDouble() / union
    }

    private fun bigrams(s: String): List<String> =
        if (s.length < 2) listOf(s) else (0 until s.length - 1).map { s.substring(it, it + 2) }

    private fun dice(a: List<String>, b: List<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val pool = b.toMutableList()
        var shared = 0
        for (x in a) if (pool.remove(x)) shared++
        return 2.0 * shared / (a.size + b.size)
    }
}
