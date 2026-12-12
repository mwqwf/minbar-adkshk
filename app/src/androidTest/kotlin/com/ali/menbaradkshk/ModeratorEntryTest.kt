package com.ali.menbaradkshk

import android.content.Context
import com.ali.menbaradkshk.BuildConfig
import android.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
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

    /**
     * يلتقط الشاشة عدّة مرّات ويأخذ وسيط الوسائط: لقطة واحدة قد تقع في منتصف
     * انتقال الثيم أو حركة، وهذا كان سبب تقلّب الاختبار (فشل مرة ثم نجح بالإعادة).
     * ولا يدور الانتظار بلا نوم فيُجهد المحاكي البطيء.
     */
    private fun stableLightness(): Int {
        val samples = ArrayList<Int>(3)
        repeat(3) {
            val level = medianScreenLightness()
            if (level >= 0) samples.add(level)
            Thread.sleep(120)
        }
        if (samples.isEmpty()) return -1
        samples.sort()
        return samples[samples.size / 2]
    }

    /**
     * يقيس سطوع ما رسمه Compose نفسه (`captureToImage` داخل العملية) لا لقطة
     * النافذة من `uiAutomation`: تلك قد تلتقط طبقةً أخرى (حوار نظام أو شاشة
     * انتقال) على المحاكي البطيء فتُخطئ القياس وإن كان النسق صحيحاً. القياس
     * نفسه لم يُضعَّف: الوسيط بين نقاط الشبكة نفسها والعتبات نفسها.
     */
    private fun medianScreenLightness(): Int {
        val bitmap = runCatching {
            compose.onRoot().captureToImage().asAndroidBitmap()
        }.getOrNull() ?: return -1
        val levels = ArrayList<Int>(19 * 19)
        for (row in 1..19) for (column in 1..19) {
            val pixel = bitmap.getPixel(bitmap.width * column / 20, bitmap.height * row / 20)
            levels.add((299 * Color.red(pixel) + 587 * Color.green(pixel) + 114 * Color.blue(pixel)) / 1000)
        }
        levels.sort()
        return levels[levels.size / 2]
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
                compose.waitUntil(25_000) { stableLightness() in 135..255 }
                store.setThemeMode("dark")
                compose.waitUntil(25_000) { stableLightness() in 0..110 }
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
            org.junit.Assert.assertTrue(
                "معرّف ويب Google فارغ فيحُجب الزر أو يصمت كما في 2.9.0",
                BuildConfig.ADMIN_GOOGLE_WEB_CLIENT_ID.isNotBlank() &&
                    BuildConfig.ADMIN_GOOGLE_WEB_CLIENT_ID.contains("apps.googleusercontent.com"),
            )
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
}
