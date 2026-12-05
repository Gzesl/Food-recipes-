package com.example.domain

import com.example.data.local.PantryItemEntity
import com.example.data.local.PantryStatus
import com.example.data.local.RecipeIngredientEntity
import com.example.data.local.RecipeWithIngredients

enum class ChoiceCategory(val labelAr: String) {
    POULTRY("دجاج وطيور"),
    MEAT("لحوم"),
    SEAFOOD("أسماك وبحريات"),
    FROZEN("المجمدات والجاهزات"),
    VEGETABLES("خضار"),
    FRUITS("فواكه وحمضيات"),
    DAIRY_EGGS("ألبان وأجبان وبيض"),
    BAKERY("خبز ومخبوزات"),
    GRAINS("أرز ومعكرونة وحبوب"),
    LEGUMES("بقوليات"),
    SAUCES("صلصات ومعلبات"),
    STAPLES("أساسيات وبهارات"),
    CUSTOM("أصناف أضفتها")
}

/**
 * One thing the user can tick in "وش أقدر أطبخ؟".
 * Items that share a [group] (e.g. all chicken cuts) can stand in for a recipe that only says
 * "دجاج"; a recipe that names a cut (e.g. "أجنحة دجاج") needs that cut. [cutWords] identify the cut.
 */
data class IngredientChoice(
    val id: String,
    val nameAr: String,
    val category: ChoiceCategory,
    val keywords: List<String> = emptyList(),
    val group: String? = null,
    val cutWords: List<String> = emptyList(),
    /** Salt, oil, spices...: counted as available when the user allows it. */
    val isStaple: Boolean = false,
    /** For items the user (or the AI lookup) added: the store section, e.g. "المجمدات". */
    val sectionAr: String = ""
)

object IngredientCatalog {

    /** Words that make an ingredient belong to a protein group. */
    private val GROUP_WORDS = mapOf(
        "chicken" to listOf("دجاج", "دجاجه", "فراخ", "فروج", "chicken"),
        "meat" to listOf("لحم", "لحمه", "لحوم", "بقري", "غنم", "ضان", "خروف", "عجل", "beef", "lamb", "meat", "mutton"),
        "fish" to listOf("سمك", "اسماك", "سمكه", "fish", "salmon", "سلمون", "هامور", "بلطي")
    )

    private fun c(id: String, name: String, cat: ChoiceCategory, vararg kw: String, staple: Boolean = false) =
        IngredientChoice(id, name, cat, kw.toList(), isStaple = staple)

    private fun cut(id: String, name: String, cat: ChoiceCategory, group: String, vararg cutWords: String) =
        IngredientChoice(id, name, cat, group = group, cutWords = cutWords.toList())

    val ALL: List<IngredientChoice> = listOf(
        // Poultry
        cut("chicken_minced", "دجاج مفروم", ChoiceCategory.POULTRY, "chicken", "مفروم", "مطحون", "minced", "ground"),
        cut("chicken_breast", "صدور دجاج", ChoiceCategory.POULTRY, "chicken", "صدر", "صدور", "فيليه", "fillet", "breast", "breasts", "تندر", "شاورما"),
        cut("chicken_thigh", "أفخاذ دجاج", ChoiceCategory.POULTRY, "chicken", "فخذ", "افخاذ", "اوراك", "ورك", "thigh", "thighs", "drumstick", "drumsticks"),
        cut("chicken_wings", "أجنحة دجاج", ChoiceCategory.POULTRY, "chicken", "جناح", "اجنحه", "جوانح", "wing", "wings"),
        cut("chicken_bone_in", "دجاج بالعظم", ChoiceCategory.POULTRY, "chicken", "بالعظم", "عظم", "كامله", "كامل", "whole", "bone"),
        c("turkey", "ديك رومي", ChoiceCategory.POULTRY, "ديك رومي", "حبش", "turkey"),
        // Meat
        cut("meat_minced", "لحم مفروم", ChoiceCategory.MEAT, "meat", "مفروم", "مطحون", "كفته", "كباب", "minced", "ground", "burger", "برجر"),
        cut("meat_bone_in", "لحم بالعظم", ChoiceCategory.MEAT, "meat", "بالعظم", "عظم", "ريش", "موزات", "موزه", "كتف", "ضلوع", "رقبه", "ribs", "shank", "shoulder"),
        cut("meat_slices", "شرائح لحم", ChoiceCategory.MEAT, "meat", "شرائح", "شرحات", "ستيك", "اسكالوب", "steak", "slices", "sliced"),
        cut("meat_cubes", "لحم مكعبات", ChoiceCategory.MEAT, "meat", "مكعبات", "قطع", "cubes", "cubed", "stew"),
        c("sausages", "نقانق حلال", ChoiceCategory.MEAT, "نقانق", "سجق", "sausage", "sausages"),
        // Seafood
        cut("fish_fillet", "فيليه سمك", ChoiceCategory.SEAFOOD, "fish", "فيليه", "شرائح", "fillet"),
        cut("fish_whole", "سمك كامل", ChoiceCategory.SEAFOOD, "fish", "كامل", "كامله", "whole"),
        c("shrimp", "روبيان", ChoiceCategory.SEAFOOD, "روبيان", "جمبري", "قريدس", "shrimp", "prawns", "prawn"),
        c("tuna", "تونة معلبة", ChoiceCategory.SEAFOOD, "تونه", "tuna"),
        // Frozen & ready-made (checked before the chicken/meat groups: "برقر دجاج" is not raw chicken)
        c("frozen_breaded_burger", "برقر دجاج بالبقسماط", ChoiceCategory.FROZEN, "برقر دجاج", "برجر دجاج", "برغر دجاج", "برقر دجاج بالبقسماط", "chicken burger"),
        c("frozen_zinger", "زنجر", ChoiceCategory.FROZEN, "زنجر", "زينجر", "zinger"),
        c("frozen_mashab", "مسحب دجاج", ChoiceCategory.FROZEN, "مسحب", "مسحب دجاج", "دجاج مسحب"),
        c("frozen_nuggets", "نجت دجاج", ChoiceCategory.FROZEN, "نجت", "ناجت", "ناجتس", "نقتس", "nuggets", "chicken nuggets"),
        c("frozen_strips", "ستربس دجاج", ChoiceCategory.FROZEN, "ستربس", "استربس", "strips", "chicken strips", "tenders"),
        c("frozen_chicken_shawarma", "شاورما دجاج مجمدة", ChoiceCategory.FROZEN, "شاورما دجاج مجمده", "شاورما مجمده", "frozen shawarma"),
        c("frozen_beef_burger", "برقر لحم", ChoiceCategory.FROZEN, "برقر لحم", "برجر لحم", "برغر لحم", "beef burger", "beef patty", "beef patties"),
        c("frozen_kebab", "كباب لحم مجمد", ChoiceCategory.FROZEN, "كباب مجمد", "كباب لحم مجمد", "frozen kebab"),
        c("frozen_kofta", "كفتة مجمدة", ChoiceCategory.FROZEN, "كفته مجمده", "frozen kofta"),
        c("frozen_fries", "بطاطس مجمدة", ChoiceCategory.FROZEN, "بطاطس مجمده", "فرايز", "بطاطس فرايز", "بطاطس صابع", "french fries", "fries"),
        c("frozen_onion_rings", "حلقات بصل", ChoiceCategory.FROZEN, "حلقات بصل", "حلقات البصل", "onion rings"),
        c("frozen_mozzarella_sticks", "أصابع موزاريلا", ChoiceCategory.FROZEN, "اصابع موزاريلا", "اصابع موزريلا", "اصابع جبن", "mozzarella sticks"),
        c("frozen_sambosa", "سمبوسة جاهزة", ChoiceCategory.FROZEN, "سمبوسه", "سمبوسك", "sambosa", "samosa", "samosas"),
        c("frozen_spring_rolls", "سبرينغ رول", ChoiceCategory.FROZEN, "سبرينغ رول", "سبرنق رول", "سبرينج رول", "spring roll", "spring rolls"),
        c("frozen_vegetables", "خضار مجمدة", ChoiceCategory.FROZEN, "خضار مجمده", "خضار مشكله مجمده", "خضروات مجمده", "frozen vegetables", "mixed vegetables"),
        // Vegetables
        c("onion", "بصل", ChoiceCategory.VEGETABLES, "بصل", "بصله", "onion", "onions"),
        c("garlic", "ثوم", ChoiceCategory.VEGETABLES, "ثوم", "garlic"),
        c("tomato", "طماطم", ChoiceCategory.VEGETABLES, "طماطم", "بندوره", "طماطه", "tomato", "tomatoes"),
        c("potato", "بطاطس", ChoiceCategory.VEGETABLES, "بطاطس", "بطاطا", "potato", "potatoes"),
        c("carrot", "جزر", ChoiceCategory.VEGETABLES, "جزر", "carrot", "carrots"),
        c("bell_pepper", "فلفل رومي", ChoiceCategory.VEGETABLES, "فلفل رومي", "فلفل بارد", "فلفل الوان", "فليفله", "bell pepper", "capsicum"),
        c("chili", "فلفل حار", ChoiceCategory.VEGETABLES, "فلفل حار", "هالبينو", "شطه", "chili", "jalapeno"),
        c("cucumber", "خيار", ChoiceCategory.VEGETABLES, "خيار", "cucumber"),
        c("lettuce", "خس", ChoiceCategory.VEGETABLES, "خس", "lettuce"),
        c("eggplant", "باذنجان", ChoiceCategory.VEGETABLES, "باذنجان", "eggplant", "aubergine"),
        c("zucchini", "كوسا", ChoiceCategory.VEGETABLES, "كوسا", "كوسه", "zucchini", "courgette"),
        c("cauliflower", "قرنبيط", ChoiceCategory.VEGETABLES, "قرنبيط", "زهره", "cauliflower"),
        c("broccoli", "بروكلي", ChoiceCategory.VEGETABLES, "بروكلي", "broccoli"),
        c("spinach", "سبانخ", ChoiceCategory.VEGETABLES, "سبانخ", "spinach"),
        c("mushroom", "فطر", ChoiceCategory.VEGETABLES, "فطر", "مشروم", "mushroom", "mushrooms"),
        c("cabbage", "ملفوف", ChoiceCategory.VEGETABLES, "ملفوف", "كرنب", "cabbage"),
        c("okra", "بامية", ChoiceCategory.VEGETABLES, "باميه", "okra"),
        c("peas", "بازلاء", ChoiceCategory.VEGETABLES, "بازلاء", "بسله", "peas"),
        c("corn", "ذرة", ChoiceCategory.VEGETABLES, "ذره", "corn"),
        c("parsley", "بقدونس", ChoiceCategory.VEGETABLES, "بقدونس", "parsley"),
        c("coriander", "كزبرة خضراء", ChoiceCategory.VEGETABLES, "كزبره خضراء", "كزبره", "cilantro"),
        c("mint", "نعناع", ChoiceCategory.VEGETABLES, "نعناع", "mint"),
        c("green_onion", "بصل أخضر", ChoiceCategory.VEGETABLES, "بصل اخضر", "green onion", "scallion"),
        // Fruits
        c("lemon", "ليمون", ChoiceCategory.FRUITS, "ليمون", "ليمونه", "lemon", "lime"),
        c("avocado", "أفوكادو", ChoiceCategory.FRUITS, "افوكادو", "avocado"),
        c("banana", "موز", ChoiceCategory.FRUITS, "موز", "banana"),
        c("apple", "تفاح", ChoiceCategory.FRUITS, "تفاح", "apple"),
        c("dates", "تمر", ChoiceCategory.FRUITS, "تمر", "dates"),
        // Dairy & eggs
        c("eggs", "بيض", ChoiceCategory.DAIRY_EGGS, "بيض", "بيضه", "بيضات", "egg", "eggs"),
        c("milk", "حليب", ChoiceCategory.DAIRY_EGGS, "حليب", "milk"),
        c("yogurt", "زبادي / لبن", ChoiceCategory.DAIRY_EGGS, "زبادي", "روب", "لبن", "yogurt", "yoghurt"),
        c("labneh", "لبنة", ChoiceCategory.DAIRY_EGGS, "لبنه", "labneh"),
        c("cream", "كريمة طبخ", ChoiceCategory.DAIRY_EGGS, "كريمه", "قشطه", "cream"),
        c("butter", "زبدة", ChoiceCategory.DAIRY_EGGS, "زبده", "butter"),
        c("cheese_mozzarella", "جبن موزاريلا", ChoiceCategory.DAIRY_EGGS, "موزاريلا", "موزريلا", "mozzarella"),
        c("cheese_cheddar", "جبن شيدر", ChoiceCategory.DAIRY_EGGS, "شيدر", "شيدار", "cheddar"),
        c("cheese_feta", "جبن أبيض / فيتا", ChoiceCategory.DAIRY_EGGS, "فيتا", "جبن ابيض", "جبنه بيضاء", "feta"),
        c("cheese_cream", "جبن كريمي", ChoiceCategory.DAIRY_EGGS, "جبن كريمي", "جبنه كريمي", "cream cheese"),
        c("parmesan", "جبن بارميزان", ChoiceCategory.DAIRY_EGGS, "بارميزان", "parmesan"),
        c("halloumi", "جبن حلوم", ChoiceCategory.DAIRY_EGGS, "حلوم", "حلومي", "halloumi"),
        c("cheese_slices", "جبن شرائح", ChoiceCategory.DAIRY_EGGS, "جبن شرائح", "شرائح جبن", "cheese slices"),
        c("evaporated_milk", "حليب مبخر", ChoiceCategory.DAIRY_EGGS, "حليب مبخر", "حليب مكثف", "evaporated milk", "condensed milk"),
        // Bread & bakery
        c("bread_arabic", "خبز عربي", ChoiceCategory.BAKERY, "خبز", "خبز عربي", "عيش", "بيتا", "bread", "pita"),
        c("toast", "خبز توست", ChoiceCategory.BAKERY, "توست", "خبز توست", "toast"),
        c("burger_buns", "خبز برقر", ChoiceCategory.BAKERY, "خبز برقر", "خبز برجر", "عيش برقر", "burger bun", "burger buns"),
        c("samoli", "خبز صامولي", ChoiceCategory.BAKERY, "صامولي", "صمون", "خبز صامولي", "hot dog bun", "sub roll"),
        c("tortilla", "خبز تورتيلا", ChoiceCategory.BAKERY, "تورتيلا", "خبز تورتيلا", "خبز صاج", "صاج", "tortilla", "wrap"),
        c("sambosa_sheets", "رقائق سمبوسة", ChoiceCategory.BAKERY, "رقائق سمبوسه", "ورق سمبوسه", "عجينه سمبوسه", "رقائق سبرينغ رول", "samosa sheets", "spring roll sheets"),
        c("puff_pastry", "عجينة بف باستري", ChoiceCategory.BAKERY, "بف باستري", "عجينه بف", "عجينه منفوخه", "puff pastry"),
        c("breadcrumbs", "بقسماط / فتات خبز", ChoiceCategory.BAKERY, "بقسماط", "فتات خبز", "بانكو", "breadcrumbs", "panko"),
        // Grains, pasta
        c("rice_basmati", "أرز بسمتي", ChoiceCategory.GRAINS, "بسمتي", "basmati"),
        c("rice_egyptian", "أرز مصري", ChoiceCategory.GRAINS, "ارز مصري", "رز مصري", "ارز قصير", "short grain"),
        c("rice", "أرز (أي نوع)", ChoiceCategory.GRAINS, "ارز", "رز", "rice"),
        c("pasta", "معكرونة", ChoiceCategory.GRAINS, "معكرونه", "مكرونه", "باستا", "سباغيتي", "اسباجتي", "بيني", "pasta", "spaghetti", "penne"),
        c("noodles", "نودلز", ChoiceCategory.GRAINS, "نودلز", "اندومي", "noodles", "ramen", "رامن"),
        c("flour", "طحين", ChoiceCategory.GRAINS, "طحين", "دقيق", "flour"),
        c("bulgur", "برغل", ChoiceCategory.GRAINS, "برغل", "bulgur"),
        c("oats", "شوفان", ChoiceCategory.GRAINS, "شوفان", "oats"),
        c("vermicelli", "شعيرية", ChoiceCategory.GRAINS, "شعيريه", "vermicelli"),
        c("freekeh", "فريكة", ChoiceCategory.GRAINS, "فريكه", "freekeh"),
        // Legumes
        c("chickpeas", "حمص", ChoiceCategory.LEGUMES, "حمص", "chickpeas", "chickpea"),
        c("lentils_red", "عدس أحمر", ChoiceCategory.LEGUMES, "عدس احمر", "عدس مجروش", "red lentils"),
        c("lentils", "عدس", ChoiceCategory.LEGUMES, "عدس", "lentils", "lentil"),
        c("fava", "فول", ChoiceCategory.LEGUMES, "فول", "fava"),
        c("beans", "فاصوليا", ChoiceCategory.LEGUMES, "فاصوليا", "لوبيا", "beans"),
        // Sauces & cans
        c("tomato_paste", "معجون طماطم", ChoiceCategory.SAUCES, "معجون طماطم", "صلصه طماطم", "رب طماطم", "tomato paste"),
        c("crushed_tomato", "طماطم معلبة / مهروسة", ChoiceCategory.SAUCES, "طماطم معلبه", "طماطم مهروسه", "صوص طماطم", "passata", "crushed tomatoes"),
        c("soy_sauce", "صويا صوص", ChoiceCategory.SAUCES, "صويا", "soy"),
        c("ketchup", "كاتشب", ChoiceCategory.SAUCES, "كاتشب", "ketchup"),
        c("mayonnaise", "مايونيز", ChoiceCategory.SAUCES, "مايونيز", "mayonnaise", "mayo"),
        c("mustard", "مستردة", ChoiceCategory.SAUCES, "مسترده", "mustard"),
        c("hot_sauce", "صوص حار", ChoiceCategory.SAUCES, "صوص حار", "سيراتشا", "hot sauce", "sriracha"),
        c("tahini", "طحينة", ChoiceCategory.SAUCES, "طحينه", "طحينيه", "tahini"),
        c("pomegranate_molasses", "دبس رمان", ChoiceCategory.SAUCES, "دبس رمان", "pomegranate molasses"),
        c("vinegar", "خل", ChoiceCategory.SAUCES, "خل", "vinegar"),
        c("broth", "مرقة / مكعبات مرق", ChoiceCategory.SAUCES, "مرق", "مرقه", "ماجي", "stock", "broth", "bouillon"),
        c("honey", "عسل", ChoiceCategory.SAUCES, "عسل", "honey"),
        c("bbq_sauce", "صوص باربكيو", ChoiceCategory.SAUCES, "باربكيو", "باربيكيو", "bbq", "barbecue"),
        c("garlic_sauce", "ثومية", ChoiceCategory.SAUCES, "ثوميه", "صوص ثوم", "garlic sauce", "toum"),
        c("sweet_chili", "صوص سويت تشيلي", ChoiceCategory.SAUCES, "سويت تشيلي", "sweet chili"),
        c("pizza_sauce", "صلصة بيتزا", ChoiceCategory.SAUCES, "صلصه بيتزا", "صوص بيتزا", "pizza sauce"),
        c("cheese_sauce", "صوص جبن", ChoiceCategory.SAUCES, "صوص جبن", "صوص شيدر", "cheese sauce"),
        c("olives", "زيتون", ChoiceCategory.SAUCES, "زيتون", "olives"),
        // Staples & spices (can count as always available)
        c("salt", "ملح", ChoiceCategory.STAPLES, "ملح", "salt", staple = true),
        c("black_pepper", "فلفل أسود", ChoiceCategory.STAPLES, "فلفل اسود", "فلفل", "black pepper", "pepper", staple = true),
        c("oil", "زيت نباتي", ChoiceCategory.STAPLES, "زيت", "oil", staple = true),
        c("olive_oil", "زيت زيتون", ChoiceCategory.STAPLES, "زيت زيتون", "olive oil", staple = true),
        c("sugar", "سكر", ChoiceCategory.STAPLES, "سكر", "sugar", staple = true),
        c("cumin", "كمون", ChoiceCategory.STAPLES, "كمون", "cumin", staple = true),
        c("paprika", "بابريكا", ChoiceCategory.STAPLES, "بابريكا", "paprika", staple = true),
        c("turmeric", "كركم", ChoiceCategory.STAPLES, "كركم", "turmeric", staple = true),
        c("cinnamon", "قرفة", ChoiceCategory.STAPLES, "قرفه", "cinnamon", staple = true),
        c("mixed_spices", "بهارات مشكلة", ChoiceCategory.STAPLES, "بهارات", "سبع بهارات", "spices", "allspice", "garam masala", staple = true),
        c("coriander_ground", "كزبرة ناشفة", ChoiceCategory.STAPLES, "كزبره ناشفه", "كزبره مطحونه", "ground coriander", staple = true),
        c("chili_flakes", "شطة ناشفة", ChoiceCategory.STAPLES, "فلفل احمر مجروش", "شطه ناشفه", "chili flakes", "cayenne", staple = true),
        c("baking_powder", "بيكنج باودر", ChoiceCategory.STAPLES, "بيكنج باودر", "بيكنغ باودر", "baking powder", staple = true),
        c("yeast", "خميرة", ChoiceCategory.STAPLES, "خميره", "yeast", staple = false),
        c("cornstarch", "نشا", ChoiceCategory.STAPLES, "نشا", "cornstarch", "corn starch", staple = true)
    )

    val BY_ID: Map<String, IngredientChoice> = ALL.associateBy { it.id }

    /** Items the user added (by hand or through the AI lookup); kept in the app settings. */
    @Volatile
    var customItems: List<IngredientChoice> = emptyList()
        private set

    fun setCustomItems(items: List<IngredientChoice>) {
        customItems = items.filter { it.id.startsWith(CUSTOM_PREFIX) && it.id !in BY_ID }
    }

    const val CUSTOM_PREFIX = "custom:"

    fun byId(id: String): IngredientChoice? = BY_ID[id] ?: customItems.firstOrNull { it.id == id }

    fun allItems(): List<IngredientChoice> = ALL + customItems

    fun byCategory(): Map<ChoiceCategory, List<IngredientChoice>> =
        allItems().groupBy { it.category }.toSortedMap(compareBy { it.ordinal })

    /** The catalog item whose name or keywords match [query] best, if any. */
    fun findByName(query: String): IngredientChoice? {
        val f = fold(query)
        if (f.isBlank()) return null
        return allItems().firstOrNull { fold(it.nameAr) == f }
            ?: satisfyingChoices(query).firstNotNullOfOrNull { byId(it) }
                ?.takeIf { it.group == null || fold(it.nameAr) == f }
    }

    /** A new custom item for something the catalog does not know. */
    fun customItem(nameAr: String, keywords: List<String> = emptyList(), sectionAr: String = ""): IngredientChoice {
        val folded = fold(nameAr)
        return IngredientChoice(
            id = CUSTOM_PREFIX + folded.replace(' ', '_'),
            nameAr = nameAr.trim(),
            category = ChoiceCategory.CUSTOM,
            keywords = (listOf(nameAr) + keywords).map { it.trim() }.filter { it.isNotBlank() }.distinct(),
            sectionAr = sectionAr.trim()
        )
    }

    /** Water never needs to be picked. */
    private val ALWAYS_AVAILABLE = listOf("ماء", "مياه", "water", "ثلج", "ice")

    /** Lower-case, no diacritics, unified alef/ya/ta marbuta, no "ال" at word starts. */
    fun fold(text: String): String {
        var s = text.lowercase()
            .replace(Regex("[ً-ٰٟـ]"), "")
            .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
            .replace('ة', 'ه').replace('ى', 'ي').replace('ؤ', 'و').replace('ئ', 'ي')
        s = s.replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
        return s.split(' ').filter { it.isNotBlank() }.joinToString(" ") { word ->
            if (word.startsWith("ال") && word.length > 3) word.removePrefix("ال")
            else if ((word.startsWith("بال") || word.startsWith("وال")) && word.length > 4) word.drop(3)
            else word
        }
    }

    private val foldCache = HashMap<String, String>()

    private fun foldedKeyword(phrase: String): String =
        synchronized(foldCache) { foldCache.getOrPut(phrase) { fold(phrase) } }

    private fun containsPhrase(folded: String, phrase: String): Boolean {
        val p = foldedKeyword(phrase)
        if (p.isBlank()) return false
        return " $folded ".contains(" $p ")
    }

    fun isAlwaysAvailable(ingredientName: String): Boolean {
        val f = fold(ingredientName)
        return ALWAYS_AVAILABLE.any { f == fold(it) }
    }

    /**
     * Which picked items can supply [ingredientName]. Empty when the catalog does not know it.
     */
    fun satisfyingChoices(ingredientName: String): Set<String> {
        val f = fold(ingredientName)
        if (f.isBlank()) return emptySet()

        // Broth/stock first: "مرق دجاج" is broth, not chicken.
        if (BY_ID.getValue("broth").keywords.any { containsPhrase(f, it) }) return setOf("broth")

        val flat = bestFlatMatches(f)
        // Frozen/ready-made products before the protein groups: "برقر دجاج" or "كفتة مجمدة"
        // is a packet from the freezer, not raw chicken or minced meat.
        if (flat.isNotEmpty() && flat.all { byId(it)?.category == ChoiceCategory.FROZEN }) {
            val top = flat.toMutableSet()
            if ("frozen_fries" in top) top += "potato"
            return top
        }

        for ((group, words) in GROUP_WORDS) {
            if (words.none { containsPhrase(f, it) }) continue
            // "ديك رومي" contains no chicken word, so it does not land here.
            val cuts = ALL.filter { it.group == group }
            val named = cuts.filter { item -> item.cutWords.any { containsPhrase(f, it) } }
            return named.ifEmpty { cuts }.map { it.id }.toSet()
        }

        if (flat.isEmpty()) return emptySet()
        val top = LinkedHashSet(flat)
        // A recipe asking for any rice / oil / lentils accepts the specific kinds too.
        if ("rice" in top) top += setOf("rice_basmati", "rice_egyptian")
        if ("oil" in top) top += "olive_oil"
        if ("lentils" in top) top += "lentils_red"
        // ...and "أرز (أي نوع)" / plain lentils picked by the user cover the specific kinds.
        if ("rice_basmati" in top || "rice_egyptian" in top) top += "rice"
        if ("lentils_red" in top) top += "lentils"
        if ("tomato" in top) top += "crushed_tomato"
        // Plain "خبز" is happy with any bread in the house.
        if ("bread_arabic" in top && fold(ingredientName).split(' ').size == 1) {
            top += setOf("toast", "burger_buns", "samoli", "tortilla")
        }
        if ("potato" in top && (containsPhrase(f, "مقليه") || containsPhrase(f, "مقلي"))) top += "frozen_fries"
        return top
    }

    /** Items without a protein group whose longest keyword appears in [folded]; ties are all kept. */
    private fun bestFlatMatches(folded: String): List<String> {
        // Longest keyword wins, so "زيت زيتون" beats "زيت" and "عدس احمر" beats "عدس".
        val hits = allItems().filter { it.group == null }
            .mapNotNull { item ->
                item.keywords.filter { containsPhrase(folded, it) }.maxOfOrNull { foldedKeyword(it).length }?.let { item to it }
            }
        if (hits.isEmpty()) return emptyList()
        val best = hits.maxOf { it.second }
        return hits.filter { it.second == best }.map { it.first.id }
    }

    /** What a pantry item that just says "دجاج" / "لحم" / "سمك" most likely is. */
    private val DEFAULT_CUT = mapOf("chicken" to "chicken_bone_in", "meat" to "meat_cubes", "fish" to "fish_whole")

    /**
     * Catalog items a pantry item counts as. "صدور دجاج" ticks only breasts (not every cut),
     * and a plain "دجاج" counts as chicken on the bone.
     */
    fun choicesForPantryItem(item: PantryItemEntity): Set<String> {
        val all = satisfyingChoices(item.nameAr)
        if (all.size <= 1) return all
        val group = all.firstNotNullOfOrNull { byId(it)?.group }
        if (group != null) {
            val f = fold(item.nameAr)
            val named = all.filter { id -> byId(id)?.cutWords?.any { containsPhrase(f, it) } == true }
            return named.ifEmpty { listOfNotNull(DEFAULT_CUT[group]) }.toSet()
        }
        // e.g. "ارز" also accepts the specific kinds for recipes, but the stock itself is plain rice.
        return all.take(1).toSet()
    }
}

data class CookNowMatch(
    val recipe: RecipeWithIngredients,
    val missing: List<RecipeIngredientEntity>,
    val matchedCount: Int
) {
    val isReady: Boolean get() = missing.isEmpty()
    val missingCount: Int get() = missing.size
}

data class CookNowResult(
    val ready: List<CookNowMatch>,
    /** Missing only one or two ingredients. */
    val almost: List<CookNowMatch>
)

object CookNowMatcher {

    fun match(
        recipes: List<RecipeWithIngredients>,
        selectedIds: Set<String>,
        pantry: List<PantryItemEntity>,
        assumeStaples: Boolean
    ): CookNowResult {
        val inStock = pantry.filter { it.status != PantryStatus.OUT && it.quantity > 0.001 }
        val have = selectedIds.toMutableSet()
        inStock.forEach { have += IngredientCatalog.choicesForPantryItem(it) }
        val pantryKeys = inStock.map { it.normalizedKey }.toSet()

        val matches = recipes.filter { it.ingredients.isNotEmpty() }.map { r ->
            val missing = r.ingredients.sortedBy { it.sortOrder }.filterNot { ing ->
                isAvailable(ing, have, pantryKeys, assumeStaples)
            }
            CookNowMatch(r, missing, r.ingredients.size - missing.size)
        }
        // Easiest first, then quickest.
        val order = compareBy<CookNowMatch> { it.recipe.recipe.difficultyScore }
            .thenBy { it.recipe.recipe.totalTimeMinutes }
            .thenBy { it.missingCount }
        return CookNowResult(
            ready = matches.filter { it.isReady }.sortedWith(order),
            almost = matches.filter { it.missingCount in 1..2 && it.matchedCount > 0 }.sortedWith(order)
        )
    }

    fun isAvailable(
        ing: RecipeIngredientEntity,
        have: Set<String>,
        pantryKeys: Set<String>,
        assumeStaples: Boolean
    ): Boolean {
        if (IngredientCatalog.isAlwaysAvailable(ing.nameAr)) return true
        val key = ing.normalizedKey.ifBlank { IngredientNormalizer.normalizeKey(ing.nameAr) }
        if (key in pantryKeys) return true
        val options = IngredientCatalog.satisfyingChoices(ing.nameAr)
        if (options.isEmpty()) return false
        if (options.any { it in have }) return true
        return assumeStaples && options.all { IngredientCatalog.byId(it)?.isStaple == true }
    }
}
