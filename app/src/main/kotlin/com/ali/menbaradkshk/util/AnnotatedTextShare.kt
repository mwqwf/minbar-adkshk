package com.ali.menbaradkshk.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.TransactionTooLargeException
import androidx.core.content.FileProvider
import com.ali.menbaradkshk.data.Lesson
import com.ali.menbaradkshk.data.LessonTranscript
import java.io.File
import java.nio.charset.StandardCharsets

/** تأكيد النسخ في التطبيق: من أندرويد 13 يعرض النظام شريطاً فلا نكرّره. */
const val ANNOTATED_TEXT_COPY_CONFIRMATION = "تم النسخ"

/** حدّ آمن لنصّ يُمرَّر في Intent عبر Binder تفادياً لـTransactionTooLarge. */
const val ANNOTATED_TEXT_INLINE_SHARE_MAX_BYTES = 200_000

/** أقصى عدد لصور صفحات الكتاب في مشاركة واحدة. */
const val MAX_EXPLAINED_PAGE_IMAGES = 8

private const val trimNote = "\n\n… اقتُطع النص لحدود المشاركة."
private const val annotatedChooserTitle = "مشاركة النص المشروح"
private const val lessonChooserTitle = "مشاركة الدرس"
private val utf8 = StandardCharsets.UTF_8

fun hasShareableAnnotatedText(transcript: LessonTranscript): Boolean =
    transcript.text.isNotBlank()

/** يمكن مشاركة الصفحة المشروحة إن وُجد متن أو صورة صفحة من الكتاب. */
fun hasShareableExplainedPage(transcript: LessonTranscript): Boolean =
    transcript.text.isNotBlank() || transcript.imageUrls.isNotEmpty()

fun shouldConfirmAnnotatedTextCopy(sdk: Int = Build.VERSION.SDK_INT): Boolean =
    sdk < Build.VERSION_CODES.TIRAMISU

/**
 * نصّ مشاركة الدرس مع الصفحة التي يشرحها: المتن حرفياً بلا تطبيع، ثم المصدر
 * إن وُجد، ثم عنوان الدرس والمتحدّث، ثم رابط الدرس وتذييل التطبيق.
 */
fun lessonWithExplainedPagePayload(
    lesson: Lesson,
    transcript: LessonTranscript? = null,
    categoryName: String? = null,
    subcategoryName: String? = null,
    startAtSeconds: Long? = null,
    momentLabel: String? = null,
): String = buildString {
    val body = transcript?.text?.takeIf { it.isNotBlank() }
    if (body != null) {
        append(body)
        append("\n\n——\n")
    }
    transcript?.bookTitle?.takeIf { it.isNotBlank() }?.let {
        append(it)
        append('\n')
    }
    transcript?.sourceRef?.takeIf { it.isNotBlank() }?.let {
        append(it)
        append('\n')
    }
    append(lesson.displayTitle)
    val speaker = lesson.speaker.trim()
    if (speaker.isNotEmpty() && speaker != lesson.displayTitle) {
        append('\n')
        append(speaker)
    }
    subcategoryName?.takeIf { it.isNotBlank() }?.let {
        append('\n')
        append("القسم: $it")
    }
    categoryName?.takeIf { it.isNotBlank() }?.let {
        append('\n')
        append("($it)")
    }
    append('\n')
    append(lessonShareLink(lesson, startAtSeconds))
    momentLabel?.takeIf { it.isNotBlank() }?.let {
        append('\n')
        append(it)
    }
    append('\n')
    append(lessonShareFooter)
}

/** نسخ/مشاركة المتن فقط: يُرجع null إن كان النص فارغاً. */
fun annotatedTextSharePayload(lesson: Lesson, transcript: LessonTranscript): String? {
    if (transcript.text.isBlank()) return null
    return lessonWithExplainedPagePayload(lesson, transcript)
}

fun shouldShareAnnotatedTextAsFile(
    payload: String,
    maxBytes: Int = ANNOTATED_TEXT_INLINE_SHARE_MAX_BYTES,
): Boolean = payload.toByteArray(utf8).size > maxBytes

internal fun sanitizeShareFileName(raw: String, fallback: String): String =
    raw.replace(Regex("[\\\\/:*?\"<>|\\r\\n\\t]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(80)
        .ifBlank { fallback }

internal fun annotatedTextShareFileName(lesson: Lesson): String =
    "${sanitizeShareFileName(lesson.displayTitle, "النص المشروح")}.txt"

sealed class AnnotatedTextSharePlan {
    abstract val subject: String

    data class InlineText(val text: String, override val subject: String) : AnnotatedTextSharePlan()
    data class TextFile(
        val text: String,
        val fileName: String,
        override val subject: String,
    ) : AnnotatedTextSharePlan()
}

fun planAnnotatedTextShare(
    payload: String,
    fileName: String,
    subject: String,
    maxBytes: Int = ANNOTATED_TEXT_INLINE_SHARE_MAX_BYTES,
): AnnotatedTextSharePlan {
    val named = if (fileName.endsWith(".txt", ignoreCase = true)) fileName else "$fileName.txt"
    return if (shouldShareAnnotatedTextAsFile(payload, maxBytes)) {
        AnnotatedTextSharePlan.TextFile(text = payload, fileName = named, subject = subject)
    } else {
        AnnotatedTextSharePlan.InlineText(text = payload, subject = subject)
    }
}

data class ShareableFile(val file: File, val mime: String)

data class LessonPageSharePlan(
    val text: String,
    val subject: String,
    val files: List<ShareableFile>,
    val sendMultiple: Boolean,
    val mime: String,
)

/**
 * خطة مشاركة الدرس مع صفحة الكتاب والصوت إن وُجدت، بلا تطبيع للنص.
 * الصور أولاً (الصفحة المشروحة) ثم الملف الصوتي.
 */
fun planLessonWithPageShare(
    text: String,
    subject: String,
    pageImages: List<ShareableFile>,
    audio: ShareableFile? = null,
    maxTextBytes: Int = ANNOTATED_TEXT_INLINE_SHARE_MAX_BYTES,
): LessonPageSharePlan {
    val pages = pageImages.take(MAX_EXPLAINED_PAGE_IMAGES)
    val files = buildList {
        addAll(pages)
        if (audio != null) add(audio)
    }
    val inlineText = if (shouldShareAnnotatedTextAsFile(text, maxTextBytes)) {
        trimAnnotatedTextForShare(text, maxTextBytes)
    } else {
        text
    }
    val mime = when {
        files.isEmpty() -> "text/plain"
        files.size == 1 -> files.first().mime
        files.all { it.mime == files.first().mime } -> files.first().mime
        else -> "*/*"
    }
    return LessonPageSharePlan(
        text = inlineText,
        subject = subject,
        files = files,
        sendMultiple = files.size > 1,
        mime = mime,
    )
}

/**
 * يقطع عند حدود بايتات UTF-8 دون شطر حرف، ويتراجع إلى فاصل إن وُجد،
 * ثم يُثبت علامة القطع. لا تطبيع.
 */
fun trimAnnotatedTextForShare(
    payload: String,
    maxBytes: Int = ANNOTATED_TEXT_INLINE_SHARE_MAX_BYTES,
): String {
    val noteBytes = trimNote.toByteArray(utf8).size
    val budget = (maxBytes - noteBytes).coerceAtLeast(0)
    val bytes = payload.toByteArray(utf8)
    if (bytes.size <= maxBytes) return payload
    var end = budget.coerceAtMost(bytes.size)
    while (end > 0 && (bytes[end - 1].toInt() and 0xC0) == 0x80) end--
    var kept = String(bytes, 0, end, utf8)
    val cut = kept.lastIndexOfAny(charArrayOf('\n', ' ', '،', '؛', '.', '؟'))
    if (cut >= kept.length / 2) kept = kept.substring(0, cut)
    return kept + trimNote
}

fun copyAnnotatedText(
    context: Context,
    text: String,
    confirm: (String) -> Unit,
): Boolean {
    if (text.isBlank()) return false
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        ?: return false
    return runCatching {
        manager.setPrimaryClip(ClipData.newPlainText("النص المشروح", text))
    }.onSuccess {
        if (shouldConfirmAnnotatedTextCopy()) confirm(ANNOTATED_TEXT_COPY_CONFIRMATION)
    }.onFailure {
        confirm("تعذّر النسخ.")
    }.isSuccess
}

internal fun stageExplainedPageImage(shareDir: File, source: File, baseName: String): ShareableFile? {
    if (!source.isFile || source.length() <= 0L) return null
    val type = identifySharedTranscriptImage(source) ?: return null
    shareDir.mkdirs()
    val target = File(shareDir, "${sanitizeShareFileName(baseName, "صفحة الكتاب")}.${type.extension}")
    source.inputStream().use { input ->
        target.outputStream().use { output -> input.copyTo(output) }
    }
    return target.takeIf { it.length() > 0L }?.let { ShareableFile(it, type.mime) }
}

internal fun shareCacheDir(context: Context): File = File(context.cacheDir, "share").apply {
    mkdirs()
    val cutoff = System.currentTimeMillis() - 10 * 60_000L
    listFiles()?.forEach { if (it.lastModified() < cutoff) it.delete() }
}

fun startAnnotatedTextShare(
    context: Context,
    lesson: Lesson,
    transcript: LessonTranscript,
    pageImages: List<File> = emptyList(),
    chooserTitle: String = annotatedChooserTitle,
) {
    val payload = lessonWithExplainedPagePayload(lesson, transcript)
    if (payload.isBlank()) return
    val subject = lesson.displayTitle
    val staged = pageImages.mapIndexedNotNull { index, file ->
        stageExplainedPageImage(
            shareCacheDir(context),
            file,
            "${lesson.displayTitle} — صفحة ${index + 1}",
        )
    }
    val plan = planLessonWithPageShare(payload, subject, staged)
    launchShare(context, plan, chooserTitle, payload)
}

internal fun startLessonWithPageShare(
    context: Context,
    plan: LessonPageSharePlan,
    originalText: String,
) {
    launchShare(context, plan, lessonChooserTitle, originalText)
}

private fun launchShare(
    context: Context,
    plan: LessonPageSharePlan,
    chooserTitle: String,
    originalText: String,
) {
    fun launch(intent: Intent) {
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }
    val first = runCatching { buildLessonPageShareIntent(context, plan) }
        .getOrElse {
            buildLessonPageShareIntent(
                context,
                planLessonWithPageShare(trimAnnotatedTextForShare(originalText), plan.subject, emptyList()),
            )
        }
    runCatching { launch(first) }
        .recoverCatching { error ->
            if (!isTransactionTooLarge(error)) throw error
            val fallback = buildLessonPageShareIntent(
                context,
                plan.copy(files = emptyList(), sendMultiple = false, mime = "text/plain", text = trimAnnotatedTextForShare(originalText)),
            )
            launch(fallback)
        }
}

internal fun buildLessonPageShareIntent(context: Context, plan: LessonPageSharePlan): Intent {
    var text = plan.text
    val attachments = plan.files.toMutableList()
    if (shouldShareAnnotatedTextAsFile(text) && plan.files.none { it.mime == "text/plain" && it.file.extension == "txt" }) {
        writeShareTextFile(context, text, annotatedTextShareFileNameFromSubject(plan.subject))
            ?.let { attachments += ShareableFile(it, "text/plain") }
        text = plan.subject
    }
    val uris = attachments.mapNotNull { fileProviderUri(context, it.file) }
    val intent = Intent().putExtra(Intent.EXTRA_SUBJECT, plan.subject)
    if (uris.isEmpty()) {
        return intent.setAction(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, text)
    }
    if (uris.size == 1) {
        val uri = uris.first()
        return intent.setAction(Intent.ACTION_SEND)
            .setType(attachments.first().mime)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_TEXT, text)
            .grantShareUris(listOf(uri), attachments.first().file.name)
    }
    return intent.setAction(Intent.ACTION_SEND_MULTIPLE)
        .setType(plan.mime)
        .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        .putExtra(Intent.EXTRA_TEXT, text)
        .grantShareUris(uris, plan.subject)
}

private fun annotatedTextShareFileNameFromSubject(subject: String): String =
    "${sanitizeShareFileName(subject, "النص المشروح")}.txt"

private fun Intent.grantShareUris(uris: List<Uri>, label: String): Intent {
    if (uris.isEmpty()) return this
    val clip = ClipData.newRawUri(label, uris.first())
    uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
    clipData = clip
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return this
}

private fun fileProviderUri(context: Context, file: File): Uri? = runCatching {
    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}.getOrNull()

private fun writeShareTextFile(context: Context, text: String, fileName: String): File? = runCatching {
    val target = File(shareCacheDir(context), fileName)
    target.writeText(text, utf8)
    target.takeIf { it.length() > 0L }
}.getOrNull()

internal fun buildShareIntent(context: Context, plan: AnnotatedTextSharePlan): Intent {
    val intent = Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, plan.subject)
    return when (plan) {
        is AnnotatedTextSharePlan.InlineText -> intent.putExtra(Intent.EXTRA_TEXT, plan.text)
        is AnnotatedTextSharePlan.TextFile -> {
            val file = writeShareTextFile(context, plan.text, plan.fileName)
                ?: return intent.putExtra(Intent.EXTRA_TEXT, trimAnnotatedTextForShare(plan.text))
            val uri = fileProviderUri(context, file)
                ?: return intent.putExtra(Intent.EXTRA_TEXT, trimAnnotatedTextForShare(plan.text))
            intent.apply {
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri(plan.fileName, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }
}

internal fun isTransactionTooLarge(error: Throwable): Boolean {
    var current: Throwable? = error
    while (current != null) {
        if (current is TransactionTooLargeException) return true
        current = current.cause
    }
    return false
}
