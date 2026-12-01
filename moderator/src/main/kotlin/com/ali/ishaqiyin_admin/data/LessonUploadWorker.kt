package com.ali.ishaqiyin_admin.data

import android.Manifest
import android.app.NotificationChannel
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.ListenableWorker.Result
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.ali.ishaqiyin_admin.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.isActive
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/** قناة إشعار تقدّم الرفع (منخفضة الأهميّة — لا تُصدر صوتاً). */
private const val UPLOAD_CHANNEL = "admin_uploads"
internal const val UPLOAD_NOTIFICATION_ID = 4711

/**
 * أساس معرّفات إشعارات الاكتمال — بعيد عن [UPLOAD_NOTIFICATION_ID] فلا
 * يمحو إشعارُ اكتمالٍ إشعارَ التقدّم الجاري.
 */
private const val DONE_NOTIFICATION_BASE = 500_000

/**
 * أساس معرّفات إشعارات الفشل الدائم — بعيد عن [DONE_NOTIFICATION_BASE]
 * (أقصى إزاحة 0xFFFF) فلا يمحو إشعارُ فشلٍ إشعارَ اكتمالٍ ولا العكس.
 */
private const val FAILED_NOTIFICATION_BASE = 600_000

/**
 * ⏸ إشارة «أُوقفت المهمّة مؤقّتاً».
 *
 * ⛔ مهمّة Firebase الموقوفة بـ`pause()` لا تُطلق نجاحاً ولا فشلاً، فبلا هذه
 * الإشارة يبقى العامل معلّقاً في `suspendCancellableCoroutine` إلى الأبد بعد
 * كلّ ضغطة «إيقاف مؤقّت». ليست `CancellationException` عمداً: الإيقاف قرار
 * مشرف لا إيقاف نظام، ومساراهما مختلفان.
 */
private class UploadPausedException : Exception("upload paused")

/**
 * 📤 عامل رفع الدروس — يعالج الطابور **تسلسليّاً بالدور** فيصل أوّل درس
 * أُضيف أوّلاً إلى التطبيق العام.
 *
 * الاستئناف الحقيقي: نحفظ `uploadSessionUri` من Firebase فور صدورها، فإذا
 * انقطع الاتصال (أو مات التطبيق) استُكمل الرفع من البايت الذي توقّف عنده
 * بدل البدء من الصفر. وWorkManager يعيد تشغيلنا تلقائياً بقيد «متّصل».
 */
/**
 * ما يحتاجه [LessonUploadWorker.Engine] من مُضيفه: عدّاد البدء، والإيقاف وسببه
 * (رموز `WorkInfo.STOP_REASON_*` تطابق `JobParameters.STOP_REASON_*`)، والإشعار.
 */
interface UploadHost {
    val runAttemptCount: Int
    val isStopped: Boolean

    /** وظيفة النقل تستنزف الطابور كلّه؛ عامل WorkManager ينسحب بعد كلّ درس. */
    val drainsWholeQueue: Boolean
    fun stopReason(): Int
    suspend fun setForeground(info: ForegroundInfo)

    /** `null` = لا مستقبل يُراقَب (إشعار نُشر مباشرة). */
    fun setForegroundAsync(info: ForegroundInfo): ListenableFuture<Void>?
}

class LessonUploadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        // 📤 أندرويد 14+: الرفع الطويل يعيش في وظيفة نقل بيانات بمبادرة المستخدم
        // لا في خدمة أماميّة. إن قبل النظام جدولتها (أو كانت تعمل) تسلّمت الطابور.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            LessonUploadJobs.schedule(applicationContext)
        ) {
            return Result.success()
        }
        return try {
            runLock.withLock { Engine(applicationContext, host).run(inputData.getString("account")) }
        } finally {
            // على 14+ إشعار التقدّم عاديّ لا أماميّ، فلا يزيله WorkManager وحده.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                runCatching { NotificationManagerCompat.from(applicationContext).cancel(UPLOAD_NOTIFICATION_ID) }
            }
        }
    }

    private val host = object : UploadHost {
        override val runAttemptCount: Int get() = this@LessonUploadWorker.runAttemptCount
        override val isStopped: Boolean get() = this@LessonUploadWorker.isStopped
        override val drainsWholeQueue: Boolean = false

        override fun stopReason(): Int =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                this@LessonUploadWorker.stopReason
            } else {
                WorkInfo.STOP_REASON_UNKNOWN
            }

        override suspend fun setForeground(info: ForegroundInfo) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                // ⛔ لا خدمة أماميّة على 14+ (لا نوع مصرَّح به): إشعار عاديّ فقط،
                // والرمي يُبلغ الواجهة أنّ الرفع بلا حماية الخلفية.
                postPlain(applicationContext, info)
                throw IllegalStateException("no foreground service outside a user-initiated job")
            }
            this@LessonUploadWorker.setForeground(info)
        }

        override fun setForegroundAsync(info: ForegroundInfo): ListenableFuture<Void>? {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                postPlain(applicationContext, info)
                return null
            }
            return this@LessonUploadWorker.setForegroundAsync(info)
        }
    }

    /**
     * 🔁 محرّك الطابور نفسه — مشترك بين مُضيفَين:
     * • [LessonUploadWorker] على WorkManager (أندرويد 7–13 بخدمة أماميّة بلا نوع،
     *   وعلى 14+ احتياطاً حين يتعذّر بدء وظيفة النقل من الخلفية).
     * • [LessonUploadJobService] وظيفة «نقل بيانات بمبادرة المستخدم» على 14+،
     *   بديلاً عن خدمة dataSync الأماميّة (لا إذن FOREGROUND_SERVICE_DATA_SYNC).
     * الشيفرة أدناه هي جسد العامل القديم حرفيّاً؛ ما كان يُسأل عنه من WorkManager
     * (عدّاد البدء، والإيقاف وسببه، والإشعار الأماميّ) صار يُسأل عنه من [host].
     */
    class Engine(
        private val applicationContext: Context,
        private val host: UploadHost,
    ) {
        private val runAttemptCount: Int get() = host.runAttemptCount
        private val isStopped: Boolean get() = host.isStopped

        /**
         * ⛔ لا `Result.failure()` في أيّ مسار: مع `APPEND` فإنّ فشل الأب يُلغي
         * كلّ أبنائه، فلا يبقى للطابور عمل مجدول واحد — والواجهة كانت لا تقرأ
         * `WorkInfo` فلا تملك ما تكتشف به ذلك، فتبقى تقول «بانتظار الدور» أبداً.
         * لذلك يُلَفّ جسد العمل كلّه، وأيّ عطل يهرب يعود بـ`retry` لا بـ`failure`.
         */
        suspend fun run(account: String?): Result {
            if (account == null) return Result.success()
            if (account != AdminSession.accountKey() || AdminSession.token == null) return Result.success()
            return try {
                kotlinx.coroutines.withContext(AdminSession.WorkAccount(account)) { runQueue() }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (t: Throwable) {
                Log.e(TAG, "doWork crashed (attempt $runAttemptCount)", t)
                retryOrGiveUp("تعذّر تشغيل الرفع: ${t.arabicReason()}")
            }
        }

        /**
         * ⛔ **كلّ** انسحاب مؤقّت يمرّ من هنا: لا يبقى في `doWork` مسار واحد يعيد
         * `retry` بلا عدّاد.
         *
         * `runAttemptCount` عدّاد WorkManager للمحاولات المتتالية (يصفّره نجاحٌ أو
         * `REPLACE`)، فيغطّي المسارات التي لا عدّاد لها في العنصر نفسه: انهيار
         * `doWork`، وإيقاف النظام، وسباق الإيقاف/الاستئناف. وعند بلوغ السقف
         * يُركن رأس الطابور بإشعار صريح بدل الدوران الصامت إلى الأبد.
         */
        private fun retryOrGiveUp(reason: String): Result {
            if (runAttemptCount < MAX_RUN_ATTEMPTS) return Result.retry()
            Log.e(TAG, "giving up after $runAttemptCount starts: $reason")
            // ⛔ **لا يُركن هنا درسٌ أبداً**، وهذا مقصود:
            //
            // `runAttemptCount` **ليس عدّاد فشل** — إنّه عدّاد *مرّات البدء*:
            // `WorkerWrapper` يزيده عند كل انتقال ENQUEUED⇒RUNNING، وإيقافُ
            // النظام للعامل يعيده إلى ENQUEUED. فرفعٌ طويل أوقفه النظام اثنتي
            // عشرة مرّة (Doze، أو سقف dataSync، أو إسبات سامسونج) يبلغ السقف
            // وهو **سليم تماماً** — وكان يُركن هنا بإشعار «تعذّر رفع الدرس»
            // ويخرج من دور الرفع، بينما عدّاداته الحقيقيّة كلّها بعيدة عن
            // سقوفها. وزيادةً كان يُركن `peek()` — أي رأس الطابور، وقد لا
            // يكون هو الذي فشل أصلاً.
            //
            // العدّادات التي تعرف ما فشل ولماذا محفوظةٌ في العنصر نفسه:
            // `attempts` و`netFailures` و`interruptions` — وهي وحدها التي
            // تَركن. وهنا نكتفي بإنهاء العقدة بنجاح، والبانر يقول للمشرف
            // «⚠️ متوقّف — اضغط لإعادة التشغيل» لأنّ لا `WorkInfo` بعدها.
            //
            // ولا `failure` أبداً: فشل الأب مع APPEND يُلغي **كلّ** أبنائه فلا
            // يبقى للطابور عمل مجدول واحد.
            //
            // ⚠️ لكنّ الانتهاء هنا SUCCEEDED كان يترك الطابور **بلا عمل مجدول
            // واحد** وفيه دروس حيّة: يتجمّد الرفع حتى يتدخّل إنسان أو تعود الشبكة،
            // خلافاً لِما تَعِد به الورقة نصّاً («الرفع يكمل في الخلفية»). عقدة
            // جديدة بعدّاد بدء مصفَّر تُبقي الوعد قائماً.
            if (UploadQueue.peek() != null) kick(applicationContext)
            return Result.success()
        }

        private suspend fun runQueue(): Result {
            UploadQueue.init(applicationContext)
            ensureChannel()
            startForeground()

            // ما فشل في هذه التشغيلة بعينها: الحلقة تُدوّر إلى ما بعده بدل أن
            // ينسحب العامل. ⚠️ كان مسارا الفشل يخرجان بـ`return Result.retry()`
            // لا بـ`continue`، فدرس واحد ملفّه تالف يحبس عشرين درساً خلفه إلى
            // الأبد وكلّها تُعرض «بانتظار الدور» — نصّ صادق شكلاً كاذب معنى.
            val skipped = mutableSetOf<String>()
            // عنصر واحد يُمنح جلسة جديدة مرّة واحدة لكلّ تشغيلة بعد «جلسة ميّتة».
            val freshSession = mutableSetOf<String>()
            var needsRetry = false

            while (true) {
                // ⚠️ لم يكن يُفحص `isStopped` في أيّ موضع، فتمضي الشيفرة على عامل
                // ميت: كتابات تفضيلات ونداءات شبكة بلا عدّ ولا أثر محفوظ.
                if (isStopped) {
                    val reason = stopReasonText()
                    Log.w(TAG, "stopReason=${stopReasonCode()} ($reason) — انسحاب نظيف")
                    UploadQueue.setProgress(null)
                    return retryOrGiveUp(reason)
                }
                // ⏸ إيقاف مؤقّت: العامل ينسحب بنجاح ولا يُعاد جدولته — الطابور
                // والجلسات والملفّات كلّها باقية، ويوقظه زرّ «استئناف» وحده.
                if (UploadQueue.isPaused()) {
                    markPaused()
                    return Result.success()
                }
                // قراءة طازجة في كلّ دورة: الحالة قد تتغيّر أثناء الرفع
                // (إلغاء من المشرف، أو جلسة استئناف حُفظت).
                val item = UploadQueue.peek(skipped) ?: break
                // 🔒 حارس ملكيّة: `kickNow` بـREPLACE يُنشئ WorkSpec بمعرّف جديد،
                // فحارس Processor لا يمنع تشغيل عامل ثانٍ بينما الأوّل ينسحب
                // (و`pause()` غير متزامن). كاتبان على جلسة استئناف واحدة =
                // إزاحات متضاربة. ⛔ لا يبدأ عاملان على العنصر نفسه أبداً.
                if (UploadQueue.isActive(item.id)) {
                    Log.w(TAG, "item ${item.id} already active — انسحاب لتفادي كاتبين")
                    return retryOrGiveUp("تعارض تشغيلَي رفع")
                }
                lastPercent = item.lastPercent
                val file = File(item.localPath)
                if (!file.exists() || file.length() == 0L) {
                    // الملفّ ضاع (مسح يدويّ/تخزين ممتلئ). لا يُزال بصمت: المشرف
                    // كان قد وُعِد بإشعار عند الاكتمال، فالإزالة الصامتة تجعله
                    // ينتظر ما لن يأتي. يُركن بسبب مقروء ويصله إشعار فشل.
                    Log.w(TAG, "missing local file for ${item.id}")
                    park(item, MISSING_FILE_ERROR)
                    skipped += item.id
                    continue
                }
                // ⛔ ملفّ فوق حدّ الرفع لا يُحاوَل أصلاً: `MinbarAdminApi.upload` يرفضه
                // بـ`require` قبل أوّل بايت، فكان يُحسب «فشلاً» خمس مرّات متتالية
                // بلا أيّ فائدة ثمّ يُركن بسبب عامّ. يُركن فوراً بسببه الصريح.
                if (item.uploadedPath == null && file.length() > MAX_LESSON_BYTES) {
                    Log.w(TAG, "file too large for ${item.id}: ${file.length()}")
                    park(item, TOO_LARGE_ERROR, MAX_ATTEMPTS)
                    skipped += item.id
                    continue
                }

                Log.i(TAG, "start id=${item.id} pct=${item.lastPercent}")
                // الحالة تُثبَّت على القرص **قبل** أوّل بايت: بها وحدها يعرف
                // التطبيق بعد إعادة الإقلاع أنّ هذا الدرس كان في الطريق.
                UploadQueue.markUploading(item.id, item.lastPercent)
                UploadQueue.setProgress(UploadProgress(item.id, item.title, item.lastPercent))
                try {
                    val url = uploadWithResume(item, file)
                    if (UploadQueue.consumeCancelled(item.id) || UploadQueue.byId(item.id) == null) {
                        // ألغاه المشرف أثناء الرفع: لا يُنشر، ويُحذف ما رُفع
                        // كي لا يبقى ملفّ يتيم في التخزين.
                        Log.i(TAG, "cancelled during upload: ${item.id}")
                        runCatching { StorageService.deleteFileOrThrow(url.second) }
                        UploadQueue.remove(item.id)
                        UploadQueue.setProgress(null)
                        continue
                    }
                    val lessonId = AdminRepository.addLesson(
                        title = item.title,
                        categoryId = item.categoryId,
                        subcategoryId = item.subcategoryId,
                        // اسما القسمين: بلاهما يكتبهما الخادم فارغَين فيسقط سطر
                        // القسم من نسخة الدرس في «سلة المحذوفات».
                        categoryName = item.categoryName,
                        subcategoryName = item.subcategoryName,
                        audioUrl = url.first,
                        audioStoragePath = url.second,
                        addedBy = item.addedBy,
                        featured = item.featured,
                        featuredUntilMs = item.featuredUntilMs,
                        // ختم لحظة الإدراج: يحفظ الترتيب في التطبيق العام.
                        createdAtMs = item.queuedAtMs,
                        // مفتاح ثابت: إعادة المحاولة بعد ضياع الردّ لا تُنشئ درساً ثانياً.
                        clientKey = item.id,
                        sourceSha256 = lastUploadSha,
                    )
                    // ⛔ إلغاءٌ وصل **أثناء** إنشاء الدرس: فحص الإلغاء أعلاه يسبق
                    // `addLesson` بجولتين على الشبكة، والمقبض النشط باقٍ حتى `finally`
                    // فلا يحذف `cancelNow` الأصل — كان الدرس يُنشر رغم أنّ حوار
                    // الإلغاء وعد «لن يُنشر الدرس»، ويصل إشعار «اكتمل الرفع». يُنقل
                    // الآن إلى سلّة المحذوفات (قابل للاسترجاع) ولا يُنشر نصّه.
                    if (UploadQueue.consumeCancelled(item.id) || UploadQueue.byId(item.id) == null) {
                        Log.i(TAG, "cancelled while creating lesson: ${item.id} → $lessonId")
                        val trashed = lessonId.isNotEmpty() && runCatching {
                            com.ali.ishaqiyin_admin.core.MinbarAdminApi.delete("/admin/lessons/$lessonId")
                        }.isSuccess
                        UploadQueue.remove(item.id)
                        UploadQueue.setProgress(null)
                        if (!trashed) notifyCancelTooLate(item)
                        continue
                    }
                    // «النص المشروح» المرافق (إن أُرفق بالنموذج): يُنشر بعد إنشاء
                    // الدرس مباشرة. فشله لا يُفشل الدرس — المشرف يضيفه يدوياً.
                    // ⛔ كان الفشل يُكتب في السجلّ وحده فيضيع النصّ والصور بصمت ويظنّ
                    // المشرف أنّها نُشرت — صار يُذكر في إشعار الاكتمال نفسه.
                    var transcriptFailed = false
                    if (item.hasTranscript && lessonId.isNotEmpty()) {
                        runCatching { publishTranscript(item, lessonId) }
                            .onFailure {
                                transcriptFailed = true
                                Log.w(TAG, "transcript publish failed for $lessonId: $it")
                            }
                    }
                    UploadQueue.remove(item.id)
                    UploadQueue.setProgress(null)
                    // إشعار الاكتمال: المشرف أغلق الشاشة غالباً، فبلا هذا لا
                    // يعرف أنّ درسه وصل إلّا بالعودة إلى اللوحة.
                    notifyUploadDone(item, transcriptFailed)
                    // 🔋 ننسحب بعد كلّ درس مكتمل ونُعيد الإدراج: خدمة dataSync
                    // محكومة بستّ ساعات لكلّ 24، وحلقة تستنزف الطابور كلّه في
                    // تشغيلة واحدة كانت تحرق الميزانيّة دفعةً واحدة ثمّ يعود كلّ
                    // رفع بعدها محكوماً بعشر دقائق. ⚠️ الترتيب لا يتأثّر: الدور
                    // محفوظ في `seq` وفي `peek` لا في سلسلة WorkManager.
                    // وظيفة النقل (14+) لا سقف ستّ ساعات لها: تستنزف الطابور كلّه.
                    if (!host.drainsWholeQueue && UploadQueue.peek(skipped) != null) {
                        kick(applicationContext)
                        return Result.success()
                    }
                } catch (cancel: CancellationException) {
                    // إيقاف WorkManager (فقدان قيد الشبكة/انتهاء مهلة الخدمة
                    // الأماميّة/Doze) ليس فشلاً للدرس: لا يُحسب من المحاولات ولا
                    // يمسّ جلسة الاستئناف — نُعيد رميه احتراماً للتزامن البنيوي.
                    // ⚠️ لكنّه كان يمرّ بلا أثر محفوظ يقول «أُوقفت هنا»، فيُعرض
                    // العنصر بعدها «بانتظار الدور» بشريط عند صفر.
                    val reason = stopReasonText()
                    Log.w(TAG, "stopReason=${stopReasonCode()} ($reason) id=${item.id} pct=$lastPercent")
                    val stops = item.interruptions + 1
                    UploadQueue.update(item.id) {
                        it.copy(
                            state = UploadState.INTERRUPTED,
                            interruptions = stops,
                            stoppedReason = reason,
                            lastPercent = lastPercent,
                            lastRunAtMs = System.currentTimeMillis(),
                        )
                    }
                    // ⛔ للانسحاب سقف أيضاً: كان `interruptions` يُزاد ولا يُفحص في
                    // سطر واحد، فدرس يوقفه النظام في كلّ دورة (إسبات/مهلة الخدمة
                    // الأماميّة) يدور أبداً بلا ركن ولا إشعار ولا مخرج للمشرف.
                    if (stops >= MAX_INTERRUPTIONS) {
                        park(item, "$reason — توقّف $stops مرّة", item.attempts)
                    }
                    UploadQueue.setProgress(null)
                    throw cancel
                } catch (e: Exception) {
                    // إلغاء المشرف للعنصر الجاري يُلغي مهمّة Firebase فترمي
                    // استثناءً عاماً: بلا هذا الفحص كان يُحسب محاولةً على عنصر
                    // أزيل أصلاً ويُعاد العامل بتأخير backoff يعطّل بقية الطابور،
                    // ويبقى العلم في `cancelled` إلى الأبد.
                    if (UploadQueue.consumeCancelled(item.id) || UploadQueue.byId(item.id) == null) {
                        UploadQueue.setProgress(null)
                        continue
                    }
                    // ⏸ الإيقاف يوقف مهمّة Firebase فتصل إشارة [UploadPausedException]
                    // — وهو ليس فشلاً: لا يُحسب من المحاولات، ولا تُمسح جلسة
                    // الاستئناف، فيُكمل «استئناف» من البايت نفسه. الفحص **قبل**
                    // فحص الشبكة كي لا يُعاد جدولة العامل فيستأنف رفعاً أوقفه المشرف.
                    if (UploadQueue.isPaused()) {
                        UploadQueue.update(item.id) { it.copy(state = UploadState.QUEUED) }
                        markPaused(item.title)
                        return Result.success()
                    }
                    if (e is UploadPausedException) {
                        // أُعيد التشغيل قبل أن ننسحب: ننسحب بـretry فيبدأ من جديد
                        // بالجلسة نفسها (و«استئناف» يوقظه فوراً بـkickNow).
                        Log.i(TAG, "resumed while pausing — retry")
                        UploadQueue.setProgress(null)
                        return retryOrGiveUp("تعذّر استئناف الرفع")
                    }
                    when {
                        // ☠️ جلسة ميّتة: أنهاها الخادم أو مضت صلاحيّتها (404/410).
                        // ⛔ لا تُعدّ فشلاً شبكيّاً: رسالتها `IOException` صريح،
                        // وكان التصنيف الفضفاض يعيدها إلى الأبد على الجلسة ذاتها.
                        isDeadSession(e) && freshSession.add(item.id) -> {
                            Log.i(TAG, "session wiped: server terminated session (${e.message})")
                            UploadQueue.saveSession(item.id, null)
                            UploadQueue.setProgress(null)
                            continue
                        }
                        isNetworkFailure(e) -> {
                            // انقطاع شبكة: نُبقي الجلسة والملفّ. ⛔ وله عدّاد
                            // محفوظ بسقف — كان هذا الفرع يعيد `retry` بلا عدّ ولا
                            // ركن ولا إشعار: مسار بلا نهاية يبقي الدرس عالقاً أبداً.
                            val net = item.netFailures + 1
                            Log.w(TAG, "network failure ($net) for ${item.id}: $e")
                            if (net >= MAX_NET_FAILURES) {
                                park(item, "تعذّر الاتصال بعد $net محاولة")
                            } else {
                                // ⚠️ لا نمحو الأثر: كان `lastError = null` يُخفي
                                // سطر الخطأ **وزرّ إعادة المحاولة معاً**، فيبقى
                                // العنصر بلا مخرج غير حذفه وفقد نسخته الوحيدة.
                                UploadQueue.update(item.id) {
                                    it.copy(
                                        netFailures = net,
                                        state = UploadState.WAITING,
                                        // ⚠️ لا يدّعي السببُ المحفوظ انقطاعاً:
                                        // `isNetworkFailure` يصنّف `SocketException`
                                        // و`SSLException` شبكيّاً بلا اشتراط انقطاع،
                                        // فكان النصّ يقول «بانتظار عودته» فوق واي‑فاي
                                        // سليم. ادّعاء الانقطاع صار للواجهة وحدها،
                                        // وهي تقرؤه من [NetworkMonitor.online] الحيّ.
                                        lastError = "تعذّر النقل — يعيد المحاولة (المحاولة $net)",
                                        lastPercent = lastPercent,
                                    )
                                }
                                needsRetry = true
                            }
                            UploadQueue.setProgress(null)
                            skipped += item.id
                            continue
                        }
                        else -> {
                            val attempts = item.attempts + 1
                            // السبب يُترجَم مرّة واحدة هنا: رسالة Firebase الخام
                            // بالإنجليزية كانت تُحفظ ثم تُعرض للمشرف كما هي.
                            val reason = e.arabicReason()
                            Log.w(TAG, "upload failed ($attempts) for ${item.id}: $e")
                            if (attempts >= MAX_ATTEMPTS) {
                                // فشل مستمرّ غير شبكيّ (رفض صلاحية، أو صيغة ملفّ
                                // ترفضها قواعد التخزين) — يُركن صراحةً فيخرج من
                                // دور الرفع ويبقى معروضاً ليقرّر المشرف.
                                park(item, reason, attempts)
                            } else {
                                // ⛔ **الجلسة تبقى**: كان هذا الفرع يمسحها في كلّ
                                // فشل غير شبكيّ، وهو أوسع ممّا يبدو — `isNetworkFailure`
                                // لا يعدّ `ERROR_RETRY_LIMIT_EXCEEDED` انقطاعاً إلا
                                // والشبكة معلَنة ساقطة، بينما `NetworkMonitor` يعدّها
                                // قائمة بمجرّد إعلان `INTERNET` بلا `VALIDATED`.
                                // فشبكةٌ «متّصلة لا تنقل» — وهي بالضبط الحالة التي
                                // بُنيت عليها هذه المهمّة — كانت تسقط هنا فتُمحى
                                // نقطة الاستئناف ويبدأ الرفع من الصفر في كل دورة.
                                //
                                // وانتهاءُ الجلسة مُغطّى في موضعين آخرين لا ثالث
                                // لهما: [isDeadSession] (٤٠٤/٤١٠ أو رسالة الخادم
                                // الصريحة)، وفحص عمر الجلسة قبل المحاولة. فلا
                                // حاجة إلى محوٍ احتياطيّ يخسر كل ما رُفع.
                                //
                                // ويبقى مخرجٌ واحد: **المحاولة الأخيرة** تبدأ
                                // بجلسة جديدة، فإن كان العطل في الجلسة نفسها
                                // ولم يُكتشف، جُرِّب البديل مرّة قبل الركن.
                                val lastTry = attempts >= MAX_ATTEMPTS - 1
                                if (lastTry) {
                                    Log.i(TAG, "session wiped: last attempt before parking ($reason)")
                                }
                                UploadQueue.update(item.id) {
                                    it.copy(
                                        attempts = attempts,
                                        lastError = reason,
                                        sessionUri = if (lastTry) null else it.sessionUri,
                                        sessionSavedAtMs = if (lastTry) 0L else it.sessionSavedAtMs,
                                        // المحاولة الأخيرة تبدأ برفع جديد أيضاً.
                                        uploadedSha = if (lastTry) "" else it.uploadedSha,
                                        lastPercent = lastPercent,
                                        state = UploadState.QUEUED,
                                    )
                                }
                                needsRetry = true
                            }
                            UploadQueue.setProgress(null)
                            skipped += item.id
                            continue
                        }
                    }
                } finally {
                    // كانت تُمسح عند النجاح فقط؛ عند الفشل يبقى زوج إلغاء قديم
                    // يشير إلى مهمّة ميتة.
                    UploadQueue.clearActiveTask(item.id)
                }
            }

            UploadQueue.setProgress(null)
            // ⛔ `retry` فقط إن بقي عنصر فاشل غير مركون؛ وإلّا `success` نظيفة.
            return if (needsRetry) retryOrGiveUp("تعذّر إكمال الرفع") else Result.success()
        }

        /**
         * ⚠️ `@Volatile`: يُكتب من خيط المستمعين ويُقرأ من خيط العامل، فبلاها
         * تُحفظ في «انقطع عند س%» نسبةٌ أقدم من الحقيقيّة.
         */
        @Volatile
        private var lastPercent: Int = 0

        /**
         * ركن نهائيّ: يخرج العنصر من دور الرفع ويصل المشرفَ إشعارٌ صريح.
         * ⚠️ بلا الإشعار كان الدرس الميّت يبدو «بانتظار الدور» إلى الأبد.
         */
        private fun park(item: PendingUpload, reason: String, attempts: Int = item.attempts) {
            UploadQueue.update(item.id) {
                it.copy(
                    attempts = attempts,
                    lastError = reason,
                    parked = true,
                    state = UploadState.PARKED,
                )
            }
            UploadQueue.setProgress(null)
            notifyUploadParked(item, reason)
        }

        /**
         * ⚠️ فشل بدء الخدمة الأماميّة كان يُبتلع في `runCatching` بلا سطر واحد:
         * على Android 12+ يُرمى `ForegroundServiceStartNotAllowedException` حين
         * يبدأ العمل والتطبيق في الخلفية، وبلا خدمة أماميّة يخضع الرفع لحدّ
         * JobScheduler (عشر دقائق) فلا يكتمل ملفّ 100MB أبداً. ⛔ لا يُبتلع ثانيةً.
         */
        private suspend fun startForeground() {
            runCatching { host.setForeground(foregroundInfo(null, 0)) }
                .onSuccess { UploadQueue.setBackgroundBlocked(false) }
                .onFailure {
                    Log.e(TAG, "setForeground failed — الرفع بلا حماية الخلفية", it)
                    UploadQueue.setBackgroundBlocked(true)
                }
        }

        private var foregroundWatched = false

        /**
         * ⚠️ `setForegroundAsync` يبلّغ الفشل عبر الـFuture لا برميٍ، فـ
         * `runCatching` وحدها **لم تكن تلتقطه أصلاً**. نراقب أوّل نداء فقط.
         */
        private fun pushForeground(title: String, percent: Int) {
            val future = runCatching { host.setForegroundAsync(foregroundInfo(title, percent)) }
                .getOrElse {
                    Log.e(TAG, "setForegroundAsync threw — الرفع بلا حماية الخلفية", it)
                    UploadQueue.setBackgroundBlocked(true)
                    return
                } ?: return
            if (foregroundWatched) return
            foregroundWatched = true
            runCatching {
                future.addListener(
                    Runnable {
                        runCatching { future.get() }.onFailure {
                            Log.e(TAG, "setForegroundAsync failed — الرفع بلا حماية الخلفية", it)
                            UploadQueue.setBackgroundBlocked(true)
                        }
                    },
                    Executor { it.run() },
                )
            }
        }

        /** رمز سبب إيقاف العامل — متاح من API 31 فقط، وقبله «غير معروف». */
        private fun stopReasonCode(): Int =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching { host.stopReason() }.getOrDefault(WorkInfo.STOP_REASON_UNKNOWN)
            } else {
                WorkInfo.STOP_REASON_UNKNOWN
            }

        /**
         * سبب الإيقاف بالعربية — يُحفظ في العنصر ويُعرض للمشرف.
         * ⚠️ كانت كلّ مُطلِقات الإيقاف (قيد الشبكة، مهلة dataSync، Doze، إسبات
         * سامسونج) تُنتج المشهد المرئيّ نفسه تماماً فيستحيل التشخيص.
         */
        private fun stopReasonText(): String = when (stopReasonCode()) {
            WorkInfo.STOP_REASON_CONSTRAINT_CONNECTIVITY -> "انقطع الاتصال"
            WorkInfo.STOP_REASON_FOREGROUND_SERVICE_TIMEOUT ->
                "انتهت مهلة الرفع في الخلفية — حدّ النظام اليوميّ"
            WorkInfo.STOP_REASON_CONSTRAINT_DEVICE_IDLE,
            WorkInfo.STOP_REASON_DEVICE_STATE,
            -> "أوقفه النظام لتوفير البطارية"
            WorkInfo.STOP_REASON_APP_STANDBY,
            WorkInfo.STOP_REASON_BACKGROUND_RESTRICTION,
            -> "قيّد النظام التطبيق في الخلفية"
            WorkInfo.STOP_REASON_QUOTA -> "استنفد التطبيق حصّة التشغيل في الخلفية"
            WorkInfo.STOP_REASON_TIMEOUT -> "تجاوز الرفع مهلة النظام"
            WorkInfo.STOP_REASON_CANCELLED_BY_APP -> "أُعيد تشغيل الطابور"
            WorkInfo.STOP_REASON_USER -> "أوقفه المستخدم"
            else -> "أوقفه النظام"
        }

        /**
         * حالة «موقوف مؤقّتاً» للواجهة: تُبقي العنوان والنسبة الأخيرة ظاهرين
         * فيعرف المشرف من أين سيُستأنف بدل شريط فارغ يوحي بأنّ شيئاً ضاع.
         */
        private fun markPaused(title: String? = null) {
            val current = UploadQueue.progress.value
            val item = UploadQueue.peek()
            // بلا معرّف لا بطاقة: نشر تقدّم بمعرّف فارغ يرسم بطاقة فارغة عالقة.
            val id = current?.id ?: item?.id.orEmpty()
            if (id.isEmpty()) return
            UploadQueue.setProgress(
                UploadProgress(
                    id = id,
                    title = title ?: current?.title ?: item?.title.orEmpty(),
                    percent = current?.percent ?: lastPercent,
                    paused = true,
                ),
            )
        }

        /**
         * هل هذا فشل شبكيّ؟
         *
         * ⛔ تصنيف ضيّق عمداً. كان الفحص القديم يعيد `true` لكلّ `IOException`
         * وكلّ سبب `IOException` حتى عمق 8 — و`StorageException` نفسها ترث
         * `IOException`، ورسالة «الجلسة أنهاها الخادم» ‏`IOException` صريح،
         * وكذلك `ENOSPC` (تخزين ممتلئ) و`FileNotFoundException`. فكانت أعطال
         * محلّية دائمة تُصنَّف «انقطاع شبكة» فتدور في حلقة أبديّة بلا عدّاد.
         * و`ERROR_RETRY_LIMIT_EXCEEDED` لا يُعدّ شبكيّاً إلّا والشبكة مقطوعة فعلاً.
         */
        private fun isNetworkFailure(e: Throwable): Boolean {
            var cause: Throwable? = e
            var depth = 0
            while (depth < CAUSE_DEPTH) {
                val current = cause ?: return false
                when (current) {
                    is UnknownHostException,
                    is SocketTimeoutException,
                    is SocketException,
                    is SSLException,
                    -> return true
                    // ⛔ ردّ الخادم المؤقّت (5xx/429/408) كان يُعدّ فشلاً «غير شبكيّ»
                    // فيُركن الدرس بعد خمس محاولات مع أنّ العطل عابر لا في الملفّ.
                    is com.ali.ishaqiyin_admin.core.MinbarAdminApi.ApiException ->
                        if (current.code in 500..599 || current.code == 429 || current.code == 408) return true
                    else -> Unit
                }
                cause = current.cause
                depth++
            }
            return false
        }

        /**
         * ☠️ جلسة الرفع القابلة للاستئناف ماتت على الخادم (أُنهيت أو مضت
         * صلاحيّتها): العلاج مسحُها وبدءُ جلسة جديدة، لا إعادة المحاولة عليها.
         * ⛔ كانت تُصنَّف «انقطاع شبكة» فلا يُمسح `sessionUri` أبداً ⇒ دوران أبديّ.
         */
        private fun isDeadSession(e: Throwable): Boolean {
            var cause: Throwable? = e
            var depth = 0
            while (depth < CAUSE_DEPTH) {
                val current = cause ?: return false
                val message = current.message.orEmpty()
                if (message.contains("terminated the upload session", ignoreCase = true) ||
                    message.contains("resumable session", ignoreCase = true)
                ) {
                    return true
                }
                cause = current.cause
                depth++
            }
            return false
        }

        /** رفع مع استئناف — يعيد (رابط التنزيل، مسار التخزين). */
        /** بصمة آخر أصل رُفع (يحسبها الخادم من البايتات الواصلة) — تُمرَّر مع إنشاء الدرس. */
        private var lastUploadSha = ""

        /**
         * الرفع إلى R2 عبر `minbar-api` (`PUT /admin/upload/originals/…`).
         *
         * لا جلسة قابلة للاستئناف: حدّ الطلب 100 م.ب والدروس دونه بكثير، فالإعادة
         * من الصفر أرخص وأبسط من جلسات Firebase التي كانت تموت وتُحيى. الإيقاف
         * والإلغاء من الواجهة يلغيان الطلب الجاري ويُعامَلان كإيقاف مؤقّت.
         * يعيد (رابط فارغ، مفتاح الأصل): الدرس يُسجَّل pending ثم يثبّته خطّ الترميز.
         */
        private suspend fun uploadWithResume(
            item: PendingUpload,
            file: File,
        ): Pair<String, String> {
            // ♻️ رُفع الأصل فعلاً في محاولة سابقة وفشل ما بعده (إنشاء الوثيقة):
            // لا يُعاد PUT الملفّ كاملاً — المفتاح والبصمة محفوظان في العنصر.
            val already = item.uploadedPath
            if (already != null && item.uploadedSha.isNotEmpty()) {
                Log.i(TAG, "reuse uploaded original for ${item.id}: $already")
                // ⛔ يُعلَّم نشطاً هنا أيضاً: بلا ذلك يعدّه `cancelNow` مركوناً
                // فيحذف أصله من R2 بينما `addLesson` يُنشئه — درس حيّ برابط ميت.
                UploadQueue.markActive(item.id)
                lastUploadSha = item.uploadedSha
                lastPercent = 100
                UploadQueue.setProgress(UploadProgress(item.id, item.title, 100))
                return "" to already
            }
            val cleanName = file.name.removePrefix("${item.id}_")
            val key = "originals/${item.queuedAtMs}_$cleanName"
            val contentType = StorageService.mimeForExt(item.fileName.substringAfterLast('.', ""))
            val response = coroutineScope {
                val job = async {
                    com.ali.ishaqiyin_admin.core.MinbarAdminApi.upload(
                        "/admin/upload/$key", file, contentType,
                    ) { pct ->
                        if (pct != lastPercent) {
                            lastPercent = pct
                            UploadQueue.setProgress(UploadProgress(item.id, item.title, pct))
                            UploadQueue.heartbeat(item.id, pct)
                            pushForeground(item.title, pct)
                        }
                    }
                }
                UploadQueue.bindActiveTask(
                    id = item.id,
                    pause = { job.cancel() },
                    cancel = { job.cancel() },
                )
                try {
                    job.await()
                } catch (e: CancellationException) {
                    // إلغاء العامل نفسه يمرّ كما هو؛ أما إلغاء الطلب من الواجهة
                    // (إيقاف/إلغاء العنصر) فيُعامَل كإيقاف مؤقّت للعنصر.
                    if (!kotlinx.coroutines.currentCoroutineContext().isActive) throw e
                    throw UploadPausedException()
                } finally {
                    UploadQueue.endTransfer()
                }
            }
            val storedKey = response.getString("key")
            lastUploadSha = response.getString("sha256")
            UploadQueue.update(item.id) { it.copy(uploadedPath = storedKey, uploadedSha = lastUploadSha) }
            return "" to storedKey
        }


        private fun ensureChannel() = ensureUploadChannel(applicationContext)

        /**
         * 🔔 إشعار «اكتمل رفع: <العنوان>» على قناة تنبيهات الإدارة نفسها التي
         * ينشئها AdminApplication (admin_alerts).
         *
         * مستقلّ عن إشعار التقدّم: ذاك مُلازم (ongoing) ويختفي بانتهاء العامل،
         * فلولا هذا لم يبقَ للمشرف أثر يخبره بالاكتمال. ومعرّفه مشتقّ من معرّف
         * العنصر كي لا يمحو إشعارُ درسٍ إشعارَ الذي قبله.
         */
        /**
         * نشر «النص المشروح» المرافق لدرس الطابور: رفع صور الصفحات المحفوظة
         * محليّاً إلى مساحة النصوص ثم استدعاء upsertLessonTranscript، وحذف
         * النسخ المحليّة بعد النجاح.
         */
        private suspend fun publishTranscript(item: PendingUpload, lessonId: String) {
            val uploadedKeys = mutableListOf<String>()
            item.transcriptImagePaths.forEachIndexed { index, localPath ->
                val local = File(localPath)
                if (!local.exists()) return@forEachIndexed
                val bytes = com.ali.ishaqiyin_admin.util.ImageCompressor
                    .compressTranscriptImage(local.readBytes())
                val temp = File(applicationContext.cacheDir, "tx_${item.id}_$index.jpg")
                temp.writeBytes(bytes)
                try {
                    val key = "images/lesson_transcripts/$lessonId/${item.queuedAtMs}_$index.jpg"
                    val receipt = com.ali.ishaqiyin_admin.core.MinbarAdminApi.upload("/admin/upload/$key", temp, "image/jpeg")
                    uploadedKeys.add(receipt.getString("key"))
                } finally {
                    temp.delete()
                }
            }
            TranscriptsRepository.upsert(
                lessonId = lessonId,
                text = item.transcriptText,
                bookTitle = item.transcriptBookTitle,
                sourceRef = item.transcriptSourceRef,
                imagePaths = uploadedKeys,
            )
            item.transcriptImagePaths.forEach { runCatching { File(it).delete() } }
        }

        private fun notifyUploadDone(item: PendingUpload, transcriptFailed: Boolean = false) {
            val text = "اكتمل رفع: ${item.title.ifBlank { item.fileName }}" +
                if (transcriptFailed) " — لكن تعذّر نشر نصّه المشروح، أضفه من «إدارة المحتوى»." else ""
            val remaining = UploadQueue.liveCount()
            notifyUpload(
                item = item,
                contentTitle = "اكتمل رفع الدرس",
                text = text,
                bigText = if (remaining > 0) "$text\nبقي $remaining في طابور الرفع." else text,
                idBase = DONE_NOTIFICATION_BASE,
            )
        }

        /**
         * 🔔 إشعار الفشل الدائم — نظير [notifyUploadDone] وضرورته أشدّ: العنصر
         * المركون يخرج من دور الرفع فلن يُرفع أبداً، وبلا هذا الإشعار يظنّ
         * المشرف أنّ درسه ما زال في الدور.
         */
        private fun notifyUploadParked(item: PendingUpload, reason: String?) {
            val text = "تعذّر رفع: ${item.title.ifBlank { item.fileName }} — " +
                "أعد المحاولة من طابور الرفع"
            notifyUpload(
                item = item,
                contentTitle = "تعذّر رفع الدرس",
                text = text,
                bigText = if (reason.isNullOrBlank()) text else "$text\nالسبب: $reason",
                idBase = FAILED_NOTIFICATION_BASE,
            )
        }

        /**
         * 🔔 الإلغاء وصل بعد إنشاء الدرس وتعذّر نقله إلى السلّة: الدرس منشور فعلاً،
         * فلا يُترك المشرف يظنّ أنّ إلغاءه نفذ.
         */
        private fun notifyCancelTooLate(item: PendingUpload) {
            val text = "«${item.title.ifBlank { item.fileName }}» نُشر قبل أن يصل الإلغاء — " +
                "احذفه من «إدارة المحتوى» إن لم تُرده."
            notifyUpload(
                item = item,
                contentTitle = "تعذّر إلغاء الدرس",
                text = text,
                bigText = text,
                idBase = FAILED_NOTIFICATION_BASE,
            )
        }

        /** بناء إشعار الإدارة وإرساله — مشترك بين الاكتمال والفشل الدائم. */
        private fun notifyUpload(
            item: PendingUpload,
            contentTitle: String,
            text: String,
            bigText: String,
            idBase: Int,
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    applicationContext,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            val builder = NotificationCompat.Builder(applicationContext, AdminChannels.ALERTS)
                // أيقونة الشريط يجب أن تكون أحاديّة اللون: mipmap الملوّن يظهر مربّعاً أبيض.
                .setSmallIcon(R.drawable.ic_moderator_notification)
                .setContentTitle(contentTitle)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
            applicationContext.packageManager
                .getLaunchIntentForPackage(applicationContext.packageName)
                ?.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP) }
                ?.let { intent ->
                    builder.setContentIntent(
                        PendingIntent.getActivity(
                            applicationContext,
                            item.id.hashCode(),
                            intent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                        ),
                    )
                }
            runCatching {
                NotificationManagerCompat.from(applicationContext)
                    .notify(idBase + (item.id.hashCode() and 0xFFFF), builder.build())
            }
        }

        private fun foregroundInfo(title: String?, percent: Int): ForegroundInfo =
            // ⛔ بلا نوع خدمة أماميّة: أُزيل dataSync (يطالب Play بإقرار). على 7–13
            // تبدأ الخدمة بلا نوع، وعلى 14+ لا خدمة أماميّة أصلاً (انظر المضيفَين).
            ForegroundInfo(UPLOAD_NOTIFICATION_ID, progressNotification(applicationContext, title, percent))

    }

    companion object {
        /**
         * 🔒 محرّك واحد في العمليّة كلّها: عامل WorkManager ووظيفة النقل لا يرفعان
         * معاً أبداً (كاتبان على العنصر نفسه = تضارب). المنتظر يدخل بعد انسحاب الآخر.
         */
        val runLock = Mutex()

        /** قناة إشعار التقدّم — تُنشأ قبل أوّل إشعار (للمضيفَين معاً). */
        fun ensureUploadChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(
                    UPLOAD_CHANNEL,
                    "رفع الدروس",
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
        }

        /** إشعار تقدّم الرفع الملازم — بأيقونة منبر الذهبيّة الأحاديّة. */
        fun progressNotification(context: Context, title: String?, percent: Int): Notification {
            val remaining = UploadQueue.count()
            val text = when {
                title == null -> "جارٍ تجهيز الرفع…"
                remaining > 1 -> "$title — وبقي ${remaining - 1} غيره"
                else -> title
            }
            return NotificationCompat.Builder(context, UPLOAD_CHANNEL)
                .setSmallIcon(R.drawable.ic_moderator_notification)
                .setContentTitle("رفع درس صوتي")
                .setContentText(text)
                .setProgress(100, percent, title == null)
                .setOngoing(true)
                .setSilent(true)
                .build()
        }

        /** إشعار تقدّم عاديّ (لا أماميّ) لعامل 14+ الاحتياطيّ. */
        private fun postPlain(context: Context, info: ForegroundInfo) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            runCatching { NotificationManagerCompat.from(context).notify(info.notificationId, info.notification) }
        }

        private const val TAG = "LessonUpload"
        private const val MAX_ATTEMPTS = 5

        /**
         * سقف فشل الشبكة المتتالي قبل الركن. ⛔ لا يجوز أن يبقى في `doWork`
         * مسار واحد بلا عدّاد: كان فرع الشبكة يعيد `retry` أبداً بلا ركن ولا
         * إشعار ولا سطر خطأ، فيعلق الدرس حرفيّاً إلى ما لا نهاية.
         */
        private const val MAX_NET_FAILURES = 20

        /**
         * سقف المحاولات المتتالية للتشغيلة نفسها (عدّاد WorkManager: يصفّره
         * نجاحٌ أو `REPLACE`). به تُحدّ المساراتُ التي لا عدّاد لها في العنصر:
         * انهيار `doWork`، وإيقاف النظام، وسباق الإيقاف/الاستئناف.
         */
        private const val MAX_RUN_ATTEMPTS = 12

        /** سقف مرّات إيقاف النظام للعنصر الواحد قبل ركنه بإشعار. */
        private const val MAX_INTERRUPTIONS = 15

        /** عمق سلسلة الأسباب المفحوصة في تصنيف الأعطال. */
        private const val CAUSE_DEPTH = 8

        /** سبب مقروء يُعرض للمشرف حين تختفي النسخة المحليّة للدرس. */
        private const val MISSING_FILE_ERROR = "ضاع الملفّ المحلّي"

        /**
         * حدّ حجم الدرس الواحد — مطابق لحدّ `MinbarAdminApi.upload` (95 م.ب، دون
         * سقف طلب Cloudflare البالغ 100 م.ب). تقرؤه شاشة الإضافة أيضاً فترفض
         * الملفّ الكبير لحظة الإدراج بدل أن يُركن بعد ساعات.
         */
        const val MAX_LESSON_BYTES = 95L * 1024 * 1024

        private const val TOO_LARGE_ERROR =
            "حجم الملفّ يتجاوز حدّ الرفع (95 م.ب) — قسّمه إلى أجزاء أو اضغطه ثمّ أضفه من جديد."

        /**
         * خيط واحد لمستمعي مهمّة الرفع — انظر تعليق `addOnProgressListener`.
         * واحد لا مجمّع: النبضات تُحفظ بالترتيب، والكتابة نفسها متسلسلة.
         */
        private val listenerExecutor: Executor =
            Executors.newSingleThreadExecutor { r -> Thread(r, "minbar-upload-io") }

        const val WORK_NAME = "lesson_upload_queue"

        private fun request(): OneTimeWorkRequest =
            OneTimeWorkRequestBuilder<LessonUploadWorker>()
                .setInputData(androidx.work.workDataOf("account" to AdminSession.accountKey()))
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                // خطّي لا أُسّي: التأخير الأُسّي (20ث × 2^ن) كان يبلغ سقف
                // WorkManager (خمس ساعات) بعد نحو عشر محاولات ويبقى هناك،
                // فيصير الرفع يحاول مرّة كلّ خمس ساعات. قيد «متّصل» هو
                // الحارس الحقيقيّ فلا حاجة لتأخير طويل أصلاً.
                .setBackoffCriteria(BackoffPolicy.LINEAR, 30, TimeUnit.SECONDS)
                .build()

        /**
         * يوقظ الطابور للإضافة العاديّة: يبدأ فوراً إن كان هناك اتصال.
         *
         * APPEND_OR_REPLACE لا KEEP: مع KEEP كان درس يُضاف لحظة انتهاء العامل
         * لا يبدأ رفعه أبداً. ولا يقاطع رفعاً جارياً — وهذا بالضبط ما تحتاجه
         * إضافة خمسين ملفّاً من مجلّد دفعةً واحدة.
         */
        fun kick(context: Context) {
            // 14+: وظيفة النقل بمبادرة المستخدم أوّلاً (تُقبل والتطبيق ظاهر، أو
            // تعمل/تنتظر فعلاً). وإلّا فـWorkManager كما كان.
            if (LessonUploadJobs.schedule(context)) return
            WorkManager.getInstance(context)
                .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request())
        }

        /**
         * ⚡ إيقاظ فوريّ لكلّ تدخّل بشريّ صريح ولعودة الشبكة.
         *
         * ⚠️ دلالة APPEND_OR_REPLACE أنّ الاستبدال لا يقع إلّا إن كانت السلسلة
         * القائمة CANCELLED أو FAILED؛ وسلسلتنا لا تفشل أبداً، فكلّ ضغطة
         * «استئناف» أو «إعادة المحاولة» كانت تُلحَق ابناً **يبقى BLOCKED** خلف
         * عقدة نائمة في backoff قد تنام خمس ساعات — تأكيد بصريّ كاذب ولا شيء
         * يقع. REPLACE يلغي العقدة العالقة ويصفّر `runAttemptCount` فيبدأ الآن.
         * ⚠️ الترتيب لا يتأثّر: الدور محفوظ في `seq` وفي `peek` لا في السلسلة.
         *
         * ⛔ الحارس في الدالّة نفسها لا في كلّ مُنادٍ: REPLACE يُنشئ WorkSpec
         * بمعرّف **جديد**، فحارس `Processor` لا يمنع تشغيل عامل ثانٍ بينما
         * الأوّل ينسحب — و`pause()` غير متزامن، فقد تبقى بايتات الأوّل تُنقل
         * حين يبدأ الثاني على **جلسة الاستئناف نفسها**: كاتبان بإزاحات
         * متضاربة. فوق رفع جارٍ نكتفي بالإلحاق فيبدأ بعد انتهائه.
         */
        fun kickNow(context: Context) {
            // ⛔ حارسان لا واحد: تدفّق `WorkInfo` متأخّر — قيمته `false` في
            // عمليّة جديدة قبل أوّل إصدار — فيمرّ REPLACE فوق رفع جارٍ فعلاً.
            // [UploadQueue.isTransferring] حقيقةُ العمليّة نفسها: يبقى قائماً
            // حتى يصل مستمع النجاح/الإيقاف/الفشل.
            if (UploadWorkWatcher.isRunning() || UploadQueue.isTransferring()) {
                kick(context)
                return
            }
            if (LessonUploadJobs.schedule(context)) return
            WorkManager.getInstance(context)
                .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request())
        }
    }
}
