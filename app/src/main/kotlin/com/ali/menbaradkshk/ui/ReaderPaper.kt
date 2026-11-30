package com.ali.menbaradkshk.ui

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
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
internal fun ReaderPaperPicker(store: com.ali.menbaradkshk.data.LocalStore, selected: MushafTheme, onSelect: (MushafTheme) -> Unit, onClose: () -> Unit) {
    val names = listOf("ورق مؤطّر", "صفحة عائمة", "حبر صافٍ", "بنّي دافئ", "ليل أردوازي",
        "أبيض", "رقّ", "بني فاتح", "رملي", "أخضر فاتح", "وردي", "حجري",
        "أسود", "أخضر داكن", "فحمي", "تباين عالٍ")
    ModalBottomSheet(onDismissRequest = onClose) {
        Text("مظهر المصحف", Modifier.padding(16.dp), style = MaterialTheme.typography.titleLarge)
        LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            item {
                var warmth by remember { mutableFloatStateOf(store.readerWarmth().toFloat()) }
                var brightness by remember { mutableFloatStateOf(store.readerBrightness().toFloat()) }
                var volumePages by remember { mutableStateOf(store.volumeKeyPaging()) }
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text("تقليب الصفحات بأزرار الصوت", Modifier.weight(1f))
                    Switch(volumePages, { volumePages = it; store.setVolumeKeyPaging(it) })
                }
                var frame by remember { mutableStateOf(store.readerFrame()) }
                Text("إطار المصحف المكتوب")
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("none" to "بلا إطار", "line" to "خطّ", "madani" to "مدنيّ").forEach { (key, label) ->
                        FilterChip(selected = FrameStyle.of(frame).key == key, onClick = { frame = key; store.setReaderFrame(key) },
                            label = { Text(label) })
                    }
                }
                Text("دفء الورق")
                Slider(warmth, { warmth = it }, valueRange = 0f..30f,
                    onValueChangeFinished = { store.setReaderWarmth(warmth.toInt()) })
                Text(if (brightness < 1f) "سطوع الشاشة · تلقائي" else "سطوع الشاشة")
                Slider(brightness, { brightness = it }, valueRange = 0f..100f,
                    onValueChangeFinished = { store.setReaderBrightness(brightness.toInt()) })
            }
            item {
                var customize by remember { mutableStateOf(false) }
                TextButton(onClick = { customize = !customize }) { Text("تخصيص الورق والحبر والزينة") }
                if (customize) {
                    var paper by remember { mutableIntStateOf(0) }
                    val inks = MushafThemes.inksFor(paper)
                    val accents = MushafThemes.accentsFor(paper)
                    var ink by remember(paper) { mutableIntStateOf(inks.first()) }
                    var accent by remember(paper) { mutableIntStateOf(accents.first()) }
                    ReaderSwatches("الورق", MushafThemes.PAPERS, MushafThemes.PAPERS.indices.toList(), paper) { paper = it }
                    ReaderSwatches("الحبر", MushafThemes.INKS, inks, ink) { ink = it }
                    ReaderSwatches("الزينة", MushafThemes.ACCENTS, accents, accent) { accent = it }
                    TextButton(onClick = { MushafThemes.custom(paper, ink, accent)?.let(onSelect) }) { Text("تطبيق الألوان") }
                }
            }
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

@Composable
private fun ReaderSwatches(label: String, colors: List<Int>, indices: List<Int>, selected: Int, onSelect: (Int) -> Unit) {
    Text(label)
    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(indices) { index ->
            Surface(onClick = { onSelect(index) }, modifier = Modifier.size(48.dp),
                shape = MaterialTheme.shapes.small, color = Color(colors[index]),
                border = androidx.compose.foundation.BorderStroke(if (index == selected) 3.dp else 1.dp, MaterialTheme.colorScheme.outline)) {
                Box(contentAlignment = androidx.compose.ui.Alignment.Center) {
                    Text((index + 1).toString(), color = if (MushafContrast.luminance(colors[index]) > .4) Color.Black else Color.White)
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

internal val LocalPaperWarmth = staticCompositionLocalOf { 0 }

fun Modifier.mushafWarmth(warmthPercent: Int): Modifier {
    if (warmthPercent <= 0) return this
    val w = warmthPercent.coerceIn(MushafThemes.WARMTH_MIN, MushafThemes.WARMTH_MAX) / 100f
    val tint = Color(1f, 1f - w * 0.12f, 1f - w, 1f)
    return this
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            drawRect(color = tint, blendMode = BlendMode.Multiply)
        }
}

fun Modifier.mushafFrame(style: FrameStyle, accent: Color): Modifier {
    if (style == FrameStyle.NONE) return this
    return drawBehind {
        when (style) {
            FrameStyle.NONE -> Unit
            FrameStyle.LINE -> {
                val inset = 6.dp.toPx()
                drawRoundRect(
                    color = accent.copy(alpha = .85f),
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - inset * 2, size.height - inset * 2),
                    cornerRadius = CornerRadius(4.dp.toPx()),
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
            FrameStyle.MADANI -> {
                val outer = 5.dp.toPx()
                val inner = 10.dp.toPx()
                drawRect(
                    color = accent,
                    topLeft = Offset(outer, outer),
                    size = Size(size.width - outer * 2, size.height - outer * 2),
                    style = Stroke(width = 1.5.dp.toPx()),
                )
                drawRect(
                    color = accent.copy(alpha = .7f),
                    topLeft = Offset(inner, inner),
                    size = Size(size.width - inner * 2, size.height - inner * 2),
                    style = Stroke(width = 0.75.dp.toPx()),
                )
                // زوايا معيّنية على الخطّ الخارجي، ونقاطٌ صغيرة في منتصف الأضلاع.
                val d = 6.dp.toPx()
                val corners = listOf(
                    Offset(outer, outer), Offset(size.width - outer, outer),
                    Offset(outer, size.height - outer), Offset(size.width - outer, size.height - outer),
                )
                corners.forEach { c ->
                    val p = Path().apply {
                        moveTo(c.x, c.y - d); lineTo(c.x + d, c.y); lineTo(c.x, c.y + d); lineTo(c.x - d, c.y); close()
                    }
                    drawPath(p, accent)
                }
                val r = 2.dp.toPx()
                listOf(
                    Offset(size.width / 2, outer), Offset(size.width / 2, size.height - outer),
                    Offset(outer, size.height / 2), Offset(size.width - outer, size.height / 2),
                ).forEach { drawCircle(accent, r, it) }
            }
        }
    }
}
