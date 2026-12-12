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
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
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

    @Test
    fun longTitleAndHeaderNeverHideTheAnnotatedTextOnSmallPhone() {
        assertTranscriptReachable(fontScale = 1f)
    }

    @Test
    fun annotatedTextStaysReachableWithLargeFontScale() {
        assertTranscriptReachable(fontScale = 1.3f)
    }

    private fun assertTranscriptReachable(fontScale: Float) {
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                MaterialTheme {
                    Box(Modifier.requiredSize(360.dp, 640.dp)) {
                        PlayerReadingScaffold(
                            modifier = Modifier.fillMaxSize(),
                            header = {
                                Text("عنوان طويل جداً ".repeat(12))
                                Box(Modifier.size(210.dp, 132.dp))
                            },
                            transcript = { Text("النص المشروح") },
                            controls = { Button(onClick = {}) { Text("تشغيل") } },
                        )
                    }
                }
            }
        }
        // الرأس والنص في منطقة تمرير واحدة: النص يُبلَغ بالتمرير، والتحكّم ظاهر.
        compose.onNodeWithText("النص المشروح").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("تشغيل").assertIsDisplayed()
    }
}
