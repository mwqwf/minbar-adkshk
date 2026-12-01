@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.ali.menbaradkshk.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MicExternalOn
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PauseCircleFilled
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Outbox
import androidx.compose.material.icons.filled.PlayCircleFilled
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ali.menbaradkshk.data.Category
import com.ali.menbaradkshk.data.ContentState
import com.ali.menbaradkshk.data.Lesson
import com.ali.menbaradkshk.data.Subcategory
import com.ali.menbaradkshk.data.transcriptSearchAnchor
import com.ali.menbaradkshk.data.transcriptSearchServerTerm
import com.ali.menbaradkshk.data.transcriptSearchWords
import com.ali.menbaradkshk.media.PlaybackUiState
import com.ali.menbaradkshk.util.normalizeArabic
import com.ali.menbaradkshk.util.progress
import com.ali.menbaradkshk.util.arabicCountLabel
import kotlinx.coroutines.Dispatchers
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import com.ali.menbaradkshk.util.subcategoriesCountLabel
import com.ali.menbaradkshk.util.lessonsCountLabel

// ----------------------------------------------------------------------------
// الرئيسية
// ----------------------------------------------------------------------------

/// نتائج حساب ريلات الرئيسية — تُحسب دفعة واحدة خارج الخيط الرئيسي.
private data class HomeRailsData(
    val ward: Lesson? = null,
    val rails: List<Triple<String, List<Lesson>, Boolean>> = emptyList(),
    val hasHistory: Boolean = false,
    val feed: List<Lesson> = emptyList(),
)

@Composable
fun HomeScreen(
    vm: AppViewModel,
    state: ContentState,
    playback: PlaybackUiState,
) {
    val revision by vm.store.revision.collectAsState()

    // الريلات تُحسب خارج الخيط الرئيسي: ثمانية استعلامات فوق فكّ JSON مع كل
    // نبضة `revision` كانت تقطّع الواجهة. `produceState` يعيد الحساب على
    // Dispatchers.Default عند تغيّر المفاتيح **مبقياً النتيجة السابقة** ظاهرةً
    // أثناء الحساب — فلا وميض ولا قائمة تفرغ ثم تمتلئ.
    val home by produceState(
        initialValue = HomeRailsData(),
        revision,
        state.lessons,
    ) {
        value = withContext(Dispatchers.Default) {
            val hasHistory = vm.content.hasHistory()
            HomeRailsData(
                ward = vm.content.dailyWard(),
                // الترتيب هنا هو ترتيب الأولويّة في إسقاط المكرّر **والعرض**:
                // المختارات والرائج يظهران دائماً، والبقيّة خلف «المزيد».
                rails = listOf(
                    Triple(featuredRailTitle, vm.content.featured(), false),
                    Triple(trendingRailTitle, vm.content.trending(), false),
                    Triple("تابع الاستماع", vm.content.continueListening(), true),
                    Triple("لم تُكمله بعد", vm.content.unfinished(), true),
                    Triple("الأكثر استماعاً", vm.content.mostListened(), false),
                    Triple("الأحدث", vm.content.newest(), false),
                    Triple("استكمل قسمك", vm.content.continueSection(), false),
                    Triple("قسم اليوم", vm.content.randomSectionToday(), false),
                ),
                hasHistory = hasHistory,
                // بلا أي سجل تكون «مقترح لك» نسخة طبق الأصل من «الأحدث» (ثالث
                // قائمة متطابقة للوافد الجديد)، فتُستبدل بـ«ابدأ من هنا».
                feed = if (hasHistory) vm.content.recommended() else vm.content.shortStation(),
            )
        }
    }
    val ward = home.ward
    val rails = home.rails
    val hasHistory = home.hasHistory
    val feed = home.feed
    val feedTitle = if (hasHistory) "مقترح لك" else "ابدأ من هنا"

    // 📴 وضع «أظهر المحفوظ فقط»: يُرشَّح **قبل** إسقاط المكرّر كي لا يحتجز
    // ريلٌ درساً غير منزَّل ثمّ يسقط من الجميع فلا يظهر في أيّ مكان.
    val savedIds = rememberSavedOnlyIds(vm)
    // تُقرأ هنا (سياق قابل للتركيب) لا داخل قائمة LazyColumn.
    val online = rememberOnline()

    // لا يتكرّر درس واحد بين الريلات: أوّل ريل يظهر فيه يحتفظ به، وما بعده
    // يسقطه — كي لا يرى المستخدم القائمة نفسها ثلاث مرات.
    val deduped = remember(rails, feed, savedIds) {
        val seen = mutableSetOf<String>()
        val uniqueRails = rails.map { (title, lessons, showProgress) ->
            Triple(title, lessons.savedOnly(savedIds).filter { seen.add(it.id) }, showProgress)
        }
        uniqueRails to feed.savedOnly(savedIds).filter { it.id !in seen }
    }
    val visibleRails = deduped.first
    val visibleFeed = deduped.second

    // ▶️ «تابع من حيث وقفت»: أكثر ما يفعله المستمع هو إكمال درس الأمس، وكان
    // ذلك يكلّفه تذكّر اسم الدرس ثمّ البحث عنه. يُحسب خارج خيط الواجهة.
    // `playback.mediaId` في المفتاح كي تتحدّث البطاقة عند تغيّر الدرس الجاري:
    // حفظُ الموضع كتابةٌ «صامتة» لا ترفع `revision` (انظر LocalStore.setPosition).
    val resumeSavedOnly by vm.savedOnly.collectAsState()
    val resumeCandidate by produceState<ResumeItem?>(
        null, revision, state.lessonById, resumeSavedOnly, playback.mediaId,
    ) {
        value = withContext(Dispatchers.IO) {
            resumeItemOf(vm, state, resumeSavedOnly)
        }
    }
    val resume = resumeCandidate?.takeIf { !resumeSavedOnly || savedIds?.contains(it.lesson.id) == true }

    // ⤵️ حالة «المزيد» — تُقرأ مرّة عند الدخول وتُحفظ بكتابة صامتة عند التبديل.
    val homeMoreExpandedState = remember { mutableStateOf(vm.store.homeMoreExpanded()) }

    // 📥 اقتراح تنزيل القسم المفضّل — مرّة واحدة في العمر، ومن الجلسة الثالثة
    // فصاعداً فقط (⛔ لا في أوّل جلسة بعد التثبيت)، ولمن لم يُنزّل بنفسه بعد.
    SectionDownloadSuggestion(vm, state)

    PullToRefreshBox(
        isRefreshing = state.syncing,
        onRefresh = { vm.content.requestDeepRefresh() },
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            // ⚠️ حين لا شبكة أصلاً يظهر SavedOnlyBar وحده: كان الشريطان
            // يتكدّسان معاً — رسالتا انقطاع متلاصقتان بنفس اللون والأيقونة —
            // و«إعادة المحاولة» بلا شبكة عبث. شريط الخطأ لفشل المزامنة
            // والشبكة موجودة (عطل خادم ونحوه) فقط.
            if (state.offline && state.error != null && online) {
                item { OfflineBanner(state.error) { vm.content.requestDeepRefresh() } }
            }

            // 📴 «لا يوجد إنترنت — أظهر المحفوظ فقط»: مفتاحٌ واحد بدل نقرةٍ
            // تنتهي بخطأ تشغيل على درسٍ غير منزَّل (انظر OfflineOnly.kt).
            item { SavedOnlyBar(vm) }

            // 🔔 **الطبقة المستمرّة** من تذكير التحديث.
            //
            // بقيّة الطبقات كلّها مؤقّتة: الإشعار يمرّ ويُمسح، والشاشة الكاملة
            // لا تعود قبل ٢٤ ساعة، وتذكير الدرس مرّتان في اليوم. فمن أغلق
            // الجميع بقي على نسخته أسابيع بلا أثرٍ يذكّره.
            //
            // وهذا الشريط لا يزول ما دامت النسخة قديمة — لكنّه **صغير ولا
            // يحجب شيئاً**: سطرٌ واحد فوق المحتوى. الإلحاح في البقاء لا في
            // الحجم، وهي الموازنة التي تجعله تذكيراً لا إزعاجاً.
            item { UpdateBanner(vm) }

            item(key = "home-search-entry") { HomeSearchEntry { vm.open(Route.Search()) } }

            // ▶️ أوّل درس يراه المستمع: الدرس الذي تركه في منتصفه. نقرة واحدة
            // تعيده إلى الثانية نفسها، ولا تظهر البطاقة إن لم يكن هناك ما
            // يُتابَع (انظر `resumeItemOf`).
            if (resume != null) {
                item(key = "resume") { ResumeCard(vm, resume) }
            }

            item(key = "home-mushafak") { MushafakButton(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) }
            item(key = "home-archive-doors") { HomeArchiveDoors(vm) }

            // يسقط وِرد اليوم في وضع «المحفوظ فقط» إن لم يكن منزَّلاً:
            // بطاقةٌ كبيرة نقرتها تنتهي بخطأ تشغيل أسوأ من غيابها.
            if (ward != null && (savedIds == null || ward.id in savedIds)) {
                item(key = "ward") { DailyWardCard(vm, ward, feed) }
            }

            // 📬 «ما يخصّني» — بطاقات مكتوبة بدل أيقونات الشريط العلوي.
            // تحت الوِرد (لا فوقه) تخفيفاً لأعلى الشاشة — بلا حذف شيء.
            item { HomeInboxCards(vm) }

            // إجراءات سريعة: إذاعة منبر، وضع القيادة، حصادك.
            item { QuickActions(vm) }

            // تلميحات إرشادية للمستخدم الجديد (تظهر مرة واحدة).
            item {
                HintCard(
                    vm = vm,
                    hintKey = "library_tab",
                    icon = Icons.Filled.Folder,
                    text = "كل الأقسام والسلاسل تجدها في تبويب «المكتبة» أسفل الشاشة.",
                    actionLabel = "فتح المكتبة",
                    onAction = { vm.openRoot(Route.Library) },
                )
            }
            // تلميح «حول» — تذكير خفيف لمرة واحدة، لا يظهر في الوهلة الأولى
            // بل بعد مدة قصيرة من أول فتح للتطبيق، ثم يختفي ذاتياً كالبقية.
            item {
                var aboutHintReady by androidx.compose.runtime.saveable.rememberSaveable {
                    androidx.compose.runtime.mutableStateOf(false)
                }
                androidx.compose.runtime.LaunchedEffect(Unit) {
                    if (vm.store.hintSeen("about_intro")) return@LaunchedEffect
                    val elapsed = System.currentTimeMillis() - vm.store.firstOpenMs()
                    val waitMs = 3 * 60_000L - elapsed
                    if (waitMs > 0) kotlinx.coroutines.delay(waitMs)
                    aboutHintReady = true
                }
                if (aboutHintReady) {
                    HintCard(
                        vm = vm,
                        hintKey = "about_intro",
                        icon = Icons.Filled.Info,
                        text = "اطّلع على «حول التطبيق» من الإعدادات لمعرفة المزيد عنا: نسخة الويب، قناتنا على يوتيوب، ومصدر التطبيق المفتوح.",
                        actionLabel = "فتح «حول»",
                        onAction = { vm.open(Route.About) },
                    )
                }
            }

            // ريلان ظاهران دائماً: «مختارات المنبر» ثم «الأكثر استماعاً هذا
            // الأسبوع» — والبقيّة خلف «المزيد» تخفيفاً للازدحام بلا حذف شيء.
            val alwaysShown = setOf(featuredRailTitle, trendingRailTitle)
            visibleRails.forEach { (title, lessons, showProgress) ->
                if (title !in alwaysShown) return@forEach
                if (title == featuredRailTitle) {
                    featuredRailItem(vm, title, lessons, playback)
                } else {
                    railItem(vm, title, lessons, playback, showProgress = showProgress)
                }
            }

            // ⤵️ «المزيد»: رأسٌ قابل للطيّ يخبّئ بقيّة الريلات و«مقترح لك».
            // حالته تُحفظ بكتابة صامتة فلا تُبطل remember(revision,…) للتطبيق.
            val hiddenRails = visibleRails.filter {
                it.first !in alwaysShown && it.second.isNotEmpty()
            }
            if (hiddenRails.isNotEmpty() || visibleFeed.isNotEmpty()) {
                item(key = "more-header") {
                    HomeMoreHeader(homeMoreExpandedState.value) {
                        val next = !homeMoreExpandedState.value
                        homeMoreExpandedState.value = next
                        vm.store.setHomeMoreExpanded(next)
                    }
                }
            }
            if (homeMoreExpandedState.value) {
                hiddenRails.forEach { (title, lessons, showProgress) ->
                    railItem(vm, title, lessons, playback, showProgress = showProgress)
                }
                if (visibleFeed.isNotEmpty()) {
                    item { RailHeader(feedTitle) }
                    // ⛔ لا يدخل `revision` في المفتاح: كان تبدّله (نبضتان كل خمس
                    // ثوانٍ أثناء التشغيل) يُتلف تركيبة كل صفّ ويعيد بناءها.
                    items(visibleFeed, key = { "feed-${it.id}" }) { lesson ->
                        AudioItem(vm, lesson, visibleFeed, playback, showActions = false)
                    }
                }
            }

            if (state.loading) {
                item {
                    Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            } else if (state.lessons.isEmpty()) {
                item {
                    Box(Modifier.fillMaxWidth().padding(top = 120.dp, start = 24.dp, end = 24.dp)) {
                        Text(
                            "يجب الاتصال بالإنترنت أول مرة لتحميل المحتوى. بعد ذلك يمكنك استخدام التطبيق دون إنترنت.",
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }
        }
    }
}

// ----------------------------------------------------------------------------
// ▶️ تابع من حيث وقفت
// ----------------------------------------------------------------------------

/// الدرس الذي تركه المستمع في منتصفه، بموضعه ومدّته.
class ResumeItem(val lesson: Lesson, val positionMs: Long, val durationMs: Long)

/**
 * ▶️ أحدث درس **لم يُكمَل** وله موضع استماع محفوظ.
 *
 * يستعمل نفس قاعدة اختيار الاستئناف البارد، دون عرض بديل إعادة التشغيل.
 *
 * ولا تُرجع شيئاً حين لا استماع سابق، ولا لدرسٍ اكتمل — سواء بعلامة «مكتمل»
 * المحفوظة أو بموضعٍ بلغ آخر نصف دقيقة من المدّة.
 */
private fun resumeItemOf(
    vm: AppViewModel,
    state: ContentState,
    savedOnly: Boolean,
): ResumeItem? {
    val lookup = vm.store.playableAudioSnapshot()
    return com.ali.menbaradkshk.media.selectLessonResumeTarget(
        vm.store.recentPlayedIds(), state.lessonById, vm.store.positions(), vm.store.durations(),
        vm.store.completedIds().toSet(), allowReplayFallback = false, savedOnly = savedOnly,
        localPath = { lookup(it)?.path },
    )?.let { ResumeItem(it.lesson, it.positionMs, it.durationMs) }
}

/** مدخل إلى البحث الأصلي؛ شريط الأدوات العام يبقى كما هو. */
@Composable
private fun HomeSearchEntry(onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(shape)
            .background(colors.surface)
            .border(1.dp, colors.outlineVariant, shape)
            .clickable(role = Role.Button, onClickLabel = "افتح البحث", onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Box(Modifier.size(38.dp).background(colors.primaryContainer, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Search, contentDescription = null, tint = colors.onPrimaryContainer,
                modifier = Modifier.size(21.dp))
        }
        Text("ابحث عن درس أو سلسلة", modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = colors.onSurfaceVariant,
            modifier = Modifier.size(17.dp))
    }
}

/** مداخل تكرّر طرق التبويب ولا تستبدلها. تُرصّ عمودياً عند ضيق العرض أو تكبير النص. */
@Composable
private fun HomeArchiveDoors(vm: AppViewModel) {
    val fontScale = LocalDensity.current.fontScale
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Box(Modifier.size(width = 3.dp, height = 19.dp)
                .background(MaterialTheme.colorScheme.secondary, RoundedCornerShape(2.dp)))
            Text("أبواب المنبر", style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface)
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val compact = maxWidth < 300.dp || fontScale > 1.25f
            val content: @Composable (Modifier) -> Unit = { tile ->
                ArchiveDoor(tile, Icons.Filled.FolderOpen, "المكتبة", "دروس وسلاسل", compact) { vm.openRoot(Route.Library) }
                ArchiveDoor(tile, Icons.Filled.Star, "الأذكار", "للوِرد اليومي", compact) { vm.openRoot(Route.Adhkar) }
                ArchiveDoor(tile, Icons.AutoMirrored.Filled.MenuBook, "المصحف", "للقراءة", compact) { vm.openRoot(Route.Quran) }
            }
            if (compact) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { content(Modifier.fillMaxWidth()) }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun ArchiveDoor(
    modifier: Modifier,
    icon: ImageVector,
    title: String,
    subtitle: String,
    compact: Boolean,
    open: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    val container = modifier.clip(shape).background(colors.surface)
        .border(1.dp, colors.outlineVariant, shape)
        .clickable(role = Role.Button, onClick = open)
        .heightIn(min = if (compact) 60.dp else 105.dp)
        .padding(horizontal = 10.dp, vertical = 12.dp)
    val mark: @Composable () -> Unit = {
        Box(
            Modifier.size(37.dp).background(colors.secondaryContainer, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = colors.onSecondaryContainer, modifier = Modifier.size(19.dp))
        }
    }
    val labels: @Composable () -> Unit = {
        Text(title, style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
        Text(subtitle, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
    }
    if (compact) {
        Row(container, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            mark()
            Column(Modifier.weight(1f)) { labels() }
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null,
                tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
    } else {
        Column(container, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            mark()
            Spacer(Modifier.height(4.dp))
            labels()
        }
    }
}

/** استعادة الموضع كما هو بعد اختيار الدرس؛ لا تظهر هذه البطاقة في حالة سجلّ فارغ. */
@Composable
private fun ResumeCard(vm: AppViewModel, item: ResumeItem) {
    val lesson = item.lesson
    // اسم القسم الفرعي في المفتاح: قد يصل بعد أوّل تركيب فيتحدّث العنوان معه.
    val sectionName = vm.content.state.collectAsState().value
        .subcategoryById[lesson.subcategoryId]?.name
    val title = remember(lesson.id, lesson.title, sectionName) { sectionAwareTitle(vm, lesson) }
    // «محراب الفجر»: نهاراً فجرٌ فاتح (نعناعيّ ← رمليّ) بنصٍّ زمرّديّ، وليلاً زمرّدٌ عميق بنصٍّ فاتح.
    val night = MaterialTheme.colorScheme.background.luminance() < .5f
    val ink = if (night) ArchivePlayerInk else Color.White           // لون رمز التشغيل داخل الدائرة
    val gold = if (night) ArchiveAmber else Gem500                  // الإبراز: دائرة التشغيل والشريط
    val ivory = if (night) Color(0xFFEAF3EE) else Color(0xFF0F3B2F) // العنوان والنصّ
    val muted = if (night) Color(0xFF9DB5AA) else Color(0xFF55625B)
    val label = if (night) ArchiveAmber else Gold800
    val heroBrush = if (night) Brush.linearGradient(listOf(NightEmerald, ArchivePlayerInk, Color(0xFF2A2A1C)))
        else Brush.linearGradient(listOf(DawnMint, ArchiveIvory, DawnSand))
    val trackColor = if (night) Color(0xFF4E6B60) else Color(0xFFCFC3AE)
    val minutes = (item.positionMs / 60_000L).toInt()
    val where = if (minutes >= 1) "تابع من الدقيقة $minutes" else "تابع من أوّله"
    val open = { vm.open(Route.Lesson(lesson.id, item.positionMs)) }

    Box(
        modifier = Modifier.fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(heroBrush)
            .border(1.dp, if (night) gold.copy(alpha = 0.26f) else Color(0xFFE2D7C3), RoundedCornerShape(22.dp))
            .clickable(role = Role.Button, onClickLabel = "تشغيل من حيث وقفت", onClick = open),
    ) {
        // علامة القوس والصفحة رسم هادئ غير وظيفي، لا صورة خلف نصوص المصحف.
        Canvas(Modifier.matchParentSize()) {
            val unit = minOf(size.width * 0.37f, size.height * 0.76f) / 64f
            val ox = -1f * unit
            val oy = (size.height - 64 * unit) / 2
            fun px(x: Float) = ox + x * unit
            fun py(y: Float) = oy + y * unit
            val arch = Path().apply {
                moveTo(px(8f), py(52f))
                lineTo(px(8f), py(37f))
                cubicTo(px(8f), py(21f), px(17f), py(12f), px(32f), py(6f))
                cubicTo(px(47f), py(12f), px(56f), py(21f), px(56f), py(37f))
                lineTo(px(56f), py(52f))
                cubicTo(px(47f), py(49f), px(39f), py(50f), px(32f), py(55f))
                cubicTo(px(25f), py(50f), px(17f), py(49f), px(8f), py(52f))
                moveTo(px(32f), py(28f))
                lineTo(px(32f), py(55f))
                moveTo(px(17f), py(34f))
                cubicTo(px(23f), py(33f), px(28f), py(36f), px(32f), py(40f))
                cubicTo(px(36f), py(36f), px(41f), py(33f), px(47f), py(34f))
            }
            drawPath(arch, color = gold.copy(alpha = 0.16f), style = Stroke(width = 1.1f * unit))
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 17.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("أكمل الاستماع", style = MaterialTheme.typography.labelLarge, color = label)
            Text(
                title,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = ivory,
                modifier = Modifier.fillMaxWidth(),
            )
            if (lesson.speaker.isNotBlank()) {
                Text(
                    lesson.speaker,
                    style = MaterialTheme.typography.bodySmall,
                    color = muted,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Text(where, style = MaterialTheme.typography.bodyMedium, color = ivory)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                // البطاقة نفسها فعل واحد ومقروء؛ لا زران متداخلان يكرران الإجراء.
                Box(Modifier.size(50.dp).background(gold, RoundedCornerShape(50)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = ink, modifier = Modifier.size(27.dp))
                }
            }
            if (item.durationMs > 0L) {
                Spacer(Modifier.height(3.dp))
                ClassicLinearProgress(
                    progress = progress(item.positionMs, item.durationMs),
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                    color = gold,
                    trackColor = trackColor,
                )
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.railItem(
    vm: AppViewModel,
    title: String,
    lessons: List<Lesson>,
    playback: PlaybackUiState,
    showProgress: Boolean = false,
) {
    if (lessons.isEmpty()) return
    item(key = "rail-$title") {
        Column(horizontalAlignment = Alignment.Start) {
            RailHeader(title)
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp),
            ) {
                items(lessons, key = { "$title-${it.id}" }) { lesson ->
                    AudioCard(vm, lesson, lessons, playback, showProgress = showProgress)
                }
            }
        }
    }
}

/// عنوان ريل «مختارات المنبر» — مكتوب مرّة واحدة كي يبقى الريل وبطاقته
/// المخصّصة مرتبطين ولو تغيّر العنوان.
const val featuredRailTitle = "مختارات المنبر ⭐"

/// عنوان ريل «الأكثر استماعاً هذا الأسبوع» — ثاني الريلين الظاهرين دائماً.
const val trendingRailTitle = "الأكثر استماعاً هذا الأسبوع 🔥"

/**
 * ⤵️ رأس «المزيد» — يطوي بقيّة ريلات الرئيسية ويفتحها.
 *
 * الرئيسية كانت ثمانية ريلات متتالية تُغرق الجديدَ والقديم معاً. صار الظاهر
 * دائماً: المتابعة والوِرد والمختارات والرائج، والبقيّة خلف هذا الرأس —
 * **بلا حذف أي ريل**. والحالة تُحفظ فمن فتحها مرّة تبقى مفتوحة له.
 */
@Composable
private fun HomeMoreHeader(expanded: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .6f))
            .clickable(onClick = onToggle)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (expanded) "أخفِ القوائم الإضافية" else "المزيد من القوائم",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )
        Icon(
            if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
            contentDescription = if (expanded) "طيّ" else "توسيع",
            tint = brandTintOnSurface(Teal),
        )
    }
}

/**
 * 📥 اقتراح تنزيل القسم المفضّل — **مرّة واحدة في العمر**.
 *
 * لجمهورٍ إنترنته ضعيف، أنفع نصيحة هي: نزّل ما تسمعه كثيراً وأنت متّصل.
 * يظهر الحوار من **الجلسة الثالثة** فصاعداً (⛔ لا في أوّل جلسة بعد
 * التثبيت)، ويقترح القسم الفرعيّ الأكثر زيارةً — أو أوّل متابعاته — الذي
 * فيه دروس غير منزَّلة. ومن ينزّل بنفسه أصلاً (عشرة دروس فأكثر) لا يُقترح
 * عليه شيء: هو لا يحتاج الدرس.
 */
@Composable
private fun SectionDownloadSuggestion(vm: AppViewModel, state: ContentState) {
    var suggestion by remember {
        mutableStateOf<Pair<Subcategory, List<Lesson>>?>(null)
    }
    LaunchedEffect(state.lessons.isEmpty()) {
        if (state.lessons.isEmpty()) return@LaunchedEffect
        if (vm.store.sectionDownloadOffered()) return@LaunchedEffect
        if (vm.store.appSessionCount() < 3) return@LaunchedEffect
        val found = withContext(Dispatchers.Default) {
            val downloaded = vm.downloads.all()
            // ينزّل بنفسه ⇒ لا وصاية عليه.
            if (downloaded.size >= 10) return@withContext null
            val visits = vm.store.subcategoryVisits()
            // الأكثر زيارةً (ثلاث زيارات فأكثر — أقلّ منها ليس «كثيراً»)،
            // ثم المتابعات. لا سجلّ كافياً ⇒ لا اقتراح أصلاً.
            val candidates = (
                visits.entries
                    .filter { it.value >= 3L }
                    .sortedByDescending { it.value }
                    .map { it.key } +
                    vm.store.followedSubcategories()
                ).distinct()
            for (subId in candidates) {
                val sub = state.subcategoryById[subId] ?: continue
                val lessons = state.lessons.filter {
                    it.subcategoryId == subId && it.audioUrl.isNotBlank()
                }
                if (lessons.isEmpty()) continue
                if (lessons.all { it.id in downloaded }) continue
                return@withContext sub to lessons
            }
            null
        } ?: return@LaunchedEffect
        // تُعلَّم «عُرض» فور العرض: مرّة واحدة في العمر مهما كان الجواب.
        vm.store.markSectionDownloadOffered()
        suggestion = found
    }
    suggestion?.let { (sub, lessons) ->
        // العدد المذكور هو **المتبقّي فعلاً** لا كل دروس القسم.
        val remaining = remember(sub.id) {
            val lookup = vm.store.playableAudioSnapshot()
            lessons.count { lookup(it.id) == null }
        }
        AlertDialog(
            onDismissRequest = { suggestion = null },
            icon = {
                Icon(
                    Icons.Filled.DownloadForOffline,
                    contentDescription = null,
                    tint = brandTintOnSurface(Teal),
                    modifier = Modifier.size(40.dp),
                )
            },
            title = { Text("للاستماع بلا إنترنت") },
            text = {
                Text(
                    "تستمع كثيراً إلى «${sub.name}» وفيه " +
                        "${com.ali.menbaradkshk.util.lessonsCountLabel(remaining)} " +
                        // الصفة تتبع المعدود: المثنّى «منزَّلين»، وجمع القلّة «منزَّلة»،
                        // وما فوق العشرة تمييزه مفرد فالصفة مفردة «منزَّل».
                        (when (remaining) {
                            2 -> "غير منزَّلين. "
                            in 3..10 -> "غير منزَّلة. "
                            else -> "غير منزَّل. "
                        }) +
                        "أتريد تنزيله كاملاً للاستماع بلا إنترنت؟ " +
                        "(يبدأ على الواي فاي فقط — لا يستهلك بيانات الجوّال.)",
                    textAlign = TextAlign.Center,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    suggestion = null
                    // wifiOnly إلزاماً: اقتراح تلقائي لم يطلبه المستخدم لا
                    // يستهلك بيانات جوّاله — المسار الموحّد نفسه (downloadLessons
                    // ← الطابور الخلفي) مع قيد شبكة غير محدودة لكل عناصره.
                    vm.downloadLessons(sub.name, lessons, wifiOnly = true)
                }) { Text("نعم، نزّله") }
            },
            dismissButton = {
                TextButton(onClick = { suggestion = null }) { Text("لاحقاً") }
            },
        )
    }
}

/// ريل «مختارات المنبر» ببطاقاته الكبيرة المكتوبة.
private fun androidx.compose.foundation.lazy.LazyListScope.featuredRailItem(
    vm: AppViewModel,
    title: String,
    lessons: List<Lesson>,
    playback: PlaybackUiState,
) {
    if (lessons.isEmpty()) return
    item(key = "rail-$title") {
        Column(horizontalAlignment = Alignment.Start) {
            RailHeader(title)
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp),
            ) {
                items(lessons, key = { "$title-${it.id}" }) { lesson ->
                    FeaturedCard(vm, lesson, lessons, playback)
                }
            }
        }
    }
}

/**
 * ⭐ بطاقة «مختارات المنبر» — **العنوان هو الصورة**.
 *
 * كانت البطاقة تملأ نفسها بأيقونة القسم العملاقة (نجمة أو كتاب) حين لا صورة
 * للدرس، وهو رمزٌ لا يعني شيئاً لمن ينظر: كل بطاقات القسم الواحد تتشابه فلا
 * يميّز بينها شيء. فحلّ محلّه **اسم الدرس بخطّ كبير داخل البطاقة**: عنوانٌ
 * يُقرأ خيرٌ من رمزٍ لا يدلّ.
 *
 * والخلفيّة لون القسم نفسه (هويّة `CategoryColors` بلا تغيير) مع تدرّج داكن
 * من الأسفل يضمن تباين النصّ الأبيض مهما فتح اللون — كما في بقيّة أسطح
 * التطبيق المتدرّجة (`SectionCard` و`DailyWardCard`).
 */
@Composable
private fun FeaturedCard(
    vm: AppViewModel,
    lesson: Lesson,
    playlist: List<Lesson>,
    playback: PlaybackUiState,
) {
    val accent = colorForCategory(lesson.categoryId)
    val active = playback.mediaId == lesson.id && lesson.id.isNotBlank()
    // العناوين الرقميّة الخام تُعرض باسم قسمها الفرعي (انظر sectionAwareTitle).
    // اسم القسم الفرعي في المفتاح: قد يصل بعد أوّل تركيب فيتحدّث العنوان معه.
    val sectionName = vm.content.state.collectAsState().value
        .subcategoryById[lesson.subcategoryId]?.name
    val title = remember(lesson.id, lesson.title, sectionName) { sectionAwareTitle(vm, lesson) }
    Box(
        modifier = Modifier
            .width(238.dp)
            .heightIn(min = 136.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.linearGradient(listOf(accent, Slate)))
            .clickable { vm.openPlayer(lesson, playlist) },
    ) {
        Box(
            Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color(0xCC000000)),
                    ),
                ),
        )
        Column(
            modifier = Modifier.align(Alignment.BottomStart).padding(14.dp),
        ) {
            Text(
                title,
                color = Color.White,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth(),
            )
            if (lesson.speaker.isNotBlank()) {
                Text(
                    lesson.speaker,
                    color = Color.White.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        if (active) {
            Icon(
                Icons.Filled.PlayCircleFilled,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.align(Alignment.TopEnd).padding(10.dp).size(26.dp),
            )
        }
    }
}

/**
 * 📬 بطاقات «ما يخصّني»: الإشعارات والتنزيلات — **بأسمائها مكتوبة**.
 *
 * كانت هذه المداخل أيقونات في الشريط العلويّ (سبع أيقونات بلا كلمة واحدة،
 * تزاحم العنوان حتى يكاد يُقصّ). وجمهور التطبيق لا يفكّ رموز الأيقونات، فما
 * لا اسم له لا يُفتح. البطاقة هنا: أيقونة كبيرة واسمٌ تحتها، وشارة العدد غير
 * المقروء على «الإشعارات» كما كانت على الجرس تماماً.
 */
@Composable
private fun HomeInboxCards(vm: AppViewModel) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        StreakLine(vm)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NotificationsCard(vm, Modifier.weight(1f))
            InboxCard(
                icon = Icons.Filled.Download,
                label = "تنزيلاتي",
                // درجة فاتحة على أسطح السمة الداكنة (انظر brandTintOnSurface).
                tint = brandTintOnSurface(OrangeBrand),
                modifier = Modifier.weight(1f),
                onClick = { vm.open(Route.Downloads) },
            )
        }
    }
}

/// سطر السلسلة 🔥 — كان شريحة برقمٍ مجرّد في الشريط العلويّ لا يُفهم معناها،
/// فصار جملةً مكتوبة في المتن. يظهر من يومين فصاعداً، والنقر يفتح «حصادك».
@Composable
private fun StreakLine(vm: AppViewModel) {
    val revision by vm.store.revision.collectAsState()
    val streak = remember(revision) { vm.store.streakDays() }
    if (streak < 2) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable { vm.open(Route.Stats) }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Filled.LocalFireDepartment,
            contentDescription = null,
            tint = Gold,
            modifier = Modifier.size(26.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            "سلسلتك: ${arabicCountLabel(streak, "يومٌ واحد", "يومان", "أيام", "يوماً")}",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun NotificationsCard(vm: AppViewModel, modifier: Modifier = Modifier) {
    val items by vm.notifications.collectAsState()
    val revision by vm.store.revision.collectAsState()
    val unread = remember(items, revision) {
        val lastSeen = vm.store.notificationLastSeenMs()
        visibleNotifications(vm, items).count { it.createdAtMs > lastSeen }
    }
    InboxCard(
        icon = Icons.Filled.NotificationsNone,
        label = "الإشعارات",
        tint = brandTintOnSurface(Teal),
        badge = if (unread > 0) "$unread" else null,
        modifier = modifier,
        onClick = { vm.open(Route.Notifications) },
    )
}

/// بطاقة واحدة: أيقونة كبيرة والاسم مكتوب تحتها، وهدف لمسٍ يفوق ٤٨dp بكثير.
@Composable
private fun InboxCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    modifier: Modifier = Modifier,
    badge: String? = null,
    onClick: () -> Unit,
) {
    androidx.compose.material3.Card(
        modifier = modifier.heightIn(min = 96.dp).clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            if (badge != null) {
                androidx.compose.material3.BadgedBox(
                    badge = { androidx.compose.material3.Badge { Text(badge) } },
                ) {
                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(34.dp))
                }
            } else {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(34.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text(
                label,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/// حالة «القائمة فارغة» مفرّقة إلى ثلاث: أثناء التحميل مؤشّر دوّار، وعند انقطاع
/// الاتصال رسالة الاتصال مع «إعادة المحاولة»، وغير ذلك رسالة الفراغ الصحيحة —
/// كي لا يُنسب الفراغ للإنترنت وهو محمّل أصلاً أو ما زال قيد التحميل.
@Composable
private fun EmptyOrLoadingState(
    loading: Boolean,
    offline: Boolean,
    offlineMessage: String,
    emptyMessage: String,
    onRetry: () -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxWidth().padding(top = 80.dp, start = 24.dp, end = 24.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        when {
            loading -> CircularProgressIndicator()
            offline -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    offlineMessage,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyLarge,
                )
                Spacer(Modifier.height(10.dp))
                TextButton(onClick = onRetry) { Text("إعادة المحاولة") }
            }

            else -> Text(
                emptyMessage,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}

@Composable
private fun RailHeader(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 8.dp),
    )
}

@Composable
private fun QuickActions(vm: AppViewModel) {
    LazyRow(
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // درجات فاتحة على أسطح السمة الداكنة (انظر brandTintOnSurface).
        item { QuickChip(Icons.Filled.Radio, "إذاعة منبر", brandTintOnSurface(Teal)) { vm.open(Route.Radio) } }
        item { QuickChip(Icons.Filled.DirectionsCar, "وضع القيادة", brandTintOnSurface(BlueBrand)) { vm.open(Route.Car) } }
        item { QuickChip(Icons.Filled.Insights, "حصادك", brandTintOnSurface(OrangeBrand)) { vm.open(Route.Stats) } }
        // ⛔ «تنزيلاتي» ليست هنا عمداً: مكانها **صفّ أدوات الشريط العلوي**
        // مع البحث والإشعارات والمساهمات (قرار صريح من صاحب التطبيق).
        // هذه الشرائح لمداخل الاستماع، وتلك لمداخل «ما يخصّني».
    }
}

@Composable
private fun QuickChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
) {
    AssistChip(
        onClick = onClick,
        label = { Text(label) },
        leadingIcon = { Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp)) },
    )
}

@Composable
private fun DailyWardCard(vm: AppViewModel, ward: Lesson, feed: List<Lesson>) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier.fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp)
            .clip(shape)
            .background(colors.surfaceContainer)
            .clickable(role = Role.Button) { vm.openPlayer(ward, listOf(ward) + feed) }
            .heightIn(min = 68.dp)
            .padding(horizontal = 13.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("وِرد اليوم", color = colors.secondary, style = MaterialTheme.typography.labelLarge)
        Text(
            ward.displayTitle,
            color = colors.onSurface,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier.size(36.dp).background(colors.secondaryContainer, RoundedCornerShape(50)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.WbSunny, contentDescription = null, tint = colors.onSecondaryContainer, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.weight(1f))
            Icon(Icons.Filled.PlayCircleFilled, contentDescription = null, tint = colors.primary, modifier = Modifier.size(30.dp))
        }
    }
}

// ----------------------------------------------------------------------------
// المكتبة (الأقسام) — التغيير الوحيد المُبقى: الأقسام صفحة مستقلة عن الرئيسية.
// ----------------------------------------------------------------------------

@Composable
fun LibraryScreen(vm: AppViewModel, state: ContentState) {
    // عدّ الفروع مرّة لكل تغيّر محتوى: المسح داخل الصفّ كان يعيد مسح كل
    // الفروع لكل بطاقة قسم في كل إعادة تركيب.
    val counts = remember(state.subcategories) {
        state.subcategories.groupingBy(Subcategory::categoryId).eachCount()
    }
    // 📴 «المحفوظ فقط»: لا يبقى إلا قسمٌ فيه درسٌ منزَّل فعلاً — فتحُ قسمٍ
    // فارغ بلا إنترنت طريقٌ مسدود لا فائدة في عرضه.
    val savedIds = rememberSavedOnlyIds(vm)
    val categories = remember(state.categories, state.lessons, savedIds) {
        if (savedIds == null) {
            state.categories
        } else {
            val withSaved = state.lessons
                .filter { it.id in savedIds }
                .mapTo(HashSet()) { it.categoryId }
            state.categories.filter { it.id in withSaved }
        }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { SavedOnlyBar(vm) }
        item(key = "library-mushafak") { MushafakButton() }
        items(categories, key = Category::id) { category ->
            val count = counts[category.id] ?: 0
            SectionCard(
                categoryId = category.id,
                name = category.name,
                subtitle = if (count > 0) subcategoriesCountLabel(count) else null,
                onClick = { vm.open(Route.Category(category.id)) },
            )
        }
        // كانت الشاشة تبقى بيضاء أثناء التحميل، ورسالة الفراغ تطلب سحباً
        // للتحديث لا وجود له في هذا التبويب — فوُحِّدت مع الشاشتين الشقيقتين.
        if (categories.isEmpty()) {
            item {
                EmptyOrLoadingState(
                    // في وضع «المحفوظ فقط» الفراغ ليس فراغ محتوى ولا انقطاع
                    // شبكة: لم يُحفظ شيء بعد، وهذا ما يجب أن يُقال.
                    loading = state.loading && savedIds == null,
                    offline = state.offline && savedIds == null,
                    offlineMessage = "يجب الاتصال بالإنترنت أول مرة لتحميل الأقسام. بعد ذلك يمكنك التصفّح دون إنترنت.",
                    emptyMessage = if (savedIds != null) {
                        "لا يوجد درس محفوظ على جهازك بعد. حمّل دروساً وأنت متصل لتسمعها بلا إنترنت."
                    } else {
                        "لا توجد أقسام."
                    },
                    onRetry = { vm.content.requestDeepRefresh() },
                )
            }
        }
    }
}

// ----------------------------------------------------------------------------
// شاشة الأقسام الفرعية (SubcategoriesScreen في الأصل)
// ----------------------------------------------------------------------------

@Composable
fun CategoryScreen(vm: AppViewModel, categoryId: String, state: ContentState) {
    val revision by vm.store.revision.collectAsState()
    val subs = remember(revision, state.subcategories) { vm.content.subcategoriesForCategory(categoryId) }
    var certificateFor by remember { mutableStateOf<Subcategory?>(null) }

    if (subs.isEmpty()) {
        EmptyOrLoadingState(
            loading = state.loading,
            // رسالة الاتصال لا تصحّ إلا حين لا نسخة محفوظة أصلاً؛ ومع وجود نسخة
            // يكون الفراغ فراغ قسم لا انقطاع شبكة.
            offline = state.offline && state.subcategories.isEmpty(),
            offlineMessage = "يجب الاتصال بالإنترنت أول مرة لتحميل الأقسام. بعد ذلك يمكنك التصفّح دون إنترنت.",
            emptyMessage = "لا توجد أقسام فرعية في هذا القسم.",
            onRetry = { vm.content.requestDeepRefresh() },
        )
        return
    }

    val accent = colorForCategory(categoryId)
    val bulk by vm.bulkDownload.collectAsState()
    // تقدّم السلاسل وحالة المتابعة تُحسب مرّة واحدة للقسم كلّه: كانت تُستدعى
    // داخل كل عنصر بلا `remember`، و`seriesProgress` يرشّح الدروس ويفكّ
    // «المكتملة» من JSON في كل نداء — أي n مرّة مع كل إعادة تركيب.
    val progressBySub = remember(revision, state.lessons, subs) {
        subs.associate { it.id to vm.content.seriesProgress(it.id) }
    }
    val followedSubs = remember(revision) { vm.store.followedSubcategories().toSet() }
    LazyColumn(
        contentPadding = PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            HintCard(
                vm = vm,
                hintKey = "follow_subcategory",
                icon = Icons.Filled.NotificationsActive,
                text = "اضغط جرس أي قسم فرعي لمتابعته — يصلك إشعار بكل درس جديد فيه.",
            )
        }
        // تحميل القسم الرئيسي كاملاً (بكل أقسامه الفرعية) دفعة واحدة.
        item {
            val categoryLessons = remember(revision, state.lessons) {
                vm.content.lessonsForCategory(categoryId)
            }
            val active = bulk != null
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                if (active) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("${bulk?.done}/${bulk?.total}", style = MaterialTheme.typography.bodyMedium)
                        // موقوف ⇒ لا دوّار: الدوّار المتحرّك بلا تقدّم يوحي بعمل جارٍ.
                        if (bulk?.paused == true) {
                            Icon(
                                Icons.Filled.PauseCircleFilled,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        } else {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        }
                        Text(
                            bulk?.label.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        DownloadQueueControls(vm)
                    }
                }
                // ⚠️ الزرّ يبقى ظاهراً ولو كان الطابور يعمل: `downloadLessons`
                // تُلحق بالطابور الجاري وتُسقط المكرّر أصلاً، وكان إخفاؤه يمنع
                // إضافة قسم كامل حتى ينتهي كلّ ما يجري — ولو كان درساً واحداً
                // من قسم آخر على شبكة بطيئة.
                DownloadAllButton(
                    text = if (active) {
                        "أضِف القسم كاملاً إلى الطابور"
                    } else {
                        "تحميل القسم كاملاً (${lessonsCountLabel(categoryLessons.size)})"
                    },
                    enabled = categoryLessons.isNotEmpty(),
                    onClick = {
                        val name = state.categoryById[categoryId]?.name ?: "القسم"
                        vm.requestBulkDownload(name, categoryLessons)
                    },
                )
            }
        }
        // ⛔ لا `revision` في المفتاح — تبدّله كان يهدم تركيبة كل عنصر.
        items(subs, key = { it.id }) { sub ->
            val (done, total) = progressBySub[sub.id] ?: (0 to 0)
            val complete = total > 0 && done >= total
            val ratio = if (total > 0) done.toFloat() / total else 0f
            val following = sub.id in followedSubs
            Box(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .fillMaxWidth()
                    .background(Brush.linearGradient(listOf(accent, Slate)), RoundedCornerShape(12.dp)),
            ) {
                Column {
                    Column(
                        modifier = Modifier
                            .clickable { vm.open(Route.Subcategory(sub.id)) }
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            sub.name,
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (total > 0) {
                            Text(
                                if (complete) "أتممت السلسلة ✓" else "$done من $total",
                                color = Color.White.copy(alpha = 0.75f),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                iconForCategory(categoryId),
                                contentDescription = null,
                                tint = if (complete) PositiveOnDark else GoldOnDark,
                            )
                            Spacer(Modifier.weight(1f))
                            IconButton(onClick = {
                                vm.toggleFollow(sub.id)
                                vm.showMessage(
                                    when {
                                        following -> "أُلغيت متابعة «${sub.name}»"
                                        // لا اشتراك يقع والإشعارات موقوفة،
                                        // فالوعد كان يكذب على من أوقفها.
                                        !vm.store.notificationsEnabled() ->
                                            "فعِّل الإشعارات لتصلك دروس «${sub.name}» الجديدة"
                                        else -> "ستصلك إشعارات دروس «${sub.name}» الجديدة"
                                    },
                                )
                            }) {
                                Icon(
                                    if (following) Icons.Filled.NotificationsActive else Icons.Filled.NotificationsNone,
                                    contentDescription = if (following) "إلغاء متابعة القسم" else "متابعة القسم",
                                    tint = Color.White,
                                )
                            }
                            if (complete) {
                                IconButton(onClick = { certificateFor = sub }) {
                                    Icon(
                                        Icons.Filled.WorkspacePremium,
                                        contentDescription = "شهادة الإتمام",
                                        tint = GoldOnDark,
                                    )
                                }
                            }
                        }
                    }
                    if (total > 0) {
                        ClassicLinearProgress(
                            progress = ratio,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
                                .height(6.dp),
                            color = if (complete) PositiveOnDark else GoldOnDark,
                            trackColor = Color.White.copy(alpha = 0.24f),
                        )
                    }
                }
            }
        }
    }

    certificateFor?.let { sub ->
        CompletionCertificateDialog(
            vm = vm,
            subcategory = sub,
            onDismiss = { certificateFor = null },
        )
    }
}

/**
 * 🎓 حوار شهادة الإتمام — يُفتح من زرّ الشهادة في قائمة الأقسام، **ويُعاد
 * استعماله حرفياً** حواراً للاحتفال التلقائيّ عند إتمام آخر درس في قسم
 * (انظر `AppViewModel.celebration`) — [celebratory] يبدّل الصياغة وحدها.
 *
 * «شارك الإنجاز» يولّد **صورة شهادة محليّاً** (Bitmap بألوان الهوية: الاسم إن
 * وُجد، اسم القسم، عدد الدروس، أيقونة التطبيق) ويشاركها بآليّة FileProvider
 * القائمة نفسها — وإن تعذّر الرسم لأيّ سبب ارتدّت المشاركة نصّاً بلا انهيار.
 */
@Composable
fun CompletionCertificateDialog(
    vm: AppViewModel,
    subcategory: Subcategory,
    onDismiss: () -> Unit,
    celebratory: Boolean = false,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val lessonsCount = remember(subcategory.id) {
        vm.content.seriesProgress(subcategory.id).second
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Filled.WorkspacePremium, contentDescription = null, tint = GoldOnDark, modifier = Modifier.size(64.dp))
                Spacer(Modifier.height(12.dp))
                Text(
                    if (celebratory) "أتممتَ «${subcategory.name}» كاملاً 🎉" else "شهادة إتمام",
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    if (celebratory) {
                        "استمعتَ إلى دروس السلسلة كلّها — هنيئاً لك."
                    } else {
                        "أتممت الاستماع إلى سلسلة\n«${subcategory.name}»"
                    },
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyLarge,
                )
                Spacer(Modifier.height(6.dp))
                Text("نسأل الله لك العلم النافع 🌿", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                // في نطاق الـViewModel لا التركيبة: الحوار يُغلق قبل أن تكتمل
                // المشاركة، ونطاقه يُلغى معه.
                val userName = vm.store.submitterName()
                vm.viewModelScope.launch {
                    shareCompletionCertificate(
                        context = context,
                        userName = userName,
                        sectionName = subcategory.name,
                        lessonsCount = lessonsCount,
                    )
                }
            }) { Text(if (celebratory) "شارك الإنجاز" else "مشاركة") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إغلاق") }
        },
    )
}

/// نصّ الدعوة المصاحب للشهادة — واحد للمسارين (صورة أو نصّ خالص).
private fun certificateShareText(sectionName: String): String =
    // سطر التطبيق يجعل الشهادة دعوةً لمن يقرأها. «إليها» عائدة على
    // السلسلة (مؤنّثة)، واسم التطبيق مرّة واحدة لا في سطرين متتاليين.
    "أتممتُ سلسلة «$sectionName» في تطبيق «منبر ادكصهك» 🎓\n" +
        "استمع إليها من هنا:\n" +
        "https://play.google.com/store/apps/details?id=com.ali.menbaradkshk"

/// يرسم صورة الشهادة ويشاركها؛ الفشل في أي خطوة يرتدّ إلى مشاركة النصّ.
///
/// ⚠️ الرسم (١٠٨٠×١٣٥٠) وضغط PNG والكتابة على القرص على IO: كانت كلّها في
/// `onClick` على خيط الواجهة فتجمّد الشاشة لحظةً على الأجهزة الضعيفة — النمط
/// نفسه الذي عُولج في `shareLessonPayload`.
private suspend fun shareCompletionCertificate(
    context: android.content.Context,
    userName: String,
    sectionName: String,
    lessonsCount: Int,
) {
    val text = certificateShareText(sectionName)
    val intent = withContext(Dispatchers.IO) { runCatching {
        val bitmap = drawCertificateBitmap(context, userName, sectionName, lessonsCount)
        val directory = java.io.File(context.cacheDir, "share").apply { mkdirs() }
        val file = java.io.File(directory, "شهادة إتمام.png")
        file.outputStream().use { out ->
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
        }
        bitmap.recycle()
        val uri = androidx.core.content.FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(android.content.Intent.EXTRA_STREAM, uri)
            putExtra(android.content.Intent.EXTRA_TEXT, text)
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }.getOrElse {
        android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_TEXT, text)
        }
    } }
    runCatching {
        context.startActivity(android.content.Intent.createChooser(intent, "مشاركة"))
    }
}

/**
 * 🖼️ رسم صورة الشهادة محليّاً — **بألوان الهوية حصراً** (حبر ليليّ + ذهب +
 * جوهر سماويّ من Theme.kt) وبأيقونة التطبيق نفسها. لا شبكة ولا مكتبات.
 */
private fun drawCertificateBitmap(
    context: android.content.Context,
    userName: String,
    sectionName: String,
    lessonsCount: Int,
): android.graphics.Bitmap {
    val width = 1080
    val height = 1350
    val bitmap = android.graphics.Bitmap.createBitmap(
        width, height, android.graphics.Bitmap.Config.ARGB_8888,
    )
    val canvas = android.graphics.Canvas(bitmap)
    val centerX = width / 2f

    // الخلفيّة: تدرّج الحبر الليليّ نفسه المشتقّ من أيقونة التطبيق.
    val background = android.graphics.Paint().apply {
        shader = android.graphics.LinearGradient(
            0f, 0f, 0f, height.toFloat(),
            Ink800.toArgb(),
            Ink600.toArgb(),
            android.graphics.Shader.TileMode.CLAMP,
        )
    }
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), background)

    // إطار ذهبيّ مزدوج — بساطة الهوية: خطّان لا زخرفة.
    val gold = Gold400.toArgb()
    val frame = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE
        color = gold
        strokeWidth = 6f
    }
    canvas.drawRoundRect(40f, 40f, width - 40f, height - 40f, 36f, 36f, frame)
    frame.strokeWidth = 2f
    canvas.drawRoundRect(58f, 58f, width - 58f, height - 58f, 28f, 28f, frame)

    // أيقونة التطبيق في الأعلى.
    runCatching {
        androidx.core.content.ContextCompat.getDrawable(
            context, com.ali.menbaradkshk.R.mipmap.ic_launcher,
        )?.let { drawable ->
            val size = 180
            val left = (width - size) / 2
            drawable.setBounds(left, 120, left + size, 120 + size)
            drawable.draw(canvas)
        }
    }

    fun textPaint(sizePx: Float, colorInt: Int, bold: Boolean) =
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = android.graphics.Paint.Align.CENTER
            textSize = sizePx
            color = colorInt
            typeface = if (bold) {
                android.graphics.Typeface.create(
                    android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD,
                )
            } else {
                android.graphics.Typeface.DEFAULT
            }
        }

    val white = android.graphics.Color.WHITE
    val soft = android.graphics.Color.argb(200, 255, 255, 255)
    canvas.drawText("منبر ادكصهك", centerX, 400f, textPaint(52f, soft, false))
    canvas.drawText("شهادة إتمام", centerX, 520f, textPaint(88f, gold, true))
    var y = 660f
    if (userName.isNotBlank()) {
        canvas.drawText(userName, centerX, y, textPaint(64f, white, true))
        y += 110f
    }
    canvas.drawText("أتمّ الاستماع إلى سلسلة", centerX, y, textPaint(48f, soft, false))
    y += 110f
    // اسم القسم قد يطول — يُقسم على سطرين عند الحاجة بقصٍّ بسيط على الكلمات.
    val namePaint = textPaint(66f, white, true)
    val name = "«$sectionName»"
    if (namePaint.measureText(name) <= width - 160f) {
        canvas.drawText(name, centerX, y, namePaint)
        y += 120f
    } else {
        val words = name.split(' ')
        val first = StringBuilder()
        var index = 0
        while (index < words.size) {
            val next = if (first.isEmpty()) words[index] else "$first ${words[index]}"
            if (namePaint.measureText(next) > width - 160f) break
            first.setLength(0)
            first.append(next)
            index++
        }
        canvas.drawText(first.toString(), centerX, y, namePaint)
        y += 90f
        canvas.drawText(
            words.drop(index).joinToString(" "), centerX, y, namePaint,
        )
        y += 120f
    }
    if (lessonsCount > 0) {
        canvas.drawText(
            "كاملةً — ${arabicCountLabel(lessonsCount, "درسٌ واحد", "درسان", "دروس", "درساً")}",
            centerX, y, textPaint(48f, soft, false),
        )
        y += 130f
    }
    canvas.drawText("نسأل الله له العلم النافع 🌿", centerX, y, textPaint(44f, gold, false))
    canvas.drawText(
        "play.google.com/store/apps/details?id=com.ali.menbaradkshk",
        centerX, height - 110f, textPaint(28f, soft, false),
    )
    return bitmap
}

// ----------------------------------------------------------------------------
// شاشة دروس قسم فرعي (LessonsScreen في الأصل)
// ----------------------------------------------------------------------------

@Composable
fun LessonsScreen(vm: AppViewModel, subcategoryId: String, playback: PlaybackUiState) {
    val revision by vm.store.revision.collectAsState()
    val content by vm.content.state.collectAsState()
    val sub = content.subcategoryById[subcategoryId]
    val all = remember(revision, content.lessons) { vm.content.lessonsForSubcategory(subcategoryId) }
    // 📴 «المحفوظ فقط» — بلا إنترنت لا يظهر إلا ما يعمل بالنقر فعلاً.
    val lessons = rememberSavedOnly(vm, all)
    val bulk by vm.bulkDownload.collectAsState()
    var newestFirst by rememberSaveable(subcategoryId) { mutableStateOf(false) }
    val ordered = remember(lessons, newestFirst) { if (newestFirst) lessons.reversed() else lessons }
    // قراءة خريطة التنزيلات مرّة واحدة: `isDownloaded` لكل درس كان يفكّ خريطة
    // JSON كاملةً من التفضيلات، أي n تحليلاً كاملاً على خيط الواجهة.
    // ⚠️ العدّ والتحميل الجماعيّ على القائمة **الكاملة** لا المرشَّحة: ترشيح
    // العرض شأن الشاشة، أمّا «تنزيل كل دروس القسم» فيجب أن يبقى معناه كل
    // الدروس وإلّا صار زرّاً لا يفعل شيئاً.
    // ⚠️ العدّ على خيط الإدخال/الإخراج لا أثناء التركيب: فكّ JSON + `isFile`
    // لكل درس كان يقع على خيط الواجهة مع **كل** نبضة `revision` (كل قلب وكل
    // تلميح) — نفس علاج rememberSavedOnlyIds في OfflineOnly.kt.
    var downloadedCount by remember { mutableIntStateOf(0) }
    LaunchedEffect(revision, all) {
        downloadedCount = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val lookup = vm.store.playableAudioSnapshot()
            all.count { lookup(it.id) != null }
        }
    }
    // القسم الرئيسي قد لا يكون قد وصل بعد (رابط عميق/إشعار قبل اكتمال
    // المزامنة)، فالزرّ يُعطَّل بدل أن يبتلع الضغطة صامتاً.
    val parentId = sub?.categoryId?.takeIf { it.isNotBlank() }

    LazyColumn(contentPadding = PaddingValues(vertical = 10.dp)) {
        item {
            HintCard(
                vm = vm,
                hintKey = "bulk_download",
                icon = Icons.Filled.DownloadForOffline,
                text = "يمكنك تنزيل كل دروس هذا القسم دفعة واحدة للاستماع دون إنترنت — من الزر أدناه.",
            )
        }
        // تشغيل القسم كاملاً، تشغيل عشوائي، وفرز الدروس.
        if (ordered.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AssistChip(
                        onClick = { vm.openPlayer(ordered.first(), ordered) },
                        leadingIcon = { Icon(Icons.Filled.PlayCircleFilled, null, tint = Teal, modifier = Modifier.size(20.dp)) },
                        label = { Text("تشغيل الكل") },
                    )
                    AssistChip(
                        onClick = {
                            val shuffled = ordered.shuffled()
                            vm.openPlayer(shuffled.first(), shuffled)
                        },
                        leadingIcon = { Icon(Icons.Filled.Shuffle, null, tint = BlueBrand, modifier = Modifier.size(20.dp)) },
                        label = { Text("عشوائي") },
                    )
                    Spacer(Modifier.weight(1f))
                    // الحال مكتوبة والخيارات مكتوبة (انظر `SortChip`).
                    SortChip(
                        currentIndex = if (newestFirst) 0 else 1,
                        options = listOf("الأحدث أولاً", "الأقدم أولاً"),
                        onSelect = { index -> newestFirst = index == 0 },
                    )
                }
            }
        }
        item {
            val active = bulk != null
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                if (active) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("${bulk?.done}/${bulk?.total}", style = MaterialTheme.typography.bodyMedium)
                        if (bulk?.paused == true) {
                            Icon(
                                Icons.Filled.PauseCircleFilled,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        } else {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        }
                        Text(
                            bulk?.label.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        DownloadQueueControls(vm)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // ⚠️ الزرّ يبقى ظاهراً ولو كان الطابور يعمل: `downloadLessons`
                    // تُلحق بالطابور الجاري وتُسقط المكرّر أصلاً، وكان إخفاؤه
                    // يمنع إضافة قسم كامل حتى ينتهي كلّ ما يجري — ولو كان
                    // درساً واحداً من قسم آخر على شبكة بطيئة.
                    DownloadAllButton(
                        text = when {
                            active -> "أضِف دروس القسم إلى الطابور"
                            downloadedCount > 0 -> "تنزيل الكل ($downloadedCount/${all.size} محمّل)"
                            else -> "تنزيل كل دروس القسم"
                        },
                        enabled = all.isNotEmpty(),
                        onClick = { vm.requestBulkDownload(sub?.name ?: "القسم", all) },
                    )
                    Spacer(Modifier.weight(1f))
                    IconButton(
                        onClick = { parentId?.let { vm.open(Route.Category(it)) } },
                        enabled = parentId != null,
                    ) {
                        Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = "القسم الرئيسي")
                    }
                }
            }
        }
        if (lessons.isEmpty()) {
            item {
                // فراغُ «المحفوظ فقط» ليس فراغ قسم: نقول للمستخدم ما جرى بدل
                // أن يظنّ القسم خالياً.
                val savedOnlyEmpty = all.isNotEmpty()
                EmptyOrLoadingState(
                    loading = content.loading && !savedOnlyEmpty,
                    // مع وجود دروس محفوظة يكون القسم فارغاً فعلاً لا الاتصال منقطعاً.
                    offline = content.offline && content.lessons.isEmpty(),
                    offlineMessage = "يجب الاتصال بالإنترنت أول مرة لتحميل الدروس. بعد ذلك يمكنك الاستماع دون إنترنت.",
                    emptyMessage = if (savedOnlyEmpty) {
                        "لا يوجد درس محفوظ من هذا القسم على جهازك."
                    } else {
                        "لا توجد دروس في هذا القسم."
                    },
                    onRetry = { vm.content.requestDeepRefresh() },
                )
            }
        } else {
            // ⛔ لا `revision` في المفتاح — يهدم تركيبة الصفّ ويغلق قائمة
            // «إيقاف/إلغاء» المفتوحة. `AudioItem` يقرأ `revision` بنفسه.
            items(ordered, key = { it.id }) { lesson ->
                AudioItem(vm, lesson, ordered, playback)
            }
        }
    }
}

// ----------------------------------------------------------------------------
// قائمة دروس عامة (المفضّلة/السجل/القوائم/التنزيلات/نتائج البحث)
// ----------------------------------------------------------------------------

@Composable
fun LessonListScreen(
    vm: AppViewModel,
    all: List<Lesson>,
    playback: PlaybackUiState,
    emptyTitle: String,
    emptyDetail: String = "لم تُضف عناصر هنا بعد.",
) {
    // 📴 «المحفوظ فقط» يسري على كل قوائم الدروس بلا استثناء.
    val lessons = rememberSavedOnly(vm, all)
    if (lessons.isEmpty()) {
        if (all.isEmpty()) {
            EmptyState(emptyTitle, emptyDetail)
        } else {
            EmptyState("لا شيء محفوظ هنا", "حمّل دروساً وأنت متصل لتسمعها بلا إنترنت.")
        }
        return
    }
    // ⛔ لا `revision` في المفتاح ولا اشتراك به هنا: `AudioItem` يقرأه بنفسه،
    // وإقحامه في المفتاح كان يهدم تركيبة كل صفّ مع كل كتابة في المخزن.
    LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
        items(lessons, key = { it.id }) { lesson ->
            AudioItem(vm, lesson, lessons, playback)
        }
    }
}

// ----------------------------------------------------------------------------
// البحث — يطابق ContentSearchDelegate الأصلي حرفياً (أقسام + فرعية + دروس)
// ----------------------------------------------------------------------------

@Composable
fun SearchScreen(vm: AppViewModel, initial: String, playback: PlaybackUiState) {
    var query by rememberSaveable(initial) { mutableStateOf(initial) }
    val content by vm.content.state.collectAsState()
    val revision by vm.store.revision.collectAsState()
    val q = query.trim()

    // ⚠️ السجلّ يُكتب عند **تنفيذ** البحث لا أثناء الكتابة: الحفظ بعد مهلة
    // ٤٠٠ م.ث كان يخزّن كل بادئة يمرّ بها الإصبع («ال»، «الصي»، «الصيا») حتى
    // يمتلئ «عمليات بحث سابقة» بكلمات لم يقصدها أحد. والتنفيذ الصريح موجود:
    // زرّ البحث في لوحة المفاتيح، أو فتح نتيجة من النتائج.
    val commitSearch = {
        if (q.length >= 2) vm.store.addSearchQuery(q)
    }

    // 🎤 البحث الصوتي: من لا يكتب العربية بطلاقة كانت المكتبة كلّها مغلقة
    // أمامه إلّا بالتصفّح. نستدعي محرّك التعرّف على الكلام **في النظام نفسه**
    // — بلا مكتبة ولا إذن دائم ولا كلفة بيانات إضافيّة على المستخدم.
    val context = androidx.compose.ui.platform.LocalContext.current
    val speechIntent = remember {
        android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
            )
            putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "ar")
            putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "قل ما تبحث عنه")
        }
    }
    // لا يوجد محرّك على الجهاز ⇒ تُخفى الأيقونة: زرٌّ يفشل عند أوّل ضغطة
    // أسوأ من غيابه.
    val canSpeak = remember {
        speechIntent.resolveActivity(context.packageManager) != null
    }
    val voiceSearch = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val spoken = result.data
            ?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
            ?.trim()
            .orEmpty()
        if (spoken.isNotEmpty()) {
            // النتيجة تُنفَّذ فوراً: البحث هنا يجري مع تغيّر النصّ، ويُسجَّل
            // الاستعلام كما لو نُفِّذ بزرّ البحث — فهو تنفيذٌ صريح لا كتابة.
            query = spoken
            if (spoken.length >= 2) vm.store.addSearchQuery(spoken)
        }
    }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            label = { Text("ابحث في الدروس والأقسام...") },
            singleLine = true,
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Filled.Clear, contentDescription = "مسح")
                        }
                    }
                    if (canSpeak) {
                        IconButton(
                            onClick = {
                                // محرّك النظام قد يغيب فجأةً (تعطيله من
                                // الإعدادات) — فلا يسقط التطبيق بها.
                                runCatching { voiceSearch.launch(speechIntent) }
                                    .onFailure { vm.showMessage("البحث بالصوت غير متاح على هذا الجهاز.") }
                            },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                Icons.Filled.Mic,
                                contentDescription = "ابحث بصوتك",
                                tint = brandTintOnSurface(Teal),
                            )
                        }
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { commitSearch() }),
        )

        if (q.isEmpty()) {
            val history = remember(revision) { vm.store.searchHistory() }
            if (history.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.TopCenter) {
                    Text("ابحث في العناوين، الأقسام، وأسماء الشيوخ", modifier = Modifier.padding(top = 24.dp))
                }
            } else {
                LazyColumn {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("عمليات بحث سابقة", style = MaterialTheme.typography.titleMedium)
                            TextButton(onClick = { vm.store.clearSearchHistory() }) { Text("مسح") }
                        }
                    }
                    items(history, key = { it }) { entry ->
                        ListItem(
                            modifier = Modifier.clickable { query = entry },
                            headlineContent = { Text(entry) },
                            leadingContent = { Icon(Icons.Filled.History, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                        )
                    }
                }
            }
        } else {
            val categories = content.categories
            val subcategories = content.subcategories
            // بحث بالكلمات لا بالجملة الحرفية: **كل كلمة** في الاستعلام يجب أن
            // ترد في العنوان أو المتحدّث أو اسم القسم — فـ«ابن باز الصيام» تجد
            // درساً عنوانه «الصيام» لمتحدّث «ابن باز» ولو اختلف الترتيب.
            val words = remember(q) {
                normalizeArabic(q).split(' ', '\n', '\t').filter(String::isNotBlank)
            }
            val catRes = remember(words, categories) {
                categories.filter { category ->
                    val hay = normalizeArabic(category.name)
                    words.all { hay.contains(it) }
                }
            }
            val subRes = remember(words, subcategories) {
                subcategories.filter { sub ->
                    val hay = normalizeArabic(sub.name)
                    words.all { hay.contains(it) }
                }
            }
            // فهرس مطبَّع يُبنى مرّة لكل تغيّر محتوى لا مع كل ضغطة مفتاح:
            // كان normalizeArabic يمرّ على كل الدروس عند كل حرف يُكتب.
            val lessonIndex = remember(content.lessons, categories, subcategories) {
                val categoryNames = categories.associate { it.id to it.name }
                val subcategoryNames = subcategories.associate { it.id to it.name }
                // الترتيب هنا مرّة واحدة لا مع كل ضغطة مفتاح: قصّ النتائج عند 80
                // كان يقتطع بترتيب معرّف الوثيقة (عشوائي) لا بالأحدث.
                content.lessons.sortedByDescending(Lesson::createdAtMs).map { lesson ->
                    lesson to normalizeArabic(
                        buildString {
                            append(lesson.displayTitle)
                            append(' ')
                            append(lesson.speaker)
                            append(' ')
                            append(categoryNames[lesson.categoryId].orEmpty())
                            append(' ')
                            append(subcategoryNames[lesson.subcategoryId].orEmpty())
                        },
                    )
                }
            }
            val lesRes = remember(words, lessonIndex) {
                lessonIndex.asSequence()
                    .filter { (_, hay) -> words.all { word -> hay.contains(word) } }
                    .map { it.first }
                    .take(80)
                    .toList()
            }

            // 📖 «في النص المشروح»: يجد الدرس بكلمةٍ من متنه لا من عنوانه —
            // فمن كتب «التيمّم» يبلغ الدرس الذي شُرح فيه ولو خلا عنوانه منه.
            // استعلامٌ واحد على فهرس الكلمات (transcript_index) بعد مهلة كتابة،
            // وبقيّة الترشيح في الجهاز على ما عاد به. ⛔ لا نصوص تُخزَّن هنا.
            val transcriptWords = remember(q) { transcriptSearchWords(q) }
            // المرساة: أندر الكلمات تقديراً — انظر [transcriptSearchAnchor].
            val transcriptAnchor = remember(transcriptWords) {
                transcriptSearchAnchor(transcriptWords)
            }
            var transcriptHits by remember { mutableStateOf(emptyList<String>()) }
            var transcriptAsked by remember { mutableStateOf("") }
            LaunchedEffect(q) {
                if (transcriptAnchor == null) {
                    transcriptHits = emptyList()
                    transcriptAsked = q
                    return@LaunchedEffect
                }
                // مهلة الكتابة: لا يُسأل الخادم عند كل حرف — الكلفة تُحسب.
                // ٧٥٠ م.ث لا أقلّ: المهلة القصيرة كانت تستعلم في منتصف الكلمة
                // فتتقلّب النتائج مع كل حرف يلحق بها.
                delay(750)
                transcriptHits = vm.transcripts.searchIndex(
                    transcriptSearchServerTerm(q, transcriptAnchor),
                )
                transcriptAsked = q
            }
            // «سُئل عن هذا الاستعلام بالذات وانتهى»: يميّز «لم يُبحث بعد» عن
            // «بُحث فلم يُوجد»، فلا تظهر «لا نتائج» قبل أن يعود الجواب.
            val transcriptSearching = transcriptAnchor != null && transcriptAsked != q
            val lessonById = remember(lessonIndex) {
                lessonIndex.associateBy({ it.first.id }, { it.first })
            }
            // ⚠️ مطابقات المرساة كما هي — **بلا ترشيح ببقيّة الكلمات**: نافذة
            // الفهرس اعتباطيّة الترتيب (انظر [TranscriptRepository.searchIndex])
            // وترشيحُ AND فوقها كان يكاد يُفرغ القائمة من دروس مطابقة فعلاً.
            val transcriptRes = remember(transcriptHits, lessonById, lesRes) {
                if (transcriptHits.isEmpty()) {
                    emptyList()
                } else {
                    // ما ظهر في النتائج أعلاه لا يُكرَّر هنا.
                    val shown = lesRes.mapTo(HashSet<String>()) { it.id }
                    transcriptHits.asSequence()
                        .filter { it !in shown }
                        .mapNotNull(lessonById::get)
                        .take(20)
                        .toList()
                }
            }

            if (catRes.isEmpty() && subRes.isEmpty() && lesRes.isEmpty() &&
                transcriptRes.isEmpty()
            ) {
                // بدل شاشة فارغة: اقتراح «الأكثر استماعاً» ليبقى للمستخدم مخرج.
                //
                // ⚠️ بحثُ المتون الجاري لا يُخرج من هذا الفرع: كانت الشاشة
                // تنقلب كلّها بينه وبين سطر «يُبحث…» مع كل نبضة استعلام،
                // فيثبت البديل الآن ويتبدّل سطرُ العنوان وحده.
                val fallback = remember(revision, content.lessons) { vm.content.mostListened() }
                LazyColumn {
                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                if (transcriptSearching) {
                                    "يُبحث في النص المشروح…"
                                } else {
                                    "لا توجد نتائج لـ«$q»"
                                },
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                // لا تُقترح كلمةٌ أقصر وحكمُ البحث لم يصدر بعد.
                                if (transcriptSearching) {
                                    " "
                                } else {
                                    "جرّب كلمة أقصر أو اسم المتحدّث."
                                },
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    if (fallback.isNotEmpty()) {
                        item {
                            Text(
                                "الأكثر استماعاً",
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.padding(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 4.dp,
                                    bottom = 8.dp,
                                ),
                            )
                        }
                        items(fallback, key = { "top-${it.id}" }) { lesson ->
                            AudioItem(vm, lesson, fallback, playback, showActions = false)
                        }
                    }
                }
            } else {
                LazyColumn {
                    items(catRes, key = { "cat-${it.id}" }) { c ->
                        Column(
                            modifier = Modifier
                                .clickable { commitSearch(); vm.open(Route.Category(c.id)) }
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(c.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())
                            Icon(Icons.Filled.Folder, contentDescription = null, tint = Teal)
                        }
                    }
                    items(subRes, key = { "sub-${it.id}" }) { s ->
                        Column(
                            modifier = Modifier
                                .clickable { commitSearch(); vm.open(Route.Subcategory(s.id)) }
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(s.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())
                            Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = BlueBrand)
                        }
                    }
                    items(lesRes, key = { "les-${it.id}" }) { l ->
                        Column(
                            modifier = Modifier
                                .clickable { commitSearch(); vm.openPlayer(l, lesRes) }
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(l.displayTitle, style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())
                            if (l.speaker.isNotBlank()) {
                                Text(l.speaker, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(Icons.Filled.MusicNote, contentDescription = null, tint = Gold)
                        }
                    }
                    if (lesRes.size >= 80) {
                        item {
                            Text(
                                "عرض أول 80 نتيجة — حدّد البحث أكثر",
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                            )
                        }
                    }
                    if (transcriptRes.isNotEmpty()) {
                        item {
                            Text(
                                "في النص المشروح",
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.padding(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 12.dp,
                                    bottom = 4.dp,
                                ),
                            )
                        }
                        items(transcriptRes, key = { "txt-${it.id}" }) { lesson ->
                            Column(
                                modifier = Modifier
                                    .clickable {
                                        commitSearch()
                                        vm.openPlayer(lesson, transcriptRes)
                                    }
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(lesson.displayTitle, style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())
                                if (lesson.speaker.isNotBlank()) {
                                    Text(lesson.speaker, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Icon(
                                    Icons.AutoMirrored.Filled.MenuBook,
                                    contentDescription = null,
                                    tint = Teal,
                                )
                            }
                        }
                    } else if (transcriptSearching) {
                        // سطرٌ واحد يقول إن الجواب في الطريق — بلا رسالة
                        // «لا نتائج» ثانية تُناقض ما قد يظهر بعد لحظة.
                        item {
                            Text(
                                "يُبحث في النص المشروح…",
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
