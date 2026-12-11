package com.example.domain

/**
 * Reads a quantity typed by the user: Arabic-Indic or Persian digits, the Arabic decimal
 * separator (٫) or a comma, simple fractions ("1/2", "١/٢", "½") and mixed numbers ("1 1/2").
 */
object QuantityParser {

    private val FRACTIONS = mapOf(
        '½' to 0.5, '⅓' to 1.0 / 3, '⅔' to 2.0 / 3, '¼' to 0.25, '¾' to 0.75,
        '⅕' to 0.2, '⅛' to 0.125, '⅜' to 0.375, '⅝' to 0.625, '⅞' to 0.875
    )

    fun parse(input: String): Double? {
        var s = toLatinDigits(input).trim()
            .replace('٫', '.')
            .replace('،', '.')
            .replace(',', '.')
            .replace('⁄', '/')
            .replace('∕', '/')
        if (s.isEmpty()) return null

        var total = 0.0
        val glyph = s.firstOrNull { it in FRACTIONS }
        if (glyph != null) {
            total += FRACTIONS.getValue(glyph)
            s = s.replace(glyph.toString(), " ").trim()
            if (s.isEmpty()) return total
        }

        val parts = s.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (parts.isEmpty() || parts.size > 2) return null
        for (part in parts) {
            val value = if ('/' in part) {
                val (a, b) = part.split('/', limit = 2)
                val num = a.toDoubleOrNull() ?: return null
                val den = b.toDoubleOrNull() ?: return null
                if (den == 0.0) return null
                num / den
            } else {
                part.toDoubleOrNull() ?: return null
            }
            total += value
        }
        return total.takeIf { it.isFinite() && it >= 0.0 }
    }

    fun toLatinDigits(input: String): String = buildString(input.length) {
        for (c in input) {
            append(
                when (c) {
                    in '٠'..'٩' -> '0' + (c - '٠')
                    in '۰'..'۹' -> '0' + (c - '۰')
                    else -> c
                }
            )
        }
    }

    /** Units offered as quick choices when editing an ingredient. */
    val COMMON_UNITS = listOf("جم", "كجم", "مل", "لتر", "كوب", "ملعقة كبيرة", "ملعقة صغيرة", "حبة", "رشة", "حسب الرغبة")
}
