package com.example.domain

import com.example.data.local.RecipeEntity
import com.example.data.local.RecipeIngredientEntity
import org.json.JSONArray

/**
 * A starter set of simple Halal home recipes shown under "وصفات مقترحة", so the section is
 * useful before any suggestion is generated. They are never mixed with the user's recipes.
 */
object BuiltInSuggestions {

    /** Bump when the list changes so existing installs receive the new recipes once. */
    const val VERSION = 1

    data class Suggestion(val recipe: RecipeEntity, val ingredients: List<RecipeIngredientEntity>)

    private data class Ing(val name: String, val qty: Double, val unit: String)

    private fun recipe(
        slug: String,
        titleAr: String,
        dishNameEn: String,
        summaryAr: String,
        difficulty: Int,
        prep: Int,
        cook: Int,
        servings: Int,
        ingredients: List<Ing>,
        steps: List<String>
    ): Suggestion {
        val label = when {
            difficulty <= 2 -> "سهل جداً"
            difficulty <= 4 -> "سهل"
            difficulty <= 7 -> "متوسط"
            else -> "صعب"
        }
        return Suggestion(
            recipe = RecipeEntity(
                titleAr = titleAr,
                summaryAr = summaryAr,
                sourcePlatform = "مقترحة من التطبيق",
                sourcePostId = "builtin:$slug",
                difficultyScore = difficulty,
                difficultyLabelAr = label,
                prepTimeMinutes = prep,
                cookTimeMinutes = cook,
                totalTimeMinutes = prep + cook,
                servings = servings,
                stepsJson = JSONArray(steps).toString(),
                isSuggested = true,
                dishNameEn = dishNameEn
            ),
            ingredients = ingredients.mapIndexed { i, ing ->
                RecipeIngredientEntity(
                    recipeId = 0L,
                    nameAr = ing.name,
                    normalizedKey = IngredientNormalizer.normalizeKey(ing.name),
                    quantity = ing.qty,
                    unit = ing.unit,
                    sortOrder = i
                )
            }
        )
    }

    val ALL: List<Suggestion> = listOf(
        recipe(
            "shakshouka", "شكشوكة بالطماطم", "Shakshouka",
            "بيض مطبوخ في صلصة طماطم وفلفل متبلة، فطور سريع في مقلاة واحدة.",
            difficulty = 2, prep = 5, cook = 15, servings = 2,
            ingredients = listOf(
                Ing("بيض", 4.0, "حبة"), Ing("طماطم", 3.0, "حبة"), Ing("بصل", 1.0, "حبة"),
                Ing("فلفل رومي", 1.0, "حبة"), Ing("ثوم", 2.0, "فص"), Ing("زيت زيتون", 2.0, "ملعقة كبيرة"),
                Ing("كمون", 0.5, "ملعقة صغيرة"), Ing("ملح", 1.0, "رشة")
            ),
            steps = listOf(
                "سخّن الزيت وقلّب البصل والفلفل حتى يذبلا.",
                "أضف الثوم والكمون ثم الطماطم المقطعة واتركها 8 دقائق حتى تتكثف.",
                "اصنع حفراً صغيرة واكسر فيها البيض، ثم غطِّ المقلاة 5 دقائق حتى ينضج البيض.",
                "رشّ الملح وقدّمها ساخنة مع الخبز."
            )
        ),
        recipe(
            "hummus", "حمص بالطحينة", "Hummus",
            "حمص كريمي بالطحينة والليمون بدون طبخ إذا استخدمت الحمص المعلب.",
            difficulty = 1, prep = 10, cook = 0, servings = 4,
            ingredients = listOf(
                Ing("حمص مسلوق", 1.0, "علبة"), Ing("طحينة", 3.0, "ملعقة كبيرة"), Ing("ليمون", 1.0, "حبة"),
                Ing("ثوم", 1.0, "فص"), Ing("زيت زيتون", 2.0, "ملعقة كبيرة"), Ing("ملح", 1.0, "رشة")
            ),
            steps = listOf(
                "صفِّ الحمص واحتفظ بقليل من مائه.",
                "اخلط الحمص مع الطحينة وعصير الليمون والثوم والملح في الخلاط.",
                "أضف ماء الحمص تدريجياً حتى يصبح ناعماً وكريمياً.",
                "قدّمه في طبق مع رشة زيت زيتون."
            )
        ),
        recipe(
            "fattoush", "سلطة فتوش", "Fattoush",
            "سلطة خضار منعشة مع خبز محمص ودبس رمان.",
            difficulty = 2, prep = 15, cook = 5, servings = 3,
            ingredients = listOf(
                Ing("خس", 1.0, "حبة"), Ing("طماطم", 2.0, "حبة"), Ing("خيار", 2.0, "حبة"),
                Ing("بقدونس", 1.0, "حزمة"), Ing("خبز عربي", 1.0, "حبة"), Ing("دبس رمان", 1.0, "ملعقة كبيرة"),
                Ing("زيت زيتون", 3.0, "ملعقة كبيرة"), Ing("ليمون", 1.0, "حبة"), Ing("سماق", 1.0, "ملعقة صغيرة")
            ),
            steps = listOf(
                "قطّع الخبز مربعات وحمّصه في الفرن أو المقلاة حتى يقرمش.",
                "قطّع الخضار واخلطها في وعاء كبير.",
                "اخفق الزيت والليمون ودبس الرمان والسماق والملح.",
                "اسكب الصلصة على السلطة وأضف الخبز قبل التقديم مباشرة."
            )
        ),
        recipe(
            "lentil-soup", "شوربة عدس", "Lentil soup",
            "شوربة عدس أحمر دافئة ومشبعة.",
            difficulty = 2, prep = 10, cook = 25, servings = 4,
            ingredients = listOf(
                Ing("عدس أحمر", 1.0, "كوب"), Ing("بصل", 1.0, "حبة"), Ing("جزر", 1.0, "حبة"),
                Ing("ماء", 1.5, "لتر"), Ing("كمون", 1.0, "ملعقة صغيرة"), Ing("زيت", 2.0, "ملعقة كبيرة"),
                Ing("ليمون", 1.0, "حبة"), Ing("ملح", 1.0, "رشة")
            ),
            steps = listOf(
                "قلّب البصل والجزر المقطعين في الزيت 5 دقائق.",
                "أضف العدس المغسول والماء والكمون واتركه يغلي ثم خفف النار 20 دقيقة.",
                "اهرس الشوربة بالخلاط اليدوي وتبّلها بالملح.",
                "قدّمها مع عصرة ليمون."
            )
        ),
        recipe(
            "shish-taouk", "شيش طاووق بصدور الدجاج", "Shish taouk",
            "مكعبات صدور دجاج متبلة باللبن والثوم ومشوية.",
            difficulty = 3, prep = 15, cook = 15, servings = 3,
            ingredients = listOf(
                Ing("صدور دجاج", 500.0, "جم"), Ing("زبادي", 0.5, "كوب"), Ing("ثوم", 3.0, "فص"),
                Ing("معجون طماطم", 1.0, "ملعقة كبيرة"), Ing("ليمون", 1.0, "حبة"), Ing("زيت زيتون", 2.0, "ملعقة كبيرة"),
                Ing("بابريكا", 1.0, "ملعقة صغيرة"), Ing("ملح", 1.0, "رشة")
            ),
            steps = listOf(
                "قطّع صدور الدجاج مكعبات.",
                "اخلط الزبادي والثوم ومعجون الطماطم والليمون والزيت والبهارات، وتبّل الدجاج ساعة على الأقل.",
                "اشبك المكعبات في أسياخ واشوها على نار متوسطة 12–15 دقيقة مع التقليب.",
                "قدّمها مع الثومية والخبز."
            )
        ),
        recipe(
            "kofta", "كفتة لحم بالفرن", "Kofta",
            "أصابع لحم مفروم بالبقدونس والبصل مخبوزة مع البطاطس والطماطم.",
            difficulty = 4, prep = 20, cook = 35, servings = 4,
            ingredients = listOf(
                Ing("لحم مفروم", 500.0, "جم"), Ing("بصل", 1.0, "حبة"), Ing("بقدونس", 0.5, "حزمة"),
                Ing("بطاطس", 3.0, "حبة"), Ing("طماطم", 3.0, "حبة"), Ing("بهارات مشكلة", 1.0, "ملعقة صغيرة"),
                Ing("ملح", 1.0, "رشة")
            ),
            steps = listOf(
                "اخلط اللحم المفروم مع البصل والبقدونس المفرومين والبهارات والملح.",
                "شكّل الخليط أصابع ورصّها في صينية مع شرائح البطاطس والطماطم.",
                "أضف نصف كوب ماء وغطِّ الصينية واخبزها على 200° لمدة 25 دقيقة.",
                "اكشفها 10 دقائق حتى يتحمر الوجه."
            )
        ),
        recipe(
            "chicken-kabsa", "كبسة دجاج", "Kabsa",
            "أرز بسمتي مطبوخ مع الدجاج والبهارات الخليجية.",
            difficulty = 5, prep = 20, cook = 60, servings = 5,
            ingredients = listOf(
                Ing("دجاج بالعظم", 1.0, "كجم"), Ing("أرز بسمتي", 3.0, "كوب"), Ing("بصل", 2.0, "حبة"),
                Ing("طماطم", 2.0, "حبة"), Ing("معجون طماطم", 1.0, "ملعقة كبيرة"), Ing("ثوم", 3.0, "فص"),
                Ing("بهارات كبسة", 2.0, "ملعقة صغيرة"), Ing("زيت", 3.0, "ملعقة كبيرة"), Ing("ماء", 1.0, "لتر"),
                Ing("ملح", 1.0, "رشة")
            ),
            steps = listOf(
                "انقع الأرز 30 دقيقة.",
                "حمّر البصل في الزيت، ثم أضف الدجاج والثوم والبهارات وقلّب 5 دقائق.",
                "أضف الطماطم ومعجون الطماطم والماء والملح واترك الدجاج ينضج 35 دقيقة.",
                "أخرج الدجاج وحمّره في الفرن، وأضف الأرز إلى المرق واتركه على نار هادئة 20 دقيقة.",
                "قدّم الأرز ورتّب الدجاج فوقه."
            )
        ),
        recipe(
            "maqluba", "مقلوبة باللحم والباذنجان", "Maqluba",
            "طبقات أرز ولحم بالعظم وباذنجان مقلي تُقلب عند التقديم.",
            difficulty = 7, prep = 30, cook = 75, servings = 6,
            ingredients = listOf(
                Ing("لحم بالعظم", 1.0, "كجم"), Ing("أرز مصري", 3.0, "كوب"), Ing("باذنجان", 2.0, "حبة"),
                Ing("قرنبيط", 1.0, "حبة"), Ing("بصل", 1.0, "حبة"), Ing("بهارات مشكلة", 2.0, "ملعقة صغيرة"),
                Ing("زيت", 1.0, "كوب"), Ing("ماء", 1.5, "لتر"), Ing("ملح", 1.0, "رشة")
            ),
            steps = listOf(
                "اسلق اللحم مع البصل والبهارات حتى ينضج واحتفظ بالمرق.",
                "اقلِ شرائح الباذنجان وزهرات القرنبيط حتى تتحمر.",
                "في قدر عميق رتّب اللحم ثم الخضار ثم الأرز المنقوع.",
                "اسكب المرق حتى يغطي الأرز بإصبع واتركه على نار هادئة 30 دقيقة.",
                "اتركه يرتاح 10 دقائق ثم اقلبه في صحن التقديم."
            )
        )
    )
}
