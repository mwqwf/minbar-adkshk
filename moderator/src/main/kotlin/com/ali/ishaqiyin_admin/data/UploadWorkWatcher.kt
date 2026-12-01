package com.ali.ishaqiyin_admin.data

import android.content.Context
import android.util.Log
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * حالة عمل الطابور كما يراها WorkManager نفسه.
 *
 * [nextRunAtMs] = 0 يعني «لا موعد مجدول معروف».
 */
data class UploadWorkState(
    val state: WorkInfo.State? = null,
    val nextRunAtMs: Long = 0L,
    /**
     * وصلت أوّل قراءة فعليّة من WorkManager.
     *
     * ⚠️ بلاها تبدأ الحالة `null` قبل أن يُصدر التدفّق شيئاً، فتعرض الواجهة
     * «⚠️ متوقّف» لحظةً في كلّ فتح — كذبة قصيرة لكنّها مرئيّة.
     */
    val loaded: Boolean = false,
)

/**
 * 🔎 مصدر الحقيقة الوحيد لحالة جدولة الرفع.
 *
 * ⚠️ لم يكن في المشروع كلّه استدعاء واحد لقراءة `WorkInfo` — الإدراج فقط —
 * فكانت الواجهة عاجزة **بنيوياً** عن الصدق: تسقط إلى «بانتظار الدور» في
 * ثلاث حالات متناقضة تماماً (عمل يجري، وعمل نائم في backoff، ولا عمل مجدول
 * إطلاقاً). ⛔ لا يجوز أن يعود نصّ حالة لا يُشتقّ من هنا أو من نبضة تقدّم
 * عمرها أقلّ من 30 ثانية.
 */
object UploadWorkWatcher {
    private val _state = MutableStateFlow(UploadWorkState())

    /** حالة وظيفة النقل بمبادرة المستخدم (أندرويد 14+) كما يراها JobScheduler. */
    private val _job = MutableStateFlow<WorkInfo.State?>(null)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * ما تراه الواجهة: وظيفة النقل حين تعمل (أو تنتظر ولا عقدة WorkManager حيّة)
     * تمثّل الطابور — بلاها تقول الواجهة «⚠️ متوقّف» فوق رفعٍ يجري فعلاً.
     */
    val state: StateFlow<UploadWorkState> = combine(_state, _job) { wm, job ->
        when {
            job == WorkInfo.State.RUNNING -> UploadWorkState(job, 0L, loaded = true)
            job != null && wm.state == null -> UploadWorkState(job, 0L, loaded = true)
            else -> wm
        }
    }.stateIn(scope, SharingStarted.Eagerly, UploadWorkState())

    /** يُنادى عند جدولة الوظيفة وبدئها وانتهائها. */
    fun refreshJob(context: Context) {
        _job.value = LessonUploadJobs.currentState(context.applicationContext)
    }

    private var started = false

    fun start(context: Context) {
        if (started) return
        started = true
        val manager = WorkManager.getInstance(context.applicationContext)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // مصالحة دوريّة بطيئة: إيقاف المستخدم من «مدير المهامّ» لا يمرّ بنا.
            scope.launch {
                while (isActive) {
                    refreshJob(context)
                    delay(15_000)
                }
            }
        }
        scope.launch {
            // ⚠️ `runCatching` لمرّة واحدة كانت تجعل المراقب يموت صامتاً عند
            // أوّل استثناء من التدفّق و`started` يبقى `true` — فتتجمّد الحالة
            // إلى نهاية العمليّة وتعمى معها كلّ نصوص الواجهة وحارسُ الإيقاظ.
            while (isActive) {
                runCatching {
                    manager.getWorkInfosForUniqueWorkFlow(LessonUploadWorker.WORK_NAME)
                        .collect { infos ->
                            // العقدة الحيّة وحدها تمثّل الطابور؛ والحالات النهائيّة
                            // تُهمَل عمداً: «نجح العمل» لا يعني أنّ الطابور فرغ.
                            val live = infos.firstOrNull { !it.state.isFinished }
                            _state.value = UploadWorkState(
                                state = live?.state,
                                // ⚠️ WorkManager يعيد Long.MAX_VALUE حين لا
                                // يكون هناك موعد مجدول — لا «بعد ملايين السنين».
                                nextRunAtMs = live?.nextScheduleTimeMillis
                                    ?.takeIf { it != Long.MAX_VALUE } ?: 0L,
                                loaded = true,
                            )
                        }
                }.onFailure { Log.w("LessonUpload", "work watcher failed — إعادة تشغيل", it) }
                delay(5_000)
            }
        }
    }

    /** هل يجري الآن عمل رفع فعليّ؟ (يمنع إيقاظاً يقاطع رفعاً قائماً). */
    fun isRunning(): Boolean = state.value.state == WorkInfo.State.RUNNING
}
