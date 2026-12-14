package com.example

import com.example.domain.ApplianceDetector
import com.example.domain.PriceEstimator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BudgetHelpersTest {

    @Test
    fun defaultPricesFollowTheAmount() {
        val chicken = PriceEstimator.estimate("صدر دجاج", "صدر دجاج", 500.0, "جم")!!
        assertEquals(16.0, chicken, 0.01)
        val eggs = PriceEstimator.estimate("بيض", "بيض", 6.0, "حبة")!!
        assertEquals(4.75, eggs, 0.01) // 6 × 0.8 = 4.8, to the quarter
        assertEquals(0.0, PriceEstimator.estimate("ملح", "ملح", 1.0, "رشة")!!, 0.0)
        assertNull(PriceEstimator.estimate("زعتر بري", "زعتر بري", 1.0, "حزمة"))
    }

    @Test
    fun typedPriceIsRememberedPerUnit() {
        val r = PriceEstimator.remember(total = 30.0, quantity = 1.0, unit = "كجم")!!
        val memory = mapOf("لحم" to r)
        // 500 g at the typed 30 per kg.
        assertEquals(15.0, PriceEstimator.estimate("لحم", "لحم", 500.0, "جم", memory)!!, 0.01)
    }

    @Test
    fun appliancesComeFromTheSteps() {
        val steps = listOf("سخّن الفرن على 200 درجة", "اخلط الصلصة في الخلاط")
        assertEquals(setOf("oven", "blender"), ApplianceDetector.required(steps))
        assertTrue(ApplianceDetector.missing(steps, emptySet()).isEmpty())
        assertEquals(listOf("oven"), ApplianceDetector.missing(steps, setOf("blender", "microwave")).map { it.id })
    }
}
