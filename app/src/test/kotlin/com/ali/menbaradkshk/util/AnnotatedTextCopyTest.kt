package com.ali.menbaradkshk.util

import android.content.ClipboardManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.ali.menbaradkshk.data.Lesson
import com.ali.menbaradkshk.data.LessonTranscript
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AnnotatedTextCopyTest {
    private val tashkeelText = "إِنَّمَا الأَعْمَالُ بالنِّيَّاتِ، وَإِنَّمَا لِكُلِّ امْرِئٍ مَا نَوَىٰ."

    private fun payload(): String = annotatedTextSharePayload(
        Lesson(
            id = "lesson-42",
            title = "شرح الأربعين النووية — الحديث الأول",
            categoryId = "c",
            subcategoryId = "s",
            audioUrl = "https://example.test/audio.ogg",
            createdAtMs = 1L,
            speaker = "الشيخ محمد بن صالح العثيمين",
        ),
        LessonTranscript(
            lessonId = "lesson-42",
            text = tashkeelText,
            bookTitle = "الأربعون النووية",
            sourceRef = "الحديث الأول، ص. ١٢",
            imageUrls = emptyList(),
            contributorName = "مساهم",
        ),
    )!!

    @Test
    @Config(sdk = [32])
    fun copyWritesExactTextAndConfirmsBelowAndroid13() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var message: String? = null
        val text = payload()
        val ok = copyAnnotatedText(context, text) { message = it }
        assertTrue(ok)
        val clip = context.getSystemService(ClipboardManager::class.java).primaryClip
        assertEquals(text, clip?.getItemAt(0)?.coerceToText(context).toString())
        assertEquals(ANNOTATED_TEXT_COPY_CONFIRMATION, message)
    }

    @Test
    @Config(sdk = [33])
    fun copyWritesExactTextAndSkipsConfirmationOnAndroid13() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var message: String? = null
        val text = payload()
        val ok = copyAnnotatedText(context, text) { message = it }
        assertTrue(ok)
        val clip = context.getSystemService(ClipboardManager::class.java).primaryClip
        assertEquals(text, clip?.getItemAt(0)?.coerceToText(context).toString())
        assertNull(message)
    }

    @Test
    fun blankCopyDoesNothing() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var message: String? = "untouched"
        assertFalse(copyAnnotatedText(context, "  \n") { message = it })
        assertEquals("untouched", message)
    }
}
