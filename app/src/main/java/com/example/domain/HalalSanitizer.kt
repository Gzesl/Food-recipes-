package com.example.domain

import com.example.data.local.HalalSubstitutionRecord

/**
 * Rule-based Halal pass applied after extraction. Replaces pork products, alcohol and
 * non-Halal gelatin in ingredient names and step text, and keeps them out of the
 * shopping list.
 */
object HalalSanitizer {

    data class HalalRule(
        val keywords: List<String>,
        val replacementAr: String,
        val reasonAr: String
    )

    private val RULES = listOf(
        HalalRule(
            keywords = listOf(
                "pork belly", "pork ribs", "pork chop", "pork tenderloin", "ground pork",
                "pork", "pig", "swine", "豚肉", "豚バラ", "豚ひき肉", "돼지고기", "삼겹살", "猪肉",
                "لحم الخنزير", "لحم خنزير", "خنزير"
            ),
            replacementAr = "لحم بقري حلال",
            reasonAr = "استبدال لحم الخنزير بلحم بقري حلال مناسب للوصفة"
        ),
        HalalRule(
            keywords = listOf(
                "bacon", "pancetta", "prosciutto", "guanciale", "speck", "jamón", "jamon",
                "ベーコン", "베이컨", "培根", "بيكون", "بايكون", "بانشيتا", "بروشوتو"
            ),
            replacementAr = "لحم بقري مقدد حلال (أو ديك رومي مقدد حلال)",
            reasonAr = "استبدال البيكون أو البانشيتا ببديل لحم بقري أو ديك رومي مقدد حلال"
        ),
        HalalRule(
            keywords = listOf(
                "ham", "pepperoni", "chorizo", "salami", "mortadella",
                "ハム", "햄", "火腿", "ببروني", "بيبروني", "سلامي", "شوريزو"
            ),
            replacementAr = "لانشون أو ببروني بقري حلال",
            reasonAr = "استخدام لحوم مصنعة بقري حلال معتمدة بدلاً من مشتقات الخنزير"
        ),
        HalalRule(
            keywords = listOf(
                "lard", "pork fat", "ラード", "猪油", "شحم خنزير", "دهن خنزير", "شحم الخنزير"
            ),
            replacementAr = "سمن نباتي أو زيت نباتي",
            reasonAr = "استبدال شحم الخنزير بدهون نباتية"
        ),
        HalalRule(
            keywords = listOf(
                "hon-mirin", "mirin", "本みりん", "みりん", "味醂", "맛술", "미림", "ميرين"
            ),
            replacementAr = "مزيج عصير عنب أبيض خالٍ من الكحول مع لمسة عسل وخل أرز",
            reasonAr = "الميرين يحتوي على كحول، واستُبدل ببديل حلو وحامض خالٍ من الكحول"
        ),
        HalalRule(
            keywords = listOf(
                "cooking sake", "sake", "nihonshu", "shochu", "清酒", "料理酒", "日本酒", "焼酎",
                "酒", "청주", "소주", "ساكي", "ساكى"
            ),
            replacementAr = "مرق دجاج أو خضار حلال مع قطرات عصير ليمون وزنجبيل",
            reasonAr = "الساكي مشروب كحولي، واستُبدل بمرق حلال خالٍ من الكحول"
        ),
        HalalRule(
            keywords = listOf(
                "shaoxing wine", "shaoxing", "rice wine", "cooking wine", "white wine", "red wine",
                "marsala", "sherry", "port wine", "wine", "绍兴酒", "料酒", "ワイン", "와인",
                "نبيذ الأرز", "نبيذ أبيض", "نبيذ أحمر", "خمر الطبخ", "نبيذ", "خمر"
            ),
            replacementAr = "عصير عنب غير كحولي مع مرق حلال وقطرة خل",
            reasonAr = "استبدال النبيذ أو خمر الطبخ ببديل عصير عنب ومرق خالٍ من الكحول"
        ),
        HalalRule(
            keywords = listOf(
                "beer", "ale", "stout", "lager", "hard cider", "ビール", "맥주", "啤酒",
                "بيرة", "جعة"
            ),
            replacementAr = "ماء غازي أو مرق حلال خالٍ من الكحول",
            reasonAr = "استبدال البيرة بماء غازي أو مرق للحصول على نفس القوام والنكهة"
        ),
        HalalRule(
            keywords = listOf(
                "rum", "bourbon", "brandy", "cognac", "whisky", "whiskey", "vodka", "gin",
                "tequila", "amaretto", "kahlua", "liqueur", "alcohol", "ethanol",
                "مشروب الروم", "براندي", "كونياك", "ويسكي", "فودكا", "كحول", "ليكيور", "مسكر"
            ),
            replacementAr = "خلاصة فانيليا خالية من الكحول أو شراب مركز طبيعي",
            reasonAr = "استبدال المشروبات الكحولية بنكهات طبيعية خالية من الكحول"
        ),
        HalalRule(
            keywords = listOf(
                "gelatin", "gelatine", "ゼラチン", "젤라틴", "明胶", "جيلاتين"
            ),
            replacementAr = "جيلاتين بقري حلال أو أجار أجار نباتي",
            reasonAr = "استخدام جيلاتين بقري حلال أو أجار نباتي بدلاً من الجيلاتين مجهول المصدر"
        )
    )

    /**
     * Phrases that contain a flagged keyword but are themselves Halal
     * (e.g. "turkey bacon", "ginger ale", "wine vinegar", "خالٍ من الكحول").
     * They are masked before matching.
     */
    private val SAFE_PHRASES: List<Regex> = listOf(
        Regex(
            "\\b(turkey|beef|chicken|halal|veal|lamb|veggie|vegan|plant[- ]based)\\s+" +
                "(bacon|ham|pepperoni|salami|chorizo|sausage|mortadella)\\b",
            RegexOption.IGNORE_CASE
        ),
        Regex("\\b(halal|beef|bovine|fish|vegan|plant[- ]based)\\s+gelatine?\\b", RegexOption.IGNORE_CASE),
        Regex(
            "\\b(non[- ]?alcoholic|alcohol[- ]free|zero[- ]alcohol|dealcoholi[sz]ed)\\s+" +
                "(beer|wine|mirin|sake|cider)\\b",
            RegexOption.IGNORE_CASE
        ),
        Regex("\\b(wine|sherry|rice wine|mirin)\\s+vinegar\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(ginger\\s+ale|ginger\\s+beer|root\\s+beer)\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(alcohol[- ]free|non[- ]?alcoholic|without alcohol|no alcohol)\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(hamburger|graham|gingerbread)\\b", RegexOption.IGNORE_CASE),
        Regex("خل\\s+(ال)?(نبيذ|عنب)"),
        Regex("(خال[ٍي]?|خالية|خاليه)\\s+من\\s+(ال)?كحول"),
        Regex("(بدون|بلا|دون)\\s+(ال)?كحول"),
        Regex("(غير|لا)\\s+كحولي[ةه]?"),
        Regex("(جيلاتين|بيكون|بايكون|ببروني|بيبروني|سلامي|هام)\\s+(بقري|حلال|نباتي|دجاج|ديك رومي)"),
        Regex("(بيرة|جعة)\\s+(الزنجبيل|خالية|بدون)")
    )

    private const val MASK = "⁣"

    data class SanitizedIngredientResult(
        val nameAr: String,
        val normalizedKey: String,
        val halalNote: String,
        val substitution: HalalSubstitutionRecord?
    )

    fun isExplicitlyNonHalal(rawText: String): Boolean {
        val masked = maskSafePhrases(rawText.lowercase())
        return RULES.any { rule -> rule.keywords.any { kw -> keywordRegex(kw).containsMatchIn(masked) } }
    }

    fun sanitizeIngredient(rawName: String, existingNote: String = ""): SanitizedIngredientResult {
        val masked = maskSafePhrases(rawName.lowercase())
        for (rule in RULES) {
            val matched = rule.keywords.any { kw -> keywordRegex(kw).containsMatchIn(masked) }
            if (matched) {
                val replacement = rule.replacementAr
                val note = existingNote.ifBlank { rule.reasonAr }
                return SanitizedIngredientResult(
                    nameAr = replacement,
                    normalizedKey = IngredientNormalizer.normalizeKey(replacement),
                    halalNote = note,
                    substitution = HalalSubstitutionRecord(
                        originalItem = rawName.trim(),
                        halalReplacement = replacement,
                        reasonAr = note
                    )
                )
            }
        }
        return SanitizedIngredientResult(
            nameAr = rawName.trim(),
            normalizedKey = IngredientNormalizer.normalizeKey(rawName),
            halalNote = existingNote.trim(),
            substitution = null
        )
    }

    fun sanitizeStepText(step: String): Pair<String, List<HalalSubstitutionRecord>> {
        // Protect Halal phrases from being rewritten by swapping them for placeholders.
        val protectedPhrases = mutableListOf<String>()
        var working = step
        for (safe in SAFE_PHRASES) {
            working = safe.replace(working) { m ->
                protectedPhrases.add(m.value)
                "$MASK${protectedPhrases.size - 1}$MASK"
            }
        }

        val records = mutableListOf<HalalSubstitutionRecord>()
        for (rule in RULES) {
            for (kw in rule.keywords) {
                val regex = keywordRegex(kw)
                if (regex.containsMatchIn(working)) {
                    working = regex.replace(working) { m ->
                        // Keep an attached conjunction/preposition (و، ب، ف، ل) but drop "ال",
                        // and protect the inserted text from later rules.
                        val prefix = when (val raw = m.groups[1]?.value.orEmpty()) {
                            "لل" -> "ل"
                            "ولل" -> "ول"
                            else -> raw.removeSuffix("ال")
                        }
                        protectedPhrases.add(prefix + rule.replacementAr)
                        "$MASK${protectedPhrases.size - 1}$MASK"
                    }
                    records.add(
                        HalalSubstitutionRecord(
                            originalItem = kw,
                            halalReplacement = rule.replacementAr,
                            reasonAr = rule.reasonAr
                        )
                    )
                }
            }
        }

        val restored = Regex("$MASK(\\d+)$MASK").replace(working) { m ->
            protectedPhrases.getOrNull(m.groupValues[1].toInt()) ?: ""
        }
        return restored to records.distinctBy { it.halalReplacement }
    }

    private fun maskSafePhrases(text: String): String {
        var out = text
        for (safe in SAFE_PHRASES) out = safe.replace(out, MASK)
        return out
    }

    private val regexCache = HashMap<String, Regex>()

    /**
     * Latin keywords match on word boundaries. Arabic keywords match as whole words while
     * allowing common attached prefixes (و، ب، ف، ل، ال), so that
     * "الخنزير" matches but "مختمر" / "تخمير" do not trigger "خمر".
     * CJK keywords match as substrings since those scripts have no word spacing.
     */
    private fun keywordRegex(keyword: String): Regex = synchronized(regexCache) {
        regexCache.getOrPut(keyword) {
            val kw = keyword.lowercase()
            val escaped = Regex.escape(kw).replace(" ", "\\E[\\s\\-]+\\Q")
            when {
                kw.all { it.code < 128 } ->
                    Regex("()(?<![\\p{L}\\d])$escaped(?![\\p{L}\\d])", RegexOption.IGNORE_CASE)
                kw.any { it in '؀'..'ۿ' } -> {
                    val core = if (kw.startsWith("ال")) kw.removePrefix("ال") else kw
                    val coreEscaped = Regex.escape(core).replace(" ", "\\E\\s+(?:ال)?\\Q")
                    Regex("(?<!\\p{L})((?:وبال|فبال|ولل|وال|بال|فال|كال|لل|ال|وب|ول|و|ب|ف|ل|ك)?)$coreEscaped(?!\\p{L})")
                }
                else -> Regex("()" + Regex.escape(kw))
            }
        }
    }
}
