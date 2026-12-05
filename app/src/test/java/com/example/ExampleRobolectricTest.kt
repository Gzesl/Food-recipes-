package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.PantryItemEntity
import com.example.data.local.RecipeEntity
import com.example.data.local.RecipeIngredientEntity
import com.example.domain.IngredientNormalizer
import com.example.domain.PantryMatcher
import com.example.domain.StockMatchLevel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    private lateinit var db: AppDatabase

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun readArabicAppNameFromContext() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("وصفتي الحلال", appName)
    }

    @Test
    fun recipesAreSortedEasiestToHardestByDefault() = runTest {
        db.recipeDao().insertRecipeWithIngredients(
            RecipeEntity(titleAr = "وصفة صعبة", difficultyScore = 9, difficultyLabelAr = "صعب", totalTimeMinutes = 60),
            emptyList()
        )
        db.recipeDao().insertRecipeWithIngredients(
            RecipeEntity(titleAr = "وصفة سهلة جداً", difficultyScore = 1, difficultyLabelAr = "سهل جداً", totalTimeMinutes = 10),
            emptyList()
        )
        db.recipeDao().insertRecipeWithIngredients(
            RecipeEntity(titleAr = "وصفة متوسطة", difficultyScore = 5, difficultyLabelAr = "متوسط", totalTimeMinutes = 30),
            emptyList()
        )

        val recipes = db.recipeDao().observeAllRecipesEasiestFirst().first()
        assertEquals(listOf("وصفة سهلة جداً", "وصفة متوسطة", "وصفة صعبة"), recipes.map { it.recipe.titleAr })
    }

    @Test
    fun pantryMatcherEvaluatesUnitConversionCorrectly() = runTest {
        val recipeId = db.recipeDao().insertRecipeWithIngredients(
            RecipeEntity(titleAr = "دجاج مشوي", difficultyScore = 2, difficultyLabelAr = "سهل جداً"),
            listOf(
                RecipeIngredientEntity(
                    recipeId = 0L,
                    nameAr = "صدور دجاج",
                    normalizedKey = IngredientNormalizer.normalizeKey("صدور دجاج"),
                    quantity = 500.0,
                    unit = "جم"
                ),
                RecipeIngredientEntity(
                    recipeId = 0L,
                    nameAr = "ثوم",
                    normalizedKey = IngredientNormalizer.normalizeKey("ثوم"),
                    quantity = 3.0,
                    unit = "فص"
                )
            )
        )
        val rw = db.recipeDao().getRecipeById(recipeId)!!
        val pantry = listOf(
            PantryItemEntity(
                nameAr = "صدر دجاج",
                normalizedKey = IngredientNormalizer.normalizeKey("صدر دجاج"),
                quantity = 1.0,
                unit = "كجم"
            )
        )

        val match = PantryMatcher.evaluateRecipe(rw, pantry)
        assertEquals(1, match.availableCount)
        assertEquals(1, match.missingCount)
        assertEquals(StockMatchLevel.AVAILABLE, match.ingredientMatches[0].level)
        assertEquals(StockMatchLevel.MISSING, match.ingredientMatches[1].level)
        assertTrue(match.readinessRatio > 0.4f)
    }
}
