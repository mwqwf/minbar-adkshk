package com.ali.menbaradkshk.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import java.util.Calendar

enum class FajrSkyKind(val top: Color, val mid: Color, val bottom: Color, val night: Boolean) {
    QABL(Color(0xFF0E1838), Color(0xFF1F2C62), Color(0xFF34407A), true),
    FAJR(Color(0xFFB3C6EC), Color(0xFFE6D2E8), Color(0xFFFBDCCB), false),
    DUHA(Color(0xFFBFD8F4), Color(0xFFE5F0FA), Color(0xFFF8F6F2), false),
    MAGHRIB(Color(0xFFF8D2B6), Color(0xFFEBAAA4), Color(0xFFA58EC4), false),
    LAYL(Color(0xFF0A1226), Color(0xFF121F3D), Color(0xFF1E3159), true);

    /** فرشاةُ السماء الرأسيّةُ بثلاث وقفات (الوسطُ عند 48–60% كالمرجع) — تُبنى مرّةً لكلّ سماءٍ وطول. */
    fun brush(heightPx: Float): Brush = Brush.verticalGradient(
        0f to top, midStop to mid, 1f to bottom, startY = 0f, endY = heightPx,
    )

    private val midStop: Float get() = when (this) { QABL -> .48f; FAJR -> .48f; DUHA -> .55f; MAGHRIB -> .52f; LAYL -> .60f }
}

object FajrSkies {
    const val QABL_LEAD = 40
    const val FAJR_TAIL = 20
    const val MAGHRIB_LEAD = 60
    const val MAGHRIB_TAIL = 50

    data class PrayerMinutes(val fajr: Int, val sunrise: Int, val maghrib: Int) {
        companion object { val FALLBACK = PrayerMinutes(fajr = 5 * 60, sunrise = 6 * 60 + 15, maghrib = 18 * 60) }
    }

    fun pick(nowMin: Int, times: PrayerMinutes? = null): FajrSkyKind {
        val t = times?.takeIf { it.fajr in 0 until it.sunrise && it.sunrise < it.maghrib && it.maghrib < 1440 } ?: PrayerMinutes.FALLBACK
        val m = Math.floorMod(nowMin, 1440)
        return when {
            m < t.fajr - QABL_LEAD -> FajrSkyKind.LAYL
            m < t.fajr -> FajrSkyKind.QABL
            m < t.sunrise + FAJR_TAIL -> FajrSkyKind.FAJR
            m < t.maghrib - MAGHRIB_LEAD -> FajrSkyKind.DUHA
            m < t.maghrib + MAGHRIB_TAIL -> FajrSkyKind.MAGHRIB
            else -> FajrSkyKind.LAYL
        }
    }

    /**
     * 🌓 السماءُ **مع وضع التطبيق**: من اختار الداكن (أو كان النظامُ داكناً) يبقى في الليليّتين (قبيل الفجر · الليل)،
     * ومن اختار الفاتح يبقى في النهاريّات الثلاث (الليلُ عنده سماءُ الفجر الباهتة) — فلا يفرض الوقتُ داكناً على من طلب فاتحاً.
     */
    fun pickFor(nowMin: Int, times: PrayerMinutes?, dark: Boolean): FajrSkyKind {
        val k = pick(nowMin, times)
        return when {
            dark && !k.night -> FajrSkyKind.LAYL
            !dark && k.night -> FajrSkyKind.FAJR
            else -> k
        }
    }

    /** موضعُ الشمس على قوسها 0..1 (الشروق ← الغروب)؛ `null` خارجَ النهار فلا تُرسم نقطتُها. */
    fun sunProgress(nowMin: Int, times: PrayerMinutes?): Float? {
        val t = times ?: PrayerMinutes.FALLBACK
        val m = Math.floorMod(nowMin, 1440)
        if (m < t.sunrise || m > t.maghrib) return null
        return (m - t.sunrise).toFloat() / (t.maghrib - t.sunrise)
    }
}


@Composable
internal fun rememberMinbarSky(night: Boolean): FajrSkyKind {
    fun current(): FajrSkyKind {
        val clock = Calendar.getInstance()
        return FajrSkies.pickFor(clock.get(Calendar.HOUR_OF_DAY) * 60 + clock.get(Calendar.MINUTE), null, night)
    }
    val sky by produceState(current(), night) {
        while (true) {
            value = current()
            kotlinx.coroutines.delay(60_000L)
        }
    }
    return sky
}

internal fun Modifier.skyPaper(sky: FajrSkyKind): Modifier = drawWithCache {
    val brush = sky.brush(size.height)
    onDrawBehind { drawRect(brush) }
}

internal fun Modifier.readerIndexBackdrop(sky: FajrSkyKind, dark: Boolean): Modifier = drawWithCache {
    val height = 236.dp.toPx()
    val alpha = if (dark) .55f else .38f
    val trace = Brush.verticalGradient(0f to sky.top.copy(alpha = alpha), .55f to sky.mid.copy(alpha = alpha / 2),
        1f to Color.Transparent, endY = height)
    onDrawBehind {
        drawRect(if (dark) Color(0xFF0E1224) else Color(0xFFF6F0E4))
        drawRect(trace)
    }
}

@Composable
internal fun WirdAppearance(store: com.ali.menbaradkshk.data.LocalStore, content: @Composable () -> Unit) {
    val night = MaterialTheme.colorScheme.background.luminance() < .5f
    val sky = rememberMinbarSky(night)
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) { store.ensureAdhkarDay() }
    LaunchedEffect(store) {
        while (true) {
            store.ensureAdhkarDay()
            val midnight = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_MONTH, 1)
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            kotlinx.coroutines.delay((midnight.timeInMillis - System.currentTimeMillis()).coerceAtLeast(1000))
        }
    }
    val ink = if (night) Color(0xFFEEF0FF) else Color(0xFF0F1B33)
    val softInk = if (night) Color(0xFFC6CCEE) else Color(0xFF3B4A6B)
    val surface = if (night) Color(0xFF19263E) else Color(0xFFFCFAF7)
    val accent = if (night) Color(0xFFFFD2B8) else Color(0xFF7C2D0B)
    val scheme = MaterialTheme.colorScheme.copy(primary = accent, surface = surface, onSurface = ink,
        onSurfaceVariant = softInk, background = surface, onBackground = ink,
        primaryContainer = if (night) Color(0xFF364365) else Color(0xFFF4DDCF))
    MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides ink) {
            Box(Modifier.fillMaxSize().skyPaper(sky)) { content() }
        }
    }
}
