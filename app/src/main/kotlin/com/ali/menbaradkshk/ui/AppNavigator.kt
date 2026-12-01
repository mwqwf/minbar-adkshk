package com.ali.menbaradkshk.ui

/**
 * تنقّل التطبيق العام: مكدّس واحد مع تاريخ تبويبات الشريط السفلي.
 *
 * الرجوع من شاشة فرعيّة يفرّغها أولاً. الرجوع من تبويب جذري غير الرئيسية
 * يعود إلى التبويب السابق ثم إلى الرئيسية. والرجوع من الرئيسية يخرج
 * من التطبيق (يُترك لـ BackHandler المعطّل عندها).
 */
class AppNavigator(
    initialRoute: Route = Route.Home,
    initialStack: List<Route> = emptyList(),
) {
    var route: Route = initialRoute
        private set

    private val backStack = initialStack.toMutableList()

    val canGoBack: Boolean
        get() = backStack.isNotEmpty() || isNonStartRoot(route)

    fun stackSnapshot(): List<Route> = backStack.toList()

    fun open(target: Route) {
        if (route == target) return
        backStack += route
        route = target
    }

    fun openRoot(target: Route) {
        if (route == target) return
        if (target == START_TAB) {
            backStack.clear()
            route = START_TAB
            return
        }
        val leaving = route
        val history = backStack.filter { isRootTab(it) && it != target && it != START_TAB }
            .toMutableList()
        if (isNonStartRoot(leaving) && leaving != target && history.lastOrNull() != leaving) {
            history += leaving
        }
        backStack.clear()
        backStack += history
        route = target
    }

    fun replace(target: Route) {
        route = target
    }

    fun back(): Boolean {
        val previous = backStack.removeLastOrNull()
        if (previous != null) {
            route = previous
            if (route == START_TAB) backStack.clear()
            return true
        }
        if (isNonStartRoot(route)) {
            route = START_TAB
            return true
        }
        return false
    }

    companion object {
        val ROOT_TABS: Set<Route> = setOf(Route.Home, Route.Library, Route.Quran, Route.Adhkar)
        val START_TAB: Route = Route.Home

        fun isRootTab(route: Route): Boolean = route in ROOT_TABS

        fun isNonStartRoot(route: Route): Boolean = isRootTab(route) && route != START_TAB

        fun restore(encodedRoute: String?, encodedStack: Array<String>?): AppNavigator {
            val route = encodedRoute?.let { decodeRoute(it) } ?: Route.Home
            val stack = encodedStack?.mapNotNull { decodeRoute(it) }.orEmpty()
            return AppNavigator(route, stack)
        }
    }
}

internal const val NAV_ROUTE_KEY = "minbar.nav.route"
internal const val NAV_STACK_KEY = "minbar.nav.stack"

/** فاصل حقول لا يظهر في المعرّفات المعتادة. */
private const val FIELD = '\u001f'

internal fun Route.encode(): String = when (this) {
    Route.Home -> "Home"
    Route.Library -> "Library"
    Route.Adhkar -> "Adhkar"
    Route.Quran -> "Quran"
    Route.Downloads -> "Downloads"
    Route.Radio -> "Radio"
    Route.Car -> "Car"
    Route.Stats -> "Stats"
    Route.Notifications -> "Notifications"
    Route.About -> "About"
    Route.Admin -> "Admin"
    Route.AdhkarReminders -> "AdhkarReminders"
    Route.AdhkarFavorites -> "AdhkarFavorites"
    is Route.Category -> "Category$FIELD$id"
    is Route.Subcategory -> "Subcategory$FIELD$id"
    is Route.Lesson -> "Lesson$FIELD$id$FIELD${startAtMs ?: ""}"
    is Route.Search -> "Search$FIELD$initial"
    is Route.AdhkarSection -> "AdhkarSection$FIELD$id$FIELD$index"
    is Route.Tasbih -> "Tasbih$FIELD${section ?: ""}$FIELD$index"
    is Route.QuranSurah -> "QuranSurah$FIELD$number$FIELD${ayah ?: ""}$FIELD$openId"
}

internal fun decodeRoute(encoded: String): Route? {
    val parts = encoded.split(FIELD)
    return when (parts[0]) {
        "Home" -> Route.Home
        "Library" -> Route.Library
        "Adhkar" -> Route.Adhkar
        "Quran" -> Route.Quran
        "Downloads" -> Route.Downloads
        "Radio" -> Route.Radio
        "Car" -> Route.Car
        "Stats" -> Route.Stats
        "Notifications" -> Route.Notifications
        "About" -> Route.About
        "Admin" -> Route.Admin
        "AdhkarReminders" -> Route.AdhkarReminders
        "AdhkarFavorites" -> Route.AdhkarFavorites
        "Category" -> parts.getOrNull(1)?.let { Route.Category(it) }
        "Subcategory" -> parts.getOrNull(1)?.let { Route.Subcategory(it) }
        "Lesson" -> parts.getOrNull(1)?.let { id ->
            Route.Lesson(id, parts.getOrNull(2)?.toLongOrNull())
        }
        "Search" -> Route.Search(parts.getOrNull(1).orEmpty())
        "AdhkarSection" -> parts.getOrNull(1)?.let { id ->
            Route.AdhkarSection(id, parts.getOrNull(2)?.toIntOrNull() ?: 0)
        }
        "Tasbih" -> Route.Tasbih(
            section = parts.getOrNull(1)?.takeIf { it.isNotEmpty() },
            index = parts.getOrNull(2)?.toIntOrNull() ?: -1,
        )
        "QuranSurah" -> parts.getOrNull(1)?.toIntOrNull()?.let { number ->
            Route.QuranSurah(
                number = number,
                ayah = parts.getOrNull(2)?.toIntOrNull(),
                openId = parts.getOrNull(3)?.toLongOrNull() ?: 0L,
            )
        }
        else -> null
    }
}
