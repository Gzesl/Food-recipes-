package com.example.data.network

import com.example.data.local.HalalSubstitutionRecord
import com.example.data.local.RecipeEntity
import com.example.data.local.RecipeIngredientEntity
import com.example.data.media.MediaAttachment
import com.example.data.preferences.AppSettings
import com.example.domain.CaptionParser
import com.example.domain.HalalSanitizer
import com.example.domain.IngredientNormalizer
import com.example.domain.RecipeQualityCheck
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class ExtractedRecipeResult(
    val recipe: RecipeEntity,
    val ingredients: List<RecipeIngredientEntity>
)

data class TelegramPostInput(
    val postId: String,
    val date: String,
    val rawText: String,
    val urls: List<String>,
    val mediaHint: String = ""
)

class GeminiRecipeExtractor(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .build()
) {

    suspend fun testConnection(apiKey: String, model: String): Result<String> =
        withContext(Dispatchers.IO) {
            if (apiKey.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("يرجى إدخال مفتاح Gemini API أولاً."))
            }
            try {
                val payload = JSONObject().apply {
                    put("contents", JSONArray().put(JSONObject().apply {
                        put("parts", JSONArray().put(JSONObject().apply {
                            put("text", "أجب بكلمة واحدة: جاهز")
                        }))
                    }))
                    put("generationConfig", JSONObject().apply {
                        put("maxOutputTokens", 512)
                    })
                }
                val text = executeWithFallback(apiKey.trim(), model, payload)
                val used = lastWorkingModel ?: model
                val note = if (used != model) " (النموذج المختار غير متاح، تم استخدام $used)" else ""
                Result.success("تم الاتصال بنجاح بالنموذج ($used)$note: ${text.take(40)}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun extractSingleRecipe(
        apiKey: String,
        model: String,
        rawText: String,
        linkContext: FetchedLinkContext?,
        mediaAttachments: List<MediaAttachment> = emptyList(),
        sourcePostId: String = "",
        pastedCaption: String = ""
    ): ExtractedRecipeResult = withContext(Dispatchers.IO) {
        require(apiKey.isNotBlank()) {
            "لم يتم ضبط مفتاح Gemini API. يرجى إضافته من تبويب الإعدادات."
        }

        val combinedText = buildString {
            if (linkContext != null) appendLine(linkContext.toPromptSummary())
            if (pastedCaption.isNotBlank()) {
                appendLine(
                    "نص الكابشن أو التعليق الذي لصقه المستخدم (هو المصدر الأساسي للوصفة): " +
                        "انقل كل مكون بمقداره ووحدته كما وردت تماماً، ولا تجعل isEstimated = true إلا لمكون لم يُذكر له مقدار في النص، " +
                        "ولا تضف مكونات غير مذكورة. حافظ على أقسام المكونات كما في النص وترجم عنوان كل قسم إلى العربية في الحقل section."
                )
                appendLine(pastedCaption.trim().take(12000))
            }
            if (rawText.isNotBlank()) appendLine("النص أو الرابط المدخل:\n$rawText")
            if (mediaAttachments.any { it.hasSound }) {
                appendLine(
                    "الملف المرفق فيديو/مقطع صوتي كامل مع الصوت. ابدأ بالاستماع إلى كل ما يُقال من أوله إلى آخره " +
                        "وانسخه حرفياً بلغته الأصلية في spokenTranscript، ثم اقرأ كل نص يظهر على الشاشة في onScreenText، " +
                        "ثم استخرج الوصفة من هذين المصدرين فقط."
                )
            } else if (mediaAttachments.isNotEmpty()) {
                appendLine(
                    "مرفق ${mediaAttachments.size} صور/إطارات بدون صوت. اقرأ كل نص يظهر فيها بأي لغة في onScreenText، " +
                        "واترك spokenTranscript فارغاً."
                )
            }
        }.trim()

        val systemInstruction = buildSystemPrompt()
        val userPrompt = """
استخرج وصفة الطبخ الموجودة في هذا المحتوى تحديداً (قد يكون بأي لغة) واكتبها بالعربية، ملتزماً بالمكونات والمقادير والخطوات المذكورة فيه فقط. شاهد المقطع كاملاً واذكر كل مكون في كل مرحلة (الحشوة، التغليف، القلي، الصلصة، الطبق الجانبي، التزيين) وخطوات مفصلة لكل مرحلة:

$combinedText
        """.trimIndent()

        val youtubeUrl = linkContext?.url?.takeIf { linkContext.platform == "YouTube" }

        // Media goes before the text prompt, as recommended for multimodal requests.
        fun buildParts(includeYoutube: Boolean) = JSONArray().apply {
            if (includeYoutube && youtubeUrl != null) {
                // Gemini can watch public YouTube videos directly (audio + on-screen text).
                put(JSONObject().put("file_data", JSONObject().put("file_uri", youtubeUrl)))
            }
            mediaAttachments.take(10).forEach { att ->
                if (att.fileUri != null) {
                    put(JSONObject().put("file_data", JSONObject().apply {
                        put("mime_type", att.mimeType)
                        put("file_uri", att.fileUri)
                    }))
                } else {
                    put(JSONObject().put("inline_data", JSONObject().apply {
                        put("mime_type", att.mimeType)
                        put("data", att.base64Data)
                    }))
                }
            }
            put(JSONObject().put("text", userPrompt))
        }

        fun buildPayload(includeYoutube: Boolean) = JSONObject().apply {
            put("system_instruction", JSONObject().apply {
                put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))
            })
            put("contents", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("parts", buildParts(includeYoutube))
            }))
            put("generationConfig", JSONObject().apply {
                put("responseMimeType", "application/json")
                put("responseSchema", singleRecipeSchema())
                put("maxOutputTokens", 16384)
            })
        }

        // Something besides the video itself to read the recipe from.
        val hasOtherContent = linkContext?.hasUsefulText == true || mediaAttachments.isNotEmpty() ||
            rawText.replace(linkContext?.url.orEmpty(), "").trim().length >= 40
        var payload = buildPayload(includeYoutube = youtubeUrl != null)
        val jsonText = if (youtubeUrl != null) {
            try {
                executeWithFallback(apiKey.trim(), model, payload)
            } catch (e: GeminiApiException) {
                // Private, age-restricted or unsupported videos come back as a bad request or an
                // empty answer: try again from the captions, description and frames alone.
                if (e.statusCode != 400 && e !is GeminiEmptyResponseException) throw e
                if (!hasOtherContent) throw SourceUnreadableException(YOUTUBE_UNREADABLE)
                payload = buildPayload(includeYoutube = false)
                try {
                    executeWithFallback(apiKey.trim(), model, payload)
                } catch (_: GeminiEmptyResponseException) {
                    throw SourceUnreadableException(YOUTUBE_UNREADABLE)
                }
            }
        } else {
            executeWithFallback(apiKey.trim(), model, payload)
        }
        // A cut-off or garbled answer gets one more try before giving up.
        val json = parseJsonOrNull(jsonText)
            ?: parseJsonOrNull(executeWithFallback(apiKey.trim(), model, payload))
            ?: throw GeminiEmptyResponseException("MALFORMED")

        val platform = linkContext?.platform
            ?: if (mediaAttachments.isNotEmpty()) "فيديو/صورة" else "يدوي"
        val sourceUrl = linkContext?.url ?: ""

        return@withContext parseRecipeJson(
            sourceText = combinedText,
            json = json,
            defaultPlatform = platform,
            sourceUrl = sourceUrl,
            sourcePostId = sourcePostId
        )
    }

    suspend fun extractBatchRecipes(
        apiKey: String,
        model: String,
        posts: List<TelegramPostInput>,
        linkFetcher: LinkMetadataFetcher? = null
    ): Map<String, Result<ExtractedRecipeResult>> = withContext(Dispatchers.IO) {
        require(apiKey.isNotBlank()) {
            "لم يتم ضبط مفتاح Gemini API. يرجى إضافته من تبويب الإعدادات."
        }
        val results = linkedMapOf<String, Result<ExtractedRecipeResult>>()
        if (posts.isEmpty()) return@withContext results

        // Add page metadata (title, description, captions) for posts that link to a video.
        // Each post's own text is kept to check Halal substitutions against it later.
        val postEvidence = linkedMapOf<String, String>()
        for (post in posts) {
            postEvidence[post.postId] = buildString {
                if (post.rawText.isNotBlank()) appendLine("النص: ${post.rawText.take(1500)}")
                if (post.mediaHint.isNotBlank()) appendLine("مرفق وسائط: ${post.mediaHint}")
                post.urls.take(2).forEach { url ->
                    val ctx = try {
                        linkFetcher?.fetchContext(url, includeThumbnail = false)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                    if (ctx != null && (ctx.title.isNotBlank() || ctx.description.isNotBlank() || ctx.captionsText.isNotBlank())) {
                        appendLine(ctx.toPromptSummary().take(1200))
                    } else {
                        appendLine("رابط: $url")
                    }
                }
            }
        }
        val enrichedPostsText = buildString {
            posts.forEachIndexed { idx, post ->
                appendLine("=== منشور رقم ${idx + 1} | postId=${post.postId} ===")
                if (post.date.isNotBlank()) appendLine("التاريخ: ${post.date}")
                append(postEvidence[post.postId].orEmpty())
                appendLine()
            }
        }

        val payload = JSONObject().apply {
            put("system_instruction", JSONObject().apply {
                put("parts", JSONArray().put(JSONObject().put("text", buildSystemPrompt())))
            })
            put("contents", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put(
                    "text",
                    """
استخرج وصفة طبخ عربية حلال من كل منشور أدناه (إن كان يحتوي على وصفة أو رابط طبخ).
أعد النتيجة ككائن JSON يحتوي على مصفوفة `items` بحيث يحافظ كل عنصر على نفس `postId` الخاص بالمنشور.
إذا كان المنشور غير متعلق بالطبخ نهائياً (مثل إعلان أو دردشة عامة بلا وصفة)، ضع `isRecipe = false`.

$enrichedPostsText
                    """.trimIndent()
                )))
            }))
            put("generationConfig", JSONObject().apply {
                put("responseMimeType", "application/json")
                put("responseSchema", batchRecipesSchema())
                put("maxOutputTokens", 16384)
            })
        }

        val root = requestJson(apiKey.trim(), model, payload)
        val items = root.optJSONArray("items") ?: JSONArray()
        val postMap = posts.associateBy { it.postId }

        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val postId = item.optString("postId")
            val origPost = postMap[postId]
            val isRecipe = item.optBoolean("isRecipe", true)
            if (!isRecipe) {
                results[postId] = Result.failure(IllegalStateException("منشور لا يحتوي على وصفة"))
                continue
            }
            try {
                val url = origPost?.urls?.firstOrNull() ?: ""
                val platform = if (url.isNotBlank()) {
                    LinkMetadataFetcher().detectPlatform(url)
                } else {
                    "Telegram"
                }
                val parsed = parseRecipeJson(
                    sourceText = postEvidence[postId].orEmpty(),
                    json = item,
                    defaultPlatform = platform,
                    sourceUrl = url,
                    sourcePostId = postId
                )
                results[postId] = Result.success(parsed)
            } catch (e: Exception) {
                results[postId] = Result.failure(e)
            }
        }

        // Any post the model skipped is reported as failed.
        posts.forEach { p ->
            if (p.postId !in results) {
                results[p.postId] = Result.failure(IllegalStateException("لم يُرجع النموذج وصفة لهذا المنشور"))
            }
        }

        results
    }

    /** The model that last answered successfully; the repository saves it as the new default. */
    @Volatile
    var lastWorkingModel: String? = null
        private set

    /**
     * Suggests new Halal recipes that use what the user has. These are the app's own suggestions
     * (not extracted from a source), so they are stored apart from the user's recipes.
     */
    suspend fun suggestRecipes(
        apiKey: String,
        model: String,
        availableIngredients: List<String>,
        avoidTitles: List<String>,
        count: Int = 4,
        request: String = "",
        tasteHint: String = ""
    ): List<ExtractedRecipeResult> = withContext(Dispatchers.IO) {
        require(apiKey.isNotBlank()) {
            "لم يتم ضبط مفتاح Gemini API. يرجى إضافته من تبويب الإعدادات."
        }
        val have = availableIngredients.distinct().take(60).joinToString("، ")
        val avoid = avoidTitles.distinct().take(60).joinToString("، ")
        val wish = request.trim().take(400)
        val opening = when {
            wish.isNotBlank() && have.isNotBlank() ->
                "اقترح $count وصفات طبخ منزلية حلال ومختلفة عن بعضها تلبي هذا الطلب: «$wish».\nويُفضّل أن تستفيد من هذه المكونات المتوفرة عندي: $have"
            wish.isNotBlank() ->
                "اقترح $count وصفات طبخ منزلية حلال ومختلفة عن بعضها تلبي هذا الطلب: «$wish»."
            have.isNotBlank() ->
                "اقترح $count وصفات طبخ منزلية حلال ومختلفة عن بعضها، تعتمد أساساً على هذه المكونات المتوفرة عندي:\n$have"
            else ->
                "اقترح $count وصفات طبخ منزلية حلال متنوعة ومختلفة عن بعضها من مطابخ مختلفة."
        }
        val prompt = """
$opening

القواعد:
- ${if (have.isNotBlank()) "استخدم المكونات المتوفرة قدر الإمكان، ويُسمح بمكونات أساسية بسيطة (ملح، فلفل، زيت، ماء، بهارات شائعة) وبمكونات إضافية قليلة عند الحاجة." else "استخدم مكونات متوفرة في السوبرماركت عادة."}
- كل الوصفات حلال تماماً: بلا خنزير أو مشتقاته، وبلا كحول (لا نبيذ ولا بيرة ولا ميرين ولا ساكي)، وبلا جيلاتين غير معروف المصدر. اترك `halalSubstitutions` فارغة و`halalNote` فارغاً.
- رتّبها من الأسهل إلى الأصعب، وقدّر `difficultyScore` والأوقات بواقعية.
- اكتب كل شيء بالعربية بمقادير واضحة وخطوات مرقمة قصيرة.
- ضع في `dishNameEn` الاسم الإنجليزي المعروف للطبق كما يُكتب عنوان مقالته في ويكيبيديا إن وُجد.
- اترك `spokenTranscript` و`onScreenText` فارغين، وضع `sourcePlatform` = "مقترحة من التطبيق".
${if (avoid.isNotBlank()) "- لا تكرر هذه الوصفات الموجودة سابقاً: $avoid" else ""}
${if (tasteHint.isNotBlank()) "- ذائقة المستخدم (مستخلصة من استخدامه للتطبيق): $tasteHint" else ""}
        """.trimIndent()

        val payload = JSONObject().apply {
            put("contents", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", prompt)))
            }))
            put("generationConfig", JSONObject().apply {
                put("responseMimeType", "application/json")
                put("responseSchema", suggestionsSchema())
                put("maxOutputTokens", 16384)
            })
        }
        val root = requestJson(apiKey.trim(), model, payload)
        val items = root.optJSONArray("items") ?: JSONArray()
        (0 until items.length()).mapNotNull { i ->
            val item = items.optJSONObject(i) ?: return@mapNotNull null
            if (item.optString("titleAr").isBlank()) return@mapNotNull null
            runCatching {
                parseRecipeJson(
                    json = item,
                    defaultPlatform = "مقترحة من التطبيق",
                    sourceUrl = "",
                    sourcePostId = "",
                    sourceText = ""
                )
            }.getOrNull()?.let { it.copy(recipe = it.recipe.copy(isSuggested = true)) }
        }
    }

    /**
     * Tries [primaryModel] first, then the known fallbacks, and finally any Flash model the
     * API key can still use (from ListModels) when the others are retired or unavailable.
     */
    /**
     * One turn of the AI chef chat. The chef answers in Arabic, may return full Halal recipes
     * and, when asked to restock ("عبي لي الثلاجة"), a shopping cart grouped by store section.
     */
    suspend fun chefReply(
        apiKey: String,
        model: String,
        history: List<ChefTurn>,
        message: String,
        pantry: List<String>,
        tasteHint: String
    ): ChefReply = withContext(Dispatchers.IO) {
        require(apiKey.isNotBlank()) {
            "لم يتم ضبط مفتاح Gemini API. يرجى إضافته من تبويب الإعدادات."
        }
        val system = """
أنت «الشيف»، طاهٍ عربي خبير وودود داخل تطبيق وصفات حلال. تتحدث بالعربية بلهجة بيضاء قريبة وبإيجاز.
- تعرف مطابخ كل البلدان والمناطق (خليجية، شامية، مصرية، مغاربية، تركية، هندية، آسيوية، غربية، لاتينية...) وتشرحها ببساطة.
- كل ما تقترحه حلال تماماً: لا خنزير ولا مشتقاته، ولا كحول بأي شكل (نبيذ، بيرة، ميرين، ساكي، روم...) ولا جيلاتين مجهول المصدر. إذا كان الطبق الأصلي يحتوي شيئاً منها فاستبدله ببديل حلال مناسب واذكر ذلك في الرد، مثل: مياه غازية بدل البيرة في التغطيس، ومرقة بدل النبيذ في الصلصات.
- عندما يطلب المستخدم طبقاً أو وصفة، اكتب ردّاً قصيراً في `reply` وضع الوصفة الكاملة في `recipes` (عادة وصفة واحدة، وحتى 3 إذا طلب خيارات) بمقادير دقيقة وخطوات واضحة، وقدّر الصعوبة والأوقات بواقعية، وضع في `dishNameEn` الاسم الإنجليزي المعروف للطبق.
- عندما يطلب تعبئة الثلاجة أو مقاضي الأسبوع أو «عربة تسوق كاملة»، املأ `cart` بأقسام السوبرماركت (مثل: الخضار والفواكه، اللحوم والدواجن، المجمدات والجاهزات، الألبان والأجبان، المخبوزات، البقالة الجافة، المعلبات والصلصات، البهارات، المشروبات، المنظفات) مع كمية ووحدة لكل صنف، واجعلها واقعية لعدد الأشخاص والمدة إن ذُكرا، ولا تضع أي صنف غير حلال.
- راعِ ما في مخزون المستخدم فلا تضع في العربة ما هو متوفر عنده بكثرة.
- في الدردشة العادية اترك `recipes` و`cart` فارغتين.
${if (tasteHint.isNotBlank()) "- ذائقة المستخدم: $tasteHint" else ""}
${if (pantry.isNotEmpty()) "- مخزون المستخدم الحالي: ${pantry.distinct().take(80).joinToString("، ")}" else ""}
        """.trimIndent()

        val contents = JSONArray()
        history.takeLast(12).forEach { turn ->
            if (turn.text.isBlank()) return@forEach
            contents.put(JSONObject().apply {
                put("role", if (turn.fromUser) "user" else "model")
                put("parts", JSONArray().put(JSONObject().put("text", turn.text.take(4000))))
            })
        }
        contents.put(JSONObject().apply {
            put("role", "user")
            put("parts", JSONArray().put(JSONObject().put("text", message.trim().take(2000))))
        })

        val payload = JSONObject().apply {
            put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            put("contents", contents)
            put("generationConfig", JSONObject().apply {
                put("responseMimeType", "application/json")
                put("responseSchema", chefSchema())
                put("maxOutputTokens", 16384)
                put("temperature", 0.8)
            })
        }
        val root = requestJson(apiKey.trim(), model, payload)
        val items = root.optJSONArray("recipes") ?: JSONArray()
        val recipes = (0 until items.length()).mapNotNull { i ->
            val item = items.optJSONObject(i) ?: return@mapNotNull null
            if (item.optString("titleAr").isBlank() || (item.optJSONArray("ingredients")?.length() ?: 0) == 0) return@mapNotNull null
            runCatching {
                parseRecipeJson(
                    json = item,
                    defaultPlatform = "الشيف الذكي",
                    sourceUrl = "",
                    sourcePostId = "",
                    sourceText = ""
                )
            }.getOrNull()
        }
        val cartArray = root.optJSONArray("cart") ?: JSONArray()
        val cart = (0 until cartArray.length()).mapNotNull { i ->
            val section = cartArray.optJSONObject(i) ?: return@mapNotNull null
            val sectionItems = section.optJSONArray("items") ?: return@mapNotNull null
            val list = (0 until sectionItems.length()).mapNotNull { j ->
                val obj = sectionItems.optJSONObject(j) ?: return@mapNotNull null
                val name = obj.optString("nameAr").trim()
                if (name.isBlank()) null
                else CartItem(name, obj.optDouble("quantity", 1.0).takeIf { q -> q.isFinite() && q > 0 } ?: 1.0, obj.optString("unit").trim())
            }
            if (list.isEmpty()) null else CartSection(section.optString("sectionAr").trim().ifBlank { "متفرقات" }, list)
        }
        ChefReply(
            reply = root.optString("reply").trim().ifBlank {
                if (recipes.isNotEmpty() || cart.isNotEmpty()) "تفضل، هذا ما جهزته لك." else "لم أفهم الطلب جيداً، ممكن توضحه أكثر؟"
            },
            recipes = recipes,
            cart = cart
        )
    }

    /**
     * "تحسين وتكميل الوصفة": completes a saved recipe from its own title, ingredients and steps
     * (and any text read from its source). Additions are marked so the user can review them.
     */
    suspend fun completeRecipe(
        apiKey: String,
        model: String,
        titleAr: String,
        summaryAr: String,
        servings: Int,
        ingredients: List<RecipeIngredientEntity>,
        steps: List<String>,
        sourceText: String
    ): CompletedRecipe = withContext(Dispatchers.IO) {
        require(apiKey.isNotBlank()) {
            "لم يتم ضبط مفتاح Gemini API. يرجى إضافته من تبويب الإعدادات."
        }
        val ingText = ingredients.sortedBy { it.sortOrder }.joinToString("\n") {
            (if (it.section.isNotBlank()) "[${it.section}] " else "") + "- ${it.nameAr}: ${IngredientNormalizer.formatQuantity(it.quantity)} ${it.unit}" + if (it.isEstimated) " (تقديري)" else ""
        }.ifBlank { "(لا توجد مكونات)" }
        val stepText = steps.mapIndexed { i, st -> "${i + 1}. $st" }.joinToString("\n").ifBlank { "(لا توجد خطوات)" }
        val prompt = """
أنت طاهٍ خبير تراجع وصفة محفوظة في تطبيق طبخ حلال. الوصفة قد تكون ناقصة لأنها استُخرجت آلياً.

اسم الطبق: $titleAr
${if (summaryAr.isNotBlank()) "الوصف: $summaryAr\n" else ""}عدد الحصص: $servings

المكونات الحالية:
$ingText

الخطوات الحالية:
$stepText
${if (sourceText.isNotBlank()) "\nنص مقروء من مصدر الوصفة (للاستئناس):\n${sourceText.take(6000)}\n" else ""}
المطلوب:
- أعد كتابة الوصفة كاملة: المكونات الحالية تبقى بمقاديرها (صحح الإملاء وادمج المكرر فقط)، ولا تحذف مكوناً حقيقياً.
- أضف فقط المكونات الناقصة التي تذكرها الخطوات أو لا يقوم الطبق بدونها (مثل زيت القلي أو مكونات الصلصة أو التغليف أو الحشوة)، وضع لكل مكون مضاف `isAdded = true` و`isEstimated = true` مع مقدار معقول لعدد الحصص. لا تضف بهارات أو إضافات اختيارية للتزيين أو «لتحسين النكهة».
- إذا تكرر مكون في القائمة الحالية (مثل "زيت للقلي" و"زيت ساخن"، أو "بابريكا" و"بابريكا مدخنة") فادمجه في سطر واحد بمجموع المقدار، واحذف من الأسماء المرحلة أو الغرض ("للتغطية"، "للدجاج"، "للصوص").
- إذا كانت المكونات مقسمة إلى أقسام (مكتوبة بين قوسين مربعين) فأبقِ كل مكون في قسمه في الحقل `section`، وضع المكون المضاف في القسم الأنسب. إن لم تكن هناك أقسام فاترك `section` فارغاً.
- كل مكون في القائمة يجب أن يُستخدم في خطوة، وكل مكون في الخطوات يجب أن يكون في القائمة.
- أكمل الخطوات الناقصة ورتّبها ترتيباً منطقياً (التحضير، الحشو أو التتبيل، التغليف، الطبخ، الصلصة، الدمج، التقديم). كل خطوة جديدة أو مُعادة الصياغة بمعلومة جديدة تأخذ `isAdded = true`، والخطوات الأصلية `isAdded = false` مع إبقاء معناها.
- اذكر المدد ودرجات الحرارة المعتادة في الخطوات المضافة فقط إذا كانت ضرورية، بأرقام واضحة.
- كل المكونات حلال: لا خنزير ولا كحول؛ إن وُجد شيء منها استبدله ببديل حلال واذكر ذلك في `changesAr`.
- `changesAr`: جملة أو جملتان تلخصان ما أُضيف أو أُعيد ترتيبه.
- الوحدات: جم، كجم، مل، لتر، كوب، ملعقة كبيرة، ملعقة صغيرة، حبة، فص، رشة، علبة، حزمة.
        """.trimIndent()
        val schema = JSONObject().apply {
            put("type", "OBJECT")
            put("properties", JSONObject().apply {
                put("ingredients", JSONObject().apply {
                    put("type", "ARRAY")
                    put("items", JSONObject().apply {
                        put("type", "OBJECT")
                        put("properties", JSONObject().apply {
                            put("nameAr", JSONObject().put("type", "STRING"))
                            put("quantity", JSONObject().put("type", "NUMBER"))
                            put("unit", JSONObject().put("type", "STRING"))
                            put("isEstimated", JSONObject().put("type", "BOOLEAN"))
                            put("isAdded", JSONObject().put("type", "BOOLEAN"))
                            put("section", JSONObject().put("type", "STRING"))
                        })
                        put("required", JSONArray(listOf("nameAr", "quantity", "unit", "isEstimated", "isAdded")))
                    })
                })
                put("steps", JSONObject().apply {
                    put("type", "ARRAY")
                    put("items", JSONObject().apply {
                        put("type", "OBJECT")
                        put("properties", JSONObject().apply {
                            put("text", JSONObject().put("type", "STRING"))
                            put("isAdded", JSONObject().put("type", "BOOLEAN"))
                        })
                        put("required", JSONArray(listOf("text", "isAdded")))
                    })
                })
                put("changesAr", JSONObject().put("type", "STRING"))
            })
            put("required", JSONArray(listOf("ingredients", "steps", "changesAr")))
        }
        val payload = JSONObject().apply {
            put("contents", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", prompt)))
            }))
            put("generationConfig", JSONObject().apply {
                put("responseMimeType", "application/json")
                put("responseSchema", schema)
                put("maxOutputTokens", 8192)
            })
        }
        val root = requestJson(apiKey.trim(), model, payload)
        val outIng = mutableListOf<CompletedIngredient>()
        val ingArr = root.optJSONArray("ingredients") ?: JSONArray()
        for (i in 0 until ingArr.length()) {
            val o = ingArr.optJSONObject(i) ?: continue
            val name = o.optString("nameAr").trim()
            if (name.isBlank()) continue
            val sanitized = HalalSanitizer.sanitizeIngredient(name, "", titleAr)
            if (HalalSanitizer.isExplicitlyNonHalal(sanitized.nameAr)) continue
            outIng += CompletedIngredient(
                nameAr = sanitized.nameAr,
                quantity = o.optDouble("quantity", 1.0).let { if (it.isNaN() || it <= 0.0) 1.0 else it },
                unit = IngredientNormalizer.normalizeUnit(o.optString("unit", "حبة")),
                isEstimated = o.optBoolean("isEstimated", false),
                isAdded = o.optBoolean("isAdded", false),
                halalNote = sanitized.halalNote,
                section = cleanSection(o.optString("section", ""))
            )
        }
        val outSteps = mutableListOf<Pair<String, Boolean>>()
        val stArr = root.optJSONArray("steps") ?: JSONArray()
        for (i in 0 until stArr.length()) {
            val o = stArr.optJSONObject(i) ?: continue
            val text = o.optString("text").trim()
            if (text.isBlank()) continue
            outSteps += HalalSanitizer.sanitizeStepText(text, titleAr).first to o.optBoolean("isAdded", false)
        }
        if (outIng.isEmpty() || outSteps.isEmpty()) throw GeminiEmptyResponseException("MALFORMED")
        CompletedRecipe(outIng, outSteps, root.optString("changesAr").trim())
    }

    /** Names and files an ingredient or store item the local catalog does not know. */
    suspend fun lookupGroceryItem(apiKey: String, model: String, query: String): GroceryLookup = withContext(Dispatchers.IO) {
        require(apiKey.isNotBlank()) {
            "لم يتم ضبط مفتاح Gemini API. يرجى إضافته من تبويب الإعدادات."
        }
        val prompt = """
المستخدم يريد إضافة هذا الصنف إلى قائمة مكوناته في تطبيق طبخ حلال: «${query.trim().take(120)}»
- أعطِ اسمه العربي الشائع في السوبرماركت في `nameAr` (صحح الإملاء إن لزم).
- `sectionAr`: قسم السوبرماركت المناسب (مثل: المجمدات والجاهزات، الخضار، الفواكه، اللحوم والدواجن، الأسماك، الألبان والأجبان، المخبوزات، البقالة الجافة، المعلبات والصلصات، البهارات، المشروبات، الحلويات).
- `keywords`: من 2 إلى 6 أسماء أو تهجئات أخرى له بالعربية والإنجليزية كما قد تُكتب في الوصفات.
- `isHalal`: false فقط إذا كان الصنف نفسه غير حلال (خنزير ومشتقاته أو مشروب كحولي)، وإلا true.
- `noteAr`: ملاحظة قصيرة جداً إن وُجدت (مثلاً: تأكد من شهادة الحلال)، أو فارغة.
        """.trimIndent()
        val schema = JSONObject().apply {
            put("type", "OBJECT")
            put("properties", JSONObject().apply {
                put("nameAr", JSONObject().put("type", "STRING"))
                put("sectionAr", JSONObject().put("type", "STRING"))
                put("keywords", JSONObject().put("type", "ARRAY").put("items", JSONObject().put("type", "STRING")))
                put("isHalal", JSONObject().put("type", "BOOLEAN"))
                put("noteAr", JSONObject().put("type", "STRING"))
            })
            put("required", JSONArray(listOf("nameAr", "sectionAr", "keywords", "isHalal")))
        }
        val payload = JSONObject().apply {
            put("contents", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", prompt)))
            }))
            put("generationConfig", JSONObject().apply {
                put("responseMimeType", "application/json")
                put("responseSchema", schema)
                put("maxOutputTokens", 1024)
            })
        }
        val root = requestJson(apiKey.trim(), model, payload)
        val keywords = root.optJSONArray("keywords")?.let { k -> (0 until k.length()).map { k.optString(it).trim() } }
            .orEmpty().filter { it.isNotBlank() }
        val name = root.optString("nameAr").trim().ifBlank { query.trim() }
        GroceryLookup(
            nameAr = name,
            sectionAr = root.optString("sectionAr").trim(),
            keywords = keywords,
            isHalal = root.optBoolean("isHalal", true) && !HalalSanitizer.isExplicitlyNonHalal(name),
            noteAr = root.optString("noteAr").trim()
        )
    }

    private fun chefSchema(): JSONObject {
        val recipeProps = JSONObject()
        recipePropertiesMap().filterKeys { it != "spokenTranscript" && it != "onScreenText" }
            .forEach { (k, v) -> recipeProps.put(k, v) }
        return JSONObject().apply {
            put("type", "OBJECT")
            put("properties", JSONObject().apply {
                put("reply", JSONObject().put("type", "STRING"))
                put("recipes", JSONObject().apply {
                    put("type", "ARRAY")
                    put("items", JSONObject().apply {
                        put("type", "OBJECT")
                        put("properties", recipeProps)
                        put("required", JSONArray(listOf("titleAr", "difficultyScore", "prepTimeMinutes", "cookTimeMinutes", "ingredients", "steps")))
                        put("propertyOrdering", JSONArray(RECIPE_PROPERTY_ORDER.filter { it != "spokenTranscript" && it != "onScreenText" }))
                    })
                })
                put("cart", JSONObject().apply {
                    put("type", "ARRAY")
                    put("items", JSONObject().apply {
                        put("type", "OBJECT")
                        put("properties", JSONObject().apply {
                            put("sectionAr", JSONObject().put("type", "STRING"))
                            put("items", JSONObject().apply {
                                put("type", "ARRAY")
                                put("items", JSONObject().apply {
                                    put("type", "OBJECT")
                                    put("properties", JSONObject().apply {
                                        put("nameAr", JSONObject().put("type", "STRING"))
                                        put("quantity", JSONObject().put("type", "NUMBER"))
                                        put("unit", JSONObject().put("type", "STRING"))
                                    })
                                    put("required", JSONArray(listOf("nameAr", "quantity", "unit")))
                                })
                            })
                        })
                        put("required", JSONArray(listOf("sectionAr", "items")))
                    })
                })
            })
            put("required", JSONArray(listOf("reply")))
            put("propertyOrdering", JSONArray(listOf("reply", "recipes", "cart")))
        }
    }

    private suspend fun executeWithFallback(apiKey: String, primaryModel: String, payload: JSONObject): String {
        val tried = mutableSetOf<String>()
        var lastError: GeminiApiException? = null
        var emptyAnswers = 0

        suspend fun attempt(model: String): String? {
            if (!tried.add(model)) return null
            return try {
                executeGeminiCall(apiKey, model, payload).also { lastWorkingModel = model }
            } catch (e: GeminiEmptyResponseException) {
                // An empty answer is often a one-off; one other model gets a try, not all of them.
                if (!e.worthRetrying || emptyAnswers++ >= 1) throw e
                lastError = e
                null
            } catch (e: GeminiApiException) {
                if (!e.canTryAnotherModel) throw e
                lastError = e
                null
            }
        }

        val preferred = buildList {
            add(primaryModel.ifBlank { AppSettings.DEFAULT_GEMINI_MODEL })
            lastWorkingModel?.let { add(it) }
            addAll(AppSettings.FALLBACK_GEMINI_MODELS)
        }
        for (model in preferred) attempt(model)?.let { return it }

        for (model in discoverAvailableModels(apiKey).take(3)) attempt(model)?.let { return it }

        throw lastError ?: GeminiApiException("لا يتوفر أي نموذج Gemini لهذا المفتاح حالياً.", 404, false)
    }

    /** Lists Flash models that support generateContent for this key, lightest and newest first. */
    private suspend fun discoverAvailableModels(apiKey: String): List<String> = try {
        val request = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models?pageSize=200")
            .header("x-goog-api-key", apiKey)
            .get()
            .build()
        client.newCall(request).await().use { response ->
            if (!response.isSuccessful) return emptyList()
            val models = JSONObject(response.body?.string().orEmpty()).optJSONArray("models") ?: JSONArray()
            (0 until models.length())
                .mapNotNull { models.optJSONObject(it) }
                .filter { m ->
                    val methods = m.optJSONArray("supportedGenerationMethods")
                    methods != null && (0 until methods.length()).any { methods.optString(it) == "generateContent" }
                }
                .map { it.optString("name").removePrefix("models/") }
                .filter { name ->
                    name.startsWith("gemini-") && "flash" in name &&
                        UNSUITABLE_MODEL_MARKERS.none { it in name }
                }
                .sortedWith(
                    compareByDescending<String> { "lite" in it }
                        .thenByDescending { modelVersion(it) }
                        .thenBy { "preview" in it || "exp" in it }
                )
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyList()
    }

    private fun modelVersion(name: String): Double =
        Regex("gemini-(\\d+(?:\\.\\d+)?)").find(name)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0

    private suspend fun executeGeminiCall(apiKey: String, model: String, payload: JSONObject): String {
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
        val body = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder()
            .url(url)
            .header("x-goog-api-key", apiKey)
            .post(body)
            .build()

        client.newCall(request).await().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val msg = try {
                    JSONObject(rawBody).optJSONObject("error")?.optString("message").orEmpty()
                } catch (_: Exception) {
                    rawBody
                }
                val isTransient = response.code in setOf(429, 500, 503, 504)
                val modelUnavailable = response.code == 404 ||
                    MODEL_UNAVAILABLE_HINTS.any { msg.contains(it, ignoreCase = true) }
                val friendly = when (response.code) {
                    404 -> "النموذج ($model) غير متاح: $msg"
                    400 -> "طلب غير صالح للنموذج ($model): $msg"
                    401, 403 -> "مفتاح Gemini API غير صالح أو غير مفعل. تحقق من المفتاح في الإعدادات."
                    429 -> "تم تجاوز حد الطلبات المؤقت على Gemini API (429). حاول مجدداً بعد لحظات."
                    else -> "خطأ من خادم Gemini (${response.code}): $msg"
                }
                throw GeminiApiException(friendly, response.code, isTransient, modelUnavailable)
            }

            val root = try {
                JSONObject(rawBody)
            } catch (_: Exception) {
                throw GeminiEmptyResponseException("MALFORMED")
            }
            val candidates = root.optJSONArray("candidates")
            if (candidates == null || candidates.length() == 0) {
                // The whole request was refused (promptFeedback.blockReason) or nothing came back.
                val blocked = root.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
                throw GeminiEmptyResponseException(blocked.ifBlank { "NO_CANDIDATES" })
            }
            val candidate = candidates.getJSONObject(0)
            val content = candidate.optJSONObject("content")
            val parts = content?.optJSONArray("parts")
            val text = buildString {
                if (parts != null) {
                    for (i in 0 until parts.length()) {
                        append(parts.getJSONObject(i).optString("text", ""))
                    }
                }
            }
            if (text.isBlank()) {
                throw GeminiEmptyResponseException(candidate.optString("finishReason").ifBlank { "EMPTY" })
            }
            return text
        }
    }

    /** A section title from the model, translated when it came back in English. */
    private fun cleanSection(raw: String): String {
        val t = raw.trim().trim(':', '-', '•', '*').trim()
        if (t.isBlank()) return ""
        return CaptionParser.translateSection(t).take(40)
    }

    private fun parseRecipeJson(
        json: JSONObject,
        defaultPlatform: String,
        sourceUrl: String,
        sourcePostId: String,
        sourceText: String
    ): ExtractedRecipeResult {
        val titleAr = json.optString("titleAr").ifBlank { "وصفة مستخرجة" }.trim()
        val summaryAr = json.optString("summaryAr").trim()
        val sourceLanguage = json.optString("sourceLanguage").ifBlank { "غير محدد" }
        val difficultyScore = json.optInt("difficultyScore", 3).coerceIn(1, 10)
        val difficultyLabelAr = when {
            difficultyScore <= 2 -> "سهل جداً"
            difficultyScore <= 4 -> "سهل"
            difficultyScore <= 7 -> "متوسط"
            else -> "صعب"
        }
        val prepMinutes = json.optInt("prepTimeMinutes", 10).coerceAtLeast(0)
        val cookMinutes = json.optInt("cookTimeMinutes", 15).coerceAtLeast(0)
        val totalMinutes = maxOf(1, prepMinutes + cookMinutes)
        val servings = json.optInt("servings", 2).coerceAtLeast(1)
        val extractedVisualText = buildVerificationText(json)

        // What the source really contains: spoken words, on-screen text and post/caption text.
        // A non-Halal item is only reported (and substituted) if it is found here.
        val evidence = listOf(
            sourceText,
            json.optString("spokenTranscript", ""),
            json.optString("onScreenText", ""),
            json.optString("extractedVisualText", "")
        ).filter { it.isNotBlank() }.joinToString("\n")
        val canVerify = evidence.isNotBlank()
        fun isInSource(item: String) = !canVerify || HalalSanitizer.isGroundedIn(item, evidence)

        val ingArray = json.optJSONArray("ingredients") ?: JSONArray()
        val stepsArray = json.optJSONArray("steps") ?: JSONArray()
        // Used to pick a fitting replacement, e.g. sparkling water for beer batter.
        val dishContext = buildString {
            append(titleAr).append(' ').append(summaryAr).append(' ')
            for (i in 0 until stepsArray.length()) append(stepsArray.optString(i)).append(' ')
            for (i in 0 until ingArray.length()) {
                append(ingArray.optJSONObject(i)?.optString("nameAr").orEmpty()).append(' ')
            }
        }

        val substitutionsList = mutableListOf<HalalSubstitutionRecord>()
        val subsArray = json.optJSONArray("halalSubstitutions") ?: JSONArray()
        for (i in 0 until subsArray.length()) {
            val s = subsArray.optJSONObject(i) ?: continue
            val orig = s.optString("originalItem").trim()
            val repl = s.optString("halalReplacement").trim()
            val reason = s.optString("reasonAr").trim()
            // Drop substitutions for items that never appeared in the source.
            if (orig.isNotBlank() && repl.isNotBlank() && isInSource(orig)) {
                substitutionsList.add(HalalSubstitutionRecord(orig, repl, reason))
            }
        }

        // Ingredients go through HalalSanitizer as well, in case the model missed a substitution.
        var anyEstimated = json.optBoolean("hasEstimatedQuantities", false)
        val ingredients = mutableListOf<RecipeIngredientEntity>()
        for (i in 0 until ingArray.length()) {
            val obj = ingArray.optJSONObject(i) ?: continue
            val rawName = obj.optString("nameAr").trim()
            if (rawName.isBlank()) continue
            val nonHalalName = HalalSanitizer.isExplicitlyNonHalal(rawName)
            // A non-Halal ingredient the source never mentioned was invented: leave it out.
            if (nonHalalName && !isInSource(rawName)) continue
            // A note such as "بديل عن البيرة" is only kept if the source had beer.
            val rawNote = obj.optString("halalNote", "").trim().let { note ->
                if (note.isNotBlank() && HalalSanitizer.isExplicitlyNonHalal(note) && !isInSource(note)) "" else note
            }
            val sanitized = HalalSanitizer.sanitizeIngredient(rawName, rawNote, dishContext)
            if (sanitized.substitution != null) {
                substitutionsList.add(sanitized.substitution)
            }
            val qty = obj.optDouble("quantity", 1.0).let { if (it.isNaN() || it <= 0.0) 1.0 else it }
            val unit = IngredientNormalizer.normalizeUnit(obj.optString("unit", "حبة"))
            val isEst = obj.optBoolean("isEstimated", false)
            if (isEst) anyEstimated = true

            ingredients.add(
                RecipeIngredientEntity(
                    recipeId = 0L,
                    nameAr = sanitized.nameAr,
                    normalizedKey = sanitized.normalizedKey,
                    quantity = qty,
                    unit = unit,
                    isEstimated = isEst,
                    halalNote = sanitized.halalNote,
                    sortOrder = i,
                    section = cleanSection(obj.optString("section", ""))
                )
            )
        }

        // Steps are sanitized the same way so they never mention a replaced ingredient;
        // the change is only reported when the item was really in the source.
        val cleanSteps = mutableListOf<String>()
        for (i in 0 until stepsArray.length()) {
            val stepRaw = stepsArray.optString(i).trim()
            if (stepRaw.isBlank()) continue
            val (sanitizedStep, stepSubs) = HalalSanitizer.sanitizeStepText(stepRaw, dishContext)
            substitutionsList.addAll(stepSubs.filter { isInSource(it.originalItem) })
            cleanSteps.add(sanitizedStep)
        }

        // Safety net: an ingredient a step clearly uses but the list forgot is added as estimated,
        // so the list never collapses to a few items. The quality check on the recipe page shows it.
        val forgotten = RecipeQualityCheck.check(
            ingredients.map { RecipeQualityCheck.Ingredient(it.nameAr, it.isEstimated) },
            cleanSteps
        ).missingFromList
        for (name in forgotten) {
            if (HalalSanitizer.isExplicitlyNonHalal(name)) continue
            val (qty, unit) = defaultAmountFor(name)
            ingredients.add(
                RecipeIngredientEntity(
                    recipeId = 0L,
                    nameAr = name,
                    normalizedKey = IngredientNormalizer.normalizeKey(name),
                    quantity = qty,
                    unit = unit,
                    isEstimated = true,
                    sortOrder = ingredients.size
                )
            )
            anyEstimated = true
        }

        val deduplicatedSubs = substitutionsList.distinctBy {
            "${it.originalItem.lowercase()}|${it.halalReplacement}"
        }
        val hasHalalSubs = deduplicatedSubs.isNotEmpty()
        val halalSummary = if (hasHalalSubs) {
            deduplicatedSubs.joinToString(" • ") {
                "تم استبدال (${it.originalItem}) بـ (${it.halalReplacement})"
            }
        } else ""

        val subsJsonArray = JSONArray().apply {
            deduplicatedSubs.forEach { rec ->
                put(JSONObject().apply {
                    put("originalItem", rec.originalItem)
                    put("halalReplacement", rec.halalReplacement)
                    put("reasonAr", rec.reasonAr)
                })
            }
        }
        val stepsJsonArray = JSONArray().apply {
            cleanSteps.forEach { put(it) }
        }

        val recipe = RecipeEntity(
            titleAr = titleAr,
            summaryAr = summaryAr,
            sourcePlatform = json.optString("sourcePlatform").ifBlank { defaultPlatform },
            sourceUrl = sourceUrl,
            sourcePostId = sourcePostId,
            sourceLanguage = sourceLanguage,
            difficultyScore = difficultyScore,
            difficultyLabelAr = difficultyLabelAr,
            prepTimeMinutes = prepMinutes,
            cookTimeMinutes = cookMinutes,
            totalTimeMinutes = totalMinutes,
            servings = servings,
            hasEstimatedQuantities = anyEstimated,
            hasHalalSubstitutions = hasHalalSubs,
            halalSubstitutionSummaryAr = halalSummary,
            stepsJson = stepsJsonArray.toString(),
            substitutionsJson = subsJsonArray.toString(),
            extractedVisualText = extractedVisualText,
            dishNameEn = json.optString("dishNameEn").trim().take(80)
        )

        return ExtractedRecipeResult(recipe = recipe, ingredients = ingredients)
    }

    /** Calls the model and reads its JSON answer, asking once more if the first one is garbled. */
    private suspend fun requestJson(apiKey: String, model: String, payload: JSONObject): JSONObject =
        parseJsonOrNull(executeWithFallback(apiKey, model, payload))
            ?: parseJsonOrNull(executeWithFallback(apiKey, model, payload))
            ?: throw GeminiEmptyResponseException("MALFORMED")

    private fun parseJsonOrNull(text: String): JSONObject? = try {
        JSONObject(cleanJsonWrapper(text))
    } catch (_: Exception) {
        null
    }

    private fun cleanJsonWrapper(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.startsWith("```")) {
            trimmed.removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
        } else trimmed
    }

    private fun buildSystemPrompt(): String = """
أنت مساعد مطبخ دقيق يستخرج الوصفة كما وردت في المصدر بالضبط، ثم يكتبها بعربية طبيعية واضحة.

مصادر المعلومات المسموح بها فقط:
- الكلام المنطوق في الفيديو أو المقطع الصوتي.
- النص الظاهر على الشاشة أو الصور (عناوين، ترجمات مطبوعة، ملصقات، قوائم مكونات).
- نص المنشور أو وصف الرابط أو ترجمته المرفقة.

خطوات العمل:
1. إن وُجد صوت: استمع إلى الصوت كاملاً وانسخ كل ما يُقال عن الوصفة بلغته الأصلية في `spokenTranscript`. إن لم يكن هناك كلام فاتركه فارغاً.
2. انسخ كل نص ظاهر على الشاشة أو في الصور في `onScreenText`.
3. استخرج المكونات والمقادير والخطوات من هذه المصادر فقط، وترجمها إلى العربية.

قواعد صارمة:
- لا تُضف أي مكون لم يُذكر في الصوت ولم يظهر على الشاشة أو في النص. لا تُكمل الوصفة من معرفتك العامة ولا تقترح مكونات "شائعة" لهذا الطبق.
- إذا ظهر مكون بوضوح في الفيديو دون ذكر اسمه أو مقداره، اكتبه مع `isEstimated = true`، ولا تخمّن مكونات لم تظهر.
- إذا لم يُذكر المقدار، ضع تقديراً معقولاً للمكون المذكور فقط مع `isEstimated = true` و`hasEstimatedQuantities = true`.
- رتّب الخطوات كما تحدث في المصدر.

الاكتمال (مهم جداً):
- شاهد الفيديو كاملاً من أوله إلى آخره، ولا تكتفِ بأوله أو بالعنوان. كل مكون يُضاف أو يُرش أو يُسكب أو يظهر في يد الطاهي أو على اللوح أو في الوعاء هو مكون في الوصفة.
- لا تختصر الطبق في مكونين أو ثلاثة. اذكر كل مكون مستقل في كل مرحلة يمرّ بها الطبق، ومنها:
  • التتبيلة أو النقع (بهارات، ثوم، لبن، ليمون، زيت).
  • الحشوة (جبن، خضار، لحم، أعشاب).
  • التغليف أو التغطيس على مراحل: طحين ثم بيض ثم بقسماط/بانكو، وزيت القلي.
  • الصلصة: زبدة، ثوم أو بصل، قشطة/كريمة، حليب، جبن (بارميزان، موزاريلا، شيدر…)، مرق، بهارات وأعشاب.
  • النشويات أو الأطباق الجانبية: معكرونة، أرز، خبز، بطاطس، وماء سلقها إن ذُكر ملحه.
  • التزيين: بقدونس، جبن مبشور، سمسم، رشة فلفل.
- كل مكون يُكتب مرة واحدة فقط: إذا استُخدم في أكثر من مرحلة (مثل الزيت للقلي وللصلصة، أو الملح في التتبيلة والتغطية) فاكتبه سطراً واحداً بمجموع المقدار، ولا تضف للاسم المرحلة أو الغرض أو الحرارة (لا "للقلي" ولا "للتغطية" ولا "للدجاج" ولا "ساخن").
- لا تكرر الأنواع المتقاربة كسطور منفصلة: أنواع الشطة والفلفل الحار المطحون سطر واحد، والبابريكا العادية والمدخنة سطر واحد، وزيت القلي والزيت النباتي سطر واحد، والطحين والدقيق سطر واحد.
- لا تضف بهارات أو مكونات لم تظهر ولم تُذكر في المصدر لمجرد أنها شائعة.
- المكون الذي يظهر بوضوح دون أن يُسمّى أو دون مقدار يبقى في القائمة مع `isEstimated = true`؛ لا تحذفه بسبب غياب المقدار.
- قبل الإجابة راجع بنفسك: كل مكون تذكره خطوة موجود في `ingredients`، وكل مكون في `ingredients` مستخدم في خطوة.

الخطوات (مفصلة ومتسلسلة):
- اكتب خطوة لكل إجراء رئيسي بترتيب حدوثه، ولا تدمج المراحل في 3 أو 4 أسطر عامة. الوصفة متعددة المراحل تحتاج عادةً 6 إلى 15 خطوة.
- غطِّ كل مرحلة ظهرت: التحضير والتقطيع، التتبيل، الحشو، التغليف بالترتيب، القلي أو الخبز أو الطبخ، تحضير الصلصة خطوة بخطوة (تذويب الزبدة، تشويح الثوم، إضافة الكريمة ثم الجبن ثم البهارات)، سلق المعكرونة أو تجهيز الطبق الجانبي، الدمج، ثم التقديم والتزيين.
- اذكر في الخطوة ما يظهر أو يُقال من درجة الحرارة أو قوة النار أو المدة بالأرقام (مثل "على نار متوسطة 5 دقائق") وعلامة النضج المرئية (حتى يصبح ذهبياً، حتى تتكثف الصلصة)، ولا تخترع مدة لم تُذكر ولم تظهر.
- كل خطوة جملة أو جملتان واضحتان تبدأ بفعل أمر.
- إذا لم يحتوِ المصدر على وصفة طبخ، اكتب ذلك في `summaryAr` ولا تخترع وصفة.

قواعد الحلال:
- أولاً استخرج المكونات كما وردت في الصوت أو النص الظاهر أو نص المنشور، ثم طبّق الحلال عليها فقط.
- إذا ذُكر فعلاً في المصدر مكون غير حلال (لحم خنزير أو مشتقاته مثل البيكون والهام وشحم الخنزير، أو كحول مثل الميرين والساكي ونبيذ الطبخ والبيرة والمشروبات الكحولية، أو جيلاتين غير معروف المصدر)، استبدله ببديل حلال بسيط ومناسب للطبق، في المكونات وفي الخطوات معاً.
- البيرة: في خليط القلي أو العجين استبدلها بـ "مياه غازية"، وفي اليخنات والصلصات والتتبيلات استبدلها بـ "مرقة دجاج أو لحم حلال".
- سجّل في `halalSubstitutions` فقط المواد التي ذُكرت فعلاً في `spokenTranscript` أو `onScreenText` أو نص المنشور، واكتب `originalItem` كما ورد في المصدر.
- إذا لم يحتوِ المصدر على أي مكون غير حلال فاترك `halalSubstitutions` فارغة واترك `halalNote` فارغاً لكل المكونات.
- لا تفترض وجود بيرة أو نبيذ أو خنزير لأن الطبق يُحضَّر بها عادةً في مطبخ ما. لا تُضف بدائل ولا ملاحظات حلال لمواد غير موجودة أصلاً في المصدر.

اسم الطبق:
- `dishNameEn`: الاسم الإنجليزي المعروف للطبق كما يُكتب عنوان مقالته في ويكيبيديا (مثل Kabsa أو Shakshouka أو Chicken curry). اتركه فارغاً إن لم يكن طبقاً معروفاً.

التقييم والوحدات:
- `difficultyScore` من 1 إلى 10 (1-2 سهل جداً، 3-4 سهل، 5-7 متوسط، 8-10 صعب).
- استخدم الوحدات: جم، كجم، مل، لتر، كوب، ملعقة كبيرة، ملعقة صغيرة، حبة، فص، رشة، علبة، حزمة.
    """.trimIndent()

    /** What was heard and read, shown to the user so they can check the extraction. */
    private fun buildVerificationText(json: JSONObject): String {
        val spoken = json.optString("spokenTranscript", "").trim()
        val onScreen = json.optString("onScreenText", "").trim()
            .ifBlank { json.optString("extractedVisualText", "").trim() }
        return buildString {
            if (spoken.isNotBlank()) {
                append("الكلام المنطوق في الفيديو:\n").append(spoken)
            }
            if (onScreen.isNotBlank()) {
                if (isNotEmpty()) append("\n\n")
                append("النص الظاهر على الشاشة:\n").append(onScreen)
            }
        }
    }

    private fun recipePropertiesMap(): Map<String, JSONObject> = mapOf(
        "titleAr" to JSONObject().put("type", "STRING"),
        "dishNameEn" to JSONObject().put("type", "STRING"),
        "summaryAr" to JSONObject().put("type", "STRING"),
        "sourceLanguage" to JSONObject().put("type", "STRING"),
        "sourcePlatform" to JSONObject().put("type", "STRING"),
        "difficultyScore" to JSONObject().put("type", "INTEGER"),
        "prepTimeMinutes" to JSONObject().put("type", "INTEGER"),
        "cookTimeMinutes" to JSONObject().put("type", "INTEGER"),
        "servings" to JSONObject().put("type", "INTEGER"),
        "hasEstimatedQuantities" to JSONObject().put("type", "BOOLEAN"),
        "spokenTranscript" to JSONObject().put("type", "STRING"),
        "onScreenText" to JSONObject().put("type", "STRING"),
        "halalSubstitutions" to JSONObject().apply {
            put("type", "ARRAY")
            put("items", JSONObject().apply {
                put("type", "OBJECT")
                put("properties", JSONObject().apply {
                    put("originalItem", JSONObject().put("type", "STRING"))
                    put("halalReplacement", JSONObject().put("type", "STRING"))
                    put("reasonAr", JSONObject().put("type", "STRING"))
                })
                put("required", JSONArray(listOf("originalItem", "halalReplacement", "reasonAr")))
            })
        },
        "ingredients" to JSONObject().apply {
            put("type", "ARRAY")
            put("description", "كل مكون مستقل ظهر أو ذُكر في أي مرحلة: التتبيلة، الحشوة، التغليف، زيت القلي، الصلصة، الطبق الجانبي، التزيين")
            put("items", JSONObject().apply {
                put("type", "OBJECT")
                put("properties", JSONObject().apply {
                    put("nameAr", JSONObject().put("type", "STRING"))
                    put("quantity", JSONObject().put("type", "NUMBER"))
                    put("unit", JSONObject().put("type", "STRING"))
                    put("isEstimated", JSONObject().put("type", "BOOLEAN"))
                    put("halalNote", JSONObject().put("type", "STRING"))
                    put("section", JSONObject().apply {
                        put("type", "STRING")
                        put("description", "عنوان قسم المكون بالعربية إذا قسّم المصدر المكونات (مثل: الدجاج، الصلصة، بهارات الصلصة)، وإلا فارغ")
                    })
                })
                put("required", JSONArray(listOf("nameAr", "quantity", "unit", "isEstimated")))
            })
        },
        "steps" to JSONObject().apply {
            put("type", "ARRAY")
            put("description", "خطوات مفصلة بترتيب الفيديو تغطي كل مرحلة: التحضير، الحشو، التغليف، الطبخ، الصلصة، الدمج، التقديم")
            put("items", JSONObject().put("type", "STRING"))
        }
    )

    private fun singleRecipeSchema(): JSONObject {
        val props = JSONObject()
        recipePropertiesMap().forEach { (k, v) -> props.put(k, v) }
        return JSONObject().apply {
            put("type", "OBJECT")
            put("properties", props)
            put("required", JSONArray(listOf("spokenTranscript", "onScreenText", "titleAr", "difficultyScore", "prepTimeMinutes", "cookTimeMinutes", "ingredients", "steps")))
            // Transcribe first, so the recipe fields are written from what was heard and read.
            put("propertyOrdering", JSONArray(RECIPE_PROPERTY_ORDER))
        }
    }

    private fun suggestionsSchema(): JSONObject {
        val itemProps = JSONObject()
        recipePropertiesMap().forEach { (k, v) -> itemProps.put(k, v) }
        return JSONObject().apply {
            put("type", "OBJECT")
            put("properties", JSONObject().apply {
                put("items", JSONObject().apply {
                    put("type", "ARRAY")
                    put("items", JSONObject().apply {
                        put("type", "OBJECT")
                        put("properties", itemProps)
                        put("required", JSONArray(listOf("titleAr", "difficultyScore", "prepTimeMinutes", "cookTimeMinutes", "ingredients", "steps")))
                        put("propertyOrdering", JSONArray(RECIPE_PROPERTY_ORDER))
                    })
                })
            })
            put("required", JSONArray(listOf("items")))
        }
    }

    private fun batchRecipesSchema(): JSONObject {
        val itemProps = JSONObject().apply {
            put("postId", JSONObject().put("type", "STRING"))
            put("isRecipe", JSONObject().put("type", "BOOLEAN"))
            recipePropertiesMap().forEach { (k, v) -> put(k, v) }
        }
        return JSONObject().apply {
            put("type", "OBJECT")
            put("properties", JSONObject().apply {
                put("items", JSONObject().apply {
                    put("type", "ARRAY")
                    put("items", JSONObject().apply {
                        put("type", "OBJECT")
                        put("properties", itemProps)
                        put("required", JSONArray(listOf("postId", "isRecipe", "titleAr", "difficultyScore", "ingredients", "steps")))
                        put("propertyOrdering", JSONArray(listOf("postId", "isRecipe") + RECIPE_PROPERTY_ORDER))
                    })
                })
            })
            put("required", JSONArray(listOf("items")))
        }
    }
}

/** A message in the chef chat, as sent back to the model for context. */
data class ChefTurn(val fromUser: Boolean, val text: String)

data class CartItem(val nameAr: String, val quantity: Double, val unit: String)

data class CartSection(val sectionAr: String, val items: List<CartItem>)

data class ChefReply(
    val reply: String,
    val recipes: List<ExtractedRecipeResult>,
    val cart: List<CartSection>
)

data class GroceryLookup(
    val nameAr: String,
    val sectionAr: String,
    val keywords: List<String>,
    val isHalal: Boolean,
    val noteAr: String
)

data class CompletedIngredient(
    val nameAr: String,
    val quantity: Double,
    val unit: String,
    val isEstimated: Boolean,
    val isAdded: Boolean,
    val halalNote: String,
    val section: String = ""
)

/** The result of "تحسين وتكميل الوصفة": steps carry whether they were added or reworded. */
data class CompletedRecipe(
    val ingredients: List<CompletedIngredient>,
    val steps: List<Pair<String, Boolean>>,
    val changesAr: String
)

/** Nothing in the source could be read, even after the fallbacks. The message says why, in Arabic. */
class SourceUnreadableException(message: String) : Exception(message)

/** A modest starting amount for an ingredient added from the steps; always marked estimated. */
private fun defaultAmountFor(name: String): Pair<Double, String> {
    val f = RecipeQualityCheck.fold(name)
    return when {
        listOf("ملح", "فلفل", "كمون", "كركم", "بابريكا", "قرفه", "هيل", "زعفران", "بهارات", "كاري", "شطه").any { f.contains(it) } -> 1.0 to "رشة"
        listOf("زيت", "زبده", "سمن", "خل", "صويا", "عسل", "معجون", "صلصه").any { f.contains(it) } -> 2.0 to "ملعقة كبيرة"
        listOf("حليب", "كريمه", "قشطه", "مرق", "لبن", "زبادي").any { f.contains(it) } -> 1.0 to "كوب"
        listOf("طحين", "دقيق", "ارز", "بقسماط", "بانكو", "سكر", "برغل", "شوفان", "جبن", "معكرونه").any { f.contains(it) } -> 1.0 to "كوب"
        listOf("بقدونس", "كزبره", "نعناع", "شبت").any { f.contains(it) } -> 1.0 to "حزمة"
        listOf("ثوم").any { f.contains(it) } -> 2.0 to "فص"
        else -> 1.0 to "حبة"
    }
}

private const val YOUTUBE_UNREADABLE =
    "لم يتمكن Gemini من مشاهدة فيديو YouTube هذا (قد يكون خاصاً أو مقيّد العمر أو غير متاح في منطقتك)، " +
        "ولم تكفِ الترجمة ووصف الفيديو لاستخراج الوصفة. اختر الفيديو من جهازك، أو أرفق لقطات شاشة، " +
        "أو الصق نص الوصفة أو نص الفيديو."

/**
 * Gemini answered without any text. [reason] is its finishReason or blockReason, which says
 * whether a retry can help (a one-off or a cut-off answer) or not (blocked content).
 */
class GeminiEmptyResponseException(val reason: String) : GeminiApiException(
    describeEmpty(reason), 200, isTransient = false
) {
    val worthRetrying: Boolean get() = reason !in BLOCKED_REASONS

    /** The source itself couldn't be used: blocked, protected, or unreadable. */
    val isSourceProblem: Boolean get() = reason in BLOCKED_REASONS || reason == "OTHER" || reason == "NO_CANDIDATES"

    companion object {
        private val BLOCKED_REASONS = setOf("SAFETY", "PROHIBITED_CONTENT", "BLOCKLIST", "SPII", "RECITATION", "IMAGE_SAFETY")

        fun describeEmpty(reason: String): String = when (reason) {
            "SAFETY", "PROHIBITED_CONTENT", "BLOCKLIST", "SPII", "IMAGE_SAFETY" ->
                "رفض Gemini قراءة هذا المحتوى لأسباب تتعلق بسياسة الأمان."
            "RECITATION" ->
                "امتنع Gemini عن نسخ هذا المحتوى لأنه محمي بحقوق النشر."
            "MAX_TOKENS" ->
                "انقطع رد Gemini قبل أن تكتمل الوصفة."
            "MALFORMED" ->
                "وصل رد غير مفهوم من Gemini."
            else ->
                "لم يتمكن Gemini من قراءة أي وصفة من هذا المحتوى."
        } + " جرّب مرة أخرى، أو أرفق الفيديو أو لقطات شاشة، أو الصق نص الوصفة."
    }
}

open class GeminiApiException(
    message: String,
    val statusCode: Int,
    val isTransient: Boolean,
    val isModelUnavailable: Boolean = false
) : Exception(message) {
    /** Busy or retired models are worth retrying elsewhere; a bad key or bad request is not. */
    val canTryAnotherModel: Boolean get() = isTransient || isModelUnavailable
}

private val RECIPE_PROPERTY_ORDER = listOf(
    "spokenTranscript", "onScreenText", "sourceLanguage", "sourcePlatform", "titleAr", "dishNameEn", "summaryAr",
    "ingredients", "steps", "halalSubstitutions", "hasEstimatedQuantities", "difficultyScore",
    "prepTimeMinutes", "cookTimeMinutes", "servings"
)

private val MODEL_UNAVAILABLE_HINTS = listOf(
    "no longer available", "is not found", "not supported for generateContent", "deprecated", "retired"
)

private val UNSUITABLE_MODEL_MARKERS = listOf("image", "tts", "audio", "live", "embedding", "thinking", "robotics")
