package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface RecipeDao {
    @Transaction
    @Query("SELECT * FROM recipes ORDER BY difficultyScore ASC, totalTimeMinutes ASC, createdAt DESC")
    fun observeAllRecipesEasiestFirst(): Flow<List<RecipeWithIngredients>>

    @Transaction
    @Query("SELECT * FROM recipes WHERE id = :recipeId")
    fun observeRecipeById(recipeId: Long): Flow<RecipeWithIngredients?>

    @Transaction
    @Query("SELECT * FROM recipes WHERE id = :recipeId")
    suspend fun getRecipeById(recipeId: Long): RecipeWithIngredients?

    @Query("SELECT * FROM recipes WHERE sourceUrl = :url AND sourceUrl != '' LIMIT 1")
    suspend fun findBySourceUrl(url: String): RecipeEntity?

    @Query("SELECT * FROM recipes WHERE sourcePostId = :postId AND sourcePostId != '' LIMIT 1")
    suspend fun findBySourcePostId(postId: String): RecipeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecipe(recipe: RecipeEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertIngredients(ingredients: List<RecipeIngredientEntity>)

    @Transaction
    suspend fun insertRecipeWithIngredients(
        recipe: RecipeEntity,
        ingredients: List<RecipeIngredientEntity>
    ): Long {
        val id = insertRecipe(recipe)
        val mapped = com.example.domain.IngredientConsolidator.consolidate(ingredients).mapIndexed { idx, ing ->
            ing.copy(recipeId = id, sortOrder = idx)
        }
        insertIngredients(mapped)
        return id
    }

    @Query("DELETE FROM recipe_ingredients WHERE id = :ingredientId")
    suspend fun deleteIngredientById(ingredientId: Long)

    @Query("DELETE FROM recipe_ingredients WHERE recipeId = :recipeId")
    suspend fun deleteIngredientsForRecipe(recipeId: Long)

    /** Swaps in fuller content for a recipe while keeping its id (and so its photo and media). */
    @Transaction
    suspend fun replaceRecipeContent(recipe: RecipeEntity, ingredients: List<RecipeIngredientEntity>) {
        updateRecipe(recipe)
        deleteIngredientsForRecipe(recipe.id)
        insertIngredients(
            com.example.domain.IngredientConsolidator.consolidate(ingredients)
                .mapIndexed { idx, ing -> ing.copy(id = 0, recipeId = recipe.id, sortOrder = idx) }
        )
    }

    @Update
    suspend fun updateRecipe(recipe: RecipeEntity)

    @Query("UPDATE recipes SET batchStatus = :status WHERE id = :recipeId")
    suspend fun setBatchStatus(recipeId: Long, status: Int)

    @Query("UPDATE recipes SET cookedCount = cookedCount + 1 WHERE id = :recipeId")
    suspend fun incrementCookedCount(recipeId: Long)

    @Query("UPDATE recipes SET isFavorite = :isFavorite WHERE id = :recipeId")
    suspend fun setFavorite(recipeId: Long, isFavorite: Boolean)

    @Query("UPDATE recipes SET thumbnailUri = :uri WHERE id = :recipeId")
    suspend fun setThumbnail(recipeId: Long, uri: String)

    @Query("UPDATE recipes SET isVerified = :verified WHERE id = :recipeId")
    suspend fun setVerified(recipeId: Long, verified: Boolean)

    @Query("SELECT COUNT(*) FROM recipes WHERE thumbnailUri = :uri")
    suspend fun countUsingThumbnail(uri: String): Int

    @Query("SELECT * FROM recipes WHERE thumbnailUri = ''")
    suspend fun findWithoutPhoto(): List<RecipeEntity>

    @Query("SELECT id FROM recipes")
    suspend fun allRecipeIds(): List<Long>

    @Query("SELECT titleAr FROM recipes WHERE isSuggested = 1")
    suspend fun suggestedTitles(): List<String>

    @Query("DELETE FROM recipes WHERE id = :recipeId")
    suspend fun deleteRecipeById(recipeId: Long)

    @Query("DELETE FROM recipes")
    suspend fun deleteAllRecipes()

    @Transaction
    @Query("SELECT * FROM recipes ORDER BY createdAt ASC")
    suspend fun getAllSnapshot(): List<RecipeWithIngredients>
}

@Dao
interface PantryDao {
    @Query("SELECT * FROM pantry_items ORDER BY status ASC, nameAr ASC")
    fun observeAllPantryItems(): Flow<List<PantryItemEntity>>

    @Query("SELECT * FROM pantry_items")
    suspend fun getAllPantrySnapshot(): List<PantryItemEntity>

    @Query("SELECT * FROM pantry_items WHERE normalizedKey = :key LIMIT 1")
    suspend fun findByNormalizedKey(key: String): PantryItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPantryItem(item: PantryItemEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<PantryItemEntity>)

    @Query("DELETE FROM pantry_items WHERE id = :id")
    suspend fun deletePantryItemById(id: Long)

    @Query("DELETE FROM pantry_items")
    suspend fun deleteAllPantryItems()
}

@Dao
interface ShoppingDao {
    @Query("SELECT * FROM shopping_items ORDER BY isPurchased ASC, createdAt DESC")
    fun observeAllShoppingItems(): Flow<List<ShoppingItemEntity>>

    @Query("SELECT COUNT(*) FROM shopping_items WHERE isPurchased = 0")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT * FROM shopping_items")
    suspend fun getAllShoppingSnapshot(): List<ShoppingItemEntity>

    @Query("SELECT * FROM shopping_items WHERE normalizedKey = :key AND isPurchased = 0 LIMIT 1")
    suspend fun findPendingByKey(key: String): ShoppingItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertShoppingItem(item: ShoppingItemEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<ShoppingItemEntity>)

    @Update
    suspend fun updateShoppingItem(item: ShoppingItemEntity)

    @Query("DELETE FROM shopping_items WHERE id = :id")
    suspend fun deleteShoppingItemById(id: Long)

    @Query("UPDATE shopping_items SET price = :price WHERE id = :id")
    suspend fun setPrice(id: Long, price: Double)

    @Query("DELETE FROM shopping_items WHERE isPurchased = 1")
    suspend fun clearPurchased()

    @Query("UPDATE shopping_items SET recipeId = :toRecipeId WHERE recipeId = :fromRecipeId")
    suspend fun moveToRecipe(fromRecipeId: Long, toRecipeId: Long)

    @Query("DELETE FROM shopping_items")
    suspend fun deleteAllShoppingItems()
}

@Dao
interface MealPlanDao {
    @Transaction
    @Query("SELECT * FROM meal_plan WHERE epochDay BETWEEN :fromDay AND :toDay ORDER BY epochDay ASC, createdAt ASC")
    fun observeRange(fromDay: Long, toDay: Long): Flow<List<MealPlanWithRecipe>>

    @Transaction
    @Query("SELECT * FROM meal_plan WHERE epochDay BETWEEN :fromDay AND :toDay ORDER BY epochDay ASC, createdAt ASC")
    suspend fun getRange(fromDay: Long, toDay: Long): List<MealPlanWithRecipe>

    @Insert
    suspend fun insert(entry: MealPlanEntity): Long

    @Query("DELETE FROM meal_plan WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE meal_plan SET servings = :servings WHERE id = :id")
    suspend fun setServings(id: Long, servings: Int)

    @Query("UPDATE meal_plan SET recipeId = :toRecipeId WHERE recipeId = :fromRecipeId")
    suspend fun moveToRecipe(fromRecipeId: Long, toRecipeId: Long)
}
