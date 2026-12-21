package com.example.data.local

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(
    tableName = "recipes",
    indices = [
        Index(value = ["difficultyScore", "totalTimeMinutes"]),
        Index(value = ["sourceUrl"]),
        Index(value = ["sourcePostId"])
    ]
)
data class RecipeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val titleAr: String,
    val summaryAr: String = "",
    val sourcePlatform: String = "يدوي",
    val sourceUrl: String = "",
    val sourcePostId: String = "",
    val sourceLanguage: String = "العربية",
    val difficultyScore: Int = 3,
    val difficultyLabelAr: String = "سهل",
    val prepTimeMinutes: Int = 10,
    val cookTimeMinutes: Int = 15,
    val totalTimeMinutes: Int = 25,
    val servings: Int = 2,
    val hasEstimatedQuantities: Boolean = false,
    val hasHalalSubstitutions: Boolean = false,
    val halalSubstitutionSummaryAr: String = "",
    val stepsJson: String = "[]",
    val substitutionsJson: String = "[]",
    val extractedVisualText: String = "",
    /** Dish photo: a file in the app's storage, or empty for the placeholder. */
    val thumbnailUri: String = "",
    val cookedCount: Int = 0,
    val isFavorite: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    /** True for recipes the app suggested ("وصفات مقترحة"); false for the user's own ("وصفاتي"). */
    @ColumnInfo(defaultValue = "0") val isSuggested: Boolean = false,
    /** Well-known English dish name, used to look up a dish photo. */
    @ColumnInfo(defaultValue = "''") val dishNameEn: String = "",
    /** The user checked the ingredients and steps against the source ("تمت المراجعة"). */
    @ColumnInfo(defaultValue = "0") val isVerified: Boolean = false,
    /** Steps added by "تحسين وتكميل الوصفة" (JSON array of their text), shown flagged until reviewed. */
    @ColumnInfo(defaultValue = "'[]'") val completedStepsJson: String = "[]",
    /** Where the recipe stands in "تصحيح وتكميل الوجبات" (see [BatchStatus]). */
    @ColumnInfo(defaultValue = "0") val batchStatus: Int = 0
)

/** Per-recipe state of the batch completion, kept in Room so it survives the app being stopped. */
object BatchStatus {
    const val NONE = 0
    const val DONE = 1
    const val FAILED = 2
    const val UNCHANGED = 3
    /** Being completed now; left like this when the run is stopped mid-recipe ("متعثرة"). */
    const val IN_PROGRESS = 4

    fun isProcessed(status: Int) = status == DONE || status == UNCHANGED
    fun isStuck(status: Int) = status == FAILED || status == IN_PROGRESS
}

@Entity(
    tableName = "recipe_ingredients",
    foreignKeys = [
        ForeignKey(
            entity = RecipeEntity::class,
            parentColumns = ["id"],
            childColumns = ["recipeId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["recipeId"]), Index(value = ["normalizedKey"])]
)
data class RecipeIngredientEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val recipeId: Long,
    val nameAr: String,
    val normalizedKey: String,
    val quantity: Double,
    val unit: String,
    val isEstimated: Boolean = false,
    val halalNote: String = "",
    val sortOrder: Int = 0,
    /** The group the source listed it under ("الدجاج", "المكرونة والصلصة"); empty = no groups. */
    @ColumnInfo(defaultValue = "''") val section: String = ""
)

data class RecipeWithIngredients(
    @Embedded val recipe: RecipeEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "recipeId"
    )
    val ingredients: List<RecipeIngredientEntity>
)

@Entity(
    tableName = "pantry_items",
    indices = [Index(value = ["normalizedKey"], unique = true)]
)
data class PantryItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val nameAr: String,
    val normalizedKey: String,
    val quantity: Double,
    val unit: String,
    val status: String = PantryStatus.AVAILABLE,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "shopping_items",
    indices = [Index(value = ["normalizedKey"]), Index(value = ["isPurchased"])]
)
data class ShoppingItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val nameAr: String,
    val normalizedKey: String,
    val quantity: Double,
    val unit: String,
    val recipeId: Long? = null,
    val recipeTitleAr: String = "",
    val isPurchased: Boolean = false,
    val halalNote: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    /** The price the user typed for this line; 0 = not set (an estimate is shown instead). */
    @ColumnInfo(defaultValue = "0") val price: Double = 0.0
)

object PantryStatus {
    const val AVAILABLE = "متوفر"
    const val LOW = "قليل"
    const val OUT = "منتهي"
}

data class HalalSubstitutionRecord(
    val originalItem: String,
    val halalReplacement: String,
    val reasonAr: String
)

/** A recipe scheduled in the weekly meal planner ("جدول الوجبات"). */
@Entity(
    tableName = "meal_plan",
    foreignKeys = [
        ForeignKey(
            entity = RecipeEntity::class,
            parentColumns = ["id"],
            childColumns = ["recipeId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["recipeId"]), Index(value = ["epochDay"])]
)
data class MealPlanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Days since 1970-01-01 (LocalDate.toEpochDay). */
    val epochDay: Long,
    /** One of [MealSlot]. */
    val slot: String,
    val recipeId: Long,
    val servings: Int = 2,
    val createdAt: Long = System.currentTimeMillis()
)

data class MealPlanWithRecipe(
    @Embedded val entry: MealPlanEntity,
    @Relation(entity = RecipeEntity::class, parentColumn = "recipeId", entityColumn = "id")
    val recipe: RecipeWithIngredients?
)

object MealSlot {
    const val BREAKFAST = "فطور"
    const val LUNCH = "غداء"
    const val DINNER = "عشاء"
    val ALL = listOf(BREAKFAST, LUNCH, DINNER)
}
