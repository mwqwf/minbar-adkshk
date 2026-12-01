package com.ali.menbaradkshk

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.ali.menbaradkshk.media.PlaybackUiState
import com.ali.menbaradkshk.ui.LessonListRow
import com.ali.menbaradkshk.ui.MiniPlayer
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class LessonTitleWrapTest {
    @get:Rule val compose = createComposeRule()

    private val longTitle =
        "شرح بن عاشر (الشامل لما يحتاجه المريد من علم التوحيد والفقه والسلوك)"
    private val longSpeaker =
        "استُمع إليه مراراً في مجالس العلم بالجامع الأعظم على يد الشيخ المقرئ، مع تعليق طويل يوضح اسم المتحدّث بالكامل دون قطع"

    @Test
    fun longArabicTitleWrapsFullyAt360dp() {
        val layout = recordRow(widthDp = 360, fontScale = 1f)
        compose.onNodeWithText(longTitle).assertIsDisplayed()
        assertFalse("قُطع العنوان بنقاط في عرض 360dp", layout.titleOverflow)
        assertTrue("يُتوقَّع أن يلتف العنوان إلى أكثر من سطر", layout.titleLines > 1)
        assertTitleFillsWidth(360)
    }

    @Test
    fun longArabicSubtitleWrapsFullyAt360dp() {
        val layout = recordRow(widthDp = 360, fontScale = 1f)
        compose.onNodeWithText(longSpeaker).assertIsDisplayed()
        assertFalse("قُطع العنوان الفرعي بنقاط في عرض 360dp", layout.speakerOverflow)
        assertTrue("يُتوقَّع أن يلتف العنوان الفرعي إلى أكثر من سطر", layout.speakerLines > 1)
    }

    @Test
    fun longArabicTitleWrapsWithLargeFontScaleAt360dp() {
        val layout = recordRow(widthDp = 360, fontScale = 1.3f)
        compose.onNodeWithText(longTitle).assertIsDisplayed()
        compose.onNodeWithText(longSpeaker).assertIsDisplayed()
        assertFalse("قُطع العنوان بنقاط عند تكبير الخط", layout.titleOverflow)
        assertFalse("قُطع العنوان الفرعي بنقاط عند تكبير الخط", layout.speakerOverflow)
        assertTrue("العنوان يلتف مع الخط الكبير", layout.titleLines > 1)
        assertTitleFillsWidth(360)
    }

    @Test
    fun playAndShareActionsSitBelowTheTitleAt360dp() {
        recordRow(widthDp = 360, fontScale = 1f)
        compose.onNodeWithContentDescription("تشغيل").assertIsDisplayed()
        compose.onNodeWithContentDescription("مشاركة").assertIsDisplayed()
        val title = compose.onNodeWithTag("lesson_row_title").fetchSemanticsNode()
        val actions = compose.onNodeWithTag("lesson_row_actions").fetchSemanticsNode()
        assertTrue(
            "أزرار التشغيل والمشاركة يجب أن تكون تحت العنوان لا إلى جانبه",
            actions.positionInRoot.y + 1f >= title.positionInRoot.y + title.size.height - 2f,
        )
    }

    @Test
    fun miniPlayerShowsFullArabicTitleAboveControlsAt360dp() {
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, 1f)) {
                MaterialTheme {
                    Box(Modifier.width(360.dp)) {
                        MiniPlayer(
                            state = PlaybackUiState(
                                mediaId = "lesson-1",
                                title = longTitle,
                                playing = false,
                                hasNext = true,
                            ),
                            onOpen = {},
                            onToggle = {},
                            onNext = {},
                        )
                    }
                }
            }
        }
        compose.onNodeWithText(longTitle).assertIsDisplayed()
        compose.onNodeWithContentDescription("تشغيل").assertIsDisplayed()
        // سطح المشغّل المصغّر قابل للنقر فيدمج دلالات الأبناء؛ نقرأ الشجرة غير المدمجة.
        val title = compose.onNodeWithTag("mini_player_title", useUnmergedTree = true).fetchSemanticsNode()
        val play = compose.onNodeWithContentDescription("تشغيل", useUnmergedTree = true).fetchSemanticsNode()
        assertTrue(
            "عنوان المشغّل المصغّر يلتف فوق أزرار التحكّم",
            play.positionInRoot.y + 1f >= title.positionInRoot.y + title.size.height - 2f,
        )
        val expected = with(compose.density) { 360.dp.roundToPx() }
        // حواف الحشو الأفقي 12dp من كل جانب في المشغّل المصغّر.
        val padding = with(compose.density) { 24.dp.roundToPx() }
        assertTrue(
            "عرض العنوان ${title.size.width} أقصر من صفّ 360dp بعد الحشو ($padding)",
            title.size.width + 2 >= expected - padding - 2,
        )
    }

    private class RowLayout(
        val titleOverflow: Boolean,
        val titleLines: Int,
        val speakerOverflow: Boolean,
        val speakerLines: Int,
    )

    private fun recordRow(widthDp: Int, fontScale: Float): RowLayout {
        var titleLayout: TextLayoutResult? = null
        var speakerLayout: TextLayoutResult? = null
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                MaterialTheme {
                    Box(Modifier.width(widthDp.dp)) {
                        LessonListRow(
                            title = longTitle,
                            speaker = longSpeaker,
                            meta = "٤٥:٠٠ • استُمع إليه كثيراً في مجالس العلم",
                            playing = false,
                            onPlay = {},
                            onTitleTextLayout = { titleLayout = it },
                            onSpeakerTextLayout = { speakerLayout = it },
                            actions = {
                                IconButton(onClick = {}) {
                                    Icon(Icons.Filled.Share, contentDescription = "مشاركة")
                                }
                            },
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        val title = requireNotNull(titleLayout) { "لم يُحسب تخطيط العنوان" }
        val speaker = requireNotNull(speakerLayout) { "لم يُحسب تخطيط العنوان الفرعي" }
        return RowLayout(
            titleOverflow = title.hasVisualOverflow,
            titleLines = title.lineCount,
            speakerOverflow = speaker.hasVisualOverflow,
            speakerLines = speaker.lineCount,
        )
    }

    private fun assertTitleFillsWidth(widthDp: Int) {
        val title = compose.onNodeWithTag("lesson_row_title").fetchSemanticsNode()
        val expected = with(compose.density) { widthDp.dp.roundToPx() }
        assertTrue(
            "العنوان عرضُه ${title.size.width} ولا يملأ صفّ ${widthDp}dp ($expected)",
            title.size.width + 2 >= expected - 2,
        )
    }
}
