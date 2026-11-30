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
        com.ali.menbaradkshk.ui.MushafakPromo.markClicked(context)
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
