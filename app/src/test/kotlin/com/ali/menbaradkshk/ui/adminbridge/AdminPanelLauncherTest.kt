package com.ali.menbaradkshk.ui.adminbridge

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35], manifest = Config.NONE)
class AdminPanelLauncherTest {
    @Test fun opensCurrentAdminActivity() {
        val intent = AdminPanelLauncher.intent(RuntimeEnvironment.getApplication())
        assertNotNull(intent.component)
        assertEquals("com.ali.ishaqiyin_admin.MainActivity", intent.component?.className)
    }
}
