package com.example

import com.example.domain.BuiltInSuggestions
import com.example.domain.HalalSanitizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The starter recipes in "وصفات مقترحة" are many, varied, complete and Halal. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BuiltInSuggestionsTest {

    @Test
    fun starterRecipesAreCompleteAndHalal() {
        val all = BuiltInSuggestions.ALL
        assertTrue("only ${all.size} recipes", all.size >= 60)
        assertEquals(all.size, all.map { it.recipe.sourcePostId }.toSet().size)
        assertEquals(all.size, all.map { it.recipe.titleAr }.toSet().size)
        all.forEach { s ->
            val r = s.recipe
            assertTrue(r.titleAr, r.isSuggested)
            assertTrue(r.titleAr, r.dishNameEn.isNotBlank())
            assertTrue(r.titleAr, s.ingredients.size >= 3)
            assertTrue(r.titleAr, r.stepsJson.length > 10)
            assertTrue(r.titleAr, r.difficultyScore in 1..10)
            s.ingredients.forEach { ing ->
                assertTrue("${r.titleAr}: ${ing.nameAr}", ing.quantity > 0)
                assertFalse("${r.titleAr}: ${ing.nameAr}", HalalSanitizer.isExplicitlyNonHalal(ing.nameAr))
            }
        }
    }
}
