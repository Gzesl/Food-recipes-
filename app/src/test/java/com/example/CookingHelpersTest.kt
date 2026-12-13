package com.example

import com.example.domain.NutritionEstimator
import com.example.domain.PlanDays
import com.example.domain.RecipeQualityCheck
import com.example.domain.ServingScaler
import com.example.domain.ShoppingMerge
import com.example.domain.StepTimers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CookingHelpersTest {

    @Test
    fun qualityCheckFindsMissingAndUnusedIngredients() {
        val report = RecipeQualityCheck.check(
            ingredients = listOf(
                RecipeQualityCheck.Ingredient("صدور دجاج", false),
                RecipeQualityCheck.Ingredient("أرز بسمتي", true),
                RecipeQualityCheck.Ingredient("هيل", false),
                RecipeQualityCheck.Ingredient("ملح", false)
            ),
            steps = listOf(
                "اقلي البصل والثوم في الزيت حتى يذبل",
                "أضيفي الدجاج واتركيه 10 دقائق",
                "أضيفي الأرز والماء واطبخيه"
            )
        )
        assertEquals(listOf("أرز بسمتي"), report.estimated)
        assertTrue(report.missingFromList.containsAll(listOf("بصل", "ثوم", "زيت")))
        assertTrue("الدجاج listed" , "دجاج" !in report.missingFromList)
        assertTrue("أرز listed", "أرز" !in report.missingFromList)
        assertEquals(listOf("هيل"), report.unusedInSteps)
        assertEquals(listOf(0), report.missingByStep.keys.toList())
    }

    @Test
    fun qualityCheckCatchesForgottenCoatingAndSauce() {
        val report = RecipeQualityCheck.check(
            listOf(RecipeQualityCheck.Ingredient("صدور دجاج", false), RecipeQualityCheck.Ingredient("معكرونة", false)),
            listOf(
                "احشي الدجاج بالموزاريلا",
                "غطّسي الدجاج في الطحين ثم البيض ثم البانكو",
                "في الزبدة شوّحي الثوم وأضيفي الكريمة والبارميزان",
                "اسلقي المعكرونة وقدميها مع الدجاج"
            )
        )
        assertTrue(report.missingFromList.toString(), report.missingFromList.containsAll(
            listOf("جبن موزاريلا", "طحين", "بيض", "بانكو", "زبدة", "ثوم", "كريمة", "جبن بارميزان")
        ))
    }

    @Test
    fun incompleteRecipesAreDetected() {
        val shortOne = listOf("اقلي الدجاج", "قدّمه")
        val r1 = RecipeQualityCheck.check(listOf(RecipeQualityCheck.Ingredient("دجاج", false)), shortOne)
        assertTrue(RecipeQualityCheck.needsCompletion(1, shortOne, r1))

        val ings = listOf("أرز", "دجاج", "بصل", "طماطم", "ملح").map { RecipeQualityCheck.Ingredient(it, false) }
        val full = listOf(
            "اغسلي الأرز وانقعيه في الماء نصف ساعة ثم صفّيه جيداً",
            "قطّعي البصل شرائح رفيعة وحمّريه حتى يصبح ذهبياً",
            "أضيفي الدجاج وقلّبيه حتى يتغير لونه ثم أضيفي الطماطم والملح",
            "أضيفي الأرز والماء واتركيه على نار هادئة حتى ينضج ويتشرب الماء"
        )
        val r2 = RecipeQualityCheck.check(ings, full)
        assertTrue(r2.missingFromList.toString(), !RecipeQualityCheck.needsCompletion(ings.size, full, r2))
    }

    @Test
    fun qualityCheckIsCleanForConsistentRecipe() {
        val report = RecipeQualityCheck.check(
            listOf(
                RecipeQualityCheck.Ingredient("بيض", false),
                RecipeQualityCheck.Ingredient("زيت زيتون", false),
                RecipeQualityCheck.Ingredient("طماطم", false)
            ),
            listOf("سخني زيت الزيتون", "أضيفي الطماطم ثم البيض")
        )
        assertTrue(report.missingFromList.toString(), report.isClean)
    }

    @Test
    fun timersReadArabicAndEnglishDurations() {
        assertEquals(listOf(600), StepTimers.find("اتركيه على النار 10 دقائق").map { it.seconds })
        assertEquals(listOf(900), StepTimers.find("يطبخ ١٥ دقيقة").map { it.seconds })
        assertEquals(listOf(3600), StepTimers.find("يترك في الفرن لمدة ساعة").map { it.seconds })
        assertEquals(listOf(1800), StepTimers.find("نصف ساعة على نار هادئة").map { it.seconds })
        assertEquals(listOf(5400), StepTimers.find("ساعة ونصف حتى ينضج").map { it.seconds })
        assertEquals(listOf(120), StepTimers.find("قلّب دقيقتين").map { it.seconds })
        assertEquals(listOf(1200), StepTimers.find("Bake 20-25 minutes").map { it.seconds })
        assertEquals(listOf(30), StepTimers.find("اخفقي 30 ثانية").map { it.seconds })
        assertEquals(listOf(300, 2700), StepTimers.find("حمّري 5 دقائق ثم اطبخي 45 دقيقة").map { it.seconds })
        assertTrue(StepTimers.find("أضيفي 2 كوب ماء").isEmpty())
        assertEquals("09:05", StepTimers.format(545))
    }

    @Test
    fun servingScalerRoundsLikeACook() {
        assertEquals(1.5, ServingScaler.scale(1.0, 1.5, "حبة"), 1e-9)
        assertEquals(375.0, ServingScaler.scale(250.0, 1.5, "جم"), 1e-9)
        assertEquals(0.75, ServingScaler.scale(0.5, 1.5, "كوب"), 1e-9)
        assertEquals(0.5, ServingScaler.scale(1.0, 0.25, "حبة"), 1e-9)
        assertEquals(2.0, ServingScaler.factor(2, 4), 1e-9)
        assertEquals("1½", ServingScaler.format(1.5))
        assertEquals("¾", ServingScaler.format(0.75))
        assertEquals("250", ServingScaler.format(250.0))
    }

    @Test
    fun shoppingMergeCombinesAndSubtractsPantry() {
        val lines = ShoppingMerge.merge(
            needs = listOf(
                ShoppingMerge.Need("بصل", "بصل", 2.0, "حبة", "كبسة"),
                ShoppingMerge.Need("بصل", "بصل", 1.0, "حبة", "مندي"),
                ShoppingMerge.Need("ارز", "أرز", 500.0, "جم", "كبسة"),
                ShoppingMerge.Need("ارز", "أرز", 1.0, "كجم", "مندي"),
                ShoppingMerge.Need("ملح", "ملح", 1.0, "رشة", "كبسة")
            ),
            pantry = listOf(
                ShoppingMerge.Stock("ارز", 1.0, "كجم"),
                ShoppingMerge.Stock("ملح", 500.0, "جم")
            )
        )
        val onion = lines.single { it.key == "بصل" }
        assertEquals(3.0, onion.quantity, 1e-9)
        assertEquals(listOf("كبسة", "مندي"), onion.recipeTitles)
        assertEquals(500.0, lines.single { it.key == "ارز" }.quantity, 1e-9)
        assertTrue(lines.none { it.key == "ملح" })
    }

    @Test
    fun nutritionEstimateNeedsRecognisedIngredients() {
        val estimate = NutritionEstimator.estimate(
            listOf(
                NutritionEstimator.Item("صدور دجاج", 500.0, "جم"),
                NutritionEstimator.Item("أرز بسمتي", 2.0, "كوب"),
                NutritionEstimator.Item("زيت", 2.0, "ملعقة كبيرة"),
                NutritionEstimator.Item("ملح", 1.0, "رشة")
            ),
            servings = 4
        )
        assertNotNull(estimate)
        // 825 + 1368 + ~240 kcal over 4 servings
        assertTrue(estimate!!.caloriesPerServing in 550..680)
        assertTrue(estimate.proteinPerServing in 40..50)
        assertNull(NutritionEstimator.estimate(listOf(NutritionEstimator.Item("صلصة غامضة", 1.0, "كوب")), 2))
    }

    @Test
    fun planWeeksStartOnSaturday() {
        // 2026-12-12 is a Saturday: epoch day 20799
        assertEquals("السبت", PlanDays.dayName(20799))
        assertEquals(20799L, PlanDays.weekStart(20799))
        assertEquals(20799L, PlanDays.weekStart(20805))
        assertEquals(20806L, PlanDays.weekStart(20806))
        assertEquals("12/12", PlanDays.shortDate(20799))
    }
}
