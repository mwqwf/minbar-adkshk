package com.ali.menbaradkshk.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.ali.menbaradkshk.data.MushafGeometry
import com.ali.menbaradkshk.data.MushafRepository

/**
 * 🖼️ العرض المصوَّر للمصحف — صفحات المصحف الورقي مع تمييز الآية الجارية.
 *
 * **جوهر الشاشة أنّها ليست صورةً صامتة**: الآية التي تُتلى الآن تُظلَّل عليها
 * بلون ذهبيّ شفّاف (وقد تمتدّ على أسطر فتُظلَّل كلّها)، والصفحة تتبع التلاوة
 * من نفسها، والنقر على أي آية يبدأ التلاوة منها. بدون ذلك يصير المصوَّر
 * صورةً في متصفّح لا مصحفاً في تطبيق تلاوة.
 *
 * **لماذا نحسب مقاس الصورة بأيدينا بدل `ContentScale.Fit` وحده؟** لأنّ
 * الإحداثيات نسبةٌ من الصورة لا من الشاشة: لو تُركت الصورة تملأ صندوقاً
 * أكبر منها لصار بين حافّتها وحافّة الصندوق هامشٌ مجهول القدر، فتنزلق كل
 * المستطيلات عن مواضعها. بحساب المقاس صراحةً يشترك الرسم والصورة والّلمس
 * في نظام إحداثيات واحد بالضبط.
 */
@Composable
fun QuranMushafView(
    modifier: Modifier = Modifier,
    /// الرواية المعروضة — تحدّد مجلَّد الصور ومصدر الإحداثيات معاً، ولا
    /// يجوز أن يفترقا: صفحة رواية تحت إحداثيات أخرى إطارٌ على آية غيرها.
    riwayaId: String,
    pages: List<IntArray>,
    text: List<String>,
    ranges: List<IntRange>,
    /// نسبة عرض صفحة هذه الرواية إلى ارتفاعها — تختلف بينها بعد قصّ
    /// الهوامش، وأيّ خطأ فيها يُزيح مستطيلات الآيات عن مواضعها.
    pageAspect: Float,
    pageStarts: IntArray,
    initialPage: Int,
    /// الآية الجارية بفهرسها المسطّح، أو `-1` فلا تمييز (قارئ سورة كاملة
    /// مثلاً — والتمييز الكاذب أسوأ من غيابه).
    activeAyah: Int,
    localPage: (Int) -> String?,
    onAyahTap: (Int) -> Unit,
    onPageSettled: (Int) -> Unit,
    /// نقرةٌ على فراغ الصفحة تُظهر الأدوات أو تُخفيها — الإيماءة المألوفة في
    /// عارضات الصور والكتب. والنقر على آيةٍ يبقى للتلاوة لا للأدوات.
    onChromeToggle: () -> Unit,
) {
    val state = rememberPagerState(
        initialPage = (initialPage - 1).coerceIn(0, MushafRepository.PAGE_COUNT - 1),
        pageCount = { MushafRepository.PAGE_COUNT },
    )

    val scope = androidx.compose.runtime.rememberCoroutineScope()
    androidx.compose.runtime.DisposableEffect(state) {
        val unregister = VolumeKeyPaging.register { direction ->
            val step = if (direction == VolumeKeyPaging.Dir.NEXT) 1 else -1
            scope.launch { state.animateScrollToPage((state.currentPage + step).coerceIn(0, state.pageCount - 1)) }
        }
        onDispose { unregister() }
    }

    // الصفحة المطلوبة قد تصل **بعد** أوّل تركيب (تُشتقّ من الفهرس حين يجهز)،
    // و`initialPage` لا يُقرأ إلا مرّة واحدة. وهذا الأثر لا ينازع المستخدم:
    // تقليبه يُحدِّث المصدر نفسه فيصير الشرط كاذباً.
    LaunchedEffect(initialPage) {
        val target = (initialPage - 1).coerceIn(0, MushafRepository.PAGE_COUNT - 1)
        if (target != state.currentPage) runCatching { state.scrollToPage(target) }
    }

    // 🎯 الصفحة تتبع التلاوة: حين تنتقل الآية الجارية إلى صفحة أخرى ننتقل
    // إليها بحركة هادئة. بلا هذا يظلّ القارئ يقلّب بيده خلف الصوت، فتضيع
    // فائدة التمييز بعد سطرين.
    LaunchedEffect(activeAyah, pageStarts) {
        if (activeAyah < 0 || pageStarts.isEmpty()) return@LaunchedEffect
        val target = MushafGeometry.pageOfAyah(pageStarts, activeAyah) - 1
        if (target != state.currentPage) runCatching { state.animateScrollToPage(target) }
    }

    // ⚠️ اللامبدا تُقرأ **حيّةً**: مفتاح التأثير هو `state` وحده ولا يتغيّر،
    // فكان يبقى على نسخة `onPageSettled` الأولى فيُبلّغ مستقبِلاً قديماً بعد
    // تبديل الرواية/القارئ. ولا تُضاف إلى المفاتيح: لامبدا جديدة كل تركيب
    // تعني إعادة تشغيل التجميع في كل إطار.
    val settled by rememberUpdatedState(onPageSettled)
    LaunchedEffect(state) {
        androidx.compose.runtime.snapshotFlow { state.settledPage }
            .collect { settled(it + 1) }
    }

    // 📖 **السحب عند حافّة الصفحة المكبَّرة يقلبها** (كما في «مصحفك»): كان التكبير يبتلع السحب كلّه،
    // فمن كبّر ليقرأ يصغّر أوّلاً ثم يقلّب ثم يكبّر من جديد. والجهة عربيّة: السحب يميناً إلى التالية.
    val edgePage: (Boolean) -> Unit = { next ->
        val target = (state.currentPage + if (next) 1 else -1).coerceIn(0, state.pageCount - 1)
        if (target != state.currentPage) scope.launch { runCatching { state.animateScrollToPage(target) } }
    }

    HorizontalPager(
        state = state,
        modifier = modifier.fillMaxSize(),
        // صفحة واحدة خارج الشاشة على كل جهة: تُجهَّز الصورة التالية قبل أن
        // يصل إليها الإصبع، وأكثر من ذلك يحمّل الذاكرة بلا فائدة محسوسة.
        beyondViewportPageCount = 1,
    ) { index ->
        MushafPage(
            riwayaId = riwayaId,
            pageAspect = pageAspect,
            pageNumber = index + 1,
            rects = pages.getOrElse(index) { IntArray(0) },
            fallbackText = remember(index, ranges, text) {
                val range = ranges.getOrNull(index)
                if (range == null || range.last >= text.size) "" else range.joinToString(" ۝ ") { text[it] }
            },
            activeAyah = activeAyah,
            localPath = localPage(index + 1),
            onAyahTap = onAyahTap,
            onChromeToggle = onChromeToggle,
            onEdgePage = edgePage,
        )
    }
}

@Composable
private fun MushafPage(
    riwayaId: String,
    pageAspect: Float,
    pageNumber: Int,
    rects: IntArray,
    fallbackText: String,
    activeAyah: Int,
    localPath: String?,
    onAyahTap: (Int) -> Unit,
    onChromeToggle: () -> Unit,
    /// السحب وراء حافّة الصفحة المكبَّرة: `true` = التالية — انظر [MushafZoom.edgeFlip].
    onEdgePage: (Boolean) -> Unit,
) {
    // 🔍 التكبير — قيمتان لا أكثر: مقياس وإزاحة، وتعودان إلى الأصل مع كل
    // صفحة جديدة فلا يجد القارئ نفسه في زاوية صفحة لم يكبّرها.
    var scale by remember(pageNumber) { mutableFloatStateOf(1f) }
    var offset by remember(pageNumber) { androidx.compose.runtime.mutableStateOf(Offset.Zero) }
    /// مقاس صندوق الصفحة — يلزم لتقييد السحب، ولا يُعرف إلا بعد القياس.
    var boxSize by remember(pageNumber) { androidx.compose.runtime.mutableStateOf(IntSize.Zero) }
    /// ما سُحب **وراء** الحافّة في الإيماءة الجارية (بكسل، بإشارته) — عدّادٌ لا حالةٌ مرسومة.
    val edgePull = remember(pageNumber) { floatArrayOf(0f) }
    val edgeCb by rememberUpdatedState(onEdgePage)
    val transform = rememberTransformableState { zoomChange, panChange, _ ->
        scale = MushafZoom.zoom(scale, zoomChange)
        // ⚠️ **السحب مقيَّد بحدود ما زاد عن الصندوق**: كان بلا قيد، فتُدفع
        // الصفحة كلّها خارج الشاشة ويبقى المستخدم أمام مستطيل فارغ — ولا
        // مخرج له، لأنّ النقرة المزدوجة للإرجاع تقع على الصندوق المُزاح نفسه
        // فلا تُصيبه بعد خروجه. والحدّ هو نصف ما فاض عن الصندوق في كل جهة.
        // بلا تكبير لا إزاحة: وإلّا انزلقت الصفحة عن مكانها بلمسة عابرة.
        offset = if (scale <= MushafZoom.MIN) {
            edgePull[0] = 0f
            Offset.Zero
        } else {
            val wantX = offset.x + panChange.x
            val x = MushafZoom.clampPan(wantX, scale, boxSize.width)
            // 📖 ما فاض عن الحافّة يُجمع في جهته، وأيّ رجوعٍ أو ضمّةٍ بإصبعين يصفّره.
            edgePull[0] = MushafZoom.edgePull(edgePull[0], wantX - x, zoomChange)
            Offset(x, MushafZoom.clampPan(offset.y + panChange.y, scale, boxSize.height))
        }
        MushafZoom.edgeFlip(edgePull[0], boxSize.width)?.let { next ->
            edgePull[0] = 0f
            scale = MushafZoom.MIN
            offset = Offset.Zero
            edgeCb(next)
        }
    }

    // ⚠️ اللامبدا تُقرأ **حيّةً** لا كنسخةٍ ملتقطة: مفاتيح `pointerInput` أدناه
    // (رقم الصفحة والمستطيلات) لا تتغيّر عند تبديل القارئ، فكان المعالج يبقى
    // على نسخة `onAyahTap` الأولى فيشغّل النقرُ **القارئ القديم** بعد التبديل.
    // ولا يجوز إضافتها إلى المفاتيح: لامبدا جديدة في كل تركيب = إعادة ضبط
    // المعالج في كل إطار.
    val tap by rememberUpdatedState(onAyahTap)

    /// حالة جلب الصورة — تُصفَّر مع كل صفحة، وبها وحدها نعرف أنعرض دوّارة أم
    /// رسالة خطأ أم لا شيء.
    var imageState by remember(pageNumber) {
        androidx.compose.runtime.mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty)
    }
    /// عدّاد «إعادة المحاولة»: رفعه يغيّر مفتاح النموذج فيُعاد جلب الصفحة.
    var retryKey by remember(pageNumber) { mutableIntStateOf(0) }

    val paper = LocalReaderPaper.current
    val ink = androidx.compose.ui.graphics.Color(paper.ink)
    val filter = remember(ink) {
        androidx.compose.ui.graphics.ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix(mushafInkMatrix(ink.red, ink.green, ink.blue)))
    }
    val sky = rememberMinbarSky(paper.isDark)
    val highlight = androidx.compose.ui.graphics.Color(paper.accent).copy(alpha = .28f)

    Box(
        Modifier
            .fillMaxSize()
            .mushafWarmth(LocalPaperWarmth.current)
            .then(if (paper.layout.floats) Modifier.skyPaper(sky) else Modifier.background(androidx.compose.ui.graphics.Color(paper.paper)))
            .padding(paper.layout.insetDp.dp)
            // ⚠️ التحويل **مقيَّد بحال التكبير**: `transformable` يبتلع السحب
            // الأفقيّ بإصبع واحد، فكان تقليب الصفحات لا يعمل أصلاً — والتقليب
            // هو الفعل الأساسيّ في المصحف، والتكبير ثانويّ. فما دام المقياس
            // ١× يُترك السحب للمقلِّب، ولا يُفتح التكبير إلا بنقرة مزدوجة.
            .transformable(transform, enabled = scale > 1f)
            // نقرةٌ على الهامش حول الصفحة تُظهر الأدوات أيضاً: صفحة المصحف
            // أضيق من الشاشة، فيبقى شريطان فارغان فوقها وتحتها. ولو لم
            // يستجيبا لبدا التطبيق جامداً لمن نقر هناك — وهو أوّل ما يفعله
            // من يبحث عن زرّ الرجوع.
            .pointerInput(Unit) { detectTapGestures { onChromeToggle() } },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                // ⚠️ **نسبة أبعاد صريحة لا حسابُ مقاسٍ بالبكسل**: الحساب
                // اليدويّ (px ← dp ← px) كان يُصغّر الصفحة إلى نحو ثلاثة
                // أرباعها بلا سبب ظاهر. و`aspectRatio` يعطي أكبر صندوق بنسبة
                // الصورة داخل المتاح — وهو المطلوب بالضبط، وبلا حساب يخطئ.
                //
                // ولأنّ الصندوق صار بنسبة الصورة تماماً، يملؤه الرسم بلا
                // هوامش، فتبقى الإحداثيات (نسبةٌ من الصورة) منطبقةً عليه.
                .aspectRatio(pageAspect)
                .mushafPageChrome(paper.layout, androidx.compose.ui.graphics.Color(paper.paper), androidx.compose.ui.graphics.Color(paper.frameColor), paper.isDark)
                // المقاس المقيس هنا هو مرجع تقييد السحب أعلاه — بعد النسبة
                // وقبل الطبقة المحوَّلة (التحويل لا يمسّ مقاس التخطيط).
                .onSizeChanged {
                    boxSize = it
                    // التدوير لا يعيد إنشاء الشاشة فتبقى إزاحة التكبير: تُقيَّد بالحدّ الجديد ويُصفَّر عدّاد سحب الحافّة،
                    // وإلّا عُدّ الفائض القديم كلّه سحباً وراء الحافّة فقُلبت الصفحة بلا قصد.
                    if (scale > MushafZoom.MIN) {
                        offset = Offset(MushafZoom.clampPan(offset.x, scale, it.width), MushafZoom.clampPan(offset.y, scale, it.height))
                        edgePull[0] = 0f
                    }
                }
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                }
                // ⚠️ اللمس **داخل** الطبقة المحوَّلة لا خارجها: Compose يعكس
                // تحويل الطبقة على إحداثيات اللمس، فتبقى النقرة صحيحة مهما
                // كبّر المستخدم أو أزاح — بلا حساب معكوس يدويّ يخطئ.
                .pointerInput(pageNumber, rects) {
                    detectTapGestures(
                        // نقرة مزدوجة = تكبير/إعادة — إيماءة واحدة يعرفها
                        // الناس من الصور، أوضح من إصبعين لكبير السنّ، ولا
                        // تنازع المقلِّب على السحب.
                        onDoubleTap = {
                            edgePull[0] = 0f
                            if (scale > MushafZoom.MIN) {
                                scale = MushafZoom.MIN
                                offset = Offset.Zero
                            } else {
                                scale = MushafZoom.DOUBLE_TAP
                            }
                        },
                        onTap = { position ->
                            if (rects.isEmpty()) {
                                onChromeToggle()
                                return@detectTapGestures
                            }
                            val x = (position.x / size.width * MushafGeometry.SCALE).toInt()
                            val y = (position.y / size.height * MushafGeometry.SCALE).toInt()
                            // ⚠️ **داخل مستطيل الآية فقط** تبدأ التلاوة.
                            // `ayahAt` تُرجع أقرب آية مهما بعُدت النقرة، فلو
                            // اعتمدنا عليها وحدها لصارت كلّ نقرةٍ على الهامش
                            // أو بين السطور تلاوةً لم تُطلَب — ولما بقيت
                            // للمستخدم وسيلةٌ لإظهار الأدوات أصلاً.
                            if (MushafGeometry.hitsAyah(rects, x, y)) {
                                val ayah = MushafGeometry.ayahAt(rects, x, y)
                                if (ayah >= 0) tap(ayah)
                            } else {
                                onChromeToggle()
                            }
                        },
                    )
                },
        ) {
            AsyncImage(
                // الملفّ المنزَّل يسبق الشبكة؛ وإلا فالرابط، وكاش coil يتكفّل
                // بألّا تُجلب الصفحة مرّتين. لاحقة `#retryN` تُغيّر مفتاح الكاش
                // عند «إعادة المحاولة» فيُعاد الجلب فعلاً (الجزء بعد `#` لا
                // يُرسَل إلى الخادم أصلاً).
                model = (localPath?.let { "file://$it" } ?: MushafRepository.pageUrl(riwayaId, pageNumber)) +
                    if (retryKey > 0) "#retry$retryKey" else "",
                colorFilter = filter,
                contentDescription = "صفحة $pageNumber من المصحف",
                modifier = Modifier.fillMaxSize(),
                contentScale = androidx.compose.ui.layout.ContentScale.FillBounds,
                onState = { imageState = it },
                // ⛔ **بلا صبغ**: صفحات مجمع الملك فهد صورٌ ملوّنة كاملة —
                // ورقٌ فاتح وحبرٌ داكن وإطارٌ مزخرف وعلامات آيٍ ملوّنة. وكان
                // هنا `ColorFilter.tint(SrcIn)` وُضع لصورٍ سابقة كانت حبراً
                // على شفافيّة، فصار يطمس هذه كلَّها بلونٍ واحد: صفحةٌ سوداء.
                //
                // ولأنّ ورقها فاتح دائماً، تُعرض كما هي في السمتين — كالمصحف
                // الورقيّ نفسه لا يتبدّل بتبدّل الإضاءة.
            )
            if (activeAyah >= 0) {
                Canvas(Modifier.fillMaxSize()) {
                    val sx = size.width / MushafGeometry.SCALE
                    val sy = size.height / MushafGeometry.SCALE
                    MushafGeometry.forEachRect(rects, activeAyah) { x1, y1, x2, y2 ->
                        drawRect(
                            color = highlight,
                            topLeft = Offset(x1 * sx, y1 * sy),
                            size = Size((x2 - x1) * sx, (y2 - y1) * sy),
                        )
                    }
                }
            }
        }

        // ⚠️ **الصفحة لا تُترك مستطيلاً فارغاً**: العرض المصوَّر هو الافتراضيّ
        // والأدوات تبدأ مخفيّة، فمن فتح المصحف بلا إنترنت كان يرى فراغاً بلا
        // نصّ ولا أيقونة ولا سبيل ظاهر للعودة إلى «مكتوب». فهنا حالتان
        // صريحتان: دوّارة أثناء الجلب، ورسالة بمخرجٍ عند تعذّره.
        //
        // وهما **خارج** الطبقة المحوَّلة كي لا يكبّرهما التكبير ولا يزيحهما
        // السحب فتخرجا مع الصفحة.
        when (imageState) {
            is AsyncImagePainter.State.Success -> Unit
            else -> Column(
                modifier = Modifier.padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (fallbackText.isNotBlank()) {
                    Text(fallbackText, modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        color = ink, fontFamily = Amiri,
                        style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                }
                if (imageState is AsyncImagePainter.State.Error) {
                    Text("تعذّر جلب صورة الصفحة $pageNumber", color = ink)
                    TextButton(onClick = { retryKey += 1 }) { Text("إعادة المحاولة", color = ink) }
                    TextButton(onClick = onChromeToggle) { Text("أظهر الأدوات", color = ink) }
                } else if (fallbackText.isBlank()) CircularProgressIndicator()
            }
        }
    }
}
