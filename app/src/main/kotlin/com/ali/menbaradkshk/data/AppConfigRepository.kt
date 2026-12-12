package com.ali.menbaradkshk.data

import android.content.Context
import com.ali.menbaradkshk.BuildConfig

/**
 * 🏷️ التذكير بالتحديث — **الآلية نفسها التي يستعملها تطبيق «مصحفك»**.
 *
 * وثيقة واحدة (`/v1/config/android`) يضبطها المالك، ويقارنها التطبيق برقم نسخته الحيّ:
 * أقدم من `latestVersionCode` أو من `minSupportedVersionCode` ⇒ تُرسم **شارةٌ ثابتة** في الشريط العلويّ
 * ([com.ali.menbaradkshk.ui.UpdateBadgeIcon]) وتختفي من تلقاء نفسها بعد التحديث.
 *
 * ⛔ لا شاشةَ ولا حوارَ ولا بطاقةَ ولا إشعارَ ولا «لاحقاً» ولا حجب، ولا مكتبةَ In-App Update
 * (قرارٌ مقصود: صفر تبعيّة، وتعمل أيّاً كان مصدر التثبيت، والدروس المنزَّلة تبقى مسموعةً بلا إنترنت).
 * والكلفة الشبكيّة صفر عملياً: قراءةٌ مرّة كل ست ساعات على الأكثر، محفوظةٌ محلياً.
 */
class AppConfigRepository private constructor(context: Context) {

    private val app = context.applicationContext
    /// كسولٌ عمداً: المستودع يُنشَأ مع الـViewModel عند الإقلاع، بينما لا
    /// يُحتاج Firestore إلا عند قراءة شبكيّة فعليّة (مرّة كل ست ساعات على
    /// الأكثر). فبناؤه فوراً كان يوقظ Firestore بلا داعٍ في كل تشغيل —
    /// وكان يجعل المستودع غير قابل للاختبار أصلاً بلا Firebase مهيّأ.
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * 🏷️ هل تُعرض الشارة؟ يقرأ الإعداد (بحدّ أدنى ست ساعات بين قراءتين) ثم يقارن
     * برقم النسخة المثبّتة **الحيّ**: فتختفي من تلقاء نفسها بعد التحديث.
     * أي فشل ⇒ آخر قيم محفوظة — لا شارة بلا يقين.
     */
    suspend fun status(): Boolean {
        refreshIfStale()
        registerDeviceIfDue()
        return badgeNeeded(
            BuildConfig.VERSION_CODE.toLong(),
            prefs.getInt(KEY_LATEST, 0),
            prefs.getInt(KEY_MIN, 0),
        )
    }

    /**
     * 📣 **الإعلان الذاتيّ عن الإصدار الجديد** — بلا أيّ خطوة يدويّة.
     *
     * **المشكلة التي يحلّها**: كان على صاحب التطبيق أن يفتح لوحة التحكّم بعد
     * كل نشرٍ على المتجر ويكتب الرقم والرسالة بيده. وهي خطوةٌ تُنسى — ونُسيت
     * فعلاً — فيبقى الناس على نسخة قديمة لا يعلمون أنّ بعدها شيئاً.
     *
     * **الفكرة**: النسخة الجديدة نفسها هي أصدق من يُعلن عن نفسها. فحين تعمل
     * نسخةٌ أحدث ممّا في `app_config` على جهاز مستخدم، تُبلّغ الخادمَ برقمها
     * وبموجزها المشحون معها ([ReleaseNotes]). ولا يقع ذلك إلا بعد أن ينشر
     * المتجر النسخة فعلاً — فالإعلان لا يسبق التوفّر أبداً، وهو عيبُ النشر
     * وقت البناء.
     *
     * **الأمان**: القرار ليس للعميل. الدالة السحابيّة `reportAppVersion` هي
     * التي تقرّر، ولا تنشر إلا عند بلوغ **نصابٍ من أجهزة متمايزة** — فجهازٌ
     * واحد مُتلاعَب به لا يستطيع أن يُطلق إشعاراً لكل الناس.
     *
     * ويقع مرّة واحدة لكل نسخة على كل جهاز (ختم محليّ)، فلا يكلّف شيئاً.
     */
    suspend fun announceOwnVersionIfNewer() {
        // ⛔ **نسخ التطوير لا تُبلّغ أبداً.**
        //
        // درسٌ من عطل واقع: أثناء تجربة النسخة ٢٠ على جهاز واحد، بلّغت نسخة
        // التطوير عن نفسها مراراً، وكل مسحٍ لبيانات التطبيق يولّد هويّة مجهولة
        // جديدة — فبدت وكأنّها أجهزة متعدّدة، فاكتمل النصاب وانطلق إشعار
        // «تتوفّر نسخة أحدث» إلى **كل المستخدمين** لنسخةٍ لم تُنشر على المتجر
        // بعد. ومن يضغط الإشعار يجد المتجر بلا جديد.
        //
        // فالحارس هنا أوّل خطّ دفاع، والخادم يتحقّق من الحزمة أيضاً.
        if (com.ali.menbaradkshk.BuildConfig.DEBUG) return
        val current = com.ali.menbaradkshk.BuildConfig.VERSION_CODE
        if (prefs.getInt(KEY_ANNOUNCED, 0) >= current) return
        // لا نُبلّغ إلا إن كنّا فعلاً أحدث ممّا يعرفه الخادم.
        val known = prefs.getInt(KEY_LATEST, 0)
        if (known >= current) {
            prefs.edit().putInt(KEY_ANNOUNCED, current).apply()
            return
        }
        // التقرير يذهب مع تسجيل الجهاز إلى `minbar-api`؛ الخادم يطبّق الحرّاس
        // الثلاثة (حزمة المتجر · مثبَّت من Play · مهلة ساعة) قبل أي إعلان.
        val sent = runCatching { registerDeviceIfDue(force = true) }.isSuccess
        // الختم يُوضع عند النجاح فقط: فشل الشبكة يجب أن يُعيد المحاولة لاحقاً،
        // وإلا ضاع الإعلان لأنّ أوّل تشغيل صادف انقطاعاً.
        if (sent) prefs.edit().putInt(KEY_ANNOUNCED, current).apply()
    }

    /**
     * 🎯 **مَن ثبّت هذا التطبيق؟** — البرهان الذي يُغني عن الانتظار.
     *
     * المهلة الزمنيّة حلٌّ تقريبيّ: تنتظر ساعةً *لعلّ* النسخة تكون قد نُشرت.
     * أمّا هذا فبرهانٌ مباشر: إن كان مثبِّت التطبيق هو **متجر Play**
     * (`com.android.vending`)، فالنسخة منشورةٌ على المتجر بالضرورة — إذ لا
     * يستطيع المتجر أن يسلّم ما لم ينشره. فيُعلَن عنها فوراً بلا انتظار.
     *
     * وما ثُبِّت بـADB أو من ملف APK يعود بغير ذلك، فيسقط عن البرهان — وهو
     * تحديداً ما وقع في عطل النسخة ٢٠.
     *
     * تُعاد `""` عند الجهل بالمصدر، ولا نُخمّن: البرهان الناقص ليس برهاناً.
     */
    private fun installerPackage(): String = runCatching {
        val pm = app.packageManager
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            pm.getInstallSourceInfo(app.packageName).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            pm.getInstallerPackageName(app.packageName)
        }
    }.getOrNull().orEmpty()

    private suspend fun refreshIfStale() {
        val now = System.currentTimeMillis()
        if (now - prefs.getLong(KEY_CHECKED, 0L) < CHECK_INTERVAL_MS) return
        // ⚠️ الخادم أوّلاً دائماً ولا كاش: إعداد التحديث يُقرأ من `minbar-api`
        // (`/v1/config/android`) بطلب واحد. الفشل يُختم ختماً قصيراً كي لا
        // يعيد كل ON_RESUME طرق الخادم فوراً عند الانقطاع.
        val json = try {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { MinbarApi.config("android") }
        } catch (failure: Exception) {
            prefs.edit()
                .putLong(KEY_CHECKED, now - CHECK_INTERVAL_MS + FAILURE_RETRY_MS)
                .apply()
            return
        }
        if (json == null) {
            // لا إعداد ⇒ لا تذكير. نُثبّت الختم كي لا نسأل كل مرّة.
            prefs.edit().putLong(KEY_CHECKED, now).apply()
            return
        }
        prefs.edit()
            .putInt(KEY_LATEST, json.optInt("latestVersionCode", 0))
            .putInt(KEY_MIN, json.optInt("minSupportedVersionCode", 0))
            .putString(KEY_MESSAGE, json.optString("message"))
            .putString(KEY_STORE, json.optString("storeUrl"))
            .putLong(KEY_CHECKED, now)
            .apply()
    }

    /**
     * تسجيل الجهاز في `minbar-api` مرّة يومياً (معرّف التثبيت + الإصدار + المواضيع):
     * يغذّي إحصاءات اللوحة والإرسال الموجَّه، ويحمل تقرير الإصدار الجديد الذي
     * يطبّق الخادم عليه حرّاس الإعلان الثلاثة.
     */
    suspend fun registerDeviceIfDue(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - prefs.getLong(KEY_DEVICE_REGISTERED, 0L) < DAY_MS) return
        val ok = runCatching {
            // لا رمز دفع بعد الاستقلال عن Firebase: هوية الجهاز معرّف التثبيت وحده.
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                MinbarApi.registerDevice(app, "install:" + installId(), ReleaseNotes.trimmed())
            }
        }.isSuccess
        if (ok) prefs.edit().putLong(KEY_DEVICE_REGISTERED, now).apply()
    }

    /** معرّف تثبيت مستقرّ (هوية الجهاز الوحيدة لدى الخادم) — يُولَّد مرّة ويبقى. */
    @Synchronized
    fun installId(): String {
        prefs.getString(KEY_INSTALL_ID, null)?.let { return it }
        val id = java.util.UUID.randomUUID().toString().replace("-", "")
        prefs.edit().putString(KEY_INSTALL_ID, id).apply()
        return id
    }

    private val listenerProof by lazy { ListenerMediaProof(app.noBackupFilesDir) }

    @Synchronized
    internal fun privateMediaHeaders(): Map<String, String> {
        val id = installId()
        return mapOf("X-Device-Id" to id, "X-Install-Proof" to listenerProof.forInstallation(id))
    }

    /// «احذف بياناتي»: هويّةٌ جديدة بعد حذف القديمة على الخادم — إبقاء المعرّف
    /// كان يُعيد إنشاء الهويّة نفسها بأوّل نداءٍ تالٍ.
    @Synchronized
    fun resetInstallId() {
        check(prefs.edit().remove(KEY_INSTALL_ID).remove(KEY_DEVICE_REGISTERED).commit())
        listenerProof.clear()
    }

    companion object {
        /** معرّف حزمة نسخة المتجر — ثابت لا يتبع لاحقة `.dev` في التطوير. */
        const val STORE_PACKAGE = "com.ali.menbaradkshk"

        /**
         * 🏷️ نقيّة: هل تُعرض شارةُ «نسخة أحدث متاحة»؟ حين تكون النسخة المثبّتة أقدمَ من الأحدث المعلَن
         * أو من الحدّ الأدنى المدعوم. الصفر = لا إعلان بعد ⇒ لا شارة.
         */
        fun badgeNeeded(versionCode: Long, latest: Int, minSupported: Int = 0): Boolean =
            (latest > 0 && versionCode < latest) || (minSupported > 0 && versionCode < minSupported)

        const val PLAY_URL =
            "https://play.google.com/store/apps/details?id=$STORE_PACKAGE"

        private const val PREFS = "minbar_app_config"
        /// آخر نسخة أعلنت عن نفسها من هذا الجهاز — كي لا يتكرّر الإبلاغ.
        private const val KEY_ANNOUNCED = "announced_version_code"
        private const val KEY_DEVICE_REGISTERED = "device_registered_at_ms"
        private const val KEY_INSTALL_ID = "install_id"
        private const val KEY_LATEST = "latest_version_code"
        private const val KEY_MIN = "min_supported_version_code"
        private const val KEY_MESSAGE = "message"
        private const val KEY_STORE = "store_url"
        private const val KEY_CHECKED = "checked_at_ms"

        private const val DAY_MS = 24 * 60 * 60 * 1000L
        private const val CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L

        /// مهلة إعادة المحاولة بعد فشل شبكة في جلب وثيقة التحديث.
        private const val FAILURE_RETRY_MS = 15 * 60 * 1000L

        @Volatile
        private var instance: AppConfigRepository? = null

        fun get(context: Context): AppConfigRepository =
            instance ?: synchronized(this) {
                instance ?: AppConfigRepository(context).also { instance = it }
            }
    }
}
