package com.ali.menbaradkshk

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.ali.menbaradkshk.ui.PlayerReadingScaffold
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PlayerTranscriptLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun annotatedTextAppearsAbovePinnedPlaybackControls() {
        compose.setContent {
            MaterialTheme {
                PlayerReadingScaffold(
                    modifier = Modifier.fillMaxSize(),
                    header = { Text("عنوان الدرس") },
                    transcript = { Text("النص المشروح") },
                    controls = { Button(onClick = {}) { Text("تشغيل") } },
                )
            }
        }
        compose.onNodeWithText("النص المشروح").assertIsDisplayed()
        compose.onNodeWithText("تشغيل").assertIsDisplayed()
        val transcript = compose.onNodeWithTag("player_transcript").fetchSemanticsNode()
        val controls = compose.onNodeWithTag("player_controls").fetchSemanticsNode()
        assertTrue(
            "يظهر النص المشروح فوق عناصر التحكّم",
            transcript.positionInRoot.y + transcript.size.height <= controls.positionInRoot.y + 1f,
        )
    }

    @Test
    fun controlsStayVisibleWhenTheAnnotatedTextIsVeryLong() {
        compose.setContent {
            MaterialTheme {
                PlayerReadingScaffold(
                    modifier = Modifier.fillMaxSize(),
                    header = { Text("عنوان الدرس") },
                    transcript = {
                        repeat(80) { Text("سطر من النص المشروح رقم $it") }
                    },
                    controls = { Button(onClick = {}) { Text("تشغيل") } },
                )
            }
        }
        compose.onNodeWithTag("player_controls").assertIsDisplayed()
        compose.onNodeWithText("تشغيل").assertIsDisplayed()
        compose.onNodeWithText("سطر من النص المشروح رقم 0").assertIsDisplayed()
    }
}
