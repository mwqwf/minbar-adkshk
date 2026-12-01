package com.ali.menbaradkshk

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.ali.menbaradkshk.data.LessonTranscript
import com.ali.menbaradkshk.ui.TranscriptTextActions
import com.ali.menbaradkshk.util.hasShareableAnnotatedText
import com.ali.menbaradkshk.util.hasShareableExplainedPage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class TranscriptShareActionsTest {
    @get:Rule val compose = createComposeRule()

    private fun transcript(text: String, images: List<String> = emptyList()) = LessonTranscript(
        lessonId = "l",
        text = text,
        bookTitle = "كتاب",
        sourceRef = "ص. ١",
        imageUrls = images,
        contributorName = "",
    )

    @Test
    fun actionsAreHiddenWhenThereIsNoTextOrPage() {
        val t = transcript("  \n")
        compose.setContent {
            MaterialTheme {
                if (hasShareableExplainedPage(t)) {
                    TranscriptTextActions(
                        showCopy = hasShareableAnnotatedText(t),
                        onCopy = {},
                        onShare = {},
                    )
                }
            }
        }
        compose.onNodeWithContentDescription("نسخ النص المشروح").assertDoesNotExist()
        compose.onNodeWithContentDescription("مشاركة النص المشروح").assertDoesNotExist()
    }

    @Test
    fun shareOnlyIsVisibleWhenThePageImageExistsWithoutText() {
        val t = transcript("", images = listOf("https://example.test/page.jpg"))
        var shared = false
        compose.setContent {
            MaterialTheme {
                if (hasShareableExplainedPage(t)) {
                    TranscriptTextActions(
                        showCopy = hasShareableAnnotatedText(t),
                        onCopy = {},
                        onShare = { shared = true },
                    )
                }
            }
        }
        compose.onNodeWithContentDescription("نسخ النص المشروح").assertDoesNotExist()
        compose.onNodeWithContentDescription("مشاركة النص المشروح").assertIsDisplayed().performClick()
        assertTrue(shared)
    }

    @Test
    fun actionsAreVisibleAndInvokeCopyAndShare() {
        val t = transcript("بِسْمِ اللَّهِ")
        var copied = false
        var shared = false
        compose.setContent {
            MaterialTheme {
                if (hasShareableExplainedPage(t)) {
                    TranscriptTextActions(
                        showCopy = hasShareableAnnotatedText(t),
                        onCopy = { copied = true },
                        onShare = { shared = true },
                    )
                }
            }
        }
        compose.onNodeWithContentDescription("نسخ النص المشروح").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("مشاركة النص المشروح").assertIsDisplayed().performClick()
        assertTrue(copied)
        assertTrue(shared)
    }
}
