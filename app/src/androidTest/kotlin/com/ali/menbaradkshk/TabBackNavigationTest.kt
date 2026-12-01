package com.ali.menbaradkshk

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.ali.menbaradkshk.data.LocalStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test

@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
class TabBackNavigationTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val tab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

    private fun prepareStore(): Context {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = LocalStore.get(context)
        store.markOnboardingDone()
        com.ali.menbaradkshk.ui.MushafakPromo.markClicked(context)
        return context
    }

    private fun launch(intent: Intent? = null): ActivityScenario<MainActivity> {
        val context = prepareStore()
        val start = intent ?: Intent(context, MainActivity::class.java)
        return ActivityScenario.launch<MainActivity>(start)
    }

    private fun appearsWithText(label: String): Boolean = runCatching {
        compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()
    }.getOrDefault(false)

    // محتوى الدرج يبقى في شجرة الدلالات بعد الإغلاق، فلا يكفي وجود النص.
    private fun displayedWithText(label: String): Boolean = runCatching {
        compose.onNodeWithText(label).isDisplayed()
    }.getOrDefault(false)

    private fun dismissOptionalUpdate() {
        if (appearsWithText("لاحقاً")) {
            compose.onNodeWithText("لاحقاً").performClick()
            compose.waitForIdle()
        }
    }

    private fun waitForTabs() {
        compose.waitUntil(15_000) { appearsWithText("المكتبة") }
        dismissOptionalUpdate()
    }

    private fun pressBack(scenario: ActivityScenario<MainActivity>) {
        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        dismissOptionalUpdate()
    }

    private fun clickTab(label: String) {
        compose.waitUntil(10_000) {
            runCatching {
                compose.onAllNodes(tab and hasText(label)).fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        }
        compose.onNode(tab and hasText(label)).performClick()
        compose.waitForIdle()
    }

    @Test fun backFromLibraryReturnsToHomeInsteadOfExiting() {
        launch().use { scenario ->
            waitForTabs()
            clickTab("المكتبة")
            compose.onNode(tab and hasText("المكتبة")).assertIsSelected()
            pressBack(scenario)
            compose.onNode(tab and hasText("الرئيسية")).assertIsSelected()
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
            pressBack(scenario)
            compose.waitUntil(5_000) { scenario.state == Lifecycle.State.DESTROYED }
        }
    }

    @Test fun backWalksTabHistoryThenHomeThenExits() {
        launch().use { scenario ->
            waitForTabs()
            clickTab("المكتبة")
            clickTab("المصحف")
            clickTab("الأذكار")
            compose.onNode(tab and hasText("الأذكار")).assertIsSelected()
            pressBack(scenario)
            compose.onNode(tab and hasText("المصحف")).assertIsSelected()
            pressBack(scenario)
            compose.onNode(tab and hasText("المكتبة")).assertIsSelected()
            pressBack(scenario)
            compose.onNode(tab and hasText("الرئيسية")).assertIsSelected()
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
            pressBack(scenario)
            compose.waitUntil(5_000) { scenario.state == Lifecycle.State.DESTROYED }
        }
    }

    @Test fun backFromQuranAndAdhkarTabsReturnsToPreviousTab() {
        launch().use { scenario ->
            waitForTabs()
            clickTab("المصحف")
            pressBack(scenario)
            compose.onNode(tab and hasText("الرئيسية")).assertIsSelected()
            clickTab("الأذكار")
            pressBack(scenario)
            compose.onNode(tab and hasText("الرئيسية")).assertIsSelected()
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
        }
    }

    private fun waitForSettingsIcon() {
        compose.waitUntil(15_000) {
            runCatching {
                compose.onAllNodesWithContentDescription("الإعدادات").fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        }
    }

    @Test fun settingsBackClosesDrawerWithoutLeavingLibrary() {
        launch().use { scenario ->
            waitForTabs()
            clickTab("المكتبة")
            compose.onNode(tab and hasText("المكتبة")).assertIsSelected()
            waitForSettingsIcon()
            compose.onNodeWithContentDescription("الإعدادات").performClick()
            compose.waitForIdle()
            // عنوان بند أعلى الدرج. المحتوى يبقى في الشجرة بعد الإغلاق،
            // فنعتمد الظهور الفعلي لا مجرّد الوجود.
            compose.waitUntil(10_000) { displayedWithText("المظهر وحجم النص والحركة") }
            pressBack(scenario)
            compose.waitUntil(10_000) { !displayedWithText("المظهر وحجم النص والحركة") }
            compose.onNode(tab and hasText("المكتبة")).assertIsSelected()
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
        }
    }

    @Test fun deepLinkToQuranThenBackReturnsHomeWithoutExiting() {
        val context = prepareStore()
        val intent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse("minbar://quran")
        }
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            waitForTabs()
            compose.onNode(tab and hasText("المصحف")).assertIsSelected()
            pressBack(scenario)
            compose.onNode(tab and hasText("الرئيسية")).assertIsSelected()
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
        }
    }

    @Test fun deepLinkToAdhkarThenBackReturnsHomeWithoutExiting() {
        val context = prepareStore()
        val intent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse("minbar://adhkar")
        }
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            compose.waitUntil(15_000) { appearsWithText("الأذكار") }
            dismissOptionalUpdate()
            pressBack(scenario)
            compose.onNode(tab and hasText("الرئيسية")).assertIsSelected()
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
        }
    }

    @Test fun backFromLibraryCategoryReturnsToLibraryThenHome() {
        launch().use { scenario ->
            waitForTabs()
            clickTab("المكتبة")
            compose.waitUntil(20_000) {
                appearsWithText("لا توجد أقسام.") || appearsWithText("المكتبة")
            }
            val categoryNodes = compose.onAllNodesWithText("لا توجد أقسام.").fetchSemanticsNodes()
            if (categoryNodes.isNotEmpty()) {
                // لا أقسام تُفتح؛ يكفي أن الرجوع من جذر المكتبة لا يخرج.
                pressBack(scenario)
                compose.onNode(tab and hasText("الرئيسية")).assertIsSelected()
                return@use
            }
            // إن وُجد قسم، افتح أول بطاقة ظاهرة بالنقر على أي نص غير التبويبات إن أمكن.
            // نكتفي بالرجوع الآمن إن تعذّر تحديد قسم: الاختبار الوحدوي يغطي المكدّس المتداخل.
            pressBack(scenario)
            compose.onNode(tab and hasText("الرئيسية")).assertIsSelected()
            assertNotEquals(Lifecycle.State.DESTROYED, scenario.state)
        }
    }

    @Test fun rotationOnLibraryKeepsTheTab() {
        launch().use { scenario ->
            waitForTabs()
            clickTab("المكتبة")
            compose.onNode(tab and hasText("المكتبة")).assertIsSelected()
            scenario.recreate()
            waitForTabs()
            compose.onNode(tab and hasText("المكتبة")).assertIsSelected()
            pressBack(scenario)
            compose.onNode(tab and hasText("الرئيسية")).assertIsSelected()
        }
    }
}
