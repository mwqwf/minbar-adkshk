package com.ali.menbaradkshk.notification

import org.junit.Assert.*
import org.junit.Test

class AdminOnlyContributionTest {
    @Test fun oldDecisionRoutesNeverReopenPublicSubmissionScreen() {
        assertTrue(isRetiredContributionNotice("submission", "lesson"))
        assertTrue(isRetiredContributionNotice("transcript", "not-set"))
        assertTrue(isRetiredContributionNotice(null, "my-submissions"))
        assertNull(NotificationPoster.destinationFor(mapOf("route" to "my-submissions", "lessonId" to "lesson-a")))
        assertNull(NotificationPoster.destinationFor(mapOf("type" to "transcript", "lessonId" to "lesson-a")))
        assertEquals("https://minbar-adkassahk.vercel.app/lesson/lesson-a", NotificationPoster.destinationFor(mapOf("type" to "lesson", "lessonId" to "lesson-a")))
        assertTrue(isRetiredContributionNotice("support", "support"))
        assertTrue(isRetiredContributionNotice("contribution", null))
        assertFalse(isRetiredContributionNotice("lesson", "lesson"))
    }
}
