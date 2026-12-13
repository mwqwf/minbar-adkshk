package com.ali.menbaradkshk.data

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.google.android.play.core.assetpacks.AssetPackManager
import com.google.android.play.core.assetpacks.AssetPackManagerFactory

/**
 * ⛔ حارس انهيار `MissingForegroundServiceTypeException` (Play Vitals: ٢٧٢ حدثاً
 * في ٢٨ يوماً، ٢٫٨٦٪ أعطال، آخرها في 56 على أندرويد 16).
 *
 * تعطيل خدمتَي الاستخراج في البيان (`pad_extraction_enabled` في `values-v34`)
 * لا يكفي: حالة التفعيل التي تُضبط وقت التشغيل بـ`setComponentEnabledSetting`
 * (من مكتبة Play أو من إصدار قديم) تعلو البيان وتبقى بعد التحديث، فيربط متجر
 * Play خدمة الاستخراج ويبدأ خدمة أماميّة بلا نوع فيسقط التطبيق.
 * لذا نفرض التعطيل وقت التشغيل عند الإقلاع وبعد كلّ إنشاء لمدير الحزم.
 * والجلب من Play على 14+ موقوف أصلاً ([LibraryPackPolicy.fetchSupported]).
 */
internal object PadExtractionGuard {
    private const val TAG = "PadExtractionGuard"

    internal val SERVICES = listOf(
        "com.google.android.play.core.assetpacks.AssetPackExtractionService",
        "com.google.android.play.core.assetpacks.ExtractionForegroundService",
    )

    internal fun required(sdkInt: Int, localTesting: Boolean): Boolean =
        !localTesting && sdkInt >= 34

    /** يعيد عدد الخدمات التي عُطّلت في هذه المرّة. */
    fun enforce(
        context: Context,
        sdkInt: Int = Build.VERSION.SDK_INT,
        localTesting: Boolean = PadLocalTesting.ENABLED,
    ): Int {
        if (!required(sdkInt, localTesting)) return 0
        val pm = context.packageManager
        var changed = 0
        for (name in SERVICES) {
            runCatching {
                val component = ComponentName(context.packageName, name)
                if (pm.getComponentEnabledSetting(component) != PackageManager.COMPONENT_ENABLED_STATE_DISABLED) {
                    pm.setComponentEnabledSetting(
                        component, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP,
                    )
                    changed++
                }
            }.onFailure { Log.d(TAG, "cannot disable $name", it) }
        }
        return changed
    }

    /** المدخل الوحيد لمدير الحزم: المكتبة قد تفعّل خدماتها عند إنشائه، فنعيد تعطيلها فوراً. */
    fun manager(context: Context): AssetPackManager {
        val app = context.applicationContext
        return AssetPackManagerFactory.getInstance(app).also { enforce(app) }
    }
}
