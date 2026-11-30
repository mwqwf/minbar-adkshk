package com.ali.menbaradkshk.data

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class LocalStoreMigrationTest {
    @Test
    fun dailyTasbihTimeAndDisabledStateSurviveSwitchingModes() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        LocalStore::class.java.getDeclaredField("instance").apply {
            isAccessible = true
            set(null, null)
        }
        val store = LocalStore.get(context)
        store.setAdhkarReminderTime("tasbih", 18, 47)
        store.setAdhkarReminder("tasbih", false)
        assertEquals(false, store.tasbihReminder().repeating)
        val recurring = TasbihReminder(true, 2, 21 * 60, 7 * 60)
        store.setTasbihReminder(recurring)
        assertEquals(recurring, store.tasbihReminder())
        assertEquals(false, store.adhkarReminder("tasbih"))
        store.setTasbihReminder(recurring.copy(repeating = false))
        assertEquals(18, store.adhkarReminderHour("tasbih", 0))
        assertEquals(47, store.adhkarReminderMinute("tasbih", 0))
    }

    @Test
    fun flutterPreferencesAreCopiedWithoutDeletingRollbackData() {
        // Other Robolectric suites may share this classloader, but not its Application.
        LocalStore::class.java.getDeclaredField("instance").apply {
            isAccessible = true
            set(null, null)
        }
        val context = ApplicationProvider.getApplicationContext<Context>()
        val legacy = context.getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE)
        val today = LocalDate.now()
        val legacyToday = "${today.year}-${today.monthValue}-${today.dayOfMonth}"
        val listPrefix = "VGhpcyBpcyB0aGUgcHJlZml4IGZvciBhIGxpc3Qu!"
        legacy.edit()
            .putString(
                "flutter.${LocalStore.KEY_FAVORITES}",
                listPrefix + JSONArray(listOf("lesson-a", "lesson-b")),
            )
            .putString(
                "flutter.${LocalStore.KEY_DAILY_SECONDS}",
                JSONObject(mapOf(legacyToday to 180L)).toString(),
            )
            .putString(
                "flutter.${LocalStore.KEY_KNOWN_SUBMISSION_STATUSES}",
                listPrefix + JSONArray(listOf("sub-1=approved", "sub-2=rejected")),
            )
            .commit()

        val store = LocalStore.get(context)

        assertEquals(listOf("lesson-a", "lesson-b"), store.favoriteIds())
        assertEquals(180L, store.todaySeconds())
        assertEquals("approved", store.knownSubmissionStatuses()["sub-1"])
        assertEquals("rejected", store.knownSubmissionStatuses()["sub-2"])
        assertTrue(store.migrationSummary().completed)
        assertTrue(legacy.contains("flutter.${LocalStore.KEY_FAVORITES}"))
    }
}
