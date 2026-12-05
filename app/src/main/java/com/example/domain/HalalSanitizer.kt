package com.example.domain

import com.example.data.local.HalalSubstitutionRecord

/**
 * Deterministic Halal guardrail running on top of Gemini's extraction to ensure
 * zero non-Halal / Haram ingredients ever leak into recipes, steps, or shopping lists.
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
                "pork", "pig", "swine", "豚肉", "豚バラ", "돼지고기", "삼겹살",
                "لحم خنزير", "خنزير", "لحم الخنزير"
            ),
            replacementAr = "لحم بقري حلال",
            reasonAr = "استبدال لحم الخنزير بلحم بقري حلال مناسب للوصفة"
        ),
        HalalRule(
            keywords = listOf(
                "turkey bacon", // already halal-safe exception handled below
                "bacon", "pancetta", "prosciutto", "guanciale", "speck", "jamón", "jamon",
                "ベーコン", "베이컨", "بيكون", "لحم مقدد خنزير"
            ),
            replacementAr = "لحم بقري مقدد حلال (أو ديك رومي مقدد حلال)",
            reasonAr = "استبدال البيكون أو البانشيتا ببديل لحم بقري أو ديك رومي مقدد حلال"
        ),
        HalalRule(
            keywords = listOf(
                "ham", "pepperoni", "chorizo", "salami", "mortadella",
                "هام", "ببروني", "بيبروني", "سلامي", "مرتديلا خنزير"
            ),
            replacementAr = "لانشون أو ببروني بقري حلال",
            reasonAr = "استخدام لحوم مصنعة بقري حلال معتمدة بدلاً من مشتقات الخنزير"
        ),
        HalalRule(
            keywords = listOf(
                "lard", "pork fat", "schmaltz", "tallow",
                "شحم خنزير", "دهن خنزير", "ラード"
            ),
            replacementAr = "سمن نباتي أو زيت نباتي",
            reasonAr = "استبدال شحم الخنزير بدهون نباتية نقية"
        ),
        HalalRule(
            keywords = listOf(
                "mirin", "hon-mirin", "みりん", "本みりん", "맛술", "미림", "ميرين"
            ),
            replacementAr = "مزيج عصير عنب أبيض خالٍ من الكحول مع لمسة عسل وخل أرز حلال",
            reasonAr = "الميرين يحتوي على كحول، واستُبدل ببديل مطبخي حلو وحامض خالٍ من الكحول"
        ),
        HalalRule(
            keywords = listOf(
                "cooking sake", "sake", "nihonshu", "shochu", "清酒", "料理酒", "酒", "청주", "소주",
                "ساكي", "ساكى"
            ),
            replacementAr = "مرق دجاج أو خضار حلال مع قطرات عصير ليمون وزنجبيل",
            reasonAr = "الساكي مشروب كحولي، واستُبدل بمرق حلال ومنكه طبيعي خالٍ من الكحول"
        ),
        HalalRule(
            keywords = listOf(
                "shaoxing", "rice wine", "cooking wine", "white wine", "red wine", "marsala",
                "sherry", "port wine", "wine", "绍兴酒", "料酒", "ワイン", "와인",
                "نبيذ", "خمر الطبخ", "نبيذ أبيض", "نبيذ أحمر", "نبيذ الأرز", "خمر"
            ),
            replacementAr = "عصير عنب غير كحولي مع مرق حلال وقطرة خل بلسمك",
            reasonAr = "استبدال النبيذ أو خمر الطبخ ببديل عصير عنب ومرق خالٍ من الكحول"
        ),
        HalalRule(
            keywords = listOf(
                "beer", "ale", "stout", "lager", "hard cider", "ビール", "맥주",
                "بيرة", "جعة"
            ),
            replacementAr = "ماء غازي (صودا) أو مرق حلال خالٍ من الكحول",
            reasonAr = "استبدال البيرة الكحولية بماء غازي أو مرق لإعطاء نفس القوام والنكهة"
        ),
        HalalRule(
            keywords = listOf(
                "rum", "bourbon", "brandy", "cognac", "whisky", "whiskey", "vodka", "gin",
                "tequila", "amaretto", "kahlua", "liqueur", "alcohol", "ethanol",
                "روم", "براندي", "كونياك", "ويسكي", "فودكا", "كحول", "ليكيور"
            ),
            replacementAr = "خلاصة فانيليا خالية من الكحول أو شراب مركز طبيعي",
            reasonAr = "استبدال الكحول والمشروبات المسكرة بنكهات طبيعية خالية من الكحول"
        ),
        HalalRule(
            keywords = listOf(
                "gelatin", "gelatine", "ゼラチン", "젤라틴", "جيلاتين"
            ),
            replacementAr = "جيلاتين بقري حلال أو أجار أجار نباتي",
            reasonAr = "التأكد من استخدام جيلاتين بقري حلال أو بديل أجار نباتي بدلاً من جيلاتين الخنزير"
        )
    )

    private val SAFE_PREFIXES = listOf(
        "حلال", "halal", "بقري", "ديك رومي", "turkey", "beef", "نباتي", "خالي من الكحول",
        "خال من الكحول", "خالٍ من الكحول", "alcohol-free", "non-alcoholic", "بدون كحول", "بديل"
    )

    data class SanitizedIngredientResult(
        val nameAr: String,
        val normalizedKey: String,
        val halalNote: String,
        val substitution: HalalSubstitutionRecord?
    )

    fun isExplicitlyNonHalal(rawText: String): Boolean {
        val lower = rawText.lowercase()
        if (SAFE_PREFIXES.any { it in lower } && ("حلال" in lower || "خال" in lower || "بديل" in lower || "halal" in lower || "non-alcoholic" in lower || "alcohol-free" in lower)) {
            return false
        }
        return RULES.any { rule ->
            rule.keywords.any { kw ->
                if (kw == "turkey bacon") false else containsWholeOrAsianKeyword(lower, kw)
            }
        }
    }

    fun sanitizeIngredient(rawName: String, existingNote: String = ""): SanitizedIngredientResult {
        val lower = rawName.lowercase()
        // If AI already replaced it cleanly with a Halal alternative, preserve it!
        val alreadySafe = ("حلال" in lower || "خالٍ من الكحول" in lower || "خالي من الكحول" in lower ||
            "بدون كحول" in lower || "halal" in lower || "نباتي" in lower)

        if (!alreadySafe) {
            for (rule in RULES) {
                val matchedKeyword = rule.keywords.firstOrNull { kw ->
                    kw != "turkey bacon" && containsWholeOrAsianKeyword(lower, kw)
                }
                if (matchedKeyword != null) {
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
        }

        return SanitizedIngredientResult(
            nameAr = rawName.trim(),
            normalizedKey = IngredientNormalizer.normalizeKey(rawName),
            halalNote = existingNote.trim(),
            substitution = null
        )
    }

    fun sanitizeStepText(step: String): Pair<String, List<HalalSubstitutionRecord>> {
        var updated = step
        val lower = step.lowercase()
        val records = mutableListOf<HalalSubstitutionRecord>()

        // Skip if sentence explicitly discusses a Halal substitute already
        if ("بديل" in lower && ("حلال" in lower || "خال" in lower)) {
            return updated to records
        }

        for (rule in RULES) {
            for (kw in rule.keywords) {
                if (kw == "turkey bacon") continue
                if (containsWholeOrAsianKeyword(updated.lowercase(), kw)) {
                    val regex = if (kw.all { it.code < 128 }) {
                        Regex("\\b${Regex.escape(kw)}\\b", RegexOption.IGNORE_CASE)
                    } else {
                        Regex(Regex.escape(kw), RegexOption.IGNORE_CASE)
                    }
                    if (regex.containsMatchIn(updated)) {
                        updated = regex.replace(updated, rule.replacementAr)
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
        }
        return updated to records
    }

    private fun containsWholeOrAsianKeyword(textLower: String, keyword: String): Boolean {
        val kwLower = keyword.lowercase()
        return if (kwLower.all { it.code < 128 && (it.isLetterOrDigit() || it == ' ' || it == '-') }) {
            Regex("\\b${Regex.escape(kwLower)}\\b").containsMatchIn(textLower)
        } else {
            kwLower in textLower
        }
    }
}
