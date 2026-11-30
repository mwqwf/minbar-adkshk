package com.ali.menbaradkshk.ui

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.dp

internal val LocalReaderPaper = staticCompositionLocalOf { MushafThemes.PAPER_FRAMED }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderPaperPicker(selected: MushafTheme, onSelect: (MushafTheme) -> Unit, onClose: () -> Unit) {
    val names = listOf("ورق مؤطّر", "صفحة عائمة", "حبر صافٍ", "بنّي دافئ", "ليل أردوازي",
        "أبيض", "رقّ", "بني فاتح", "رملي", "أخضر فاتح", "وردي", "حجري",
        "أسود", "أخضر داكن", "فحمي", "تباين عالٍ")
    ModalBottomSheet(onDismissRequest = onClose) {
        Text("مظهر المصحف", Modifier.padding(16.dp), style = MaterialTheme.typography.titleLarge)
        LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            items(MushafThemes.BUILT_IN, key = { it.id }) { theme ->
                Surface(onClick = { onSelect(theme) }, modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    color = Color(theme.paper), contentColor = Color(theme.ink), shape = MaterialTheme.shapes.medium) {
                    Row(Modifier.padding(12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        RadioButton(selected = selected == theme, onClick = null)
                        Text(names[MushafThemes.BUILT_IN.indexOf(theme)], Modifier.padding(start = 12.dp))
                    }
                }
            }
        }
    }
}

internal fun mushafInkMatrix(r: Float, g: Float, b: Float): FloatArray {
    val lr = 0.2126f; val lg = 0.7152f; val lb = 0.0722f
    return floatArrayOf(
        // out_c = ink_c·255 + (in_c − L)  ⇒ المعاملاتُ: (δ − لمعان) على قنوات الدخل.
        1f - lr, -lg, -lb, 0f, r * 255f,
        -lr, 1f - lg, -lb, 0f, g * 255f,
        -lr, -lg, 1f - lb, 0f, b * 255f,
        -lr * ALPHA_GAIN, -lg * ALPHA_GAIN, -lb * ALPHA_GAIN, 0f, 255f * (ALPHA_GAIN - ALPHA_BIAS),
    )
}

/** تكبيرُ ألفا الحبر وإزاحتُه: الأسودُ ⇒ 1.01 (يُقصّ إلى 1) والبطاقةُ النعناعيّة ⇒ ≈0. */
internal const val ALPHA_GAIN = 1.2f
internal const val ALPHA_BIAS = 0.19f

fun Modifier.mushafPageChrome(layout: PageLayout, paper: Color, frameColor: Color, dark: Boolean): Modifier =
    if (layout == PageLayout.NONE || layout == PageLayout.PLAIN) this else this then PageChromeElement(layout, paper, frameColor, dark)

/**
 * ⚡ عنصرٌ بمساواةِ قيمه لا بهويّة لامدا (المراجعة المعاكسة 2026-11-11): المطبوعةُ يُعاد تركيبُها مع كلّ نبضةِ موضعٍ أثناء التتبّع
 * بالكلمة، و`drawBehind` بلامدا جديدةٍ في كلّ تركيبٍ كان يُبطل رسمَ طبقة الصفحة في كلّ نبضة. الآن لا يُعاد الرسمُ إلا إن تبدّل
 * الشكلُ أو لونٌ منه. والرسمُ نفسُه وترتيبُه (الإطارُ ثم المحتوى) كما كانا حرفاً.
 */
private data class PageChromeElement(
    val layout: PageLayout,
    val paper: Color,
    val frameColor: Color,
    val dark: Boolean,
) : androidx.compose.ui.node.ModifierNodeElement<PageChromeNode>() {
    override fun create() = PageChromeNode(layout, paper, frameColor, dark)
    override fun update(node: PageChromeNode) {
        node.layout = layout
        node.paper = paper
        node.frameColor = frameColor
        node.dark = dark
        node.invalidateDraw()
    }
}

private class PageChromeNode(
    var layout: PageLayout,
    var paper: Color,
    var frameColor: Color,
    var dark: Boolean,
) : Modifier.Node(), androidx.compose.ui.node.DrawModifierNode {
    override fun androidx.compose.ui.graphics.drawscope.ContentDrawScope.draw() {
        drawPageChrome(layout, paper, frameColor, dark)
        drawContent()
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPageChrome(layout: PageLayout, paper: Color, frameColor: Color, dark: Boolean) {
    when (layout) {
        PageLayout.FRAMED -> {
            val outer = 11.dp.toPx()
            val inner = 6.5.dp.toPx()
            drawRoundRect(
                color = frameColor, topLeft = Offset(-outer, -outer),
                size = Size(size.width + outer * 2, size.height + outer * 2),
                cornerRadius = CornerRadius(3.dp.toPx()), style = Stroke(width = 1.5.dp.toPx()),
            )
            drawRoundRect(
                color = frameColor.copy(alpha = .85f), topLeft = Offset(-inner, -inner),
                size = Size(size.width + inner * 2, size.height + inner * 2),
                cornerRadius = CornerRadius(2.dp.toPx()), style = Stroke(width = 0.75.dp.toPx()),
            )
        }
        PageLayout.FLOATING -> {
            val pad = 4.dp.toPx()
            val radius = CornerRadius(22.dp.toPx())
            val shadow = if (dark) Color.Black else Color(0xFF0A0A1E)
            // ظلٌّ ناعمٌ بطبقاتٍ متدرّجة الاتّساع (بلا مرشّحٍ أصليّ فيثبت على كل الأجهزة)، مُزاحٌ للأسفل قليلاً.
            for (i in 8 downTo 1) {
                val e = pad + i * 2.2.dp.toPx()
                drawRoundRect(
                    color = shadow.copy(alpha = if (dark) .06f else .035f),
                    topLeft = Offset(-e, -e + 6.dp.toPx()), size = Size(size.width + e * 2, size.height + e * 2),
                    cornerRadius = CornerRadius(22.dp.toPx() + i * 2.dp.toPx()),
                )
            }
            drawRoundRect(
                color = paper, topLeft = Offset(-pad, -pad), size = Size(size.width + pad * 2, size.height + pad * 2),
                cornerRadius = radius,
            )
        }
        else -> Unit
    }
}
