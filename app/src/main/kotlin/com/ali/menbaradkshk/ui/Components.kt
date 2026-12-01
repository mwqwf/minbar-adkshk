package com.ali.menbaradkshk.ui

import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PauseCircleFilled
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircleFilled
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ali.menbaradkshk.data.Lesson
import com.ali.menbaradkshk.media.PlaybackUiState
import com.ali.menbaradkshk.util.ShareableFile
import com.ali.menbaradkshk.util.formatDuration
import com.ali.menbaradkshk.util.lessonWithExplainedPagePayload
import com.ali.menbaradkshk.util.planLessonWithPageShare
import com.ali.menbaradkshk.util.shareCacheDir
import com.ali.menbaradkshk.util.stageExplainedPageImage
import com.ali.menbaradkshk.util.startLessonWithPageShare
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/// أحمر المفضّلة على السطح الفاتح: النسبة السابقة (0xFFD84343) كانت 4.25
/// وهي دون حدّ التباين، فرُفعت إلى 6.07 بلا تغيير في هوية اللون.
private val FavoriteRed = Color(0xFFB32F2F)

/// بديلان فاتحان على الأسطح الداكنة (نفس نمط PositiveOnDark/GoldOnDark في
/// Theme.kt): الأحمر هو نفسه المستعمل لقلب المفضّلة على شريط المشغّل الداكن.
private val FavoriteRedOnDark = Color(0xFFFF8A80)
private val BlueOnDark = Color(0xFF6FB1DC)

/// هل نحن على أسطح السمة الداكنة الآن؟ تُستنتج من سطوع سطح السمة نفسه —
/// فلا يحتاج كل مكوّن تمريرَ الحالة ولا قراءةَ التفضيلات عند كل تركيب.
@Composable
fun onDarkSurfaces(): Boolean = MaterialTheme.colorScheme.surface.luminance() < 0.5f

/// وسمُ لون هوية على سطح السمة الحالية: ألوان الهوية ضُبط تباينها «على
/// السطح الفاتح» فقط (التعليق أعلاه)، فتهبط دون كل حدود التباين على أسطح
/// السمة الداكنة (Teal ‏≈ 2.3:1 وBlueBrand ‏≈ 1.7:1 على Ink700) — لكلٍّ
/// منها هنا درجة فاتحة من سُلَّم الهوية نفسه.
@Composable
fun brandTintOnSurface(brand: Color): Color = if (!onDarkSurfaces()) {
    brand
} else {
    when (brand) {
        Teal, GreenBrand -> Gem100
        OrangeBrand, Gold -> GoldOnDark
        BlueBrand -> BlueOnDark
        FavoriteRed -> FavoriteRedOnDark
        else -> brand
    }
}

/// 🔢 عنوان العرض في الريلات وصفوف الدروس: العناوين الرقميّة الخام («1»،
/// «2») تأتي من ملفّات مرقّمة بلا تسمية ولا تدلّ على شيء وحدها — فتُعرض
/// «اسم القسم الفرعي — الرقم» حين يتوفّر الاسم (نفس ما تعدّه smart_title
/// اسماً آليّاً بحتاً لا يُعرض كما هو).
private val numericOnlyTitle = Regex("^[0-9٠-٩\\s_.()\\-~]*[0-9٠-٩][0-9٠-٩\\s_.()\\-~]*$")

fun sectionAwareTitle(vm: AppViewModel, lesson: Lesson): String {
    val raw = lesson.displayTitle.trim()
    if (!numericOnlyTitle.matches(raw)) return raw
    val section = vm.content.state.value.subcategoryById[lesson.subcategoryId]
        ?.name?.trim().orEmpty()
    if (section.isEmpty()) return raw
    val number = Regex("[0-9٠-٩]+").find(raw)?.value ?: raw
    return "$section — $number"
}


/**
 * صف درس في القوائم: العنوان يُعرض كاملاً بعرض الصفّ ويتعدّد أسطره بلا قطع
 * بنقاط، وأزرار التشغيل والمشاركة والتنزيل والمفضلة أسفله لا تضغط النصّ.
 */
@Composable
fun LessonListRow(
    title: String,
    speaker: String = "",
    meta: String = "",
    playing: Boolean,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
    titleColor: Color = Color.Unspecified,
    playAccent: Color = Teal,
    onTitleTextLayout: ((TextLayoutResult) -> Unit)? = null,
    onSpeakerTextLayout: ((TextLayoutResult) -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val resolvedTitleColor =
        if (titleColor == Color.Unspecified) MaterialTheme.colorScheme.onSurface else titleColor
    Column(modifier.fillMaxWidth()) {
        Text(
            title,
            modifier = Modifier.fillMaxWidth().testTag("lesson_row_title"),
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.SemiBold,
                color = resolvedTitleColor,
            ),
            onTextLayout = { onTitleTextLayout?.invoke(it) },
        )
        if (speaker.isNotBlank()) {
            Text(
                speaker,
                modifier = Modifier.fillMaxWidth().testTag("lesson_row_speaker"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                onTextLayout = { onSpeakerTextLayout?.invoke(it) },
            )
        }
        if (meta.isNotBlank()) {
            Text(
                meta,
                modifier = Modifier.fillMaxWidth().testTag("lesson_row_meta"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
                .testTag("lesson_row_actions"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .background(if (playing) GreenBrand else playAccent, CircleShape)
                    .clickable(onClick = onPlay),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (playing) "إيقاف" else "تشغيل",
                    tint = Color.White,
                    modifier = Modifier.size(26.dp),
                )
            }
            actions()
        }
    }
}

/// صف درس كامل بنمط الأصل: زر تشغيل دائري ملوّن، عنوان، متحدث، مدّة،
/// وأزرار المفضّلة/التنزيل(بنسبة)/المشاركة، وشريط تقدّم محفوظ أسفل البطاقة.
@Composable
fun AudioItem(
    vm: AppViewModel,
    lesson: Lesson,
    playlist: List<Lesson>,
    playback: PlaybackUiState,
    showActions: Boolean = true,
) {
    val context = LocalContext.current
    val revision by vm.store.revision.collectAsState()

    val active = playback.mediaId == lesson.id && lesson.id.isNotBlank()
    val playing = active && playback.playing
    // يخزّن LocalStore القيم المفسَّرة حسب النص الخام، وتجنّب remember
    // حتى إعادة قراءتها عند كل نبضة. تغيّر الدرس النشِط يعيد قراءة الموضع
    // لأن تحديثات موضع التشغيل العادية صامتة ولا ترفع revision.
    // تقدّم التنزيل يشترك فيه زرّ التحميل وحده.
    val durMs = remember(revision, lesson.id, lesson.durationMs) {
        lesson.durationMs.takeIf { it > 0L } ?: vm.store.duration(lesson.id)
    }
    val savedPos = remember(revision, lesson.id, active) { vm.store.position(lesson.id) }
    val completed = remember(revision, lesson.id) { vm.store.isCompleted(lesson.id) }
    val listenedLabel = listeningRowStatus(completed, savedPos, active)
    val savedProgress = if (durMs > 0L) {
        (savedPos.toFloat() / durMs).coerceIn(0f, 1f)
    } else {
        0f
    }
    val liveProgress = if (active && playback.durationMs > 0L) {
        (playback.positionMs.toFloat() / playback.durationMs).coerceIn(0f, 1f)
    } else {
        savedProgress
    }
    val accent = colorForCategory(lesson.categoryId)
    // ⚠️ التباين الداكن: ألوان الهوية مضبوطة للسطح الفاتح فقط، فعلى أسطح
    // السمة الداكنة تُستبدل بدرجات فاتحة (انظر brandTintOnSurface أعلاه).
    val dark = onDarkSurfaces()
    // العناوين الرقميّة الخام تُعرض باسم قسمها الفرعي (انظر sectionAwareTitle).
    // اسم القسم الفرعي في المفتاح: قد يصل بعد أوّل تركيب فيتحدّث العنوان معه.
    val sectionName = vm.content.state.collectAsState().value
        .subcategoryById[lesson.subcategoryId]?.name
    val title = remember(lesson.id, lesson.title, sectionName) { sectionAwareTitle(vm, lesson) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .clickable { vm.openPlayer(lesson, playlist) },
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(Modifier.padding(12.dp)) {
            // ⏱️🎧 المدّة وعدد الاستماعات في سطر واحد مفصولين بنقطة.
            val listens = remember(lesson.views) {
                com.ali.menbaradkshk.util.listenCountLabel(lesson.views)
            }
            val meta = listOfNotNull(
                formatDuration(durMs).takeIf { durMs > 0L },
                listens,
            ).joinToString(" • ")
            // نصٌّ على بطاقة داكنة: Teal يهبط إلى ≈ 2.3:1، فيحلّ
            // محلّه ذهب التحديد نفسه المستعمل في الشريط السفلي.
            val titleColor = when {
                active && dark -> SecondaryGold
                active -> Teal
                else -> MaterialTheme.colorScheme.onSurface
            }
            LessonListRow(
                title = title,
                speaker = lesson.speaker,
                meta = meta,
                playing = playing,
                onPlay = { vm.playback.play(lesson, playlist) },
                titleColor = titleColor,
                playAccent = accent,
                actions = {
                    if (showActions) {
                        DownloadButton(vm, lesson, size = 38.dp)
                        Spacer(Modifier.width(4.dp))
                        IconButton(onClick = { shareLesson(context, vm, lesson) }) {
                            Icon(
                                Icons.Filled.Share,
                                contentDescription = "مشاركة",
                                tint = brandTintOnSurface(Teal),
                            )
                        }
                    }
                },
            )
            if (listenedLabel != null) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        if (completed) Icons.Filled.Check else Icons.Filled.Headphones,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        listenedLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (liveProgress > 0.02f) {
                Spacer(Modifier.height(8.dp))
                ClassicLinearProgress(
                    progress = liveProgress,
                    modifier = Modifier.fillMaxWidth().height(3.dp),
                )
            }
        }
    }
}

/// بطاقة أفقية للريلات في الرئيسية — **العنوان هو الصورة** (نفس معالجة
/// `FeaturedCard`): كانت البطاقة تملأ نفسها بأيقونة القسم العملاقة (نجمة أو
/// مسجد أو كتاب) حين لا صورة للدرس، فتتشابه كل بطاقات القسم الواحد ولا
/// يميّز بينها شيء. فحلّ محلّها اسم الدرس مكتوباً داخل البطاقة على خلفيّة
/// لون القسم، مع تدرّج داكن من الأسفل يضمن تباين النصّ الأبيض.
@Composable
fun AudioCard(
    vm: AppViewModel,
    lesson: Lesson,
    playlist: List<Lesson>,
    playback: PlaybackUiState,
    showProgress: Boolean = false,
) {
    val accent = colorForCategory(lesson.categoryId)
    val revision by vm.store.revision.collectAsState()
    // ⚠️ نفس سبب `AudioItem`: `duration`/`position` تحليل JSON كامل لكل نداء،
    // فتُلفّان بـ`remember` مفتاحُه `revision` كي تتجدّدا عند الكتابة لا مع كل
    // إعادة تركيب لبطاقات الريل.
    val durMs = remember(revision, lesson.id, lesson.durationMs) {
        lesson.durationMs.takeIf { it > 0L } ?: vm.store.duration(lesson.id)
    }
    val savedPos = remember(revision, lesson.id) { vm.store.position(lesson.id) }
    val active = playback.mediaId == lesson.id
    val liveProgress = if (active && playback.durationMs > 0L) {
        (playback.positionMs.toFloat() / playback.durationMs).coerceIn(0f, 1f)
    } else if (durMs > 0L) {
        (savedPos.toFloat() / durMs).coerceIn(0f, 1f)
    } else {
        0f
    }
    // العناوين الرقميّة الخام تُعرض باسم قسمها الفرعي (انظر sectionAwareTitle).
    // اسم القسم الفرعي في المفتاح: قد يصل بعد أوّل تركيب فيتحدّث العنوان معه.
    val sectionName = vm.content.state.collectAsState().value
        .subcategoryById[lesson.subcategoryId]?.name
    val title = remember(lesson.id, lesson.title, sectionName) { sectionAwareTitle(vm, lesson) }
    val enlarged = LocalDensity.current.fontScale > 1.25f
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier
            .width(if (enlarged) 188.dp else 154.dp)
            .clip(shape)
            .clickable(role = Role.Button, onClickLabel = "افتح الدرس") { vm.openPlayer(lesson, playlist) },
    ) {
        Box(
            modifier = Modifier.fillMaxWidth()
                .clip(shape)
                .background(ArchivePlayerInk)
                .border(1.dp, ArchiveAmber.copy(alpha = if (active) 0.64f else 0.23f), shape),
        ) {
            // A static engraved bookplate: category colour marks the card, never its text background.
            Canvas(Modifier.matchParentSize()) {
                val center = Offset(size.width * 0.17f, size.height * 0.12f)
                for (i in 1..3) {
                    drawCircle(ArchiveAmber.copy(alpha = 0.13f), radius = size.width * (0.19f + i * 0.065f),
                        center = center, style = Stroke(width = 0.75.dp.toPx()))
                }
            }
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(min = 112.dp)
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(29.dp).background(ArchiveAmber, RoundedCornerShape(9.dp)),
                        contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = ArchivePlayerInk,
                            modifier = Modifier.size(18.dp))
                    }
                    if (durMs > 0L) {
                        Text(formatDuration(durMs), color = ArchiveAmber,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.weight(1f))
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    Box(Modifier.size(6.dp).background(accent, CircleShape))
                }
                Text(
                    title,
                    color = ArchiveIvory,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        if (showProgress && liveProgress > 0f) {
            Spacer(Modifier.height(4.dp))
            ClassicLinearProgress(
                progress = liveProgress,
                modifier = Modifier.fillMaxWidth().height(3.dp),
            )
        }
    }
}

/// بطاقة قسم في «المكتبة» — علامة فهرس مذهّبة على سطح مقروء في السمتين.
@Composable
fun SectionCard(
    categoryId: String,
    name: String,
    subtitle: String? = null,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier.fillMaxWidth().clip(shape).background(colors.surface)
            .border(1.dp, colors.outlineVariant, shape)
            .clickable(role = Role.Button, onClickLabel = "افتح القسم", onClick = onClick)
            .heightIn(min = 76.dp)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            name,
            color = colors.onSurface,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.fillMaxWidth(),
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                subtitle,
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(43.dp).background(colors.secondaryContainer, RoundedCornerShape(13.dp)),
                contentAlignment = Alignment.Center) {
                Icon(iconForCategory(categoryId), contentDescription = null, tint = colors.onSecondaryContainer,
                    modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = colors.onSurfaceVariant,
                modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
fun MiniPlayer(
    state: PlaybackUiState,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onRetry: () -> Unit = {},
    onDismissError: () -> Unit = {},
) {
    if (state.mediaId.isBlank()) return
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 8.dp,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen),
    ) {
        Column {
            // شريط خطأ ثابت فوق المشغّل: الفشل خارج شاشة المشغّل كان صامتاً تماماً.
            state.error?.let { error ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.errorContainer)
                        .padding(start = 12.dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        error,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    TextButton(onClick = onRetry) { Text("إعادة المحاولة") }
                    IconButton(onClick = onDismissError) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = "إخفاء التنبيه",
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
            if (state.loading) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    // على السطح الداكن تُستبدل درجة فاتحة (انظر brandTintOnSurface).
                    color = brandTintOnSurface(Teal),
                )
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text(
                    state.title,
                    modifier = Modifier.fillMaxWidth().testTag("mini_player_title"),
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                )
                val progress = if (state.durationMs > 0L) {
                    (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f)
                } else {
                    0f
                }
                ClassicLinearProgress(
                    progress = progress,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(2.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(Teal, RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Headphones,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                // ⚠️ أهمّ عنصري تحكّم دائمين: OrangeBrand ‏≈ 2.4:1 وBlueBrand
                // ‏≈ 1.7:1 على السطح الداكن — فتُستبدل درجتان فاتحتان هناك.
                IconButton(onClick = onToggle) {
                    Icon(
                        if (state.playing) Icons.Filled.PauseCircleFilled else Icons.Filled.PlayCircleFilled,
                        contentDescription = if (state.playing) "إيقاف مؤقت" else "تشغيل",
                        tint = brandTintOnSurface(OrangeBrand),
                        modifier = Modifier.size(36.dp),
                    )
                }
                IconButton(onClick = onNext, enabled = state.hasNext) {
                    Icon(
                        Icons.Filled.SkipNext,
                        contentDescription = "التالي",
                        tint = brandTintOnSurface(BlueBrand),
                    )
                }
                }
            }
        }
    }
}

/// زر التحميل الموحّد الجذاب: دائرة برتقالية خفيفة بسهم، تتحول أثناء
/// التحميل إلى حلقة تقدّم حول النسبة، وعند الاكتمال إلى دائرة خضراء بعلامة ✓.
/// الضغط يضيف الدرس إلى طابور التحميل الخلفي (يستمر مع إغلاق التطبيق).
@Composable
fun DownloadButton(
    vm: AppViewModel,
    lesson: Lesson,
    size: androidx.compose.ui.unit.Dp = 40.dp,
) {
    val revision by vm.store.revision.collectAsState()
    val progressMap by vm.downloads.progress.collectAsState()
    val paused by vm.downloadPaused.collectAsState()
    val downloaded = remember(revision, lesson.id) { vm.downloads.isDownloaded(lesson.id) }
    val queued = remember(revision, lesson.id) { lesson.id in vm.store.downloadQueue() }
    val active = progressMap[lesson.id]
    // قائمة التحكّم: تفتح بضغطة على المؤشّر نفسه — مكان لا يحتاج المستخدم
    // البحث عنه، وهو نفسه في كل شاشة يظهر فيها المؤشّر.
    var menu by remember { mutableStateOf(false) }

    /// قائمة «إيقاف/استئناف/إلغاء» — واحدة لكل حالات التحميل الجاري
    /// والمنتظر، فلا يختلف السلوك بين شاشة وأخرى.
    @Composable
    fun ControlMenu() {
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (paused) {
                DropdownMenuItem(
                    text = { Text("استئناف التحميل") },
                    leadingIcon = { Icon(Icons.Filled.PlayArrow, contentDescription = null) },
                    onClick = {
                        menu = false
                        vm.resumeDownloads()
                    },
                )
            } else {
                DropdownMenuItem(
                    text = { Text("إيقاف مؤقّت") },
                    leadingIcon = { Icon(Icons.Filled.Pause, contentDescription = null) },
                    onClick = {
                        menu = false
                        vm.pauseDownloads()
                    },
                )
            }
            // 🔻 قاعدة واحدة لزرّ الحذف في التطبيق كلّه: أحمر، وآخر عنصر،
            // ومفصولٌ بخطّ عمّا قبله — كي تعرفه العين قبل أن تقرأه.
            androidx.compose.material3.HorizontalDivider()
            DropdownMenuItem(
                text = { Text("إلغاء التحميل", color = MaterialTheme.colorScheme.error) },
                leadingIcon = {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                },
                onClick = {
                    menu = false
                    vm.cancelDownload(lesson.id)
                },
            )
        }
    }

    // مساحة اللمس لا تقلّ عن ٤٨dp مهما صغُر الحجم البصريّ: الزرّ في صفوف
    // الدروس ٣٨dp فقط، وهو دون الحدّ الأدنى الذي تلتقطه الإصبع بثقة بينما
    // جاراه في الصفّ ٤٨dp. الدائرة والمؤشّر يبقيان بحجمهما البصريّ.
    val touch = if (size < 48.dp) 48.dp else size

    when {
        downloaded -> Box(
            modifier = Modifier.size(touch),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(size)
                    .background(GreenBrand.copy(alpha = 0.16f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.DownloadDone,
                    contentDescription = "تم التحميل",
                    tint = GreenBrand,
                    modifier = Modifier.size(size * 0.55f),
                )
            }
        }
        // جارٍ الآن — الضغط يفتح التحكّم (إيقاف/إلغاء) بدل ألّا يفعل شيئاً.
        active != null -> Box(
            modifier = Modifier.size(touch).clickable { menu = true },
            contentAlignment = Alignment.Center,
        ) {
            val percent = active.percent.coerceAtLeast(0)
            CircularProgressIndicator(
                progress = { percent / 100f },
                modifier = Modifier.size(size),
                strokeWidth = 3.dp,
                color = OrangeBrand,
                trackColor = OrangeBrand.copy(alpha = 0.2f),
            )
            Text(
                "$percent",
                style = MaterialTheme.typography.labelSmall,
                color = OrangeBrand,
            )
            ControlMenu()
        }
        queued -> Box(
            modifier = Modifier.size(touch).clickable { menu = true },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(size)
                    .background(OrangeBrand.copy(alpha = 0.1f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    // موقوف ⇒ سهم استئناف صريح، وإلّا ساعة الانتظار.
                    if (paused) Icons.Filled.PlayArrow else Icons.Filled.HourglassTop,
                    contentDescription = if (paused) "التحميل موقوف مؤقّتاً" else "بانتظار التحميل",
                    tint = OrangeBrand,
                    modifier = Modifier.size(size * 0.5f),
                )
            }
            ControlMenu()
        }
        else -> Box(
            modifier = Modifier
                .size(touch)
                .clickable {
                    if (lesson.audioUrl.isBlank()) {
                        vm.showMessage("لا يمكن التحميل: لا يتوفر رابط صوتي.")
                    } else {
                        vm.downloadLessons(lesson.displayTitle, listOf(lesson))
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(size)
                    .background(OrangeBrand.copy(alpha = 0.14f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Download,
                    contentDescription = "تحميل للاستماع دون إنترنت",
                    tint = OrangeBrand,
                    modifier = Modifier.size(size * 0.55f),
                )
            }
        }
    }
}

/// أزرار التحكّم في طابور التحميل: إيقاف مؤقّت/استئناف وإلغاء الكل.
///
/// مكوّن واحد مشترك بين كل شاشة تعرض تقدّم الطابور (الأقسام، القسم الفرعي،
/// «تنزيلاتي») كي لا يختلف التحكّم من موضع لآخر. الإلغاء يمرّ بتأكيد: هو
/// يحذف الملفات الجزئية بلا تراجع، بخلاف الإيقاف الذي يُبقي كلّ شيء.
@Composable
fun DownloadQueueControls(vm: AppViewModel) {
    val paused by vm.downloadPaused.collectAsState()
    var confirmCancelAll by remember { mutableStateOf(false) }

    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { if (paused) vm.resumeDownloads() else vm.pauseDownloads() }) {
            Icon(
                if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                contentDescription = if (paused) "استئناف التحميل" else "إيقاف التحميل مؤقّتاً",
                tint = Teal,
            )
        }
        IconButton(onClick = { confirmCancelAll = true }) {
            Icon(
                Icons.Filled.Close,
                contentDescription = "إلغاء كل التحميلات",
                tint = MaterialTheme.colorScheme.error,
            )
        }
    }

    if (confirmCancelAll) {
        AlertDialog(
            onDismissRequest = { confirmCancelAll = false },
            title = { Text("إلغاء التحميلات المتبقّية؟") },
            text = {
                Text(
                    "سيتوقّف ما يجري الآن ويخرج ما بقي من الطابور، وتُحذف " +
                        "الأجزاء المنزَّلة منها. الدروس المحمَّلة كاملةً لا تُمَسّ. " +
                        "إن أردت التوقّف مؤقّتاً فقط فاستعمل زرّ الإيقاف.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmCancelAll = false
                        vm.cancelAllDownloads()
                    },
                ) {
                    Text("إلغاء الكل", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmCancelAll = false }) { Text("تراجع") }
            },
        )
    }
}

/// حوار تأكيد التحميل الجماعي — **إلزاميّ قبل أيّ تحميل قسم كامل**.
///
/// ضغطة واحدة كانت تُنزّل عشرات الدروس (مئات الميغابايتات) على بيانات
/// الجوّال بلا سؤال، وهي ضغطة سهلة الوقوع بالخطأ. الحوار يذكر العدد
/// **الفعليّ** المتبقّي (لا عدد دروس القسم) وتقديراً للحجم.
@Composable
fun ConfirmBulkDownloadDialog(
    label: String,
    count: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    // 📶 التقدير يُحسب من **مدد الدروس المحفوظة** لا من رقم ثابت للدرس:
    // من يدفع ثمن الميغابايت يحتاج الرقم **قبل** أن يضغط، والقسم الذي دروسه
    // خمس دقائق ليس كالقسم الذي دروسه ساعة. يُحسب مرّة واحدة داخل `remember`
    // لأنّ `durations()` تفكّ JSON كاملاً.
    val vm: AppViewModel = viewModel()
    val estimate = remember(label, count) { bulkDownloadEstimate(vm, count) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تحميل «$label»؟") },
        text = {
            Text(
                buildString {
                    append("سيبدأ تحميل ")
                    // تمييز عربيّ صحيح: المضاف إليه بعد «تحميل» مجرور —
                    // «درسٍ واحد» لا «درساً واحداً».
                    append(
                        when {
                            count == 1 -> "درسٍ واحد"
                            count == 2 -> "درسين"
                            count in 3..10 -> "$count دروس"
                            else -> "$count درساً"
                        },
                    )
                    append(" للاستماع دون إنترنت")
                    // «نحو» لا رقم قاطع: المعدّل مفترض والملفّات تتفاوت.
                    if (estimate.megabytes > 0L) {
                        append("، بحجم نحو ${estimate.megabytes} م.ب")
                    }
                    append(".\n")
                    if (estimate.unknown > 0) {
                        append("(وبعضها مدّته غير معروفة، فقد يزيد الحجم.)\n")
                    }
                    append("يستمر التحميل في الخلفية، ويمكنك إيقافه أو إلغاؤه ")
                    append("في أيّ لحظة. إن كنت على بيانات الجوّال فانتبه للاستهلاك.")
                },
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("تحميل") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("تراجع") }
        },
    )
}

/**
 * 📶 معدّل البتّ المفترض لتقدير حجم التحميل: **64 كيلوبت في الثانية**، أي
 * ٨٠٠٠ بايت لكل ثانية صوت.
 *
 * **مصدره:** دروس المنبر كلّها كلامٌ منطوق بصوتٍ أحاديّ (لا موسيقى ولا
 * ستيريو)، و64 kbps هو المعدّل الشائع لهذا النوع من التسجيلات. وهو يوافق
 * تقريباً التقدير الثابت القديم (٨ م.ب للدرس ≈ ١٧ دقيقة)، لكنّه يتبع مدّة كل
 * درس بدل أن يفترضها. تقديرٌ لا قياس — ولهذا يُقال «نحو».
 */
private const val ESTIMATED_AUDIO_BYTES_PER_SECOND = 8_000L

/// نتيجة التقدير: الحجم بالميغابايت، وعدد الدروس التي لا نعرف مدّتها بعد.
private class BulkDownloadEstimate(val megabytes: Long, val unknown: Int)

/**
 * تقدير حجم التحميل الجماعي من المدد المحفوظة محلياً.
 *
 * الدروس التي لا مدّة محفوظة لها (لم تُشغَّل قطّ) **تُستثنى من الحساب** ويُذكر
 * وجودها للمستخدم صراحةً، فلا يُبنى رقمٌ على تخمين مضاعف.
 *
 * وحين لا تُعرف مدّة أيّ درس منها يسقط الرقم كلّه: «لا رقم» أصدق من رقمٍ
 * مختلَق.
 */
private fun bulkDownloadEstimate(vm: AppViewModel, count: Int): BulkDownloadEstimate {
    val lookup = vm.store.playableAudioSnapshot()
    val pending = vm.pendingBulkDownload.value?.lessons.orEmpty()
        .filter { it.audioUrl.isNotBlank() && lookup(it.id) == null }
    if (pending.isEmpty()) return BulkDownloadEstimate(0L, count)
    val durations = vm.store.durations()
    var seconds = 0L
    var unknown = 0
    pending.forEach { lesson ->
        val ms = durations[lesson.id] ?: 0L
        if (ms <= 0L) unknown++ else seconds += ms / 1_000L
    }
    val bytes = seconds * ESTIMATED_AUDIO_BYTES_PER_SECOND
    // تقريبٌ لأعلى: «نحو 0 م.ب» على درسٍ قصير كلامٌ لا معنى له.
    val megabytes = if (bytes <= 0L) 0L else maxOf(1L, (bytes + 999_999L) / 1_000_000L)
    return BulkDownloadEstimate(megabytes, unknown)
}

/// كبسولة «تنزيل الكل» المتدرّجة (تركواز → أخضر) — الزر البارز للتحميل الجماعي.
@Composable
fun DownloadAllButton(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(
                if (enabled) Brush.horizontalGradient(listOf(Teal, GreenBrand))
                else Brush.horizontalGradient(
                    listOf(
                        MaterialTheme.colorScheme.surfaceVariant,
                        MaterialTheme.colorScheme.surfaceVariant,
                    ),
                ),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Filled.DownloadForOffline,
                contentDescription = null,
                tint = if (enabled) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text,
                color = if (enabled) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * ↕️ زرّ الفرز — **وعدٌ بالنتيجة ثم قائمةٌ مكتوبة**، لا كلمةٌ تتقلّب.
 *
 * كان الزرّ يكتب «الأقدم» وهو نفسه الذي يبدّل الترتيب، فلا يُعرف أهي وصفٌ
 * للحال أم وعدٌ بما سيصير — وهي حيرةٌ لا تُحلّ إلا بالتجربة. والتطبيق يلتزم
 * القاعدة المعاكسة صراحةً في شريط المصحف («الزرّ وعدٌ بالنتيجة»).
 *
 * فصار: «رتّب: الأحدث أولاً ▾» يقول الحال، والنقر يفتح **الخيارات مكتوبةً**
 * فيختار المستخدم ما يريد بدل أن يخمّن ما ستفعله الضغطة. والخيار الجاري
 * معلَّم بعلامة صحّ.
 */
@Composable
fun SortChip(
    currentIndex: Int,
    options: List<String>,
    onSelect: (Int) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        androidx.compose.material3.AssistChip(
            onClick = { open = true },
            modifier = Modifier.heightIn(min = 48.dp),
            leadingIcon = {
                Icon(
                    Icons.Filled.SwapVert,
                    contentDescription = null,
                    // درجة فاتحة على أسطح السمة الداكنة (انظر brandTintOnSurface).
                    tint = brandTintOnSurface(OrangeBrand),
                    modifier = Modifier.size(20.dp),
                )
            },
            label = { Text("رتّب: ${options.getOrElse(currentIndex) { options.first() }} ▾") },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEachIndexed { index, option ->
                DropdownMenuItem(
                    text = { Text(option, style = MaterialTheme.typography.titleMedium) },
                    leadingIcon = {
                        if (index == currentIndex) {
                            Icon(Icons.Filled.Check, contentDescription = null, tint = Teal)
                        }
                    },
                    onClick = {
                        open = false
                        onSelect(index)
                    },
                )
            }
        }
    }
}

/// خط تقدّم كلاسيكي مستمر (بلا فجوة المقبض ولا نقطة النهاية في M3 الجديد) —
/// مطابق لشكل LinearProgressIndicator في التطبيق الأصلي.
@Composable
fun ClassicLinearProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = GreenBrand,
    trackColor: Color = MaterialTheme.colorScheme.surfaceVariant,
) {
    LinearProgressIndicator(
        progress = { progress.coerceIn(0f, 1f) },
        modifier = modifier,
        color = color,
        trackColor = trackColor,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
}

/// بطاقة تلميح إرشادي تظهر مرة واحدة للمستخدم الجديد، مع زر إغلاق وإجراء اختياري.
/// تختفي ذاتياً بعد مدة وجيزة من ظهورها حتى لو لم يغلقها المستخدم — التلميح
/// إرشاد عابر لا عنصر واجهة دائم، ولن يظهر مرة أخرى بعد ذلك.
@Composable
fun HintCard(
    vm: AppViewModel,
    hintKey: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    autoHideMs: Long = 15_000L,
) {
    val revision by vm.store.revision.collectAsState()
    val seen = remember(revision) { vm.store.hintSeen(hintKey) }
    if (seen) return
    // الاختفاء الذاتي: يُحتسب من أول ظهور فعلي للبطاقة على الشاشة.
    androidx.compose.runtime.LaunchedEffect(hintKey) {
        kotlinx.coroutines.delay(autoHideMs)
        vm.store.markHintSeen(hintKey)
    }
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
        shape = RoundedCornerShape(14.dp),
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
        ),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = Gold, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(text, style = MaterialTheme.typography.bodyMedium)
                if (actionLabel != null && onAction != null) {
                    androidx.compose.material3.TextButton(
                        onClick = {
                            vm.store.markHintSeen(hintKey)
                            onAction()
                        },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                    ) { Text(actionLabel) }
                }
            }
            IconButton(onClick = { vm.store.markHintSeen(hintKey) }) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = "فهمت",
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/// شريط تنبيه «دون اتصال» — يوضّح للمستخدم أنه يرى نسخة محفوظة.
@Composable
fun OfflineBanner(message: String, onRetry: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(OrangeBrand.copy(alpha = 0.14f))
            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Filled.CloudOff,
            contentDescription = null,
            tint = OrangeBrand,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(message, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        androidx.compose.material3.TextButton(onClick = onRetry) { Text("إعادة المحاولة") }
    }
}

/**
 * 🔔 شريط «تتوفّر نسخة أحدث» — الطبقة **المستمرّة** من تذكير التحديث.
 *
 * **لماذا شريطٌ لا يزول؟** لأنّ بقيّة الطبقات مؤقّتة كلّها: الإشعار يمرّ
 * ويُمسح، والشاشة الكاملة لا تعود قبل ٢٤ ساعة، وتذكير الدرس مرّتان يومياً
 * ثم يسكت. فمن أغلقها جميعاً بقي على نسخةٍ قديمة أسابيع بلا ما يذكّره —
 * وهذا ما يجعل التحديث لا يصل إلى من يحتاجه أكثر.
 *
 * وهو مع ذلك **غير مزعج**: سطرٌ واحد لا يحجب شيئاً ولا يعترض فعلاً. الإلحاح
 * في البقاء لا في الحجم.
 *
 * ولا يظهر إلا حين تكون هناك نسخة أحدث فعلاً — فهو صامتٌ تماماً في الحالة
 * الطبيعيّة، ولا يراه إلا من عليه أن يراه.
 */
@Composable
fun UpdateBanner(vm: AppViewModel) {
    val status by vm.updateStatus.collectAsState()
    val latest = when (val s = status) {
        is com.ali.menbaradkshk.data.AppConfigRepository.Status.Required -> s
        is com.ali.menbaradkshk.data.AppConfigRepository.Status.Optional -> s
        else -> null
    } ?: return

    val required = latest is com.ali.menbaradkshk.data.AppConfigRepository.Status.Required
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (required) OrangeBrand.copy(alpha = .16f) else Teal.copy(alpha = .13f),
            )
            // ⚠️ openStoreFor لا openStore(""): كان الشريط يتجاهل storeUrl
            // المضبوط من الخادم فيفتح صفحة Play الافتراضيّة ولو كانت النسخة
            // موزَّعة من رابط مخصّص في app_config.
            .clickable { vm.openStoreFor(latest) }
            .padding(start = 12.dp, top = 9.dp, bottom = 9.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Filled.SystemUpdate,
            contentDescription = null,
            tint = if (required) OrangeBrand else Teal,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            if (required) "نسختك قديمة — حدِّث الآن" else "تتوفّر نسخة أحدث من التطبيق",
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        androidx.compose.material3.TextButton(onClick = { vm.openStoreFor(latest) }) {
            Text("تحديث")
        }
    }
}

@Composable
fun EmptyState(title: String, detail: String) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        if (detail.isNotBlank()) {
            Text(
                detail,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private fun shareLesson(
    context: android.content.Context,
    vm: AppViewModel,
    lesson: Lesson,
) {
    val state = vm.content.state.value
    shareLessonPayload(
        context,
        vm,
        lesson,
        categoryName = state.categoryById[lesson.categoryId]?.name,
        subcategoryName = state.subcategoryById[lesson.subcategoryId]?.name,
    )
}

/**
 * مشاركة الدرس بسلوك الأصل حرفياً: **محمّل ⇒ نشارك الملف الصوتي نفسه**،
 * وغير محمّل ⇒ نشارك النصّ والرابط. مصدر الحقيقة للتحميل هو نفسه الذي
 * يستعمله المشغّل (`store.localAudioPath`)، ووجود الملف على القرص يُتحقَّق
 * منه فعلياً قبل المشاركة.
 *
 * كل خطوة قد تفشل (مسار خارج `file_paths`، ملف مُزال، مستقبِل معطوب)
 * مُغلَّفة بـ`runCatching` مع سقوط إلى مشاركة النصّ — زرّ المشاركة لا ينهار.
 */
fun shareLessonPayload(
    context: android.content.Context,
    vm: AppViewModel,
    lesson: Lesson,
    categoryName: String? = null,
    subcategoryName: String? = null,
    startAtSeconds: Long? = null,
    momentLabel: String? = null,
) {
    // ⚠️ تجهيز المشاركة (نسخ الصوت وصور الصفحات) كان يجري على خيط الواجهة
    // فيجمّد التطبيق. النسخ في `Dispatchers.IO` وفتح المُختار وحده على
    // الخيط الرئيسي.
    vm.viewModelScope.launch {
        val prepared = withContext(Dispatchers.IO) {
            val transcript = runCatching { vm.transcripts.fetch(lesson.id) }.getOrNull()
            if (transcript != null) {
                runCatching { vm.transcripts.ensurePageImages(transcript) }
            }
            val text = lessonWithExplainedPagePayload(
                lesson,
                transcript,
                categoryName = categoryName,
                subcategoryName = subcategoryName,
                startAtSeconds = startAtSeconds,
                momentLabel = momentLabel,
            )
            val shareDir = shareCacheDir(context)
            val pages = transcript?.imageUrls.orEmpty().mapIndexedNotNull { index, url ->
                val source = vm.transcripts.localPageFile(url) ?: return@mapIndexedNotNull null
                stageExplainedPageImage(
                    shareDir,
                    source,
                    "${lesson.displayTitle} — صفحة ${index + 1}",
                )
            }
            val audio = runCatching {
                val path = vm.store.localAudioPath(lesson.id) ?: return@runCatching null
                val file = java.io.File(path)
                if (!file.isFile || file.length() <= 0L) return@runCatching null
                val shared = shareableCopy(context, file, lesson.displayTitle) ?: file
                ShareableFile(shared, audioMimeOf(shared.name))
            }.getOrNull()
            val plan = planLessonWithPageShare(
                text = text,
                subject = lesson.displayTitle,
                pageImages = pages,
                audio = audio,
            )
            text to plan
        }
        runCatching {
            startLessonWithPageShare(context, prepared.second, prepared.first)
        }.onFailure {
            runCatching {
                context.startActivity(
                    Intent.createChooser(
                        Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, prepared.first)
                        },
                        "مشاركة الدرس",
                    ),
                )
            }
        }
    }
}

/// امتداد قياسيّ يعرفه المستقبِلون. Firebase تعطي أحياناً `.ogx`
/// (Ogg مُتعدِّد) و`.bin` وما شابه، وواتساب لا يعدّها صوتاً.
private fun standardAudioExtension(raw: String): String =
    when (raw.lowercase()) {
        "mp3", "m4a", "aac", "wav", "flac", "amr", "opus", "ogg" -> raw.lowercase()
        "ogx", "oga", "ogv" -> "ogg"
        "m4b", "mp4" -> "m4a"
        "3gp", "3gpp" -> "3gp"
        else -> "mp3"
    }

/// نسخة للمشاركة باسم الدرس وامتداد قياسيّ داخل `cache/share`.
/// لا تتراكم: كل مشاركة تحذف ما مضى عليه عشر دقائق، والباقي يُنظَّف بكاش
/// التطبيق تلقائياً.
private fun shareableCopy(
    context: android.content.Context,
    source: java.io.File,
    title: String,
): java.io.File? = runCatching {
    val extension = standardAudioExtension(source.name.substringAfterLast('.', ""))
    val safeTitle = title
        .replace(Regex("[\\\\/:*?\"<>|\\r\\n\\t]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(80)
        .ifBlank { "درس" }
    val directory = java.io.File(context.cacheDir, "share").apply {
        mkdirs()
        // لا نُراكم نسخاً، لكن ⛔ لا نمسح النسخة السابقة فوراً: `FileProvider`
        // يسلّم رابطاً فقط، والمستقبِل يقرأ الملفّ بعد اختيار المستخدم من
        // المُختار — فمشاركةٌ ثانية سريعة كانت تحذف ملفّ الأولى قبل قراءته.
        val cutoff = System.currentTimeMillis() - 10 * 60_000L
        listFiles()?.forEach { if (it.lastModified() < cutoff) it.delete() }
    }
    val target = java.io.File(directory, "$safeTitle.$extension")
    source.inputStream().use { input ->
        target.outputStream().use { output -> input.copyTo(output) }
    }
    target.takeIf { it.length() > 0L }
}.getOrNull()

/// نوع MIME من امتداد الملف — بعض التطبيقات المستقبِلة ترفض "audio/*".
private fun audioMimeOf(name: String): String =
    when (name.substringAfterLast('.', "").lowercase()) {
        "mp3" -> "audio/mpeg"
        "m4a", "m4b", "mp4", "aac" -> "audio/mp4"
        "ogg", "oga", "ogx", "opus" -> "audio/ogg"
        "wav" -> "audio/wav"
        "flac" -> "audio/flac"
        "amr" -> "audio/amr"
        "3gp", "3gpp" -> "audio/3gpp"
        "mkv" -> "audio/x-matroska"
        else -> "audio/*"
    }
