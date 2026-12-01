package com.ali.menbaradkshk

import android.content.Context
import android.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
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

    private fun assertPublicMenus() {
        listOf("مساهماتي", "إضافة درس", "أضف درساً", "تواصل مع المطوّر", "تواصل مع المطور").forEach {
            compose.onNodeWithText(it).assertDoesNotExist()
        }
    }

    /** Sample the rendered app window rather than its declared color resources. */
    private fun medianScreenLightness(): Int {
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return -1
        try {
            val levels = ArrayList<Int>(19 * 19)
            for (row in 1..19) for (column in 1..19) {
                val pixel = bitmap.getPixel(bitmap.width * column / 20, bitmap.height * row / 20)
                levels.add((299 * Color.red(pixel) + 587 * Color.green(pixel) + 114 * Color.blue(pixel)) / 1000)
            }
            levels.sort()
            return levels[levels.size / 2]
        } finally { bitmap.recycle() }
    }

    @Test fun libraryAndModeratorEntryFromPublicNavigation() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = LocalStore.get(context)
        val originalMode = store.themeMode()
        store.markOnboardingDone()
        com.ali.menbaradkshk.ui.MushafakPromo.markClicked(context)
        ActivityScenario.launch(MainActivity::class.java).use {
            val tab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
            compose.onNode(tab and hasText("الرئيسية")).assertExists()
            try {
                store.setThemeMode("light")
                compose.waitUntil(12_000) { medianScreenLightness() in 150..255 }
                store.setThemeMode("dark")
                compose.waitUntil(12_000) { medianScreenLightness() in 0..95 }
            } finally { store.setThemeMode(originalMode) }
            assertPublicMenus()
            compose.onNodeWithText("قوائمي").assertDoesNotExist()
            compose.onNode(tab and hasText("المكتبة")).performClick()
            assertPublicMenus()
            for (label in listOf("المفضّلة", "السجل", "قوائم التشغيل")) {
                compose.onNodeWithText(label).assertDoesNotExist()
            }
            compose.onNode(tab and hasText("الرئيسية")).performClick()
            compose.onNodeWithContentDescription("الإعدادات").performClick()
            assertPublicMenus()
            compose.onNodeWithText("تسجيل الدخول كمشرف").performScrollTo().performClick()
            compose.waitUntil(15_000) {
                compose.onAllNodesWithText("لوحة إدارة منبر ادكصهك").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("لوحة إدارة منبر ادكصهك").assertExists()
            compose.waitUntil(15_000) {
                compose.onAllNodesWithText("تسجيل الدخول بـ Google").fetchSemanticsNodes().size == 1
            }
            compose.onNodeWithText("تسجيل الدخول بـ Google").assertExists()
            compose.onNodeWithText("لديّ رمز دخول").assertExists()
            compose.onNodeWithText("فتح لوحة الإدارة الكاملة").assertDoesNotExist()
            compose.onNodeWithText("العودة إلى منبر").assertDoesNotExist()
            compose.onNodeWithText("دخول الإدارة").assertDoesNotExist()
            compose.onNodeWithText("تأكيد الرمز").assertDoesNotExist()
            compose.onNodeWithText("إغلاق لوحة الإدارة").assertDoesNotExist()
            compose.onNodeWithText("طلب حذف حساب المشرف وبياناته").assertDoesNotExist()
        }
    }
    @Test fun readAndCountQuranicDhikrOffline() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = LocalStore.get(context)
        store.markOnboardingDone()
        store.setAdhkarDone("wird_quranic", 0, 0L)
        val repository = com.ali.menbaradkshk.data.QuranRepository.get(context)
        val fatiha = kotlinx.coroutines.runBlocking {
            kotlinx.coroutines.withTimeout(15_000L) {
                val pages = repository.text(store.quranRiwaya())
                org.junit.Assert.assertEquals(setOf("warsh", "qalun", "hafs"), repository.index().riwayat.map { it.id }.toSet())
                pages.take(7).joinToString(" ")
            }
        }
        val intent = android.content.Intent(context, MainActivity::class.java).apply {
            action = android.content.Intent.ACTION_VIEW
            data = android.net.Uri.parse("minbar://adhkar/quranic")
        }
        ActivityScenario.launch<MainActivity>(intent).use {
            compose.onNodeWithText(fatiha).performClick()
            org.junit.Assert.assertEquals(0L, store.adhkarDone("wird_quranic", 0) ?: 0L)
            compose.onAllNodesWithText("قرأتُه")[0].performScrollTo().performClick()
            compose.waitUntil { store.adhkarDone("wird_quranic", 0) == 1L }
        }
    }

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
            compose.waitUntil(8_000) { scenario.state == androidx.lifecycle.Lifecycle.State.DESTROYED }
        }
    }
}
