package com.ali.ishaqiyin_admin.data

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.PersistableBundle
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.annotation.VisibleForTesting
import androidx.work.ForegroundInfo
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicInteger

/**
 * 📤 رفع الدروس على أندرويد 14+ وظيفةَ «نقل بيانات بمبادرة المستخدم» (UIDT).
 *
 * بديلُ خدمة WorkManager الأماميّة من نوع dataSync — الذي يطالب Play بإقرارٍ
 * خاصّ ويحدّه النظام بستّ ساعات يوميّاً. الوظيفة تبقى مع إغلاق الشاشة وسحب
 * التطبيق من «الأخيرة»، ويعرض النظام إشعارها، ولا تحتاج إذن
 * FOREGROUND_SERVICE_DATA_SYNC (يكفيها RUN_USER_INITIATED_JOBS المصرَّح به).
 * المحرّك نفسه ([LessonUploadWorker.Engine]) فالاستئناف والمحاولات والركن
 * والتقدّم والإشعارات كلّها كما هي — نمط [com.ali.menbaradkshk] لوظيفة التنزيل.
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
class LessonUploadJobService : JobService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var work: Job? = null

    @Volatile private var stopped = false

    @Volatile private var stopCode = WorkInfo.STOP_REASON_UNKNOWN

    override fun onStartJob(params: JobParameters): Boolean {
        LessonUploadJobs.running.incrementAndGet()
        val attempt = LessonUploadJobs.nextAttempt(applicationContext)
        UploadWorkWatcher.refreshJob(applicationContext)
        // ⛔ النظام يشترط إشعاراً خلال ثوانٍ من البدء — قبل انتظار القفل.
        LessonUploadWorker.ensureUploadChannel(applicationContext)
        runCatching {
            setNotification(
                params,
                UPLOAD_NOTIFICATION_ID,
                LessonUploadWorker.progressNotification(applicationContext, null, 0),
                JOB_END_NOTIFICATION_POLICY_REMOVE,
            )
        }.onFailure { Log.e(LessonUploadJobs.TAG, "setNotification failed", it) }
        val host = object : UploadHost {
            override val runAttemptCount: Int = attempt
            override val isStopped: Boolean get() = stopped
            override val drainsWholeQueue: Boolean = true
            override fun stopReason(): Int = stopCode

            override suspend fun setForeground(info: ForegroundInfo) {
                setNotification(params, info.notificationId, info.notification, JOB_END_NOTIFICATION_POLICY_REMOVE)
            }

            override fun setForegroundAsync(info: ForegroundInfo): ListenableFuture<Void>? {
                runCatching {
                    setNotification(params, info.notificationId, info.notification, JOB_END_NOTIFICATION_POLICY_REMOVE)
                }
                return null
            }
        }
        // ATOMIC: يبدأ الجسد حتماً فيُخفَض العدّاد في finally حتى لو أُلغي فوراً.
        work = scope.launch(start = CoroutineStart.ATOMIC) {
            val result = try {
                LessonUploadWorker.runLock.withLock {
                    LessonUploadWorker.Engine(applicationContext, host)
                        .run(params.extras.getString(LessonUploadJobs.KEY_ACCOUNT))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(LessonUploadJobs.TAG, "upload job crashed (attempt $attempt)", t)
                ListenableWorker.Result.retry()
            } finally {
                LessonUploadJobs.running.decrementAndGet()
            }
            // أوقفه النظام (onStopJob أعاد true): إعادة الجدولة للنظام نفسه.
            if (!isActive) return@launch
            // Retry يساوي كلّ Retry (مساواة بالصنف) — والصنف نفسه مقيّد الوصول.
            val retry = result == ListenableWorker.Result.retry()
            if (!retry) LessonUploadJobs.resetAttempts(applicationContext)
            jobFinished(params, retry)
            UploadWorkWatcher.refreshJob(applicationContext)
            // ⛔ درسٌ أُضيف بين آخر قراءة للطابور وانتهاء الوظيفة لا يُسقَط بصمت.
            if (!retry && !UploadQueue.isPaused() && UploadQueue.peek() != null) {
                LessonUploadWorker.kick(applicationContext)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        stopCode = params.stopReason
        stopped = true
        work?.cancel()
        // الطابور والجلسات محفوظة؛ النظام يعيد الجدولة (إلّا إيقاف المستخدم الصريح).
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}

/**
 * جدولة وظيفة الرفع وحالتها — خارج الخدمة (المقيّدة بـ14+) كي يناديها العامل
 * والواجهة على كلّ إصدار، والفحص الصريح للإصدار في كلّ دالّة.
 */
object LessonUploadJobs {
    internal const val TAG = "LessonUploadJob"

    /** بعيد عن نطاق WorkManager (1000–3000) وعن وظيفة تنزيل التطبيق (4210). */
    const val JOB_ID = 4711

    @VisibleForTesting
    internal const val KEY_ACCOUNT = "account"
    private const val PREFS = "lesson_upload_job"
    private const val KEY_ATTEMPTS = "attempts"

    /** ≈8 م.ب لكلّ درس — تقدير يساعد النظام على الجدولة لا أكثر. */
    private const val ESTIMATED_BYTES_PER_LESSON = 8L * 1024 * 1024

    internal val running = AtomicInteger(0)

    /** هل تعمل الوظيفة الآن في هذه العمليّة؟ */
    val isRunning: Boolean get() = running.get() > 0

    /**
     * عدّاد مرّات البدء المتتالية (نظير `runAttemptCount`): يُحفظ على القرص
     * لأنّ JobParameters لا تحمله، ويُصفَّر بانتهاءٍ بلا إعادة محاولة.
     */
    internal fun nextAttempt(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val attempt = prefs.getInt(KEY_ATTEMPTS, 0)
        prefs.edit().putInt(KEY_ATTEMPTS, attempt + 1).apply()
        return attempt
    }

    internal fun resetAttempts(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_ATTEMPTS, 0).apply()
    }

    /** حالة الوظيفة كما يراها JobScheduler: تعمل، أو تنتظر، أو لا شيء. */
    fun currentState(context: Context): WorkInfo.State? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return null
        if (isRunning) return WorkInfo.State.RUNNING
        val pending = runCatching {
            context.getSystemService(JobScheduler::class.java)?.getPendingJob(JOB_ID)
        }.getOrNull()
        return if (pending != null) WorkInfo.State.ENQUEUED else null
    }

    /**
     * يجدول وظيفة النقل. `true` = الطابور في عهدتها الآن (تعمل، أو تنتظر
     * شبكتها، أو قُبلت جدولتها). `false` على ما دون 14، أو بلا حساب، أو
     * حين يرفض النظام (التطبيق في الخلفية) — فيعود المُنادي إلى WorkManager.
     *
     * ⚠️ جدولة المعرّف نفسه **توقف** الوظيفة الجارية وتستبدلها، فلا جدولة
     * فوق وظيفة تعمل أو تنتظر.
     */
    fun schedule(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return false
        if (isRunning) return true
        val account = AdminSession.accountKey()
        if (account.isBlank()) return false
        val ok = runCatching {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return false
            if (scheduler.getPendingJob(JOB_ID)?.isUserInitiated == true) return true
            scheduler.schedule(jobInfo(context, account, UploadQueue.liveCount())) ==
                JobScheduler.RESULT_SUCCESS
        }.onFailure {
            // التطبيق في الخلفية: النظام لا يقبل وظيفة بمبادرة المستخدم.
            Log.i(TAG, "user-initiated upload job not scheduled: ${it.javaClass.simpleName}")
        }.getOrDefault(false)
        if (ok) UploadWorkWatcher.refreshJob(context)
        return ok
    }

    @VisibleForTesting
    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
internal fun jobInfo(context: Context, account: String, lessons: Int): JobInfo {
        val network = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            .build()
        return JobInfo.Builder(JOB_ID, ComponentName(context, LessonUploadJobService::class.java))
            .setUserInitiated(true)
            .setRequiredNetwork(network)
            .setEstimatedNetworkBytes(0L, lessons.coerceAtLeast(1) * ESTIMATED_BYTES_PER_LESSON)
            // خطّيّ كعامل WorkManager: قيد الشبكة هو الحارس الحقيقيّ.
            .setBackoffCriteria(30_000L, JobInfo.BACKOFF_POLICY_LINEAR)
            .setExtras(PersistableBundle().apply { putString(KEY_ACCOUNT, account) })
            .build()
    }
}
