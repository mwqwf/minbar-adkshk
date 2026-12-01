package com.ali.menbaradkshk.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppNavigatorTest {

    @Test fun backFromLibraryReturnsToHomeAndDoesNotExitUntilHome() {
        val nav = AppNavigator()
        nav.openRoot(Route.Library)
        assertEquals(Route.Library, nav.route)
        assertTrue(nav.canGoBack)
        assertTrue(nav.back())
        assertEquals(Route.Home, nav.route)
        assertFalse(nav.canGoBack)
        assertFalse(nav.back())
        assertEquals(Route.Home, nav.route)
    }

    @Test fun backFromAnyRootTabReturnsThroughTabHistoryThenHomeThenExits() {
        val nav = AppNavigator()
        nav.openRoot(Route.Library)
        nav.openRoot(Route.Quran)
        nav.openRoot(Route.Adhkar)
        assertEquals(listOf(Route.Library, Route.Quran), nav.stackSnapshot())

        assertTrue(nav.back())
        assertEquals(Route.Quran, nav.route)
        assertTrue(nav.back())
        assertEquals(Route.Library, nav.route)
        assertTrue(nav.back())
        assertEquals(Route.Home, nav.route)
        assertFalse(nav.canGoBack)
        assertFalse(nav.back())
    }

    @Test fun revisitingATabRemovesItFromHistoryToAvoidLoops() {
        val nav = AppNavigator()
        nav.openRoot(Route.Library)
        nav.openRoot(Route.Quran)
        nav.openRoot(Route.Library)
        assertEquals(listOf(Route.Quran), nav.stackSnapshot())
        assertTrue(nav.back())
        assertEquals(Route.Quran, nav.route)
        assertTrue(nav.back())
        assertEquals(Route.Home, nav.route)
    }

    @Test fun selectingHomeClearsTabHistorySoBackExits() {
        val nav = AppNavigator()
        nav.openRoot(Route.Library)
        nav.openRoot(Route.Quran)
        nav.openRoot(Route.Home)
        assertEquals(Route.Home, nav.route)
        assertTrue(nav.stackSnapshot().isEmpty())
        assertFalse(nav.canGoBack)
        assertFalse(nav.back())
    }

    @Test fun retappingTheCurrentTabIsANoOp() {
        val nav = AppNavigator()
        nav.openRoot(Route.Library)
        nav.openRoot(Route.Library)
        assertEquals(Route.Library, nav.route)
        assertTrue(nav.canGoBack)
    }

    @Test fun nestedScreensPopBeforeReturningToThePreviousTab() {
        val nav = AppNavigator()
        nav.openRoot(Route.Library)
        nav.open(Route.Category("cat-1"))
        nav.open(Route.Subcategory("sub-1"))
        nav.open(Route.Lesson("lesson-1", 1_500L))

        assertTrue(nav.back())
        assertEquals(Route.Subcategory("sub-1"), nav.route)
        assertTrue(nav.back())
        assertEquals(Route.Category("cat-1"), nav.route)
        assertTrue(nav.back())
        assertEquals(Route.Library, nav.route)
        assertTrue(nav.back())
        assertEquals(Route.Home, nav.route)
        assertFalse(nav.canGoBack)
    }

    @Test fun openingARootTabViaOpenKeepsCallerOnTheStack() {
        val nav = AppNavigator()
        nav.open(Route.Category("cat-1"))
        nav.open(Route.Quran)
        assertTrue(nav.canGoBack)
        assertTrue(nav.back())
        assertEquals(Route.Category("cat-1"), nav.route)
        assertTrue(nav.back())
        assertEquals(Route.Home, nav.route)
        assertFalse(nav.canGoBack)
    }

    @Test fun deepLinkToQuranDoesNotExitOnFirstBack() {
        val nav = AppNavigator()
        nav.open(Route.Quran)
        assertEquals(Route.Quran, nav.route)
        assertTrue(nav.canGoBack)
        assertTrue(nav.back())
        assertEquals(Route.Home, nav.route)
        assertFalse(nav.back())
    }

    @Test fun adminAndSettingsStyleRoutesPopToPreviousThenTabHistory() {
        val nav = AppNavigator()
        nav.openRoot(Route.Library)
        nav.open(Route.Admin)
        assertTrue(nav.back())
        assertEquals(Route.Library, nav.route)
        nav.open(Route.About)
        nav.open(Route.Downloads)
        assertTrue(nav.back())
        assertEquals(Route.About, nav.route)
        assertTrue(nav.back())
        assertEquals(Route.Library, nav.route)
        assertTrue(nav.back())
        assertEquals(Route.Home, nav.route)
    }

    @Test fun playerAndCarModePopToCaller() {
        val nav = AppNavigator()
        nav.openRoot(Route.Library)
        nav.open(Route.Lesson("l1"))
        assertTrue(nav.back())
        assertEquals(Route.Library, nav.route)
        nav.open(Route.Car)
        assertTrue(nav.back())
        assertEquals(Route.Library, nav.route)
    }

    @Test fun replaceRouteDoesNotTouchTheStack() {
        val nav = AppNavigator()
        nav.open(Route.Lesson("l1", 9_000L))
        nav.replace(Route.Lesson("l1"))
        assertEquals(Route.Lesson("l1"), nav.route)
        assertEquals(listOf(Route.Home), nav.stackSnapshot())
        assertTrue(nav.back())
        assertEquals(Route.Home, nav.route)
    }

    @Test fun arrivingAtHomeByBackClearsResidualStack() {
        val nav = AppNavigator()
        nav.openRoot(Route.Library)
        nav.open(Route.Home)
        nav.open(Route.Lesson("l1"))
        assertEquals(listOf(Route.Library, Route.Home), nav.stackSnapshot())
        assertTrue(nav.back())
        assertEquals(Route.Home, nav.route)
        assertTrue(nav.stackSnapshot().isEmpty())
        assertFalse(nav.canGoBack)
    }

    @Test fun restoreAfterProcessDeathKeepsTabHistoryAndNestedRoute() {
        val original = AppNavigator()
        original.openRoot(Route.Library)
        original.open(Route.Category("fiqh"))
        val restored = AppNavigator.restore(
            original.route.encode(),
            original.stackSnapshot().map { it.encode() }.toTypedArray(),
        )
        assertEquals(Route.Category("fiqh"), restored.route)
        assertEquals(listOf(Route.Library), restored.stackSnapshot())
        assertTrue(restored.back())
        assertEquals(Route.Library, restored.route)
        assertTrue(restored.back())
        assertEquals(Route.Home, restored.route)
    }

    @Test fun routeEncodingRoundTripsEveryShape() {
        val samples = listOf(
            Route.Home,
            Route.Library,
            Route.Quran,
            Route.Adhkar,
            Route.Downloads,
            Route.Radio,
            Route.Car,
            Route.Stats,
            Route.Notifications,
            Route.About,
            Route.Admin,
            Route.AdhkarReminders,
            Route.AdhkarFavorites,
            Route.Category("id:with:colons"),
            Route.Subcategory("سلاسل"),
            Route.Lesson("l1", 1500L),
            Route.Lesson("l2"),
            Route.Search("query"),
            Route.AdhkarSection("wird_morning", 3),
            Route.Tasbih("wird_morning", 2),
            Route.Tasbih(),
            Route.QuranSurah(2, 255, openId = 42L),
        )
        for (route in samples) {
            assertEquals("round-trip $route", route, decodeRoute(route.encode()))
        }
        assertEquals(null, decodeRoute("unknown"))
    }
}
