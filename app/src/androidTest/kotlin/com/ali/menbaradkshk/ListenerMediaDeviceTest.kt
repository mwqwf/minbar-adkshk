package com.ali.menbaradkshk

import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import com.ali.menbaradkshk.data.SupportMessage
import com.ali.menbaradkshk.ui.SupportBubble
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
class ListenerMediaDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun opensImageAndPlaysAudioFromThePrivateReader() {
        val image = ByteArrayOutputStream().use { out ->
            val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
            try { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) }
            finally { bitmap.recycle() }
            out.toByteArray()
        }
        val audio = silentWav()
        val msg = SupportMessage("m1", true, "", "support/t/voice", 1, imagePaths = listOf("support/t/picture"))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    SupportBubble(msg) { key ->
                        when (key) {
                            "support/t/picture" -> image
                            "support/t/voice" -> audio
                            else -> error("Unexpected attachment")
                        }
                    }
                }
            }
            compose.waitUntil(10_000) {
                compose.onAllNodesWithContentDescription("صورة من المطوّر").fetchSemanticsNodes().size == 1
            }
            compose.onNodeWithContentDescription("شغّل الرسالة الصوتية").performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodesWithContentDescription("أوقف").fetchSemanticsNodes().size == 1
            }
            compose.onNodeWithContentDescription("أوقف").performClick()
        }
    }

    private fun silentWav(): ByteArray {
        val sampleRate = 8000
        val sampleBytes = 2
        val size = sampleRate * sampleBytes * 4
        val out = ByteBuffer.allocate(44 + size).order(ByteOrder.LITTLE_ENDIAN)
        out.put("RIFF".toByteArray()).putInt(36 + size).put("WAVEfmt ".toByteArray()).putInt(16)
        out.putShort(1).putShort(1).putInt(sampleRate).putInt(sampleRate * sampleBytes)
        out.putShort(sampleBytes.toShort()).putShort(16).put("data".toByteArray()).putInt(size)
        return out.array()
    }
}
