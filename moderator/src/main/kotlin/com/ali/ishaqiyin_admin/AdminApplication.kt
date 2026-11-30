package com.ali.ishaqiyin_admin

import android.app.Activity
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import com.ali.ishaqiyin_admin.data.AdminChannels
import com.ali.ishaqiyin_admin.data.AppPrefs
import com.ali.ishaqiyin_admin.data.LessonUploadWorker
import com.ali.ishaqiyin_admin.data.UploadQueue
import com.ali.ishaqiyin_admin.data.UploadWorkWatcher
import com.ali.ishaqiyin_admin.data.NetworkMonitor

object ModeratorRuntime {
    private var started = false
    private var account = ""

    @Synchronized
    fun start(application: Application) {
        val current = com.ali.ishaqiyin_admin.data.AdminSession.accountKey()
        if (current.isBlank()) return
        if (started) {
            if (current != account) {
                com.ali.ishaqiyin_admin.data.AdminRepository.invalidateSectionsCache()
                UploadQueue.init(application)
                account = current
                if (!UploadQueue.isEmpty()) LessonUploadWorker.kick(application)
            }
            return
        }
        account = current
        with(application) {
            AppPrefs.init(this)

            NetworkMonitor.start(this)

            createNotificationChannels()
            // طابور رفع الدروس: يُستأنف وحده إن بقيت فيه دروس من جلسة سابقة
            // (انقطاع اتصال أو إغلاق التطبيق أثناء الرفع).
            UploadQueue.init(this)
            // مراقبة حالة WorkManager: هي مصدر نصوص الواجهة الصادقة، وبها يُعرف
            // هل هناك عمل يجري فعلاً قبل أيّ إيقاظ.
            UploadWorkWatcher.start(this)
            // ⛔ `kick` لا `kickNow` هنا: حين يقرّر WorkManager تشغيل عامل الرفع
            // والعمليّة ميتة (بعد إعادة الإقلاع أو الإيقاف القسريّ) يُنشئ النظام
            // الـApplication **أوّلاً** ثمّ يشغّل العامل — فـ`kickNow` بـREPLACE
            // كان يُلغي هنا العملَ الذي أيقظ العمليّة أصلاً. الغرض في `onCreate`
            // «تأكّد أنّ هناك عملاً مجدولاً» لا «اقطع ما يجري».
            if (!UploadQueue.isEmpty()) LessonUploadWorker.kick(this)
            // ⏰ تنبيهات المشرفين باستطلاع ساعيّ (بديل FCM) — KEEP فلا تتكرّر الجدولة.
            com.ali.ishaqiyin_admin.data.AdminAlertsPollWorker.schedule(this)
            watchForegroundReturns()
            started = true
        }
    }

    /**
     * 🍃 امتثال متطلب Play (ذاكرة الصور النقطية بالخلفية): عند اختفاء الواجهة
     * أو أشدّ يُفرَغ كاش ذاكرة Coil (صور الأعضاء وصفحات «النص المشروح»)،
     * وعند ضغطٍ أخفّ والواجهة ظاهرة يُقلَّص للنصف فقط. الصور تُعاد من كاش
     * القرص/الشبكة عند العودة فلا أثر وظيفي.
     */
    /**
     * ⚡ إيقاظ الطابور عند كلّ عودة إلى المقدّمة لا عند البدء البارد وحده.
     *
     * ⚠️ كان `onCreate` هو المُوقظ الوحيد، فالعودة الدافئة من «التطبيقات
     * الأخيرة» لا توقظ شيئاً — وعلى سامسونج تحديداً تضع «العناية بالجهاز»
     * التطبيق في «النائمة» فلا يشغّل JobScheduler مهامّه حتى يُفتح يدوياً.
     *
     * ⛔ الشرط `!UploadWorkWatcher.isRunning()` ليس زينة: `kickNow` يستعمل
     * REPLACE، فإيقاظه فوق رفع جارٍ يقطعه ويعيد بدءه بلا داعٍ.
     */
    private fun Application.watchForegroundReturns() {
        registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {
                private var visible = 0

                override fun onActivityStarted(activity: Activity) {
                    val enteringForeground = visible == 0
                    visible += 1
                    if (!enteringForeground) return
                    // ⏰ نبضة تنبيهات فوريّة إن مضى >15 دقيقة على آخر نبض.
                    com.ali.ishaqiyin_admin.data.AdminAlertsPollWorker.pulseNowIfStale(this@watchForegroundReturns)
                    if (UploadQueue.isEmpty() || UploadQueue.isPaused()) return
                    if (UploadWorkWatcher.isRunning()) return
                    LessonUploadWorker.kickNow(this@watchForegroundReturns)
                }

                override fun onActivityStopped(activity: Activity) {
                    if (visible > 0) visible -= 1
                }

                override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
                override fun onActivityResumed(activity: Activity) = Unit
                override fun onActivityPaused(activity: Activity) = Unit
                override fun onActivitySaveInstanceState(activity: Activity, out: Bundle) = Unit
                override fun onActivityDestroyed(activity: Activity) = Unit
            },
        )
    }


    /**
     * نفس مشروع التطبيق العام (mxqp-8d1e8) بحزمة اللوحة — بلا
     * القائمة صامتاً إلى «جلسة منبر»؛ ثم يُزال كلّه.
     */
    private fun Application.createNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(
                    AdminChannels.ALERTS,
                    getString(R.string.admin_alerts_channel_name),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply { description = getString(R.string.admin_alerts_channel_desc) },
                NotificationChannel(
                    AdminChannels.URGENT,
                    getString(R.string.admin_urgent_channel_name),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply { description = getString(R.string.admin_urgent_channel_desc) },
            ),
        )
    }
}
