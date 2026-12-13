package com.example.domain

/** Finds cooking durations written in a step ("10 دقائق", "ربع ساعة", "1-2 hours"). */
object StepTimers {

    data class Duration(
        /** The text as written in the step, shown on the timer chip. */
        val label: String,
        val seconds: Int
    )

    private const val NUM = "(\\d+(?:[.,]\\d+)?|نصف|ربع|ثلث|ثلاث|اربع|خمس|ست|سبع|ثمان|تسع|عشر|عشرين|ثلاثين|اربعين|خمسين|ستين)"
    private const val MINUTE = "(?:دقيقه|دقائق|دقايق|دقيقتين|دقيقتان|د(?![\\p{L}])|min(?:ute)?s?|mins?)"
    private const val HOUR = "(?:ساعه|ساعات|ساعتين|ساعتان|hours?|hrs?)"
    private const val SECOND = "(?:ثانيه|ثواني|ثوان|ثانيتين|sec(?:ond)?s?)"

    private val RANGE_OR_NUM = Regex(
        "$NUM(?:\\s*(?:-|–|الى|او|to|إلى|أو)\\s*$NUM)?\\s*(?:ال)?($MINUTE|$HOUR|$SECOND)",
        RegexOption.IGNORE_CASE
    )
    /** "ساعه ونصف", "ساعتين" and similar with no number before them. */
    private val BARE_UNIT = Regex(
        "(?<![\\p{L}\\d])(دقيقتين|دقيقتان|ساعتين|ساعتان|ساعه ونصف|ساعه وربع|ساعه الا ربع|نصف ساعه|ربع ساعه|ثلث ساعه|ساعه|دقيقه)(?![\\p{L}])",
        RegexOption.IGNORE_CASE
    )

    fun find(step: String): List<Duration> {
        val text = normalize(step)
        val found = mutableListOf<Pair<IntRange, Duration>>()

        for (m in RANGE_OR_NUM.findAll(text)) {
            val first = number(m.groupValues[1]) ?: continue
            val unitWord = m.groupValues[3]
            val factor = unitFactor(unitWord) ?: continue
            // For a range, ring at the lower bound so the dish can be checked in time.
            val secs = (first * factor).toInt()
            if (secs in 5..(12 * 3600)) found += m.range to Duration(m.value.trim(), secs)
        }
        for (m in BARE_UNIT.findAll(text)) {
            if (found.any { it.first.overlaps(m.range) }) continue
            val secs = when (m.value) {
                "دقيقتين", "دقيقتان" -> 120
                "ساعتين", "ساعتان" -> 7200
                "ساعه ونصف" -> 5400
                "ساعه وربع" -> 4500
                "ساعه الا ربع" -> 2700
                "نصف ساعه" -> 1800
                "ربع ساعه" -> 900
                "ثلث ساعه" -> 1200
                "ساعه" -> 3600
                "دقيقه" -> 60
                else -> continue
            }
            found += m.range to Duration(m.value, secs)
        }
        return found.sortedBy { it.first.first }
            .map { it.second }
            .distinctBy { it.seconds }
    }

    fun format(seconds: Int): String {
        val s = seconds.coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
    }

    /** A short Arabic label for a duration, e.g. "15 د" or "1:30 س". */
    fun shortLabel(seconds: Int): String = when {
        seconds % 3600 == 0 -> "${seconds / 3600} س"
        seconds >= 3600 -> "${seconds / 3600}:%02d س".format((seconds % 3600) / 60)
        seconds % 60 == 0 -> "${seconds / 60} د"
        seconds > 60 -> "${seconds / 60}:%02d د".format(seconds % 60)
        else -> "$seconds ث"
    }

    private fun IntRange.overlaps(other: IntRange) = first <= other.last && other.first <= last

    private fun normalize(s: String): String {
        val sb = StringBuilder(s.length)
        for (c in s) {
            sb.append(
                when (c) {
                    in '٠'..'٩' -> '0' + (c - '٠')
                    in '۰'..'۹' -> '0' + (c - '۰')
                    '٫' -> '.'
                    'ة' -> 'ه'
                    'أ', 'إ', 'آ' -> 'ا'
                    'ى' -> 'ي'
                    else -> c
                }
            )
        }
        return sb.toString().replace(Regex("[ً-ٟـ]"), "")
    }

    private fun number(word: String): Double? {
        word.replace(',', '.').toDoubleOrNull()?.let { return it }
        return when (word) {
            "نصف" -> 0.5; "ربع" -> 0.25; "ثلث" -> 1.0 / 3
            "ثلاث" -> 3.0; "اربع" -> 4.0; "خمس" -> 5.0; "ست" -> 6.0; "سبع" -> 7.0
            "ثمان" -> 8.0; "تسع" -> 9.0; "عشر" -> 10.0; "عشرين" -> 20.0; "ثلاثين" -> 30.0
            "اربعين" -> 40.0; "خمسين" -> 50.0; "ستين" -> 60.0
            else -> null
        }
    }

    private fun unitFactor(unit: String): Int? {
        val u = unit.lowercase()
        return when {
            Regex("^$HOUR$", RegexOption.IGNORE_CASE).matches(u) -> 3600
            Regex("^$SECOND$", RegexOption.IGNORE_CASE).matches(u) -> 1
            Regex("^$MINUTE$", RegexOption.IGNORE_CASE).matches(u) -> 60
            else -> null
        }
    }
}
