package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Upgrading from the first database version must keep every saved recipe and pantry item. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DatabaseMigrationTest {

    @Test
    fun version1DataSurvivesUpgrade() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "migration-test.db"
        context.deleteDatabase(name)

        // The schema exactly as version 1 of the app created it.
        SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name), null).use { db ->
            V1_SCHEMA.forEach { db.execSQL(it) }
            db.execSQL(
                "INSERT INTO recipes (id, titleAr, summaryAr, sourcePlatform, sourceUrl, sourcePostId, sourceLanguage, " +
                    "difficultyScore, difficultyLabelAr, prepTimeMinutes, cookTimeMinutes, totalTimeMinutes, servings, " +
                    "hasEstimatedQuantities, hasHalalSubstitutions, halalSubstitutionSummaryAr, stepsJson, substitutionsJson, " +
                    "extractedVisualText, thumbnailUri, cookedCount, isFavorite, createdAt) VALUES " +
                    "(7, 'كبسة', '', 'يدوي', '', '', 'العربية', 5, 'متوسط', 10, 40, 50, 4, 0, 0, '', '[]', '[]', '', '', 2, 1, 1000)"
            )
            db.execSQL(
                "INSERT INTO recipe_ingredients (recipeId, nameAr, normalizedKey, quantity, unit, isEstimated, halalNote, sortOrder) " +
                    "VALUES (7, 'أرز', 'ارز', 2.0, 'كوب', 0, '', 0)"
            )
            db.execSQL(
                "INSERT INTO pantry_items (nameAr, normalizedKey, quantity, unit, status, updatedAt) " +
                    "VALUES ('بصل', 'بصل', 3.0, 'حبة', 'متوفر', 1000)"
            )
            db.version = 1
        }

        val room = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4, AppDatabase.MIGRATION_4_5, AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7)
            .allowMainThreadQueries()
            .build()
        try {
            val recipe = room.recipeDao().getRecipeById(7L)!!
            assertEquals("كبسة", recipe.recipe.titleAr)
            assertEquals(2, recipe.recipe.cookedCount)
            assertFalse(recipe.recipe.isSuggested)
            assertEquals("", recipe.recipe.dishNameEn)
            assertEquals(1, recipe.ingredients.size)
            assertEquals(1, room.pantryDao().getAllPantrySnapshot().size)
            assertFalse(recipe.recipe.isVerified)
            assertEquals("[]", recipe.recipe.completedStepsJson)
            assertEquals(0, recipe.recipe.batchStatus)
            // The meal planner table exists after the upgrade and links to recipes.
            room.mealPlanDao().insert(com.example.data.local.MealPlanEntity(epochDay = 20800, slot = "غداء", recipeId = 7L, servings = 4))
            assertEquals(1, room.mealPlanDao().getRange(20800, 20806).size)
        } finally {
            room.close()
            context.deleteDatabase(name)
        }
    }

    private companion object {
        val V1_SCHEMA = listOf(
            "CREATE TABLE IF NOT EXISTS `recipes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `titleAr` TEXT NOT NULL, " +
                "`summaryAr` TEXT NOT NULL, `sourcePlatform` TEXT NOT NULL, `sourceUrl` TEXT NOT NULL, `sourcePostId` TEXT NOT NULL, " +
                "`sourceLanguage` TEXT NOT NULL, `difficultyScore` INTEGER NOT NULL, `difficultyLabelAr` TEXT NOT NULL, " +
                "`prepTimeMinutes` INTEGER NOT NULL, `cookTimeMinutes` INTEGER NOT NULL, `totalTimeMinutes` INTEGER NOT NULL, " +
                "`servings` INTEGER NOT NULL, `hasEstimatedQuantities` INTEGER NOT NULL, `hasHalalSubstitutions` INTEGER NOT NULL, " +
                "`halalSubstitutionSummaryAr` TEXT NOT NULL, `stepsJson` TEXT NOT NULL, `substitutionsJson` TEXT NOT NULL, " +
                "`extractedVisualText` TEXT NOT NULL, `thumbnailUri` TEXT NOT NULL, `cookedCount` INTEGER NOT NULL, " +
                "`isFavorite` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)",
            "CREATE INDEX IF NOT EXISTS `index_recipes_difficultyScore_totalTimeMinutes` ON `recipes` (`difficultyScore`, `totalTimeMinutes`)",
            "CREATE INDEX IF NOT EXISTS `index_recipes_sourceUrl` ON `recipes` (`sourceUrl`)",
            "CREATE INDEX IF NOT EXISTS `index_recipes_sourcePostId` ON `recipes` (`sourcePostId`)",
            "CREATE TABLE IF NOT EXISTS `recipe_ingredients` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `recipeId` INTEGER NOT NULL, " +
                "`nameAr` TEXT NOT NULL, `normalizedKey` TEXT NOT NULL, `quantity` REAL NOT NULL, `unit` TEXT NOT NULL, " +
                "`isEstimated` INTEGER NOT NULL, `halalNote` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, " +
                "FOREIGN KEY(`recipeId`) REFERENCES `recipes`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE INDEX IF NOT EXISTS `index_recipe_ingredients_recipeId` ON `recipe_ingredients` (`recipeId`)",
            "CREATE INDEX IF NOT EXISTS `index_recipe_ingredients_normalizedKey` ON `recipe_ingredients` (`normalizedKey`)",
            "CREATE TABLE IF NOT EXISTS `pantry_items` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `nameAr` TEXT NOT NULL, " +
                "`normalizedKey` TEXT NOT NULL, `quantity` REAL NOT NULL, `unit` TEXT NOT NULL, `status` TEXT NOT NULL, " +
                "`updatedAt` INTEGER NOT NULL)",
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_pantry_items_normalizedKey` ON `pantry_items` (`normalizedKey`)",
            "CREATE TABLE IF NOT EXISTS `shopping_items` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `nameAr` TEXT NOT NULL, " +
                "`normalizedKey` TEXT NOT NULL, `quantity` REAL NOT NULL, `unit` TEXT NOT NULL, `recipeId` INTEGER, " +
                "`recipeTitleAr` TEXT NOT NULL, `isPurchased` INTEGER NOT NULL, `halalNote` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)",
            "CREATE INDEX IF NOT EXISTS `index_shopping_items_normalizedKey` ON `shopping_items` (`normalizedKey`)",
            "CREATE INDEX IF NOT EXISTS `index_shopping_items_isPurchased` ON `shopping_items` (`isPurchased`)"
        )
    }
}
