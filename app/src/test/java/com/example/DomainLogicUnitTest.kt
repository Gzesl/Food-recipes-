package com.example

import com.example.data.local.PantryItemEntity
import com.example.data.local.RecipeEntity
import com.example.data.local.RecipeIngredientEntity
import com.example.data.local.RecipeWithIngredients
import com.example.data.preferences.AppSettings
import com.example.data.updater.GitHubUpdater
import com.example.domain.CookNowMatcher
import com.example.domain.HalalSanitizer
import com.example.domain.IngredientCatalog
import com.example.domain.IngredientNormalizer
import com.example.domain.PantryMatcher
import com.example.domain.StockMatchLevel
import com.example.domain.TasteEvent
import com.example.domain.TasteProfile
import com.example.domain.TasteProfiler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainLogicUnitTest {

    @Test
    fun halalSanitizerReplacesPorkBaconMirinSakeAndWine() {
        val pork = HalalSanitizer.sanitizeIngredient("pork belly")
        assertNotNull(pork.substitution)
        assertTrue(pork.nameAr.contains("حلال"))

        val bacon = HalalSanitizer.sanitizeIngredient("Smoked Bacon")
        assertNotNull(bacon.substitution)
        assertTrue(bacon.nameAr.contains("حلال"))

        val mirin = HalalSanitizer.sanitizeIngredient("みりん")
        assertNotNull(mirin.substitution)
        assertTrue(mirin.nameAr.contains("الكحول"))

        val sake = HalalSanitizer.sanitizeIngredient("Cooking Sake")
        assertNotNull(sake.substitution)

        val wine = HalalSanitizer.sanitizeIngredient("White Wine")
        assertNotNull(wine.substitution)

        val safeChicken = HalalSanitizer.sanitizeIngredient("صدر دجاج")
        assertNull(safeChicken.substitution)

        val safeHalalBacon = HalalSanitizer.sanitizeIngredient("لحم بقري مقدد حلال")
        assertNull(safeHalalBacon.substitution)
    }

    @Test
    fun halalSanitizerSanitizesSteps() {
        val (cleanStep, subs) = HalalSanitizer.sanitizeStepText(
            "أضف 2 ملعقة من mirin مع شرائح bacon واطهها جيداً."
        )
        assertTrue(subs.size >= 2)
        assertFalse(cleanStep.contains("mirin"))
        assertFalse(cleanStep.contains("bacon"))
        assertTrue(HalalSanitizer.isExplicitlyNonHalal("pork ribs"))
        assertFalse(HalalSanitizer.isExplicitlyNonHalal("زيت زيتون"))
    }

    @Test
    fun halalReplacementsAddNoExtraIngredientsAndStayOnShoppingList() {
        listOf("mirin", "sake", "white wine", "beer", "rum", "pork", "bacon", "ham", "lard", "gelatin")
            .map { HalalSanitizer.sanitizeIngredient(it).nameAr }
            .forEach { replacement ->
                assertFalse(replacement, replacement.contains("زنجبيل"))
                assertFalse(replacement, replacement.contains("عصير عنب"))
                // A replacement must never be filtered out of the shopping list as non-Halal.
                assertFalse(replacement, HalalSanitizer.isExplicitlyNonHalal(replacement))
            }
    }

    @Test
    fun halalSanitizerLeavesHalalLookalikesAlone() {
        listOf(
            "صدر ديك رومي", "عجينة مختمرة", "خميرة فورية", "turkey bacon", "ginger ale",
            "red wine vinegar", "beef gelatin", "hamburger buns", "ginger", "خل النبيذ الأحمر",
            "non-alcoholic beer", "جيلاتين بقري"
        ).forEach { name ->
            assertNull(name, HalalSanitizer.sanitizeIngredient(name).substitution)
            assertFalse(name, HalalSanitizer.isExplicitlyNonHalal(name))
        }
    }

    @Test
    fun halalSanitizerHandlesArabicPrefixesAndAsianScripts() {
        assertNotNull(HalalSanitizer.sanitizeIngredient("لحم الخنزير المفروم").substitution)
        assertNotNull(HalalSanitizer.sanitizeIngredient("豚バラ肉").substitution)
        assertNotNull(HalalSanitizer.sanitizeIngredient("日本酒").substitution)

        val (step, subs) = HalalSanitizer.sanitizeStepText("قلّب مع البيكون وبالنبيذ الأبيض")
        assertEquals(2, subs.size)
        assertFalse(step.contains("نبيذ"))
        assertFalse(step.contains("بيكون"))

        val (dough, doughSubs) = HalalSanitizer.sanitizeStepText("اترك العجين حتى يتخمر")
        assertTrue(doughSubs.isEmpty())
        assertEquals("اترك العجين حتى يتخمر", dough)
    }

    @Test
    fun halalSanitizerDoesNotSeeBeerInLargeOrDoughWords() {
        // "كبيرة" (large / tablespoon) used to be read as "ك" + "بيرة" (beer).
        listOf(
            "بصلة كبيرة", "ملعقة كبيرة زيت زيتون", "سخني مقلاة كبيرة",
            "خمر العجين ساعة", "سكر مسكر", "виноград", "sale e pepe"
        ).forEach { text ->
            assertFalse(text, HalalSanitizer.isExplicitlyNonHalal(text))
            assertNull(text, HalalSanitizer.sanitizeIngredient(text).substitution)
            val (step, subs) = HalalSanitizer.sanitizeStepText(text)
            assertEquals(text, step)
            assertTrue(text, subs.isEmpty())
        }
    }

    @Test
    fun beerIsReplacedWithBrothOrSparklingWaterByDish() {
        assertEquals("مياه غازية", HalalSanitizer.sanitizeIngredient("بيرة", dishContext = "خليط تمبورا مقرمش").nameAr)
        assertEquals("مياه غازية", HalalSanitizer.sanitizeIngredient("beer", dishContext = "fish batter").nameAr)
        assertTrue(HalalSanitizer.sanitizeIngredient("بيرة", dishContext = "يخنة لحم بقري").nameAr.startsWith("مرقة"))

        val (step, subs) = HalalSanitizer.sanitizeStepText("صب البيرة في الخليط وقلّب", "خليط القلي")
        assertEquals("صب مياه غازية في الخليط وقلّب", step)
        assertEquals("مياه غازية", subs.single().halalReplacement)
    }

    @Test
    fun nonHalalItemsMustAppearInTheSource() {
        assertTrue(HalalSanitizer.isGroundedIn("بيرة", "Add one cup of beer to the batter"))
        assertTrue(HalalSanitizer.isGroundedIn("بيرة", "una taza de cerveza"))
        assertTrue(HalalSanitizer.isGroundedIn("لحم خنزير", "豚バラ肉 200g"))
        assertFalse(HalalSanitizer.isGroundedIn("بيرة", "1 large onion, 1 tbsp oil, salt"))
        assertFalse(HalalSanitizer.isGroundedIn("بديل عن البيرة", "بصلة كبيرة وملعقة كبيرة زيت"))
        assertFalse(HalalSanitizer.isGroundedIn("بيرة", ""))
    }

    private fun cookIng(name: String) = RecipeIngredientEntity(
        recipeId = 1L,
        nameAr = name,
        normalizedKey = IngredientNormalizer.normalizeKey(name),
        quantity = 1.0,
        unit = "حبة"
    )

    @Test
    fun ingredientCatalogTellsChickenAndMeatCutsApart() {
        assertEquals(setOf("chicken_wings"), IngredientCatalog.satisfyingChoices("أجنحة الدجاج"))
        assertEquals(setOf("chicken_breast"), IngredientCatalog.satisfyingChoices("صدر دجاج مقطع مكعبات"))
        assertEquals(setOf("meat_minced"), IngredientCatalog.satisfyingChoices("لحم بقري مفروم"))
        assertEquals(setOf("meat_bone_in"), IngredientCatalog.satisfyingChoices("لحم بالعظم"))
        assertEquals(setOf("meat_slices"), IngredientCatalog.satisfyingChoices("شرائح لحم"))
        // A recipe that only says "دجاج" can use any chicken cut.
        assertEquals(5, IngredientCatalog.satisfyingChoices("دجاج").size)
        // Broth is not meat.
        assertEquals(setOf("broth"), IngredientCatalog.satisfyingChoices("مرق دجاج"))
        assertEquals(setOf("olive_oil"), IngredientCatalog.satisfyingChoices("زيت زيتون"))
        assertTrue("rice" in IngredientCatalog.satisfyingChoices("أرز بسمتي"))
    }

    @Test
    fun cookNowFindsReadyAndAlmostReadyRecipesEasiestFirst() {
        val wings = RecipeWithIngredients(
            recipe = RecipeEntity(id = 1L, titleAr = "أجنحة بالفرن", difficultyScore = 4),
            ingredients = listOf(cookIng("أجنحة دجاج"), cookIng("ثوم"), cookIng("ملح"), cookIng("ماء"))
        )
        val omelette = RecipeWithIngredients(
            recipe = RecipeEntity(id = 2L, titleAr = "عجة", difficultyScore = 1),
            ingredients = listOf(cookIng("بيض"), cookIng("بصل"), cookIng("زيت"))
        )
        val kabsa = RecipeWithIngredients(
            recipe = RecipeEntity(id = 3L, titleAr = "كبسة", difficultyScore = 6),
            ingredients = listOf(cookIng("دجاج بالعظم"), cookIng("أرز بسمتي"), cookIng("بصل"), cookIng("طماطم"), cookIng("بهارات كبسة"))
        )
        val recipes = listOf(kabsa, wings, omelette)

        val result = CookNowMatcher.match(recipes, setOf("chicken_wings", "eggs", "onion", "garlic"), emptyList(), true)
        assertEquals(listOf(2L, 1L), result.ready.map { it.recipe.recipe.id })
        assertTrue(result.almost.isEmpty())

        // Breasts do not make a wings recipe; staples count only when allowed.
        val breasts = CookNowMatcher.match(recipes, setOf("chicken_breast", "garlic"), emptyList(), false)
        assertTrue(breasts.ready.isEmpty())
        assertEquals(listOf("أجنحة دجاج", "ملح"), breasts.almost.single { it.recipe.recipe.id == 1L }.missing.map { it.nameAr })

        // Pantry stock counts as picked.
        val pantry = listOf(
            PantryItemEntity(nameAr = "دجاج", normalizedKey = IngredientNormalizer.normalizeKey("دجاج"), quantity = 1.0, unit = "كجم"),
            PantryItemEntity(nameAr = "أرز", normalizedKey = IngredientNormalizer.normalizeKey("أرز"), quantity = 2.0, unit = "كجم")
        )
        val fromPantry = CookNowMatcher.match(recipes, setOf("onion"), pantry, true)
        assertEquals(listOf("طماطم"), fromPantry.almost.single { it.recipe.recipe.id == 3L }.missing.map { it.nameAr })
    }

    @Test
    fun ingredientNormalizerHandlesArabicAndUnits() {
        assertEquals(
            IngredientNormalizer.normalizeKey("صدور الدجاج الطازجة"),
            IngredientNormalizer.normalizeKey("صدر دجاج")
        )
        assertEquals(
            IngredientNormalizer.normalizeKey("فصوص ثوم مفروم"),
            IngredientNormalizer.normalizeKey("ثوم")
        )
        assertEquals(1000.0, IngredientNormalizer.convertQuantity(1.0, "كجم", "جم")!!, 0.01)
        assertEquals(0.5, IngredientNormalizer.convertQuantity(500.0, "مل", "لتر")!!, 0.01)
        assertEquals(240.0, IngredientNormalizer.convertQuantity(1.0, "كوب", "مل")!!, 0.01)
    }

    @Test
    fun pantryMatcherEvaluatesAvailablePartialAndMissing() {
        val rw = RecipeWithIngredients(
            recipe = RecipeEntity(id = 1L, titleAr = "أرز بالدجاج"),
            ingredients = listOf(
                RecipeIngredientEntity(
                    id = 1L,
                    recipeId = 1L,
                    nameAr = "صدور دجاج",
                    normalizedKey = IngredientNormalizer.normalizeKey("صدور دجاج"),
                    quantity = 500.0,
                    unit = "جم",
                    sortOrder = 0
                ),
                RecipeIngredientEntity(
                    id = 2L,
                    recipeId = 1L,
                    nameAr = "أرز بسمتي",
                    normalizedKey = IngredientNormalizer.normalizeKey("أرز بسمتي"),
                    quantity = 2.0,
                    unit = "كوب",
                    sortOrder = 1
                ),
                RecipeIngredientEntity(
                    id = 3L,
                    recipeId = 1L,
                    nameAr = "زعفران",
                    normalizedKey = IngredientNormalizer.normalizeKey("زعفران"),
                    quantity = 1.0,
                    unit = "ملعقة صغيرة",
                    sortOrder = 2
                )
            )
        )
        val pantry = listOf(
            PantryItemEntity(
                nameAr = "صدر دجاج",
                normalizedKey = IngredientNormalizer.normalizeKey("صدر دجاج"),
                quantity = 1.0,
                unit = "كجم"
            ),
            PantryItemEntity(
                nameAr = "أرز",
                normalizedKey = IngredientNormalizer.normalizeKey("أرز"),
                quantity = 1.0,
                unit = "كوب"
            )
        )

        val match = PantryMatcher.evaluateRecipe(rw, pantry)
        assertEquals(1, match.availableCount)
        assertEquals(1, match.partialCount)
        assertEquals(1, match.missingCount)
        assertEquals(StockMatchLevel.AVAILABLE, match.ingredientMatches[0].level)
        assertEquals(StockMatchLevel.PARTIAL, match.ingredientMatches[1].level)
        assertEquals(1.0, match.ingredientMatches[1].missingQuantityInIngredientUnit, 0.01)
        assertEquals(StockMatchLevel.MISSING, match.ingredientMatches[2].level)
    }

    @Test
    fun retiredGeminiModelsAreReplacedWithTheNewDefault() {
        assertEquals("gemini-3.5-flash-lite", AppSettings.DEFAULT_GEMINI_MODEL)
        assertEquals(AppSettings.DEFAULT_GEMINI_MODEL, AppSettings.effectiveModel("gemini-2.5-flash"))
        assertEquals(AppSettings.DEFAULT_GEMINI_MODEL, AppSettings.effectiveModel("gemini-2.5-flash-lite"))
        assertEquals(AppSettings.DEFAULT_GEMINI_MODEL, AppSettings.effectiveModel(" "))
        assertEquals(AppSettings.DEFAULT_GEMINI_MODEL, AppSettings.effectiveModel(null))
        assertEquals("gemini-3.5-flash", AppSettings.effectiveModel("gemini-3.5-flash"))
        assertTrue(AppSettings.FALLBACK_GEMINI_MODELS.none { AppSettings.isRetiredModel(it) })
    }

    @Test
    fun githubUpdaterComparesSemanticVersionsCorrectly() {
        assertTrue(GitHubUpdater.isNewerVersion("v1.0.1", "1.0.0"))
        assertTrue(GitHubUpdater.isNewerVersion("v2.0.0", "1.9.9"))
        assertTrue(GitHubUpdater.isNewerVersion("v1.0.0.12", "1.0.0"))
        assertTrue(GitHubUpdater.isNewerVersion("v1.0.12", "1.0.9"))
        assertFalse(GitHubUpdater.isNewerVersion("v1.0.12", "1.0.12"))
        assertTrue(GitHubUpdater.isNewerVersion("v1.1.5", "1.0.3"))
        assertTrue(GitHubUpdater.isNewerVersion("v1.2.7", "1.1.5"))
        assertTrue(GitHubUpdater.isNewerVersion("v1.3.12", "1.2.7"))
        assertFalse(GitHubUpdater.isNewerVersion("v1.2.30", "1.3.1"))
        assertTrue(GitHubUpdater.isNewerVersion("v1.4.10", "1.3.9"))
        assertTrue(GitHubUpdater.isNewerVersion("v1.5.12", "1.4.11"))
        assertTrue(GitHubUpdater.isNewerVersion("v1.6.14", "1.5.13"))
        assertFalse(GitHubUpdater.isNewerVersion("v1.5.13", "1.6.14"))
        assertTrue(GitHubUpdater.isNewerVersion("v1.7.17", "1.6.16"))
        assertFalse(GitHubUpdater.isNewerVersion("v1.0.0", "1.0.0"))
        assertFalse(GitHubUpdater.isNewerVersion("v0.9.9", "1.0.0"))
    }

    @Test
    fun frozenProductsAreNotRawChickenOrMeat() {
        assertEquals(setOf("frozen_breaded_burger"), IngredientCatalog.satisfyingChoices("برقر دجاج بالبقسماط"))
        assertEquals(setOf("frozen_beef_burger"), IngredientCatalog.satisfyingChoices("برقر لحم"))
        assertEquals(setOf("frozen_kofta"), IngredientCatalog.satisfyingChoices("كفتة مجمدة"))
        assertEquals(setOf("frozen_kebab"), IngredientCatalog.satisfyingChoices("كباب لحم مجمد"))
        assertEquals(setOf("frozen_nuggets"), IngredientCatalog.satisfyingChoices("نجت دجاج"))
        assertEquals(setOf("frozen_chicken_shawarma"), IngredientCatalog.satisfyingChoices("شاورما دجاج مجمدة"))
        assertEquals(setOf("frozen_zinger"), IngredientCatalog.satisfyingChoices("زنجر"))
        assertEquals(setOf("frozen_mashab"), IngredientCatalog.satisfyingChoices("مسحب دجاج"))
        assertTrue("frozen_fries" in IngredientCatalog.satisfyingChoices("بطاطس مجمدة"))
        assertEquals(setOf("sambosa_sheets"), IngredientCatalog.satisfyingChoices("رقائق سمبوسة"))
        assertEquals(setOf("frozen_sambosa"), IngredientCatalog.satisfyingChoices("سمبوسة"))
        // Raw cuts still work as before.
        assertEquals(setOf("chicken_breast"), IngredientCatalog.satisfyingChoices("صدور دجاج"))
        assertEquals(setOf("meat_minced"), IngredientCatalog.satisfyingChoices("لحم مفروم"))
        assertEquals(setOf("chicken_breast"), IngredientCatalog.satisfyingChoices("شاورما دجاج"))

        val frozenNames = IngredientCatalog.byCategory()[com.example.domain.ChoiceCategory.FROZEN].orEmpty().map { it.nameAr }
        listOf(
            "برقر دجاج بالبقسماط", "زنجر", "مسحب دجاج", "نجت دجاج", "ستربس دجاج", "شاورما دجاج مجمدة", "برقر لحم",
            "كباب لحم مجمد", "كفتة مجمدة", "بطاطس مجمدة", "حلقات بصل", "أصابع موزاريلا", "سبرينغ رول", "خضار مجمدة"
        ).forEach { assertTrue("missing $it", it in frozenNames) }
        assertTrue(frozenNames.any { it.startsWith("سمبوسة") })
        assertEquals("المجمدات والجاهزات", com.example.domain.ChoiceCategory.FROZEN.labelAr)
    }

    @Test
    fun customItemsJoinTheCatalogAndMatchRecipes() {
        val custom = IngredientCatalog.customItem("معجون كاري أخضر", listOf("green curry paste"), "المعلبات والصلصات")
        try {
            assertTrue(IngredientCatalog.satisfyingChoices("معجون كاري أخضر").isEmpty())
            IngredientCatalog.setCustomItems(listOf(custom))
            assertEquals(setOf(custom.id), IngredientCatalog.satisfyingChoices("ملعقة معجون كاري أخضر"))
            assertEquals(custom, IngredientCatalog.byId(custom.id))
            assertEquals(custom.id, IngredientCatalog.findByName("معجون كاري أخضر")?.id)

            val recipe = RecipeWithIngredients(
                recipe = RecipeEntity(id = 9, titleAr = "كاري أخضر", difficultyScore = 3),
                ingredients = listOf(cookIng("معجون كاري أخضر"), cookIng("ملح"))
            )
            val result = CookNowMatcher.match(listOf(recipe), setOf(custom.id), emptyList(), assumeStaples = true)
            assertEquals(1, result.ready.size)
        } finally {
            IngredientCatalog.setCustomItems(emptyList())
        }
    }

    private fun tasteRecipe(id: Long, title: String, difficulty: Int, vararg names: String) = RecipeWithIngredients(
        recipe = RecipeEntity(id = id, titleAr = title, difficultyScore = difficulty, isSuggested = true),
        ingredients = names.map { cookIng(it) }
    )

    @Test
    fun tasteProfileLearnsFromBehaviourAndRespectsAvoidedIngredients() {
        val wings = tasteRecipe(1, "أجنحة بالفرن", 2, "أجنحة دجاج", "ثوم", "ملح")
        val fish = tasteRecipe(2, "سمك مشوي", 3, "فيليه سمك", "ليمون", "ملح")
        val pasta = tasteRecipe(3, "معكرونة بالدجاج", 3, "معكرونة", "صدور دجاج", "كريمة طبخ")

        var profile = TasteProfile()
        assertTrue(TasteProfiler.forYou(profile, listOf(wings, fish, pasta)).isEmpty())

        profile = TasteProfiler.record(profile, TasteEvent.COOKED, wings.ingredients.map { it.nameAr }, 2)
        profile = TasteProfiler.record(profile, TasteEvent.SAVED, listOf("دجاج بالعظم", "أرز بسمتي"), 4)
        profile = TasteProfiler.record(profile, TasteEvent.OPENED, fish.ingredients.map { it.nameAr }, 3)
        profile = TasteProfiler.recordIngredientChoice(profile, "chicken_breast")
        assertTrue(profile.isLearned)
        // Salt says nothing about taste.
        assertNull(profile.weights["salt"])

        val ranked = TasteProfiler.forYou(profile, listOf(fish, pasta, wings))
        assertEquals(1L, ranked.first().recipe.id)
        assertTrue(ranked.indexOfFirst { it.recipe.id == 2L } > ranked.indexOfFirst { it.recipe.id == 3L })

        // Avoiding fish removes fish dishes entirely.
        profile = TasteProfiler.toggleAvoided(profile, "fish_fillet")
        assertTrue(TasteProfiler.usesAvoided(profile, fish))
        assertTrue(TasteProfiler.forYou(profile, listOf(fish, pasta, wings)).none { it.recipe.id == 2L })
        assertTrue(TasteProfiler.promptHint(profile).contains("فيليه سمك"))

        // Saved and restored without loss.
        val restored = TasteProfiler.decode(TasteProfiler.encode(profile))
        assertEquals(profile.avoided, restored.avoided)
        assertEquals(profile.eventCount, restored.eventCount)
        assertEquals(profile.weights.keys, restored.weights.keys)
        assertEquals(TasteProfile(), TasteProfiler.decode(""))
    }
}
