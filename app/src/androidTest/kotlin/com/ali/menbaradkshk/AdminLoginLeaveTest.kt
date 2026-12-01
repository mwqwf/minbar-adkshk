package com.ali.menbaradkshk

import android.content.Context
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.ali.menbaradkshk.data.LocalStore
import org.junit.Rule
import org.junit.Test

@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
class AdminLoginLeaveTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun adminLoginBackAsksBeforeReturningToPublicApp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        LocalStore.get(context).markOnboardingDone()
        com.ali.menbaradkshk.ui.MushafakPromo.markClicked(context)
        ActivityScenario.launch(com.ali.ishaqiyin_admin.MainActivity::class.java).use { scenario ->
            compose.waitUntil(15_000) {
                compose.onAllNodesWithText("لوحة إدارة منبر ادكصهك").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("تسجيل الدخول بـ Google").assertExists()
            compose.onNodeWithText("إغلاق لوحة الإدارة").assertDoesNotExist()
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitUntil(8_000) {
                compose.onAllNodesWithText("هل تريد إغلاق لوحة الإدارة؟").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("البقاء").performClick()
            compose.waitForIdle()
            compose.onNodeWithText("لوحة إدارة منبر ادكصهك").assertExists()
            compose.onNodeWithText("تسجيل الدخول بـ Google").assertExists()
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitUntil(8_000) {
                compose.onAllNodesWithText("هل تريد إغلاق لوحة الإدارة؟").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("إغلاق").performClick()
            compose.waitUntil(8_000) { scenario.state == Lifecycle.State.DESTROYED }
        }
    }
}
