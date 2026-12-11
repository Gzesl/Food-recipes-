package com.example

import com.example.domain.DedupeCandidate
import com.example.domain.RecipeDeduplicator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeDeduplicatorTest {

    private fun r(
        id: Long, title: String, ings: List<String>, steps: List<String> = emptyList(),
        url: String = "", photo: Boolean = false, suggested: Boolean = false
    ) = DedupeCandidate(id, title, ings, steps, sourceUrl = url, hasPhoto = photo, isSuggested = suggested)

    private val kabsaIngs = listOf("أرز بسمتي", "دجاج", "بصل", "طماطم", "بهارات كبسة", "زيت")
    private val kabsaSteps = listOf("قطّع البصل وحمّره في الزيت", "أضف الدجاج والبهارات واتركه ينضج", "أضف الأرز والماء واتركه على نار هادئة")

    @Test
    fun fillerWordsAndPunctuationIgnoredInTitle() {
        assertEquals(1.0, RecipeDeduplicator.titleSimilarity("كبسة الدجاج", "خلطة كبسة دجاج سريعة التحضير!"), 0.001)
        assertEquals(RecipeDeduplicator.titleKey("كبسة  دجاج"), RecipeDeduplicator.titleKey("طريقة عمل كبسة الدجاج"))
    }

    @Test
    fun sameRecipeWithVariedTitleIsDuplicate() {
        val a = r(1, "كبسة دجاج", kabsaIngs, kabsaSteps)
        val b = r(2, "خلطة كبسة الدجاج سريعة التحضير", kabsaIngs.dropLast(1) + "زيت نباتي", kabsaSteps)
        assertTrue(RecipeDeduplicator.isDuplicate(a, b))
    }

    @Test
    fun differentDishesWithSharedBasicsAreNotDuplicates() {
        val a = r(1, "كبسة دجاج", kabsaIngs, kabsaSteps)
        val b = r(2, "شوربة عدس", listOf("عدس", "بصل", "جزر", "كمون", "زيت"), listOf("اسلق العدس مع الجزر", "اهرس الشوربة"))
        assertFalse(RecipeDeduplicator.isDuplicate(a, b))
        val c = r(3, "كبسة لحم", listOf("أرز", "لحم غنم", "بصل", "هيل", "قرفة"), listOf("اسلق اللحم مع الهيل ساعتين"))
        assertFalse(RecipeDeduplicator.isDuplicate(a, c))
    }

    @Test
    fun sameSourceLinkIsDuplicate() {
        val a = r(1, "باستا", listOf("مكرونة"), url = "https://www.instagram.com/reel/ABC123/?igsh=xyz")
        val b = r(2, "مكرونة بالصلصة", listOf("صلصة"), url = "https://instagram.com/reel/ABC123")
        assertTrue(RecipeDeduplicator.isDuplicate(a, b))
    }

    @Test
    fun suggestedAndSavedAreKeptApart() {
        val a = r(1, "كبسة دجاج", kabsaIngs, kabsaSteps, suggested = true)
        val b = r(2, "كبسة دجاج", kabsaIngs, kabsaSteps, suggested = false)
        assertFalse(RecipeDeduplicator.isDuplicate(a, b))
    }

    @Test
    fun groupsKeepTheMostCompleteCopy() {
        val bare = r(1, "كبسة دجاج", kabsaIngs.take(4), kabsaSteps.take(1))
        val full = r(2, "كبسة الدجاج", kabsaIngs, kabsaSteps, photo = true)
        val other = r(3, "كبسة دجاج سهلة", kabsaIngs, kabsaSteps)
        val soup = r(4, "شوربة عدس", listOf("عدس", "بصل"), listOf("اسلق العدس"))
        val groups = RecipeDeduplicator.groups(listOf(bare, full, other, soup))
        assertEquals(1, groups.size)
        assertEquals(2L, groups[0].keep.id)
        assertEquals(setOf(1L, 3L), groups[0].remove.map { it.id }.toSet())
    }

    @Test
    fun findMatchSkipsItself() {
        val a = r(5, "كبسة دجاج", kabsaIngs, kabsaSteps)
        assertEquals(null, RecipeDeduplicator.findMatch(a, listOf(a)))
        assertEquals(5L, RecipeDeduplicator.findMatch(a.copy(id = 0), listOf(a))?.id)
    }
}
