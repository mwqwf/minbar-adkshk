package com.ali.menbaradkshk.data

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * عقدُ «التذكير بالتحديث شارةٌ ثابتة فقط» (كتطبيق «مصحفك»): منطقٌ نقيّ + حارسُ مصدرٍ على JVM.
 * يمنع عودةَ أيّ شكلٍ من أشكال الطلب: شاشةٍ أو حوارٍ أو تذكيرِ درسٍ أو إشعارٍ أو In-App Update.
 */
class UpdateBadgeTest {

    @Test fun `الشارة تظهر حين تكون النسخة أقدم من المعلنة`() {
        assertTrue(AppConfigRepository.badgeNeeded(10, latest = 11))
        assertTrue(AppConfigRepository.badgeNeeded(10, latest = 0, minSupported = 11))
    }

    @Test fun `الشارة تختفي بعد التحديث أو حين لا إعلان`() {
        assertFalse(AppConfigRepository.badgeNeeded(11, latest = 11))
        assertFalse(AppConfigRepository.badgeNeeded(12, latest = 11, minSupported = 11))
        assertFalse(AppConfigRepository.badgeNeeded(1, latest = 0, minSupported = 0))
    }

    private fun src(rel: String): String? {
        val root = sequenceOf("app/src/main/kotlin", "src/main/kotlin").map { File(it) }.firstOrNull { it.isDirectory }
        assumeTrue(root != null)
        return File(root, "com/ali/menbaradkshk/$rel").takeIf { it.isFile }?.readText()
            ?.lines()?.joinToString("\n") { it.substringBefore("//") }
    }

    @Test fun `لا شاشة ولا تذكير درس ولا إشعار تحديث في الشيفرة`() {
        val app = src("ui/MinbarApp.kt")!!
        listOf("UpdateScreen", "LessonUpdateNudge", "blockingUpdate", "shouldNudgeOnLesson").forEach {
            assertFalse("⛔ عاد طلبُ التحديث: $it", app.contains(it))
        }
        assertTrue("الشارة غائبةٌ من الشريط العلويّ", app.contains("UpdateBadgeIcon"))
        val workers = src("notification/BackgroundWorkers.kt")!!
        assertFalse("⛔ لا عاملَ إشعارات تحديث", workers.contains("class UpdateCheckWorker"))
        assertFalse(workers.contains("PeriodicWorkRequestBuilder<UpdateCheckWorker>"))
    }

    @Test fun `لا مكتبة In-App Update`() {
        val gradle = File("app/build.gradle.kts").takeIf { it.isFile } ?: File("build.gradle.kts")
        assumeTrue(gradle.isFile)
        assertFalse("⛔ لا تحديثَ داخل التطبيق", gradle.readText().contains("app-update"))
    }
}
