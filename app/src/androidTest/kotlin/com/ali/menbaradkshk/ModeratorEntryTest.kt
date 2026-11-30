package com.ali.menbaradkshk

import android.content.Context
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.ali.menbaradkshk.data.LocalStore
import org.junit.Rule
import org.junit.Test

@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
class ModeratorEntryTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun libraryAndModeratorEntryFromPublicNavigation() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        LocalStore.get(context).markOnboardingDone()
        ActivityScenario.launch(MainActivity::class.java).use {
            val tab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
            compose.onNodeWithText("قوائمي").assertDoesNotExist()
            compose.onNode(tab and hasText("المكتبة")).performClick()
            for (label in listOf("المفضّلة", "السجل", "قوائم التشغيل")) {
                compose.onNodeWithText(label).assertDoesNotExist()
            }
            compose.onNode(tab and hasText("الرئيسية")).performClick()
            compose.onNodeWithContentDescription("الإعدادات").performClick()
            compose.onNodeWithText("تسجيل الدخول كمشرف").performScrollTo().performClick()
            compose.onNodeWithText("دخول المشرفين").assertExists()
            compose.waitUntil(15_000) {
                compose.onAllNodesWithText("المتابعة بحساب Google").fetchSemanticsNodes().size == 1
            }
            compose.onNodeWithText("فتح لوحة الإدارة الكاملة").assertDoesNotExist()
            compose.onNodeWithText("تأكيد الرمز").assertDoesNotExist()
        }
    }
}
