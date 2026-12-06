package com.ali.ishaqiyin_admin.data

import android.content.Context
import android.net.Uri
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.ali.ishaqiyin_admin.core.MinbarAdminApi

/** صورة معتمدة ضمن النص المشروح (مسار التخزين + رابط العرض العام). */
data class TranscriptImage(val path: String, val url: String)

/** النص المشروح المعتمد لدرس (وثيقة lesson_transcripts/{lessonId}). */
data class LessonTranscript(
    val lessonId: String,
    val text: String,
    val bookTitle: String,
    val sourceRef: String,
    val images: List<TranscriptImage>,
    val contributorName: String,
    val updatedBy: String,
) {
}

object TranscriptsRepository {
    /** صفّ `transcripts` من minbar-api (snake_case) → النموذج. */
    private fun fromRow(row: org.json.JSONObject): LessonTranscript {
        val images = runCatching { org.json.JSONArray(row.optString("images_json", "[]")) }.getOrDefault(org.json.JSONArray())
        return LessonTranscript(
            lessonId = row.optString("lesson_id"),
            text = row.optString("text"),
            bookTitle = row.optString("book_title"),
            sourceRef = row.optString("source_ref"),
            images = (0 until images.length()).mapNotNull { i ->
                val o = images.optJSONObject(i) ?: return@mapNotNull null
                val path = o.optString("path")
                val url = com.ali.ishaqiyin_admin.core.AdminPrivateMedia.url(path) ?: o.optString("url")
                if (url.isEmpty()) null else TranscriptImage(path, url)
            },
            contributorName = row.optString("contributor_name"),
            updatedBy = "",
        )
    }

    const val TRANSCRIPTS = "lesson_transcripts"
    const val MAX_IMAGES = 4

    private const val TRANSCRIPT_TTL_MS = 10 * 60 * 1000L
    private val transcriptCache = ConcurrentHashMap<String, Pair<Long, LessonTranscript?>>()

    /** إبطال كاش درس بعينه بعد الكتابة أو الحذف. */
    fun invalidateTranscript(lessonId: String) {
        if (lessonId.isEmpty()) return
        transcriptCache.remove(lessonId)
    }

    suspend fun fetchTranscript(lessonId: String): LessonTranscript? {
        if (lessonId.isEmpty()) return null
        val now = System.currentTimeMillis()
        transcriptCache[lessonId]?.let { (at, value) ->
            if (now - at < TRANSCRIPT_TTL_MS) return value
        }
        val transcript = try {
            fromRow(MinbarAdminApi.get("/admin/transcripts/$lessonId"))
        } catch (e: MinbarAdminApi.ApiException) {
            if (e.code == 404) null else throw e
        }
        transcriptCache[lessonId] = System.currentTimeMillis() to transcript
        return transcript
    }

    /**
     * رفع صورة صفحة كتاب من الجهاز إلى مجلد النص المعتمد للدرس (يرجع
     * مسار التخزين). تُستدعى قبل [upsert] الذي يتحقق ويولّد الروابط.
     * القراءة والرفع خارج الخيط الرئيسي: صورة صفحة كاملة كانت تُقرأ في
     * الذاكرة والواجهة مجمَّدة، فيصل التجميد حدّ ANR على الصور الكبيرة.
     */
    suspend fun uploadTranscriptImage(
        context: Context,
        lessonId: String,
        uri: Uri,
    ): String = withContext(Dispatchers.IO) {
        val name = "${System.currentTimeMillis()}_page.jpg"
        val path = "$TRANSCRIPTS/$lessonId/$name"
        // الحجم من واصف الملف قبل القراءة: رفض الصورة الضخمة برسالتها بدل
        // انهيار الذاكرة أثناء تحميلها كاملةً لمجرّد قياسها.
        val declared = runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
        }.getOrNull() ?: -1L
        require(declared < 0 || declared <= 10L * 1024 * 1024) { "حجم الصورة يتجاوز 10MB." }
        val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("تعذّرت قراءة الصورة.")
        require(raw.size <= 10 * 1024 * 1024) { "حجم الصورة يتجاوز 10MB." }
        // ضغط صورة الصفحة قبل الرفع (2400px/85 — نمط ChatUploader): النص يبقى
        // مقروءاً تماماً والحجم ينخفض أضعافاً. عند تعذّر الضغط تُرفع كما هي.
        val bytes = com.ali.ishaqiyin_admin.util.ImageCompressor.compressTranscriptImage(raw)
        val contentType = if (bytes !== raw) "image/jpeg" else (context.contentResolver.getType(uri) ?: "image/jpeg")
        val key = "images/$path"
        val temp = java.io.File(context.cacheDir, "tx_${System.currentTimeMillis()}.jpg")
        temp.writeBytes(bytes)
        try {
            MinbarAdminApi.upload("/admin/upload/$key", temp, contentType).getString("key")
        } finally {
            temp.delete()
        }
    }

    /** مسارات الصور المحفوظة الآن للدرس كما في الخادم (بلا كاش) — 404 = لا نصّ. */
    private suspend fun storedImagePaths(lessonId: String): List<String> {
        val row = try {
            MinbarAdminApi.get("/admin/transcripts/$lessonId")
        } catch (e: MinbarAdminApi.ApiException) {
            if (e.code == 404) return emptyList() else throw e
        }
        val images = runCatching { org.json.JSONArray(row.optString("images_json", "[]")) }
            .getOrDefault(org.json.JSONArray())
        return (0 until images.length()).mapNotNull { images.optJSONObject(it)?.optString("path") }
            .filter { it.isNotEmpty() }
    }

    /**
     * يحذف من R2 صور اللوحة التي لم يعد النصّ يشير إليها. الخادم لا يحذف إلا
     * الصفّ، فكانت كلّ صورةٍ أُزيلت أو نصٍّ حُذف تبقى في الدلو بلا مرجع إلى الأبد
     * (والحوار يعد «سيُحذف النص وكل صوره»). صور المساهمين (`user/…`) لا تُمسّ:
     * سجلّ المساهمة يملكها. أفضل-جهد: فشلها لا يُفشل الحفظ.
     */
    private suspend fun deleteOrphanImages(lessonId: String, before: List<String>, kept: List<String>) {
        val prefix = "images/$TRANSCRIPTS/$lessonId/"
        before.filter { it.startsWith(prefix) && it !in kept }.forEach { key ->
            runCatching {
                MinbarAdminApi.delete("/admin/media?key=${java.net.URLEncoder.encode(key, "UTF-8")}")
            }
        }
    }

    /** حفظ النص المشروح مباشرة (إضافة أو تعديلاً) — يكتب عبر الخادم. */
    suspend fun upsert(
        lessonId: String,
        text: String,
        bookTitle: String,
        sourceRef: String,
        imagePaths: List<String>,
    ) {
        // ما كان محفوظاً قبل الكتابة — لحذف ما أُزيل من صوره بعدها.
        val before = runCatching { storedImagePaths(lessonId) }.getOrDefault(emptyList())
        if (imagePaths.any(com.ali.ishaqiyin_admin.core.AdminPrivateMedia::privateKey)) MinbarAdminApi.requirePrivateMedia()
        val images = org.json.JSONArray()
        imagePaths.forEach { key ->
            images.put(org.json.JSONObject().put("path", key).put("url", MinbarAdminApi.mediaUrl(key)))
        }
        MinbarAdminApi.put(
            "/admin/transcripts/$lessonId",
            org.json.JSONObject()
                .put("text", text.trim())
                .put("bookTitle", bookTitle.trim())
                .put("sourceRef", sourceRef.trim())
                .put("imagesJson", images),
        )
        invalidateTranscript(lessonId)
        deleteOrphanImages(lessonId, before, imagePaths)
    }

    /** حذف النص المشروح للدرس نهائياً (الوثيقة + صور مجلدها). */
    suspend fun remove(lessonId: String) {
        val before = runCatching { storedImagePaths(lessonId) }.getOrDefault(emptyList())
        MinbarAdminApi.delete("/admin/transcripts/$lessonId")
        invalidateTranscript(lessonId)
        deleteOrphanImages(lessonId, before, emptyList())
    }
}
