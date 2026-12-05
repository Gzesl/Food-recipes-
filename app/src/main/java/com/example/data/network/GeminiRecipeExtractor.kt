package com.example.data.network

import com.example.data.local.HalalSubstitutionRecord
import com.example.data.local.RecipeEntity
import com.example.data.local.RecipeIngredientEntity
import com.example.data.media.MediaAttachment
import com.example.data.preferences.AppSettings
import com.example.domain.HalalSanitizer
import com.example.domain.IngredientNormalizer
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
        sourcePostId: String = ""
    ): ExtractedRecipeResult = withContext(Dispatchers.IO) {
        require(apiKey.isNotBlank()) {
            "لم يتم ضبط مفتاح Gemini API. يرجى إضافته من تبويب الإعدادات."
        }

        val combinedText = buildString {
            if (linkContext != null) appendLine(linkContext.toPromptSummary())
            if (rawText.isNotBlank()) appendLine("النص أو الرابط المدخل:\n$rawText")
            if (mediaAttachments.any { it.mimeType.startsWith("video/") }) {
                appendLine("ملاحظة: الفيديو مرفق كاملاً. استمع إلى الكلام المنطوق واقرأ كل نص يظهر على الشاشة بأي لغة، واستخرج المكونات والخطوات بدقة.")
            } else if (mediaAttachments.isNotEmpty()) {
                appendLine("ملاحظة: مرفق ${mediaAttachments.size} صور/إطارات من الفيديو. اقرأ كل نص مكتوب على الشاشة بأي لغة (OCR) واستخرج المكونات والخطوات بدقة.")
            }
        }.trim()

        val systemInstruction = buildSystemPrompt()
        val userPrompt = """
حلّل المحتوى التالي (فيديو/صور/رابط/نص بأي لغة كانت: يابانية، كورية، إنجليزية، عربية، تركية، إلخ) واستخرج وصفة طبخ عربية متكاملة ومضبوطة المقادير وفق القواعد الحلال الصارمة:

$combinedText
        """.trimIndent()

        val youtubeUrl = linkContext?.url?.takeIf { linkContext.platform == "YouTube" }

        fun buildParts(includeYoutube: Boolean) = JSONArray().apply {
            if (includeYoutube && youtubeUrl != null) {
                // Gemini can watch public YouTube videos directly (audio + on-screen text).
                put(JSONObject().put("file_data", JSONObject().put("file_uri", youtubeUrl)))
            }
            put(JSONObject().put("text", userPrompt))
            mediaAttachments.take(10).forEach { att ->
                put(JSONObject().apply {
                    put("inline_data", JSONObject().apply {
                        put("mime_type", att.mimeType)
                        put("data", att.base64Data)
                    })
                })
            }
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
                put("maxOutputTokens", 4096)
                put("temperature", 0.2)
            })
        }

        val jsonText = if (youtubeUrl != null) {
            try {
                executeWithFallback(apiKey.trim(), model, buildPayload(includeYoutube = true))
            } catch (e: GeminiApiException) {
                // Private, age-restricted or unsupported videos: retry with page metadata only.
                if (e.statusCode == 400) {
                    executeWithFallback(apiKey.trim(), model, buildPayload(includeYoutube = false))
                } else {
                    throw e
                }
            }
        } else {
            executeWithFallback(apiKey.trim(), model, buildPayload(includeYoutube = false))
        }
        val json = JSONObject(cleanJsonWrapper(jsonText))

        val platform = linkContext?.platform
            ?: if (mediaAttachments.isNotEmpty()) "فيديو/صورة" else "يدوي"
        val sourceUrl = linkContext?.url ?: ""

        return@withContext parseRecipeJson(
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
        val enrichedPostsText = buildString {
            posts.forEachIndexed { idx, post ->
                appendLine("=== منشور رقم ${idx + 1} | postId=${post.postId} ===")
                if (post.date.isNotBlank()) appendLine("التاريخ: ${post.date}")
                if (post.rawText.isNotBlank()) appendLine("النص: ${post.rawText.take(1500)}")
                if (post.mediaHint.isNotBlank()) appendLine("مرفق وسائط: ${post.mediaHint}")
                post.urls.take(2).forEach { url ->
                    val ctx = try {
                        linkFetcher?.fetchContext(url, includeThumbnail = false)
                    } catch (_: Exception) {
                        null
                    }
                    if (ctx != null && (ctx.title.isNotBlank() || ctx.description.isNotBlank() || ctx.captionsText.isNotBlank())) {
                        appendLine(ctx.toPromptSummary().take(1200))
                    } else {
                        appendLine("رابط: $url")
                    }
                }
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
                put("maxOutputTokens", 8192)
                put("temperature", 0.2)
            })
        }

        val jsonText = executeWithFallback(apiKey.trim(), model, payload)
        val root = JSONObject(cleanJsonWrapper(jsonText))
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
     * Tries [primaryModel] first, then the known fallbacks, and finally any Flash model the
     * API key can still use (from ListModels) when the others are retired or unavailable.
     */
    private fun executeWithFallback(apiKey: String, primaryModel: String, payload: JSONObject): String {
        val tried = mutableSetOf<String>()
        var lastError: GeminiApiException? = null

        fun attempt(model: String): String? {
            if (!tried.add(model)) return null
            return try {
                executeGeminiCall(apiKey, model, payload).also { lastWorkingModel = model }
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
    private fun discoverAvailableModels(apiKey: String): List<String> = try {
        val request = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models?pageSize=200")
            .header("x-goog-api-key", apiKey)
            .get()
            .build()
        client.newCall(request).execute().use { response ->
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
    } catch (_: Exception) {
        emptyList()
    }

    private fun modelVersion(name: String): Double =
        Regex("gemini-(\\d+(?:\\.\\d+)?)").find(name)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0

    private fun executeGeminiCall(apiKey: String, model: String, payload: JSONObject): String {
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
        val body = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder()
            .url(url)
            .header("x-goog-api-key", apiKey)
            .post(body)
            .build()

        client.newCall(request).execute().use { response ->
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

            val root = JSONObject(rawBody)
            val candidates = root.optJSONArray("candidates")
                ?: throw GeminiApiException("لم يرجع Gemini أي نتائج.", 200, false)
            if (candidates.length() == 0) {
                throw GeminiApiException("لم يرجع Gemini أي مرشح للوصفة.", 200, false)
            }
            val content = candidates.getJSONObject(0).optJSONObject("content")
            val parts = content?.optJSONArray("parts")
            val text = buildString {
                if (parts != null) {
                    for (i in 0 until parts.length()) {
                        append(parts.getJSONObject(i).optString("text", ""))
                    }
                }
            }
            if (text.isBlank()) {
                throw GeminiApiException("استجابة Gemini فارغة.", 200, false)
            }
            return text
        }
    }

    private fun parseRecipeJson(
        json: JSONObject,
        defaultPlatform: String,
        sourceUrl: String,
        sourcePostId: String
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
        val extractedVisualText = json.optString("extractedVisualText", "").trim()

        val substitutionsList = mutableListOf<HalalSubstitutionRecord>()
        val subsArray = json.optJSONArray("halalSubstitutions") ?: JSONArray()
        for (i in 0 until subsArray.length()) {
            val s = subsArray.optJSONObject(i) ?: continue
            val orig = s.optString("originalItem").trim()
            val repl = s.optString("halalReplacement").trim()
            val reason = s.optString("reasonAr").trim()
            if (orig.isNotBlank() && repl.isNotBlank()) {
                substitutionsList.add(HalalSubstitutionRecord(orig, repl, reason))
            }
        }

        // Ingredients go through HalalSanitizer as well, in case the model missed a substitution.
        var anyEstimated = json.optBoolean("hasEstimatedQuantities", false)
        val ingredients = mutableListOf<RecipeIngredientEntity>()
        val ingArray = json.optJSONArray("ingredients") ?: JSONArray()
        for (i in 0 until ingArray.length()) {
            val obj = ingArray.optJSONObject(i) ?: continue
            val rawName = obj.optString("nameAr").trim()
            if (rawName.isBlank()) continue
            val rawNote = obj.optString("halalNote", "").trim()
            val sanitized = HalalSanitizer.sanitizeIngredient(rawName, rawNote)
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
                    sortOrder = i
                )
            )
        }

        // Steps are sanitized the same way so they never mention a replaced ingredient.
        val cleanSteps = mutableListOf<String>()
        val stepsArray = json.optJSONArray("steps") ?: JSONArray()
        for (i in 0 until stepsArray.length()) {
            val stepRaw = stepsArray.optString(i).trim()
            if (stepRaw.isBlank()) continue
            val (sanitizedStep, stepSubs) = HalalSanitizer.sanitizeStepText(stepRaw)
            substitutionsList.addAll(stepSubs)
            cleanSteps.add(sanitizedStep)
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
            extractedVisualText = extractedVisualText
        )

        return ExtractedRecipeResult(recipe = recipe, ingredients = ingredients)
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
أنت طاهٍ خبير ومترجم طعام دقيق ومتخصص في المطبخ الحلال.
مهمتك:
1. قراءة كل النصوص الموجودة داخل الصور أو إطارات الفيديو المرفقة (النص الظاهر على الشاشة / OCR / الترجمات المطبوعة) بالإضافة إلى وصف المنشور أو الترجمة أو الرابط، مهما كانت اللغة الأصلية (يابانية، كورية، صينية، إنجليزية، فرنسية، تركية، إسبانية، عربية، إلخ).
2. إخراج الوصفة بالكامل باللغة العربية الفصحى الواضحة والطبيعية المناسبة للمطبخ العربي.
3. الالتزام الصارم بقواعد الحلال:
   - اكتشف فوراً أي مكون محرّم أو غير حلال في أي لغة مثل: لحم الخنزير (pork, 豚肉, 돼지고기)، البيكون أو البانشيتا أو البروشوتو أو الهام، شحم الخنزير (lard)، الجيلاتين غير الحلال، الميرين (mirin / みりん / 맛술)، الساكي (sake / 清酒 / 料理酒)، نبيذ الطبخ أو النبيذ الأحمر/الأبيض أو شاوشينغ، البيرة، الروم، البراندي، أو أي كحول أو مسكر.
   - استبدلها تلقائياً في قائمة المكونات وفي خطوات التحضير معاً بأفضل بديل حلال مناسب لطعم الطبق (مثل: بيكون بقري/ديك رومي حلال، سمن أو زيت نباتي، بديل ميرين خالٍ من الكحول من عصير عنب أبيض وخل أرز، مرق حلال مع قطرة خل أو ليمون بدلاً من الساكي/النبيذ، ماء غازي بدلاً من البيرة، جيلاتين بقري حلال أو أجار أجار).
   - سجّل كل عملية استبدال بوضوح في مصفوفة `halalSubstitutions` وأضف `halalNote` على المكون المستبدل.
4. إذا كان الفيديو صامتاً أو كانت التفاصيل شحيحة، استخدم السياق المرئي المتاح وحدد مقادير تقريبية معقولة مع تفعيل `isEstimated = true` و`hasEstimatedQuantities = true` ليراجعها المستخدم.
5. قيّم درجة الصعوبة من 1 إلى 10 (`difficultyScore`):
   - 1-2: سهل جداً
   - 3-4: سهل
   - 5-7: متوسط
   - 8-10: صعب
6. وحّد الوحدات العربية قدر الإمكان: جم، كجم، مل، لتر، كوب، ملعقة كبيرة، ملعقة صغيرة، حبة، فص، رشة، علبة، حزمة.
    """.trimIndent()

    private fun recipePropertiesMap(): Map<String, JSONObject> = mapOf(
        "titleAr" to JSONObject().put("type", "STRING"),
        "summaryAr" to JSONObject().put("type", "STRING"),
        "sourceLanguage" to JSONObject().put("type", "STRING"),
        "sourcePlatform" to JSONObject().put("type", "STRING"),
        "difficultyScore" to JSONObject().put("type", "INTEGER"),
        "prepTimeMinutes" to JSONObject().put("type", "INTEGER"),
        "cookTimeMinutes" to JSONObject().put("type", "INTEGER"),
        "servings" to JSONObject().put("type", "INTEGER"),
        "hasEstimatedQuantities" to JSONObject().put("type", "BOOLEAN"),
        "extractedVisualText" to JSONObject().put("type", "STRING"),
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
            put("items", JSONObject().apply {
                put("type", "OBJECT")
                put("properties", JSONObject().apply {
                    put("nameAr", JSONObject().put("type", "STRING"))
                    put("quantity", JSONObject().put("type", "NUMBER"))
                    put("unit", JSONObject().put("type", "STRING"))
                    put("isEstimated", JSONObject().put("type", "BOOLEAN"))
                    put("halalNote", JSONObject().put("type", "STRING"))
                })
                put("required", JSONArray(listOf("nameAr", "quantity", "unit", "isEstimated")))
            })
        },
        "steps" to JSONObject().apply {
            put("type", "ARRAY")
            put("items", JSONObject().put("type", "STRING"))
        }
    )

    private fun singleRecipeSchema(): JSONObject {
        val props = JSONObject()
        recipePropertiesMap().forEach { (k, v) -> props.put(k, v) }
        return JSONObject().apply {
            put("type", "OBJECT")
            put("properties", props)
            put("required", JSONArray(listOf("titleAr", "difficultyScore", "prepTimeMinutes", "cookTimeMinutes", "ingredients", "steps")))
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
                    })
                })
            })
            put("required", JSONArray(listOf("items")))
        }
    }
}

class GeminiApiException(
    message: String,
    val statusCode: Int,
    val isTransient: Boolean,
    val isModelUnavailable: Boolean = false
) : Exception(message) {
    /** Busy or retired models are worth retrying elsewhere; a bad key or bad request is not. */
    val canTryAnotherModel: Boolean get() = isTransient || isModelUnavailable
}

private val MODEL_UNAVAILABLE_HINTS = listOf(
    "no longer available", "is not found", "not supported for generateContent", "deprecated", "retired"
)

private val UNSUITABLE_MODEL_MARKERS = listOf("image", "tts", "audio", "live", "embedding", "thinking", "robotics")
