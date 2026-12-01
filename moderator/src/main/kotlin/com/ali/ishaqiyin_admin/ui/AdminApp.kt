package com.ali.ishaqiyin_admin.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SecurityUpdateWarning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavOptions
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.ali.ishaqiyin_admin.data.AdminNotificationService
import com.ali.ishaqiyin_admin.data.AuthService
import com.ali.ishaqiyin_admin.data.chatTypeForMime
import com.ali.ishaqiyin_admin.data.isVideoMime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.launch

object Routes {
    const val DASHBOARD = "dashboard"
    const val ALERTS = "alerts"
    const val NOTIFY = "notify"
    const val ADD_LESSON = "add_lesson"
    const val MANAGE_SECTIONS = "manage_sections"
    const val MANAGE_ALL = "manage_all"
    const val ANALYTICS = "analytics"
    const val FEEDBACK = "feedback"
    const val ADMINS = "admins"

    /** ضبط تذكير التحديث في التطبيق العام — للمالك وحده. */
    const val UPDATE_CONFIG = "update_config"
    const val SUPERVISORS = "supervisors"
    const val SUBMISSIONS = "submissions"
    const val TRANSCRIPT_INTAKE = "transcript_intake"
    const val TRASH = "trash"
    const val OWNER_REVIEW = "owner_review"
    const val FEATURED = "featured"
    /** 📬 صندوق «رسائل المستخدمين» ومحادثاته — للمالك وحده. */
    const val SUPPORT = "support"

    /** 📬 صندوق «رسائل مصحفك» — تطبيقٌ آخر وصاحبُه واحد، وللمالك وحده (أمر المالك 2026-09-10). */
    const val MUSHAFAK = "mushafak_inbox"
    const val SUPPORT_THREAD = "support/{threadId}/{userUid}/{userName}/{kind}"

    fun supportThread(threadId: String, userUid: String, userName: String, kind: String): String =
        "support/${Uri.encode(threadId)}/${Uri.encode(userUid)}/" +
            // ⚠️ الاسم قد يكون فارغاً، والمقطع الفارغ لا يطابق النمط فيسقط
            // التنقّل صامتاً — بديلٌ ثابت يضمن مقطعاً غير فارغ دائماً.
            "${Uri.encode(userName.ifBlank { "مستخدم" })}/${Uri.encode(kind)}"
}

/**
 * 🎯 هدف شاشة «المساهمات» حين يأتي المشرف من إشعار أو تنبيه: التبويب
 * المطلوب (0 = دروس صوتية، 1 = نصوص مشروحة) ومعرّف المساهمة المعنيّة.
 * يُضبط قبل التنقّل ويُستهلَك مرّة واحدة عند فتح الشاشة.
 */
object SubmissionsTarget {
    var tab: Int = 0
        private set

    var refId: String = ""
        private set

    fun set(tab: Int, refId: String = "") {
        this.tab = tab
        this.refId = refId
    }

    /** يُنادى من شاشة المساهمات مرّة عند فتحها (ثمّ يعود الافتراضي). */
    fun consumeTab(): Int = tab.also { tab = 0 }

    fun consumeRefId(): String = refId.also { refId = "" }
}

/**
 * 🔔 وجهة الإشعار داخل اللوحة.
 *
 * حمولة الإشعار كانت تُهمَل تماماً فينتهي كلّ إشعار — مساهمة أو رسالة
 * خاصّة أو درس مشبوه — إلى اللوحة الرئيسية. هنا تُترجَم الحمولة إلى مسار،
 * ويُحمل **مرّة واحدة فقط**: `consume` يُفرغه فور استعماله فلا يُعاد الفتح
 * مع تدوير الشاشة أو أيّ إعادة تركيب.
 *
 * الإشعارات محليّة منذ ٢٠٢٢/١.٨.٠ (AdminNotificationPoster) — الحمولة بالمفاتيح
 * نفسها التي كان يرسلها الخادم عبر FCM.
 */
object NotificationRoute {
    // مفاتيح الحمولة — نفس أسماء حقول التنبيه على الخادم حرفياً، كي يعمل
    // القارئ نفسه مع نيّة الإشعار المحليّ ومع وثيقة التنبيه في الشاشة.
    const val KEY_TYPE = "type"
    const val KEY_REF = "refId"
    const val KEY_SUBMISSION = "submissionId"
    const val KEY_LESSON = "lessonId"
    const val KEY_REVIEW = "reviewId"
    const val KEY_CANDIDATE = "candidateEmail"
    const val KEY_THREAD = "threadId"
    const val KEY_SENDER = "senderId"
    const val KEY_SENDER_NAME = "senderName"
    const val KEY_MESSAGE = "messageId"

    /// وجهة صريحة يرسلها الخادم حين لا يكفي `type` وحده لتحديدها.
    const val KEY_ROUTE = "route"

    /** كلّ ما يُنقل في الـextras (وما يُمسح بعد استهلاكه). */
    val KEYS = listOf(
        KEY_TYPE,
        KEY_REF,
        KEY_SUBMISSION,
        KEY_LESSON,
        KEY_REVIEW,
        KEY_CANDIDATE,
        KEY_THREAD,
        KEY_SENDER,
        KEY_SENDER_NAME,
        KEY_MESSAGE,
        KEY_ROUTE,
    )

    private val _pending = MutableStateFlow<String?>(null)
    val pending: StateFlow<String?> = _pending

    fun set(route: String?) {
        if (!route.isNullOrEmpty()) _pending.value = route
    }

    /** يُعيد الوجهة ويُفرغها — الاستهلاك مرّة واحدة شرط سلامة التنقّل. */
    fun consume(): String? {
        val route = _pending.value
        if (route != null) _pending.value = null
        return route
    }

    /**
     * خريطة النوع ← الوجهة. `get` يقرأ حقلاً من الحمولة (extras أو وثيقة
     * تنبيه)، ويعيد null إن لم تكن للنوع وجهة معروفة فتبقى اللوحة مكانها.
     */
    fun routeFor(get: (String) -> String?): String? {
        fun value(vararg keys: String): String =
            keys.firstNotNullOfOrNull { key -> get(key)?.trim()?.takeIf { it.isNotEmpty() } }
                .orEmpty()

        // 🎯 الوجهة الصريحة أوّلاً: [KEY_ROUTE] معلَن في الحمولة ويرسله
        // الخادم فعلاً، وبلا قراءته هنا كانت تُهمَل صامتةً كلّ وجهة لا
        // يكفي `type` وحده لتحديدها. ما لا تعرفه اللوحة (وجهات التطبيق
        // العام مثل `lesson`) يسقط على اشتقاق النوع كما كان.
        when (value(KEY_ROUTE)) {
            "submissions" -> {
                SubmissionsTarget.set(0, value(KEY_REF, KEY_SUBMISSION))
                return Routes.SUBMISSIONS
            }

            "transcripts" -> {
                SubmissionsTarget.set(1, value(KEY_REF, KEY_SUBMISSION))
                return Routes.SUBMISSIONS
            }

            // 📬 إشعار رسالة مستخدم يفتح الصندوق نفسه (لا محادثة بعينها:
            // الحمولة لا تحمل معرّف صاحبها، والصندوق يرفع غير المقروء أعلاه).
            "support" -> return Routes.SUPPORT
            "analytics" -> return Routes.ANALYTICS
            "featured" -> return Routes.FEATURED
        }

        return when (value(KEY_TYPE)) {
            "submission" -> {
                SubmissionsTarget.set(0, value(KEY_REF, KEY_SUBMISSION))
                Routes.SUBMISSIONS
            }

            "transcript" -> {
                SubmissionsTarget.set(1, value(KEY_REF, KEY_SUBMISSION))
                Routes.SUBMISSIONS
            }

            "support" -> Routes.SUPPORT

            "engagement", "milestone", "digest", "weekly_digest" -> Routes.ANALYTICS
            "suspicious_lesson", "suspicious_scan" -> Routes.OWNER_REVIEW
            "owner_code" -> Routes.ADMINS
            // إنذار «تمييز درسك يوشك على الانتهاء» ⇒ شاشة مختارات المنبر
            // حيث يُمدَّد التمييز أو يُترك ليسقط.
            "featured_expiring" -> Routes.FEATURED
            else -> null
        }
    }

    /** يقرأ الوجهة من نيّة فتح النشاط (إشعار مقدّمة أو خلفيّة). */
    fun fromIntent(intent: Intent?): String? {
        if (intent == null) return null
        if (intent.getStringExtra(KEY_TYPE).isNullOrBlank()) return null
        return routeFor { key -> runCatching { intent.getStringExtra(key) }.getOrNull() }
    }
}

/**
 * بوّابة المصادقة + التنقّل — تُوجّه حسب الصلاحية: دخول / لوحة (مالك أو
 * مشرف) / رمز اعتماد / محظور (نفس منطق _AuthGate في main.dart).
 */
@Composable
fun AdminApp(isOwner: Boolean) {
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    CompositionLocalProvider(LocalSnack provides { message -> scope.launch { snackbar.showSnackbar(message) }; Unit }) {
        Box(Modifier.fillMaxSize()) {
            AdminUpdateGate(isOwner) {
                AdminNavHost(isOwner)
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
private fun AdminNavHost(isOwner: Boolean) {
    val nav: NavHostController = rememberNavController()
    val currentRoute = nav.currentBackStackEntryAsState().value?.destination?.route
    AdminLeaveGuard(atRoot = currentRoute == null || currentRoute == Routes.DASHBOARD)
    // نصّ وصل بالمشاركة الخارجية (بلا ملفات): يفتح اختيار الدرس مباشرة.
    val transcriptPayload by TranscriptIntake.payload.collectAsState()
    LaunchedEffect(transcriptPayload) {
        if (transcriptPayload != null &&
            nav.currentDestination?.route != Routes.TRANSCRIPT_INTAKE
        ) {
            nav.navigate(
                Routes.TRANSCRIPT_INTAKE,
                NavOptions.Builder().setLaunchSingleTop(true).build(),
            )
        }
    }
    // 🔔 فتح من إشعار: الوجهة تُستهلَك مرّة واحدة، فلا يعيد تدوير الشاشة
    // ولا إعادة التركيب فتحها، وتعمل والتطبيق مفتوح أصلاً (onNewIntent).
    val notificationRoute by NotificationRoute.pending.collectAsState()
    LaunchedEffect(notificationRoute) {
        val route = NotificationRoute.consume() ?: return@LaunchedEffect
        if (nav.currentDestination?.route == route) return@LaunchedEffect
        // مسار مجهول (حمولة من إصدار أحدث) يجب ألّا يُسقط اللوحة.
        runCatching {
            nav.navigate(route, NavOptions.Builder().setLaunchSingleTop(true).build())
        }
    }

    NavHost(navController = nav, startDestination = Routes.DASHBOARD) {
        composable(Routes.DASHBOARD) { DashboardScreen(isOwner = isOwner, nav = nav) }
        composable(Routes.ALERTS) {
            AlertsScreen(
                isOwner = isOwner,
                onBack = { nav.popBackStack() },
                // فتح هدف التنبيه — مسار مجهول لا يُسقط الشاشة.
                onOpen = { route ->
                    runCatching {
                        nav.navigate(route, NavOptions.Builder().setLaunchSingleTop(true).build())
                    }
                },
            )
        }
        composable(Routes.NOTIFY) { NotifyScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.ADD_LESSON) { AddLessonScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.MANAGE_SECTIONS) {
            ManageSectionsScreen(onBack = { nav.popBackStack() })
        }
        composable(Routes.MANAGE_ALL) { ManageAllScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.ANALYTICS) {
            AnalyticsScreen(
                onBack = { nav.popBackStack() },
                // بطاقة «بلا نص بعد» تفتح إدارة الدروس ليباشرها المشرف.
                onOpenLessons = { nav.navigate(Routes.MANAGE_ALL) },
            )
        }
        composable(Routes.FEEDBACK) { FeedbackScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.UPDATE_CONFIG) {
            // حارس مزدوج: القاعدة على الخادم تمنع غير المالك من الكتابة،
            // وهنا نمنعه من رؤية شاشة لا يستطيع استعمالها أصلاً.
            if (isOwner) {
                UpdateConfigScreen(onBack = { nav.popBackStack() })
            } else {
                LaunchedEffect(Unit) { nav.popBackStack() }
            }
        }
        composable(Routes.ADMINS) {
            AdminsScreen(
                isOwner = isOwner,
                onBack = { nav.popBackStack() },
                onOpenSupervisors = { nav.navigate(Routes.SUPERVISORS) },
            )
        }
        composable(Routes.SUPERVISORS) { SupervisorsScreen(isOwner = isOwner, onBack = { nav.popBackStack() }) }
        // 📬 صندوق رسائل المستخدمين — حارس مزدوج كشاشة «تذكير التحديث»:
        // ⛔ قواعد التخزين لا تسمح لغير المالك بقراءة مرفقات الخيوط، فشاشةٌ
        // يفتحها مشرف تعرض صوتاً لا يعمل وصوراً لا تظهر.
        // 📬 رسائل مصحفك — ⛔ حارسٌ في الواجهة، وحارسٌ ثانٍ في الخادم (مفتاح المالك).
        composable(Routes.MUSHAFAK) {
            if (isOwner) MushafakInboxScreen(onBack = { nav.popBackStack() }) else LaunchedEffect(Unit) { nav.popBackStack() }
        }
        composable(Routes.SUPPORT) {
            if (isOwner) {
                SupportInboxScreen(
                    onBack = { nav.popBackStack() },
                    onOpenThread = { thread ->
                        nav.navigate(
                            Routes.supportThread(
                                threadId = thread.id,
                                userUid = thread.uid,
                                userName = thread.name,
                                kind = thread.kind.key,
                            ),
                        )
                    },
                )
            } else {
                LaunchedEffect(Unit) { nav.popBackStack() }
            }
        }
        composable(Routes.SUPPORT_THREAD) { entry ->
            if (isOwner) {
                SupportThreadScreen(
                    threadId = entry.arguments?.getString("threadId").orEmpty(),
                    userUid = entry.arguments?.getString("userUid").orEmpty(),
                    userName = entry.arguments?.getString("userName").orEmpty(),
                    kindKey = entry.arguments?.getString("kind").orEmpty(),
                    onBack = { nav.popBackStack() },
                )
            } else {
                LaunchedEffect(Unit) { nav.popBackStack() }
            }
        }
        composable(Routes.SUBMISSIONS) { SubmissionsScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.TRANSCRIPT_INTAKE) {
            TranscriptIntakeScreen(onBack = { nav.popBackStack() })
        }
        composable(Routes.TRASH) {
            TrashScreen(isOwner = isOwner, onBack = { nav.popBackStack() })
        }
        composable(Routes.OWNER_REVIEW) { OwnerReviewScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.FEATURED) { FeaturedScreen(onBack = { nav.popBackStack() }) }
    }

    // 📤 ورقة وجهة المشاركة الخارجية — فوق أيّ شاشة، فالمشاركة قد تصل
    // والمستخدم داخل الدردشة لا على اللوحة.
    ShareDestinationSheets(nav)
}

/**
 * 📤 خيارات المشاركة الخارجية: تظهر فور وصول ملفّات من تطبيق آخر وتترك
 * للمستخدم اختيار الوجهة — نموذج الدرس الصوتي أو النصّ المشروح. لا شيء
 * يُرسَل قبل الاختيار.
 *
 * (وجهتا «مجموعة الإدارة» و«محادثة خاصّة» أُلغيتا مع الدردشة كلّها بأمر
 * المالك 2026-09-10.)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShareDestinationSheets(nav: NavHostController) {
    val context = LocalContext.current
    val snack = LocalSnack.current
    val incoming by ShareIntake.incoming.collectAsState()
    if (incoming.isEmpty()) return

    val preparing by ShareIntake.preparing.collectAsState()
    // `shareContentType` قد يسأل `contentResolver` — كان داخل remember على
    // الخيط الرئيسي؛ يُحسب الآن على IO وتُحدَّث الحالة.
    var hasAudio by remember { mutableStateOf(false) }
    var hasImage by remember { mutableStateOf(false) }
    LaunchedEffect(incoming) {
        val types = withContext(Dispatchers.IO) { incoming.map { context.shareContentType(it) } }
        hasAudio = types.any { it.startsWith("audio/") }
        hasImage = types.any { it.startsWith("image/") }
    }
    val label = if (incoming.size == 1) incoming.first().name else filesCountLabel(incoming.size)

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        // الصرف ممنوع أثناء التجهيز كي لا تختفي الورقة وسط نسخ الملفّ.
        onDismissRequest = { if (!preparing) ShareIntake.clearIncoming() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            Text(
                "مشاركة إلى إدارة منبر",
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
            )
            Text(
                label,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
            )
            if (preparing) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Spin(color = MaterialTheme.colorScheme.primary, size = 16)
                    Spacer(Modifier.size(10.dp))
                    Text("جارٍ التجهيز…", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            HorizontalDivider()
            if (hasAudio) {
                ShareOptionRow(
                    icon = Icons.Filled.LibraryMusic,
                    tint = adminOrange,
                    title = "إضافة درس صوتي",
                    subtitle = "تعبئة نموذج الدرس بالملفّ المشترَك",
                    enabled = !preparing,
                ) {
                    ShareIntake.chooseLesson()
                    if (nav.currentDestination?.route != Routes.DASHBOARD) {
                        nav.navigate(
                            Routes.ADD_LESSON,
                            NavOptions.Builder().setLaunchSingleTop(true).build(),
                        )
                    }
                }
            }
            if (hasImage) {
                ShareOptionRow(
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    tint = adminGreen,
                    title = "النص المشروح لدرس",
                    subtitle = "إرفاق صورة صفحة الكتاب بنص درس (مع القصّ والدمج)",
                    enabled = !preparing,
                ) {
                    // نسخ الصور للكاش أولاً (إذن الـUri الوارد مؤقّت) ثم فتح
                    // اختيار الدرس معبّأً بها.
                    val files = incoming.filter { context.shareContentType(it).startsWith("image/") }
                    ShareIntake.prepareForChat(
                        context = context,
                        files = files,
                        onReady = { prepared ->
                            TranscriptIntake.set(text = "", images = prepared.map { it.file.uri })
                            ShareIntake.consumeIncoming(files)
                            if (ShareIntake.incoming.value.isEmpty()) ShareIntake.clearIncoming()
                            nav.navigate(
                                Routes.TRANSCRIPT_INTAKE,
                                NavOptions.Builder().setLaunchSingleTop(true).build(),
                            )
                        },
                        onFailure = { failure -> snack(failure) },
                    )
                }
            }
            if (!hasAudio && !hasImage) {
                Text(
                    "لا يمكن استعمال هذا الملفّ هنا — الصوت لدرسٍ جديد، والصور لنصٍّ مشروح.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                )
            }
        }
    }
}

/** صفّ خيار واحد في ورقة وجهة المشاركة. */
@Composable
private fun ShareOptionRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.5f)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(42.dp)
                .background(tint.copy(alpha = 0.12f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tint)
        }
        Spacer(Modifier.size(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(
                subtitle,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AccessErrorView(message: String, onRetry: () -> Unit, onSignOut: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    Icons.Filled.SecurityUpdateWarning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(56.dp),
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    "تعذّر التحقق من صلاحية الحساب",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(10.dp))
                Text(message, textAlign = TextAlign.Center)
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text("إعادة المحاولة")
                }
                TextButton(onClick = onSignOut) { Text("تسجيل الخروج") }
            }
        }
    }
}

@Composable
private fun BlockedView(onSignOut: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    Icons.Filled.Block,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(56.dp),
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    "تم تعليق وصولك",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "تواصل مع المالك لإعادة التفعيل.",
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(22.dp))
                TextButton(onClick = onSignOut) { Text("تسجيل الخروج") }
            }
        }
    }
}

/** شاشة تعذّر تهيئة Firebase (نظير _FirebaseInitErrorView). */
@Composable
fun FirebaseInitErrorView(retrying: Boolean, onRetry: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    Icons.Filled.CloudOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(56.dp),
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    "تعذّر الاتصال بخدمات التطبيق",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "لم تكتمل تهيئة Firebase أو App Check. لن نعرض شاشة دخول " +
                        "مضلّلة؛ أعد المحاولة بعد التحقق من الإنترنت.",
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = onRetry,
                    enabled = !retrying,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                ) {
                    if (retrying) {
                        Spin(color = MaterialTheme.colorScheme.onPrimary, size = 18)
                    } else {
                        Icon(Icons.Filled.Refresh, contentDescription = null)
                    }
                    Spacer(Modifier.size(8.dp))
                    Text("إعادة المحاولة")
                }
            }
        }
    }
}
