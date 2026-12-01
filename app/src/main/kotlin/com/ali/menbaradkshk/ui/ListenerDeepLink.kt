package com.ali.menbaradkshk.ui

import android.net.Uri

/**
 * يفسّر روابط التطبيق العام (الويب والمخطّط الخاص) إلى مسار يُفتح فوراً.
 * المزامنة مع الخادم تُترَك للمستدعي بعد الفتح حتى لا يُحجب الانتقال على
 * شبكة بطيئة، ولا يُفقَد الدرس المحفوظ إن فشلت المزامنة.
 */
object ListenerDeepLink {
    data class Parsed(val route: Route, val refreshCatalog: Boolean = false)

    fun parse(uri: Uri?): Parsed? {
        if (uri == null) return null
        val host = uri.host.orEmpty()
        if (host == "my-submissions" || "my-submissions" in uri.pathSegments) return null
        val segments = uri.pathSegments.orEmpty()
        if (host == "notifications") return Parsed(Route.Notifications)
        if (host == "adhkar") {
            val section = segments.firstOrNull()?.takeIf(String::isNotBlank)
            val route = when (section) {
                null -> Route.Adhkar
                "tasbih" -> Route.Tasbih()
                else -> Route.AdhkarSection(
                    com.ali.menbaradkshk.data.WirdCatalog.groups
                        .firstOrNull { it.id == "wird_$section" }?.id ?: section,
                )
            }
            return Parsed(route)
        }
        if (host == "quran") return Parsed(Route.Quran)
        if (host == "downloads" || uri.path?.contains("downloads") == true) {
            return Parsed(Route.Downloads)
        }
        fun idFor(keyword: String): String? {
            if (host == keyword) return segments.firstOrNull()?.takeIf(String::isNotBlank)
            val index = segments.indexOf(keyword)
            return if (index >= 0 && segments.size > index + 1) {
                segments[index + 1].takeIf(String::isNotBlank)
            } else {
                null
            }
        }
        idFor("lesson")?.let { id ->
            val seconds = uri.getQueryParameter("t")?.toLongOrNull()
            return Parsed(Route.Lesson(id, seconds?.times(1_000L)), refreshCatalog = true)
        }
        (idFor("subcategory") ?: idFor("section"))?.let { id ->
            return Parsed(Route.Subcategory(id), refreshCatalog = true)
        }
        idFor("category")?.let { id ->
            return Parsed(Route.Category(id), refreshCatalog = true)
        }
        return null
    }
}
