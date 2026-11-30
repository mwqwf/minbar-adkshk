package com.ali.menbaradkshk.ui

import android.view.KeyEvent

/**
 * 🔊 تقليب صفحات المصحف بأزرار الصوت (أمر المالك 2026-10-08) — مطفأٌ افتراضاً من ورقة المظهر.
 *
 * ⛔ لا يسلب المستخدمَ التحكّمَ بالصوت: لا يُستهلك الزرُّ إلا إن كان الخيارُ مفعّلاً **وقارئٌ مسجَّلٌ فعلاً**
 * (مركّبٌ الآن) **ولا تلاوةَ تعمل**. وغير ذلك يمرّ الحدثُ إلى النظام كما كان.
 * رفعُ الصوت = الصفحة السابقة، وخفضُه = التالية.
 */
object VolumeKeyPaging {
    enum class Dir { PREV, NEXT }

    /** القرار النقيّ: ما اتجاهُ التقليب؟ `null` = لا نستهلك الحدث. */
    fun decide(enabled: Boolean, hasReader: Boolean, playing: Boolean, keyCode: Int): Dir? {
        if (!enabled || !hasReader || playing) return null
        return when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> Dir.PREV
            KeyEvent.KEYCODE_VOLUME_DOWN -> Dir.NEXT
            else -> null
        }
    }

    private class Reader(val onPage: (Dir) -> Unit)

    @Volatile private var reader: Reader? = null
    /** تضبطه شاشةُ القارئ ما دامت مفتوحة: هل تعمل تلاوة؟ */
    @Volatile var playing: Boolean = false
    /** هل استُهلك ضغطُ الزرّ ليُستهلك رفعُه أيضاً (فلا يتسرّب نصفُ الحدث)؟ */
    @Volatile private var consumedDown = false

    /** يسجّل قارئاً؛ يعيد دالّةَ إلغاء التسجيل (لا تُلغي إلا تسجيلَها هي). */
    fun register(onPage: (Dir) -> Unit): () -> Unit {
        val me = Reader(onPage)
        reader = me
        return { if (reader === me) reader = null }
    }

    /** من `MainActivity.dispatchKeyEvent`: هل استهلكنا الحدث؟ */
    fun onKey(event: KeyEvent, enabled: Boolean): Boolean {
        val code = event.keyCode
        if (code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN) return false
        if (event.action == KeyEvent.ACTION_UP) {
            val was = consumedDown
            consumedDown = false
            return was
        }
        val r = reader
        val dir = decide(enabled, r != null, playing, code)
        if (dir == null) { consumedDown = false; return false }
        consumedDown = true
        if (event.repeatCount == 0) r?.onPage?.invoke(dir)
        return true
    }
}
