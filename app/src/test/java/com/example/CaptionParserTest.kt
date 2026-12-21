package com.example

import com.example.domain.CaptionParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptionParserTest {

    private val caption = """
        Nashville Hot Chicken Pasta 🔥🍝

        CHICKEN:
        - 2 chicken breasts
        - 1 cup flour
        - 1 tsp salt
        - 2 eggs

        PASTA & SAUCE:
        - 250g penne
        - 2 tbsp butter
        - 3 cloves garlic
        - 1 cup heavy cream

        SAUCE SEASONINGS:
        - 1 tsp smoked paprika
        - Salt & pepper

        Instructions:
        1. Coat the chicken in flour and egg, then fry until golden.
        2. Melt butter, add garlic and cream, then toss with the penne.

        #pasta #dinner @someone
    """.trimIndent()

    @Test
    fun keepsTheCaptionGroups() {
        val p = CaptionParser.parse(caption)
        assertEquals("Nashville Hot Chicken Pasta", p.title)
        assertEquals(listOf("الدجاج", "المكرونة والصلصة", "بهارات الصلصة"), p.sections)
        assertEquals(10, p.ingredients.size)
        assertEquals(2, p.steps.size)
    }

    @Test
    fun amountsAreTakenAsWritten() {
        val p = CaptionParser.parse(caption)
        val penne = p.ingredients.first { it.name == "penne" }
        assertEquals(250.0, penne.quantity, 0.0)
        assertEquals("جم", penne.unit)
        assertEquals("المكرونة والصلصة", penne.section)
        val garlic = p.ingredients.first { it.name == "garlic" }
        assertEquals("فص", garlic.unit)
        val salt = p.ingredients.first { it.name.startsWith("Salt &") }
        assertTrue(!salt.hasAmount)
    }

    @Test
    fun arabicCaptionWorksToo() {
        val p = CaptionParser.parse(
            """
            كبسة دجاج
            المكونات:
            - ٢ كوب رز
            - ١ دجاجة
            للصلصة:
            - ٢ ملعقة كبيرة صلصة طماطم
            الطريقة:
            ١- اغسل الرز وانقعه نصف ساعة
            """.trimIndent()
        )
        assertEquals("كبسة دجاج", p.title)
        assertEquals(listOf("الصلصة"), p.sections)
        assertEquals(2.0, p.ingredients.first().quantity, 0.0)
        assertEquals("كوب", p.ingredients.first().unit)
        assertEquals(1, p.steps.size)
    }
}
