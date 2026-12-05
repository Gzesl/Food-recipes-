package com.example.data.importer

import android.content.Context
import android.net.Uri
import android.text.Html
import android.util.JsonReader
import android.util.JsonToken
import androidx.documentfile.provider.DocumentFile
import com.example.data.network.TelegramPostInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.InputStreamReader

data class TelegramParseSummary(
    val fileName: String,
    val totalMessagesScanned: Int,
    val posts: List<TelegramPostInput>,
    val mediaUriMap: Map<String, Uri> = emptyMap()
)

class TelegramExportParser(private val context: Context) {

    private val urlRegex = Regex("https?://[^\\s<>\"'\\)]+")

    suspend fun parseUri(uri: Uri): TelegramParseSummary = withContext(Dispatchers.IO) {
        val docFile = DocumentFile.fromSingleUri(context, uri)
        val fileName = docFile?.name ?: uri.lastPathSegment ?: "telegram_export"
        val lower = fileName.lowercase()

        context.contentResolver.openInputStream(uri)?.use { input ->
            if (lower.endsWith(".json")) {
                return@withContext parseJsonStream(input, fileName)
            } else if (lower.endsWith(".html") || lower.endsWith(".htm")) {
                val html = input.bufferedReader(Charsets.UTF_8).readText()
                return@withContext parseHtmlString(html, fileName)
            } else {
                // Sniff first non-whitespace byte
                val buffered = input.buffered()
                buffered.mark(256)
                val preview = ByteArray(128)
                val read = buffered.read(preview)
                buffered.reset()
                val head = if (read > 0) String(preview, 0, read, Charsets.UTF_8).trimStart() else ""
                return@withContext if (head.startsWith("{") || head.startsWith("[")) {
                    parseJsonStream(buffered, fileName)
                } else {
                    val html = buffered.bufferedReader(Charsets.UTF_8).readText()
                    parseHtmlString(html, fileName)
                }
            }
        } ?: TelegramParseSummary(fileName, 0, emptyList())
    }

    suspend fun parseFolderTree(treeUri: Uri): TelegramParseSummary = withContext(Dispatchers.IO) {
        val root = DocumentFile.fromTreeUri(context, treeUri)
            ?: return@withContext TelegramParseSummary("مجلد تيليجرام", 0, emptyList())

        val allFiles = mutableListOf<DocumentFile>()
        collectFiles(root, allFiles, maxDepth = 3)

        val mediaUriMap = mutableMapOf<String, Uri>()
        allFiles.forEach { file ->
            val name = file.name ?: return@forEach
            if (name.endsWith(".jpg", true) || name.endsWith(".jpeg", true) ||
                name.endsWith(".png", true) || name.endsWith(".mp4", true) ||
                name.endsWith(".mov", true)
            ) {
                mediaUriMap[name] = file.uri
            }
        }

        val jsonFile = allFiles.firstOrNull { it.name.equals("result.json", ignoreCase = true) }
        if (jsonFile != null) {
            val summary = parseUri(jsonFile.uri)
            return@withContext summary.copy(
                fileName = root.name ?: "مجلد تيليجرام",
                mediaUriMap = mediaUriMap
            )
        }

        val htmlFiles = allFiles
            .filter { (it.name ?: "").startsWith("messages", ignoreCase = true) && (it.name ?: "").endsWith(".html", ignoreCase = true) }
            .sortedBy { it.name }

        val mergedPosts = mutableListOf<TelegramPostInput>()
        var totalScanned = 0
        for (htmlFile in htmlFiles) {
            val part = parseUri(htmlFile.uri)
            totalScanned += part.totalMessagesScanned
            mergedPosts.addAll(part.posts)
        }

        TelegramParseSummary(
            fileName = root.name ?: "مجلد تيليجرام",
            totalMessagesScanned = totalScanned,
            posts = mergedPosts.distinctBy { it.postId },
            mediaUriMap = mediaUriMap
        )
    }

    private fun collectFiles(dir: DocumentFile, out: MutableList<DocumentFile>, maxDepth: Int) {
        if (maxDepth < 0) return
        dir.listFiles().forEach { child ->
            if (child.isDirectory) {
                collectFiles(child, out, maxDepth - 1)
            } else if (child.isFile) {
                out.add(child)
            }
        }
    }

    fun parseJsonStream(input: InputStream, fileName: String = "result.json"): TelegramParseSummary {
        val posts = mutableListOf<TelegramPostInput>()
        var totalScanned = 0

        JsonReader(InputStreamReader(input, Charsets.UTF_8)).use { reader ->
            reader.isLenient = true
            if (reader.peek() == JsonToken.BEGIN_OBJECT) {
                reader.beginObject()
                while (reader.hasNext()) {
                    val name = reader.nextName()
                    if (name == "messages" && reader.peek() == JsonToken.BEGIN_ARRAY) {
                        reader.beginArray()
                        while (reader.hasNext()) {
                            totalScanned++
                            readTelegramMessageObject(reader)?.let { posts.add(it) }
                        }
                        reader.endArray()
                    } else {
                        reader.skipValue()
                    }
                }
                reader.endObject()
            } else if (reader.peek() == JsonToken.BEGIN_ARRAY) {
                reader.beginArray()
                while (reader.hasNext()) {
                    totalScanned++
                    readTelegramMessageObject(reader)?.let { posts.add(it) }
                }
                reader.endArray()
            }
        }

        return TelegramParseSummary(fileName, totalScanned, posts)
    }

    private fun readTelegramMessageObject(reader: JsonReader): TelegramPostInput? {
        if (reader.peek() != JsonToken.BEGIN_OBJECT) {
            reader.skipValue()
            return null
        }

        var id = ""
        var type = ""
        var date = ""
        var rawText = ""
        var mediaHint = ""
        val foundUrls = mutableListOf<String>()

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "id" -> id = reader.nextStringSafe()
                "type" -> type = reader.nextStringSafe()
                "date" -> date = reader.nextStringSafe()
                "photo" -> mediaHint = reader.nextStringSafe()
                "file" -> mediaHint = reader.nextStringSafe()
                "text" -> {
                    when (reader.peek()) {
                        JsonToken.STRING -> rawText = reader.nextString()
                        JsonToken.BEGIN_ARRAY -> {
                            val sb = StringBuilder()
                            reader.beginArray()
                            while (reader.hasNext()) {
                                when (reader.peek()) {
                                    JsonToken.STRING -> sb.append(reader.nextString())
                                    JsonToken.BEGIN_OBJECT -> {
                                        var partText = ""
                                        var partHref = ""
                                        reader.beginObject()
                                        while (reader.hasNext()) {
                                            when (reader.nextName()) {
                                                "text" -> partText = reader.nextStringSafe()
                                                "href" -> partHref = reader.nextStringSafe()
                                                else -> reader.skipValue()
                                            }
                                        }
                                        reader.endObject()
                                        sb.append(partText)
                                        if (partHref.startsWith("http")) {
                                            foundUrls.add(partHref)
                                            if (partHref !in partText) sb.append(" ").append(partHref)
                                        }
                                    }
                                    else -> reader.skipValue()
                                }
                            }
                            reader.endArray()
                            rawText = sb.toString()
                        }
                        else -> reader.skipValue()
                    }
                }
                else -> reader.skipValue()
            }
        }
        reader.endObject()

        if (type.isNotBlank() && type != "message") return null

        val extractedUrls = (foundUrls + urlRegex.findAll(rawText).map { it.value }).distinct()
        val hasRecipeSignal = extractedUrls.isNotEmpty() ||
            mediaHint.isNotBlank() ||
            rawText.trim().length >= 25

        if (!hasRecipeSignal) return null

        val safeId = if (id.isNotBlank()) "tg_$id" else "tg_${rawText.hashCode()}"
        return TelegramPostInput(
            postId = safeId,
            date = date,
            rawText = rawText.trim(),
            urls = extractedUrls,
            mediaHint = mediaHint
        )
    }

    fun parseHtmlString(html: String, fileName: String = "messages.html"): TelegramParseSummary {
        val posts = mutableListOf<TelegramPostInput>()
        val messageChunks = html.split(Regex("""<div class="message default[^"]*"\s+id="([^"]+)""""))
        val idMatches = Regex("""<div class="message default[^"]*"\s+id="([^"]+)"""").findAll(html).toList()

        for (idx in idMatches.indices) {
            val msgId = idMatches[idx].groupValues[1]
            val chunk = messageChunks.getOrNull(idx + 1)?.take(8000) ?: continue

            val date = Regex("""class="pull_right date details"\s+title="([^"]+)"""")
                .find(chunk)?.groupValues?.getOrNull(1).orEmpty()

            val textHtml = Regex("""<div class="text">\s*(.*?)\s*</div>""", RegexOption.DOT_MATCHES_ALL)
                .find(chunk)?.groupValues?.getOrNull(1).orEmpty()

            val plainText = Html.fromHtml(textHtml, Html.FROM_HTML_MODE_LEGACY).toString().trim()
            val hrefUrls = Regex("""href="(https?://[^"]+)"""")
                .findAll(chunk)
                .map { it.groupValues[1] }
                .toList()
            val textUrls = urlRegex.findAll(plainText).map { it.value }.toList()
            val urls = (hrefUrls + textUrls).distinct()

            val mediaHint = Regex("""href="([^"]+\.(?:jpg|jpeg|png|mp4|mov))"""", RegexOption.IGNORE_CASE)
                .find(chunk)?.groupValues?.getOrNull(1).orEmpty()

            if (urls.isNotEmpty() || mediaHint.isNotBlank() || plainText.length >= 25) {
                posts.add(
                    TelegramPostInput(
                        postId = "tg_html_$msgId",
                        date = date,
                        rawText = plainText,
                        urls = urls,
                        mediaHint = mediaHint
                    )
                )
            }
        }

        return TelegramParseSummary(fileName, idMatches.size, posts)
    }

    private fun JsonReader.nextStringSafe(): String {
        return when (peek()) {
            JsonToken.STRING -> nextString()
            JsonToken.NUMBER -> nextString()
            JsonToken.BOOLEAN -> nextBoolean().toString()
            else -> {
                skipValue()
                ""
            }
        }
    }
}
