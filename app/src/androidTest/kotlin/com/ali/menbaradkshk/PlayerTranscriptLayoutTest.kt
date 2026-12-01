package com.ali.menbaradkshk

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.ali.menbaradkshk.ui.PlayerReadingScaffold
import com.ali.menbaradkshk.ui.playerTranscriptMinVisibleHeight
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

    @Test
    fun annotatedTextHasMinimumVisibleHeightOnSmallPhone() {
        assertTranscriptMinHeight(widthDp = 360, heightDp = 640, fontScale = 1f)
    }

    @Test
    fun annotatedTextHasMinimumVisibleHeightOnNormalPhone() {
        assertTranscriptMinHeight(widthDp = 360, heightDp = 800, fontScale = 1f)
    }

    @Test
    fun annotatedTextKeepsMinimumVisibleHeightWithLargeFontScale() {
        assertTranscriptMinHeight(widthDp = 360, heightDp = 640, fontScale = 1.3f)
    }

    private fun assertTranscriptMinHeight(widthDp: Int, heightDp: Int, fontScale: Float) {
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                MaterialTheme {
                    Box(Modifier.requiredSize(widthDp.dp, heightDp.dp)) {
                        PlayerReadingScaffold(
                            modifier = Modifier.fillMaxSize(),
                            header = {
                                Text("عنوان الدرس")
                                Box(Modifier.size(210.dp, 196.dp))
                            },
                            transcript = { Text("النص المشروح") },
                            controls = { Button(onClick = {}) { Text("تشغيل") } },
                        )
                    }
                }
            }
        }
        compose.onNodeWithText("النص المشروح").assertIsDisplayed()
        compose.onNodeWithText("تشغيل").assertIsDisplayed()
        val transcript = compose.onNodeWithTag("player_transcript").fetchSemanticsNode()
        val density = compose.density
        val required = with(density) { playerTranscriptMinVisibleHeight(heightDp.dp).roundToPx() }
        assertTrue(
            "ارتفاع النص الظاهر ${transcript.size.height}px أقل من $required على ${widthDp}×${heightDp} (font=$fontScale)",
            transcript.size.height + 1 >= required,
        )
    }
}
