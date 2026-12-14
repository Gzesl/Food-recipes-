package com.example

import com.example.data.local.BatchStatus
import com.example.data.repository.BatchSelection
import com.example.data.repository.RecipeRepository.CompletionCandidate
import com.example.data.repository.RecipeRepository.CompletionScope
import org.junit.Assert.assertEquals
import org.junit.Test

class BatchSelectionTest {

    private val recipes = listOf(
        CompletionCandidate(1, "ناقصة جديدة", isVerified = false, incomplete = true),
        CompletionCandidate(2, "ناقصة صُححت", isVerified = false, incomplete = true, status = BatchStatus.DONE),
        CompletionCandidate(3, "تعذرت", isVerified = false, incomplete = true, status = BatchStatus.FAILED),
        CompletionCandidate(4, "توقفت عند قفل الشاشة", isVerified = false, incomplete = false, status = BatchStatus.IN_PROGRESS),
        CompletionCandidate(5, "بقيت كما هي", isVerified = false, incomplete = true, status = BatchStatus.UNCHANGED),
        CompletionCandidate(6, "كاملة مراجَعة", isVerified = true, incomplete = false),
        CompletionCandidate(7, "ناقصة مراجَعة", isVerified = true, incomplete = true)
    )

    private fun ids(scope: CompletionScope, includeVerified: Boolean) =
        BatchSelection.select(recipes, scope, includeVerified).map { it.id }

    @Test
    fun processedRecipesLeaveTheCount() {
        assertEquals(listOf(1L, 3L), ids(CompletionScope.INCOMPLETE, false))
        assertEquals(listOf(1L, 3L, 7L), ids(CompletionScope.INCOMPLETE, true))
        assertEquals(listOf(1L, 3L, 4L), ids(CompletionScope.UNPROCESSED, false))
    }

    @Test
    fun stuckMeansFailedOrInterrupted() {
        assertEquals(listOf(3L, 4L), ids(CompletionScope.STUCK, true))
    }

    @Test
    fun allRedoesEverythingButVerifiedNeedsConsent() {
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), ids(CompletionScope.ALL, false))
        assertEquals(7, ids(CompletionScope.ALL, true).size)
    }
}
