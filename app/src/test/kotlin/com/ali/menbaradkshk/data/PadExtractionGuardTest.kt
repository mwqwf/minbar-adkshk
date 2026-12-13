package com.ali.menbaradkshk.data

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** حالة تفعيل وقت التشغيل تعلو البيان؛ الحارس يعيدها «معطّلة» على 14+ وحده. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class PadExtractionGuardTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val pm get() = ctx.packageManager
    private fun component(name: String) = ComponentName(ctx.packageName, name)

    private fun forceEnabled() = PadExtractionGuard.SERVICES.forEach {
        pm.setComponentEnabledSetting(component(it), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
    }

    private fun state(name: String) = pm.getComponentEnabledSetting(component(name))

    @Test fun runtimeEnabledServicesAreDisabledOnAndroid14Plus() {
        forceEnabled()
        assertEquals(2, PadExtractionGuard.enforce(ctx, sdkInt = 34, localTesting = false))
        PadExtractionGuard.SERVICES.forEach { assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED, state(it)) }
        // ثانيةً: لا شيء يتغيّر.
        assertEquals(0, PadExtractionGuard.enforce(ctx, sdkInt = 36, localTesting = false))
    }

    @Test fun olderAndroidAndLocalTestingAreLeftAlone() {
        forceEnabled()
        assertEquals(0, PadExtractionGuard.enforce(ctx, sdkInt = 33, localTesting = false))
        assertEquals(0, PadExtractionGuard.enforce(ctx, sdkInt = 35, localTesting = true))
        PadExtractionGuard.SERVICES.forEach { assertEquals(PackageManager.COMPONENT_ENABLED_STATE_ENABLED, state(it)) }
    }

    @Test fun requiredOnlyFromApi34WithoutLocalTesting() {
        assertFalse(PadExtractionGuard.required(33, localTesting = false))
        assertTrue(PadExtractionGuard.required(34, localTesting = false))
        assertFalse(PadExtractionGuard.required(36, localTesting = true))
    }
}
