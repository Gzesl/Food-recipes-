package com.example

import com.example.data.local.RecipeIngredientEntity
import com.example.domain.IngredientConsolidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IngredientConsolidatorTest {

    private fun ing(name: String, qty: Double, unit: String, estimated: Boolean = false) =
        RecipeIngredientEntity(recipeId = 1, nameAr = name, normalizedKey = "", quantity = qty, unit = unit, isEstimated = estimated)

    @Test
    fun stageSuffixesAndTyposAreCleaned() {
        assertEquals("سكر بني", IngredientConsolidator.cleanName("سحر بني"))
        assertEquals("دقيق", IngredientConsolidator.cleanName("دقيق للتغطية"))
        assertEquals("فلفل حار", IngredientConsolidator.cleanName("فلفل حار لزيت ناشفيل"))
        assertEquals("صدر دجاج", IngredientConsolidator.cleanName("صدر دجاج (مقطع شرائح)"))
        assertEquals("ملح", IngredientConsolidator.cleanName("ملح للدجاج"))
        assertEquals("ماء", IngredientConsolidator.cleanName("ماء ساخن"))
    }

    @Test
    fun realDifferencesAreKept() {
        // These must stay separate rows.
        val keys = listOf("ليمون", "لبن", "لحم مفروم", "زيت زيتون", "زيتون", "ثوم", "ثوم بودرة", "حليب بودرة", "حليب", "سكر", "سكر بني", "فلفل رومي احمر")
            .map { IngredientConsolidator.mergeKey(it) }
        assertEquals(keys.size, keys.toSet().size)
        assertEquals("ليمون", IngredientConsolidator.cleanName("ليمون"))
    }

    @Test
    fun nashvilleChickenListCollapses() {
        val list = listOf(
            ing("صدر دجاج", 2.0, "حبة"),
            ing("ملح للدجاج", 1.0, "ملعقة صغيرة"),
            ing("فلفل أسود مطحون", 1.0, "ملعقة صغيرة"),
            ing("بابريكا", 1.0, "ملعقة صغيرة"),
            ing("بابريكا مدخنة لزيت ناشفيل", 1.0, "ملعقة كبيرة"),
            ing("شطة", 1.0, "ملعقة صغيرة"),
            ing("فلفل كايين لزيت ناشفيل", 2.0, "ملعقة كبيرة", estimated = true),
            ing("بودرة فلفل حار", 1.0, "ملعقة صغيرة"),
            ing("زيت للقلي", 2.0, "كوب"),
            ing("زيت ساخن لزيت ناشفيل", 0.5, "كوب"),
            ing("زيت نباتي", 0.0, "رشة"),
            ing("سحر بني", 1.0, "ملعقة كبيرة"),
            ing("ملح", 0.5, "ملعقة صغيرة"),
            ing("فلفل اسود", 0.5, "ملعقة صغيرة"),
            ing("دقيق للتغطية", 1.0, "كوب"),
            ing("طحين", 0.5, "كوب")
        )
        val out = IngredientConsolidator.consolidate(list)
        val names = out.map { it.nameAr }
        assertEquals(listOf("صدر دجاج", "ملح", "فلفل أسود", "بابريكا", "شطة", "زيت نباتي", "سكر بني", "دقيق"), names)

        val oil = out.first { it.nameAr == "زيت نباتي" }
        assertEquals(2.5, oil.quantity, 0.01)
        assertEquals("كوب", oil.unit)

        // 1 tsp + 1 tbsp = 4 tsp → 1⅓ tbsp, rounded to the quarter.
        val paprika = out.first { it.nameAr == "بابريكا" }
        assertEquals("ملعقة كبيرة", paprika.unit)
        assertEquals(1.25, paprika.quantity, 0.01)

        val chili = out.first { it.nameAr == "شطة" }
        assertTrue(chili.isEstimated)
        assertEquals(2.75, chili.quantity, 0.01) // 1 tsp + 2 tbsp + 1 tsp = 8 tsp

        val flour = out.first { it.nameAr == "دقيق" }
        assertEquals(1.5, flour.quantity, 0.01)
    }

    @Test
    fun cleanListIsLeftAlone() {
        val list = listOf(ing("معكرونة", 250.0, "جم"), ing("جبنة شيدر", 1.0, "كوب"), ing("ثوم", 3.0, "فص"))
        assertFalse(IngredientConsolidator.wouldChange(list))
        assertEquals(list.map { it.quantity }, IngredientConsolidator.consolidate(list).map { it.quantity })
    }
}
