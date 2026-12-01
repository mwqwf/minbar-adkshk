package com.ali.menbaradkshk.util

import com.ali.menbaradkshk.data.Lesson
import com.ali.menbaradkshk.data.LessonTranscript
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AnnotatedTextShareTest {
    private val tashkeelText = "إِنَّمَا الأَعْمَالُ بالنِّيَّاتِ، وَإِنَّمَا لِكُلِّ امْرِئٍ مَا نَوَىٰ."

    private fun lesson(
        title: String = "شرح الأربعين النووية — الحديث الأول",
        speaker: String = "الشيخ محمد بن صالح العثيمين",
        id: String = "lesson-42",
    ) = Lesson(
        id = id,
        title = title,
        categoryId = "c",
        subcategoryId = "s",
        audioUrl = "https://example.test/audio.ogg",
        createdAtMs = 1L,
        speaker = speaker,
    )

    private fun transcript(
        text: String = tashkeelText,
        bookTitle: String = "الأربعون النووية",
        sourceRef: String = "الحديث الأول، ص. ١٢",
    ) = LessonTranscript(
        lessonId = "lesson-42",
        text = text,
        bookTitle = bookTitle,
        sourceRef = sourceRef,
        imageUrls = emptyList(),
        contributorName = "مساهم",
    )

    @Test
    fun emptyOrBlankTextIsNotShareableAndYieldsNoPayload() {
        assertFalse(hasShareableAnnotatedText(transcript(text = "")))
        assertFalse(hasShareableAnnotatedText(transcript(text = "   \n\t  ")))
        assertNull(annotatedTextSharePayload(lesson(), transcript(text = "")))
        assertNull(annotatedTextSharePayload(lesson(), transcript(text = " \n ")))
    }

    @Test
    fun shareableWhenTextPresentEvenIfSourcesEmpty() {
        val t = transcript(bookTitle = "", sourceRef = "")
        assertTrue(hasShareableAnnotatedText(t))
        val payload = annotatedTextSharePayload(lesson(), t)!!
        assertTrue(payload.contains(tashkeelText))
        assertTrue(payload.contains("منبر ادكصهك"))
    }

    @Test
    fun payloadPreservesDiacriticsAndDoesNotNormalize() {
        val payload = annotatedTextSharePayload(lesson(), transcript())!!
        assertEquals(tashkeelText, payload.substring(0, tashkeelText.length))
        val normalized = normalizeArabic(tashkeelText)
        assertFalse(normalized == tashkeelText)
        assertFalse(payload.startsWith(normalized))
        assertTrue(payload.contains("وَإِنَّمَا"))
        assertTrue(payload.contains("نَوَىٰ"))
    }

    @Test
    fun payloadKeepsSourceLessonSpeakerAndAppAttribution() {
        val payload = annotatedTextSharePayload(lesson(), transcript())!!
        assertTrue(payload.startsWith(tashkeelText))
        val footer = payload.substring(tashkeelText.length)
        assertTrue(footer.contains("الأربعون النووية"))
        assertTrue(footer.contains("الحديث الأول، ص. ١٢"))
        assertTrue(footer.contains("شرح الأربعين النووية — الحديث الأول"))
        assertTrue(footer.contains("الشيخ محمد بن صالح العثيمين"))
        assertTrue(footer.contains("منبر ادكصهك"))
        assertTrue(footer.contains("https://minbar-adkassahk.vercel.app/lesson/lesson-42"))
        // النسبة للمساهم اعتمادٌ لا مصدر المتن، فلا تُفرَض في التذييل.
        assertFalse(footer.contains("مساهم"))
    }

    @Test
    fun speakerIsNotRepeatedWhenItIsTheDisplayTitle() {
        val lesson = lesson(title = "", speaker = "الشيخ عبد الرحمن")
        val payload = annotatedTextSharePayload(lesson, transcript(bookTitle = "", sourceRef = ""))!!
        assertEquals(1, Regex("الشيخ عبد الرحمن").findAll(payload).count())
    }

    @Test
    fun longTextIsOfferedAsFileNotInline() {
        val longText = "بِسْمِ ".repeat(80)
        val payload = annotatedTextSharePayload(lesson(), transcript(text = longText))!!
        assertTrue(shouldShareAnnotatedTextAsFile(payload, maxBytes = 64))
        assertFalse(shouldShareAnnotatedTextAsFile(payload, maxBytes = payload.toByteArray(Charsets.UTF_8).size + 1))
        val plan = planAnnotatedTextShare(payload, fileName = "شرح الأربعين", subject = "عنوان", maxBytes = 64)
        assertTrue(plan is AnnotatedTextSharePlan.TextFile)
        assertEquals(payload, (plan as AnnotatedTextSharePlan.TextFile).text)
        assertTrue(plan.fileName.endsWith(".txt"))
        assertEquals("شرح الأربعين.txt", plan.fileName)
        assertEquals("عنوان", plan.subject)
    }

    @Test
    fun trimFallbackKeepsPrefixAndExactRemainingCodepoints() {
        val prefix = "الْحَمْدُ لِلَّهِ رَبِّ الْعَالَمِينَ\nالثانية"
        val payload = annotatedTextSharePayload(lesson(), transcript(text = prefix + " " + "ى".repeat(200)))!!
        val trimmed = trimAnnotatedTextForShare(payload, maxBytes = 180)
        assertTrue(trimmed.contains("الْحَمْدُ لِلَّهِ"))
        assertTrue(trimmed.contains("اقتُطع النص لحدود المشاركة"))
        val kept = trimmed.substringBefore("…")
        assertTrue(payload.startsWith(kept.trimEnd()))
        assertTrue(trimmed.toByteArray(Charsets.UTF_8).size <= 180)
        assertTrue(kept.length < payload.length)
    }

    @Test
    fun copyConfirmationDependsOnSdk() {
        assertEquals("تم النسخ", ANNOTATED_TEXT_COPY_CONFIRMATION)
        assertTrue(shouldConfirmAnnotatedTextCopy(32))
        assertFalse(shouldConfirmAnnotatedTextCopy(33))
        assertFalse(shouldConfirmAnnotatedTextCopy(34))
    }

    @Test
    fun lessonPayloadWithoutTranscriptMatchesLessonShareTextWhenSpeakerEmpty() {
        val lesson = lesson(speaker = "")
        assertEquals(
            lessonShareText(lesson, "متن", "الطهارة", 15L, "من الدقيقة 0:15"),
            lessonWithExplainedPagePayload(
                lesson,
                transcript = null,
                categoryName = "متن",
                subcategoryName = "الطهارة",
                startAtSeconds = 15L,
                momentLabel = "من الدقيقة 0:15",
            ),
        )
    }

    @Test
    fun lessonPayloadIncludesExactPageSourceWithLessonAndStoreLink() {
        val payload = lessonWithExplainedPagePayload(
            lesson(),
            transcript(),
            categoryName = "الحديث",
            subcategoryName = "الأربعون النووية",
        )
        assertTrue(payload.startsWith(tashkeelText))
        assertEquals(tashkeelText, payload.substring(0, tashkeelText.length))
        assertTrue(payload.contains("الأربعون النووية"))
        assertTrue(payload.contains("الحديث الأول، ص. ١٢"))
        assertTrue(payload.contains("القسم: الأربعون النووية"))
        assertTrue(payload.contains("(الحديث)"))
        assertTrue(payload.contains("https://play.google.com/store/apps/details?id=com.ali.menbaradkshk"))
    }

    @Test
    fun imagesOnlyPageIsShareableWithoutCopyableText() {
        val imagesOnly = transcript(text = "", bookTitle = "الموطأ", sourceRef = "ص. ٤٠")
            .copy(imageUrls = listOf("https://example.test/page1.jpg"))
        assertFalse(hasShareableAnnotatedText(imagesOnly))
        assertTrue(hasShareableExplainedPage(imagesOnly))
        assertNull(annotatedTextSharePayload(lesson(), imagesOnly))
        val payload = lessonWithExplainedPagePayload(lesson(), imagesOnly)
        assertFalse(payload.startsWith("——") || payload.contains(tashkeelText))
        assertTrue(payload.contains("الموطأ"))
        assertTrue(payload.contains("ص. ٤٠"))
        assertTrue(payload.contains(lesson().displayTitle))
    }

    @Test
    fun pageSharePlanSendsSingleImageInlineAndMultipleWithAudio() {
        val jpeg = ShareableFile(File("p1.jpg"), "image/jpeg")
        val jpeg2 = ShareableFile(File("p2.jpg"), "image/jpeg")
        val audio = ShareableFile(File("lesson.ogg"), "audio/ogg")
        val one = planLessonWithPageShare("نص", "عنوان", listOf(jpeg))
        assertFalse(one.sendMultiple)
        assertEquals("image/jpeg", one.mime)
        assertEquals(listOf(jpeg), one.files)
        val many = planLessonWithPageShare("نص", "عنوان", listOf(jpeg, jpeg2), audio)
        assertTrue(many.sendMultiple)
        assertEquals("*/*", many.mime)
        assertEquals(listOf(jpeg, jpeg2, audio), many.files)
        val nine = List(9) { ShareableFile(File("p$it.jpg"), "image/jpeg") }
        val capped = planLessonWithPageShare("نص", "عنوان", nine)
        assertEquals(MAX_EXPLAINED_PAGE_IMAGES, capped.files.size)
    }

    @Test
    fun stageExplainedPageImagePreservesJpegBytesAndExtension() {
        val dir = File.createTempFile("share", "dir").apply {
            delete()
            mkdirs()
        }
        try {
            val source = File(dir, "raw.img")
            source.writeBytes(minimalJpeg())
            val staged = stageExplainedPageImage(File(dir, "out"), source, "شرح الأربعين — صفحة 1")!!
            assertTrue(staged.file.name.endsWith(".jpg"))
            assertEquals("image/jpeg", staged.mime)
            assertEquals(source.readBytes().toList(), staged.file.readBytes().toList())
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun minimalJpeg(): ByteArray {
        val bytes = ByteArray(16)
        bytes[0] = 0xff.toByte()
        bytes[1] = 0xd8.toByte()
        bytes[2] = 0xff.toByte()
        bytes[14] = 0xff.toByte()
        bytes[15] = 0xd9.toByte()
        return bytes
    }
}
