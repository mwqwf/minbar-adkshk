package com.ali.ishaqiyin_admin

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.ali.ishaqiyin_admin.ui.AdminApp
import com.ali.ishaqiyin_admin.ui.MinbarAdminTheme
import com.ali.ishaqiyin_admin.ui.NotificationRoute
import com.ali.ishaqiyin_admin.ui.ShareIntake
import com.ali.ishaqiyin_admin.util.sharedAudioFromIo
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* رفض الإذن لا يعطّل اللوحة — الإشعارات وحدها تتأثّر. */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        // العرض حتى حافة الشاشة مفروض من النظام على targetSdk 35+، فلو لم
        // نُخبر النافذة بألّا تُقلّم المحتوى لظهرت الواجهة خلف شريطي النظام.
        // ⛔ لا نستعمل `enableEdgeToEdge()`: نسختها في androidx.activity تستدعي
        // `setStatusBarColor`/`setNavigationBarColor` المتوقّفتين، وهما ما
        // يرصده فحص Play. هذا البديل غير متوقّف كلّياً.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        // تباين أيقونات الشريطين يتبع سمة اللوحة: أيقونات داكنة على سطح
        // فاتح وفاتحة على سطح داكن، وإلا اختفت إحداهما في أحد الوضعين.
        val night = resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !night
            isAppearanceLightNavigationBars = !night
        }
        // ⚠️ إعادة الإنشاء بعد موت العمليّة (أو الفتح من «التطبيقات الأخيرة»)
        // تسلّم النشاطَ نيّتَه **الأصليّة** المحفوظة لدى النظام لا نسختنا الممسوحة،
        // فكانت ملفّات مشاركةٍ قديمة (انقضى إذن قراءتها) أو وجهة إشعارٍ عولج
        // تعود من جديد. لا تُلتقط الحمولة إلا في إطلاقٍ جديد حقّاً.
        val freshLaunch = savedInstanceState == null &&
            ((intent?.flags ?: 0) and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0
        if (freshLaunch) {
            captureShare(intent)
            captureNotification(intent)
        }
        // طلب الإذن مرّة لكلّ إطلاق لا مع كلّ تدوير للشاشة.
        if (savedInstanceState == null) requestNotificationPermission()
        setContent {
            MinbarAdminTheme {
                // كامل اللوحة من اليمين لليسار (نظير Directionality في الأصل).
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    ModeratorHost.gate(this@MainActivity)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureShare(intent)
        // ⚠️ إلزاميّ: الإشعار يصل والتطبيق مفتوح أصلاً في أغلب الأحيان،
        // وبلا هذا السطر لا يُوجَّه إلّا الفتح من إقلاع بارد.
        captureNotification(intent)
    }

    /**
     * 🔔 حمولة الإشعار ← وجهة داخل اللوحة.
     *
     * تعمل مع نيّتنا في المقدّمة ومع النيّة التي يبنيها النظام حين ترسم حزمة
     * FCM الإشعار في الخلفيّة (تُضاف حقول `data` كلّها extras نصّيّة).
     * تُمسح المفاتيح بعد قراءتها كي لا يُعاد فتح الوجهة نفسها مع كلّ إعادة
     * إنشاء للنشاط (تدوير الشاشة مثلاً) — والاستهلاك الثاني في
     * `NotificationRoute.consume`.
     *
     * ⚠️ المكالمات لا تمرّ من هنا: لها نشاطها ونيّتها المستقلّتان.
     */
    private fun captureNotification(intent: Intent?) {
        val route = NotificationRoute.fromIntent(intent) ?: return
        NotificationRoute.set(route)
        NotificationRoute.KEYS.forEach { key ->
            runCatching { intent?.removeExtra(key) }
        }
    }

    private fun captureShare(intent: Intent?) {
        // استخراج الملفّات يستعلم `contentResolver` (اسم وحجم) — كان على الخيط
        // الرئيسي. تُنسخ النيّة قبل مسح `EXTRA_STREAM` أدناه ثم تُقرأ على IO.
        intent?.let { Intent(it) }?.let { snapshot ->
            lifecycleScope.launch { ShareIntake.add(sharedAudioFromIo(snapshot)) }
        }
        // ⚠️ النيّة تُحفظ مع النشاط: بلا مسح `EXTRA_STREAM` كان كلّ تدوير للشاشة
        // يعيد إدراج الملفّات نفسها (تعود ورقة الوجهات بعد إغلاقها أو استهلاكها).
        runCatching { intent?.removeExtra(Intent.EXTRA_STREAM) }
        // نصّ مشارَك من تطبيق خارجي: وجهته الوحيدة «النص المشروح» — يفتح
        // اختيار الدرس مباشرة (الملفات تمرّ بورقة الوجهات كالسابق).
        if (intent?.action == Intent.ACTION_SEND &&
            intent.type.orEmpty().startsWith("text/")
        ) {
            val text = runCatching {
                intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            }.getOrDefault("")
            if (text.isNotBlank()) {
                runCatching { intent.removeExtra(Intent.EXTRA_TEXT) }
                com.ali.ishaqiyin_admin.ui.TranscriptIntake.set(text.trim(), emptyList())
            }
        }
    }

    private fun requestNotificationPermission() {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
