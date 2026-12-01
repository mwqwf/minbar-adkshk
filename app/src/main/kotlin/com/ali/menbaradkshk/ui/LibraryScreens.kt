@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.ali.menbaradkshk.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircleFilled
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ali.menbaradkshk.media.PlaybackUiState
import com.ali.menbaradkshk.util.formatDuration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.ali.menbaradkshk.util.lessonsCountLabel
import com.ali.menbaradkshk.util.audiosCountLabel

// Locale.ROOT صراحةً: صيغة الجهاز العربية كانت تخلط أرقاماً هندية وفاصلاً
// عشرياً ٫ مع GB اللاتينية في سطر RTL واحد (نفس علّة SettingsSheet).
private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_073_741_824L -> "%.1f GB".format(java.util.Locale.ROOT, bytes / 1_073_741_824.0)
    bytes >= 1_048_576L -> "%.0f MB".format(java.util.Locale.ROOT, bytes / 1_048_576.0)
    bytes >= 1_024L -> "%.0f KB".format(java.util.Locale.ROOT, bytes / 1_024.0)
    else -> "$bytes B"
}

/// «تنزيلاتي» المطوّرة: ملخّص إحصائي، تقدّم التحميل الجاري، تحميل قسم كامل
/// (رئيسي أو فرعي)، تجميع الدروس حسب أقسامها، وتلميح التنزيل التلقائي.
@Composable
fun DownloadsScreen(vm: AppViewModel) {
    val revision by vm.store.revision.collectAsState()
    val content by vm.content.state.collectAsState()
    val bulk by vm.bulkDownload.collectAsState()
    val downloadsMap = remember(revision) { vm.store.downloads() }
    val items = remember(revision, content.lessons) {
        downloadsMap.keys.mapNotNull(content.lessonById::get)
    }
    // مسح أحجام الملفات على خيط الإدخال/الإخراج لا داخل التركيب — مفتاحه خريطة
    // التنزيلات فلا يتكرّر مع نبضات `revision` أثناء التشغيل.
    val totalBytes by produceState(0L, downloadsMap) {
        value = withContext(Dispatchers.IO) {
            downloadsMap.values.sumOf { path -> java.io.File(path).length().coerceAtLeast(0L) }
        }
    }
    // مدد الدروس تُقرأ مرّة واحدة لكل تركيب بدل تحليل JSON كامل لكل صفّ.
    val durations = remember(revision) { vm.store.durations() }
    // تجميع التنزيلات حسب القسم الفرعي (الأحدث تحميلاً يبقى ترتيبه داخل قسمه).
    // ⚠️ يُحتفظ بمعرّف القسم مع اسمه: التجميع يقع بالمعرّف، أمّا الاسم فقد
    // يتكرّر — كل قسم فرعيّ حُذف من الخادم يصير اسمه «دروس أخرى»، وقسمان
    // مختلفان قد يحملان الاسم نفسه. ومفتاح عنصر `LazyColumn` مبنيّ على الاسم
    // كان يتكرّر حينها فينهار عرض «تنزيلاتي» كلّه
    // (`IllegalArgumentException: Key was already used`). المعرّف فريد دائماً.
    val grouped = remember(items, content.subcategories) {
        items.groupBy { it.subcategoryId }
            .map { (subId, lessons) ->
                Triple(subId, content.subcategoryById[subId]?.name ?: "دروس أخرى", lessons)
            }
            .sortedBy { it.second }
    }
    var deleteTarget by remember { mutableStateOf<com.ali.menbaradkshk.data.Lesson?>(null) }
    val retryPackRemoval = remember(revision) { vm.store.hasUnconfirmedPackRemoval() }
    val packStatuses by com.ali.menbaradkshk.data.LibraryPackDelivery.statuses.collectAsState()
    val packTransferActive = packStatuses.values.any(com.ali.menbaradkshk.data.LibraryPackPolicy::pending)
    var deleteAllDialog by remember { mutableStateOf(false) }
    var sectionSheet by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
        // تلميح التنزيل التلقائي.
        item {
            HintCard(
                vm = vm,
                hintKey = "auto_download",
                icon = Icons.Filled.DownloadDone,
                text = "يمكن للتطبيق حفظ أحدث الدروس تلقائياً للاستماع دون إنترنت.",
                actionLabel = "تفعيل من الإعدادات",
                onAction = vm::openSettings,
            )
        }

        // ملخّص إحصائي + أزرار الإجراءات.
        item {
            Card(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier.size(44.dp).background(GreenBrand, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.DownloadDone, null, tint = Color.White)
                        }
                        androidx.compose.foundation.layout.Spacer(Modifier.size(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                // «على جهازك» بدل «محفوظاً»: الصفة المنصوبة
                                // المفردة لا تطابق إلا صيغة 11 فما فوق —
                                // «درسان محفوظاً» لحنٌ ظاهر.
                                "${lessonsCountLabel(items.size)} على جهازك",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                "المساحة المستخدمة: ${formatBytes(totalBytes)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    androidx.compose.foundation.layout.Spacer(Modifier.size(10.dp))
                    Row(
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        DownloadAllButton(
                            text = "تحميل قسم كامل",
                            enabled = bulk == null,
                            onClick = { sectionSheet = true },
                        )
                        if (items.isNotEmpty() || retryPackRemoval || packTransferActive) {
                            // الحذف أحمر وآخرٌ ومفصولٌ بخطّ عمّا قبله.
                            androidx.compose.material3.VerticalDivider(
                                modifier = Modifier.height(24.dp).padding(horizontal = 2.dp),
                            )
                            TextButton(onClick = { deleteAllDialog = true }) {
                                Icon(Icons.Filled.Delete, null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                                Text(if (items.isEmpty() && retryPackRemoval) " إعادة محاولة الحذف" else " حذف الكل", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }

        // تقدّم التحميل الجاري.
        bulk?.let { state ->
            item {
                Card(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            when {
                                state.paused ->
                                    "التحميل موقوف مؤقّتاً — «${state.label}» يُستأنف من حيث توقّف"
                                state.waitingForNetwork ->
                                    "بانتظار عودة الاتصال لاستئناف «${state.label}»…"
                                else ->
                                    "جارٍ تحميل «${state.label}» — ${state.done}/${state.total}"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            DownloadQueueControls(vm)
                        }
                        if (state.currentTitle.isNotBlank() && !state.waitingForNetwork) {
                            Text(
                                state.currentTitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        // عدّاد البايتات: `done/total` وحدها تعني «الدروس
                        // المكتملة»، فتبقى صفراً طوال تحميل درس واحد ويبدو
                        // الشريط متجمّداً. نعرض نسبة الملفّ الجاري وحجمه.
                        if (!state.waitingForNetwork && state.filePercent >= 0) {
                            Text(
                                buildString {
                                    append("${state.filePercent}%")
                                    if (state.fileTotalBytes > 0) {
                                        append(" — ${formatBytes(state.fileDownloadedBytes)}")
                                        append(" من ${formatBytes(state.fileTotalBytes)}")
                                    }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
                        ClassicLinearProgress(
                            progress = state.overallFraction,
                            modifier = Modifier.fillMaxWidth().height(6.dp),
                        )
                    }
                }
            }
        }

        if (items.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().padding(top = 60.dp, start = 24.dp, end = 24.dp)) {
                    Text(
                        "لا توجد دروس منزّلة بعد.\nحمّل دروساً للاستماع دون إنترنت.",
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        } else {
            grouped.forEach { (sectionId, sectionName, lessons) ->
                item(key = "header-$sectionId") {
                    Text(
                        sectionName,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 4.dp),
                    )
                }
                // ⛔ لا `revision` في المفتاح — يهدم تركيبة الصفّ بلا داعٍ.
                items(lessons, key = { it.id }) { lesson ->
                    val duration = lesson.durationMs.takeIf { it > 0L } ?: (durations[lesson.id] ?: 0L)
                    Card(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)) {
                        Column(
                            modifier = Modifier
                                .clickable { vm.openPlayer(lesson, items) }
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                lesson.displayTitle,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (duration > 0L) Text(formatDuration(duration))
                            // شارة المنزَّل تلقائياً: سطر واحد يشرح أنه
                            // قد يُخلى عند ضيق المساحة، و«تثبيت» بنقرة
                            // يحوّله يدويّاً فلا يُمَسّ — بلا حوارات.
                            // حالة قابلة للتغيير: كتابة الفهرس الجانبي
                            // «هادئة» لا ترفع revision، فبِلاها كانت
                            // الشارة تبقى بعد «تثبيت» وكأنّ الزرّ معطّل.
                            var isAuto by remember(revision, lesson.id) {
                                mutableStateOf(
                                    vm.store.downloadMeta(lesson.id)?.optString("src") == "auto",
                                )
                            }
                            if (isAuto) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "تلقائي · يُخلى عند الحاجة",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    TextButton(
                                        onClick = {
                                            val path = downloadsMap[lesson.id]
                                            vm.store.setDownloadMeta(
                                                lesson.id,
                                                vm.store.downloadSha(lesson.id),
                                                "manual",
                                                path?.let { java.io.File(it).length() } ?: 0L,
                                            )
                                            isAuto = false
                                        },
                                    ) { Text("تثبيت", style = MaterialTheme.typography.labelSmall) }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier.size(40.dp).background(GreenBrand, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Filled.DownloadDone, null, tint = Color.White)
                                }
                                Spacer(Modifier.weight(1f))
                                IconButton(onClick = { deleteTarget = lesson }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "حذف", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // ورقة «تحميل قسم كامل»: قسم رئيسي بكامله أو قسم فرعي بعينه.
    if (sectionSheet) {
        androidx.compose.material3.ModalBottomSheet(onDismissRequest = { sectionSheet = false }) {
            Text(
                "تحميل قسم كامل",
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleMedium,
            )
            // فهارس تُبنى مرّة واحدة: المسح بـfilter كان يتكرّر لكل قسم ولكل
            // صفّ فرعي في كل إعادة تركيب للورقة.
            val lessonsByCategory = remember(content.lessons) {
                content.lessons.groupBy(com.ali.menbaradkshk.data.Lesson::categoryId)
            }
            val lessonsBySub = remember(content.lessons) {
                content.lessons.groupBy(com.ali.menbaradkshk.data.Lesson::subcategoryId)
            }
            val subsByCategory = remember(content.subcategories) {
                content.subcategories.groupBy(com.ali.menbaradkshk.data.Subcategory::categoryId)
            }
            LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
                content.categories.forEach { category ->
                    val categoryLessons = lessonsByCategory[category.id].orEmpty()
                    item(key = "cat-${category.id}") {
                        ListItem(
                            modifier = Modifier.clickable {
                                sectionSheet = false
                                vm.requestBulkDownload(category.name, categoryLessons)
                            },
                            leadingContent = {
                                Icon(iconForCategory(category.id), null, tint = colorForCategory(category.id))
                            },
                            headlineContent = { Text(category.name, style = MaterialTheme.typography.titleMedium) },
                            supportingContent = { Text("القسم كاملاً — ${lessonsCountLabel(categoryLessons.size)}") },
                            trailingContent = {
                                Icon(Icons.Filled.DownloadDone, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            },
                        )
                    }
                    val subs = subsByCategory[category.id].orEmpty()
                    items(subs, key = { "sub-${it.id}" }) { sub ->
                        val subLessons = lessonsBySub[sub.id].orEmpty()
                        ListItem(
                            modifier = Modifier
                                .padding(start = 24.dp)
                                .clickable {
                                    sectionSheet = false
                                    vm.requestBulkDownload(sub.name, subLessons)
                                },
                            headlineContent = { Text(sub.name) },
                            supportingContent = { Text(lessonsCountLabel(subLessons.size)) },
                        )
                    }
                }
            }
        }
    }

    deleteTarget?.let { lesson ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("حذف التنزيل") },
            text = { Text("حذف \"${lesson.displayTitle}\" من جهازك؟") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { vm.downloads.delete(lesson.id) }
                    deleteTarget = null
                }) { Text("حذف") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("إلغاء") }
            },
        )
    }
    if (deleteAllDialog) {
        AlertDialog(
            onDismissRequest = { deleteAllDialog = false },
            title = { Text("حذف كل التنزيلات") },
            text = { Text("ستُمسح التنزيلات المكتملة ويُطلب إيقاف تنزيل حزم الصوت وإزالتها. تنزيلات الدروس الجارية لا تتوقف، وتبقى الدروس متاحة بالبثّ.") },
            confirmButton = {
                TextButton(onClick = {
                    deleteAllDialog = false
                    vm.clearCompletedDownloads()
                }) { Text("حذف الكل") }
            },
            dismissButton = {
                TextButton(onClick = { deleteAllDialog = false }) { Text("إلغاء") }
            },
        )
    }
}
