package com.ali.menbaradkshk.ui

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import android.app.Application
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35], manifest = Config.NONE)
class ListenerDeepLinkTest {

    @Test fun lessonWebLinkOpensImmediatelyAndAsksForRefresh() {
        val parsed = ListenerDeepLink.parse(
            Uri.parse("https://minbar-adkassahk.vercel.app/lesson/abc123?t=45"),
        )!!
        assertEquals(Route.Lesson("abc123", 45_000L), parsed.route)
        assertTrue(parsed.refreshCatalog)
    }

    @Test fun lessonSchemeLinkOpensWithoutWaitingOnNetwork() {
        val parsed = ListenerDeepLink.parse(Uri.parse("minbar://lesson/xyz"))!!
        assertEquals(Route.Lesson("xyz", null), parsed.route)
        assertTrue(parsed.refreshCatalog)
    }

    @Test fun sectionAndCategoryAskForRefresh() {
        assertTrue(ListenerDeepLink.parse(Uri.parse("https://minbar-adkassahk.vercel.app/section/s1"))!!.refreshCatalog)
        assertTrue(ListenerDeepLink.parse(Uri.parse("minbar://category/c1"))!!.refreshCatalog)
        assertEquals(Route.Subcategory("s1"), ListenerDeepLink.parse(Uri.parse("minbar://subcategory/s1"))!!.route)
    }

    @Test fun notificationsDownloadsQuranAndAdhkarDoNotRefreshCatalog() {
        assertEquals(Route.Notifications, ListenerDeepLink.parse(Uri.parse("minbar://notifications"))!!.route)
        assertFalse(ListenerDeepLink.parse(Uri.parse("minbar://notifications"))!!.refreshCatalog)
        assertEquals(Route.Downloads, ListenerDeepLink.parse(Uri.parse("minbar://downloads"))!!.route)
        assertEquals(Route.Quran, ListenerDeepLink.parse(Uri.parse("minbar://quran"))!!.route)
        assertEquals(Route.Adhkar, ListenerDeepLink.parse(Uri.parse("minbar://adhkar"))!!.route)
        assertEquals(Route.Tasbih(), ListenerDeepLink.parse(Uri.parse("minbar://adhkar/tasbih"))!!.route)
    }

    @Test fun submissionsAndUnknownAreIgnored() {
        assertNull(ListenerDeepLink.parse(null))
        assertNull(ListenerDeepLink.parse(Uri.parse("minbar://my-submissions")))
        assertNull(ListenerDeepLink.parse(Uri.parse("https://example.com/other")))
    }
}
