package com.ali.menbaradkshk.ui

import kotlin.math.abs

/**
 * 🔍 قواعد تكبير الصفحة المصوَّرة — منقولةٌ عن «مصحفك» لتتطابق التجربة في التطبيقين.
 *
 * قواعد نقيّة بلا Compose كي تُختبر على JVM، ويستعملها [QuranMushafView] وحده:
 *  - المقياس بين [MIN] و[MAX]، والنقرة المزدوجة تفتح [DOUBLE_TAP] أو تعيد إلى ١×.
 *  - الإزاحة مقيَّدة بنصف ما فاض عن الصندوق، وتُقيَّد من جديد إذا تغيّر مقاسه (تدوير الشاشة).
 *  - **السحب وراء حافّة الصفحة المكبَّرة يقلبها**: من كبّر ليقرأ لا يحتاج أن يصغّر ثم يقلّب ثم يكبّر.
 */
internal object MushafZoom {
    const val MIN = 1f
    const val MAX = 4f
    const val DOUBLE_TAP = 2.5f

    /** كم يُسحب وراء الحافّة (نسبةً من عرض الصفحة) قبل أن تُقلب — أكبر من ارتجاف الإصبع وأقلّ من سحبة كاملة. */
    const val EDGE_PAGE_FRACTION = 0.18f

    /** المقياس الجديد بعد ضمّة إصبعين، محصوراً في مداه. */
    fun zoom(scale: Float, zoomChange: Float): Float = (scale * zoomChange).coerceIn(MIN, MAX)

    /**
     * إزاحة التكبير على محورٍ واحد مقيَّدةً بنصف ما فاض عن الصندوق ([boxPx] مقاسه على ذلك المحور)، وبلا تكبيرٍ صفر.
     *
     * تُنادى عند تغيّر مقاس الصندوق أيضاً: التدوير لا يعيد إنشاء الشاشة فتبقى الإزاحة القديمة أكبر من الحدّ الجديد،
     * فكان أوّل سحبٍ بعدها يُعدّ كلّه «سحباً وراء الحافّة» فيقلب الصفحة بلا قصد.
     */
    fun clampPan(offsetPx: Float, scale: Float, boxPx: Int): Float {
        if (scale <= MIN || boxPx <= 0) return 0f
        val max = (scale - 1f) * boxPx / 2f
        return offsetPx.coerceIn(-max, max)
    }

    /**
     * عدّاد السحب وراء الحافّة في الإيماءة الجارية: [over] ما فاض عن الحدّ في هذا الحدث (بإشارته).
     * يُجمع ما دام في جهةٍ واحدة وبإصبعٍ واحد؛ وأيّ رجوعٍ أو ضمّةٍ بإصبعين يصفّره — فلا تقليب بلمسةٍ عابرة.
     */
    fun edgePull(previous: Float, over: Float, zoomChange: Float): Float =
        if (zoomChange == 1f && over != 0f && (previous == 0f || (over > 0f) == (previous > 0f))) previous + over else 0f

    /**
     * هل بلغ السحب وراء الحافّة حدّ القلب؟ `true` = التالية (السحب يميناً كالمصحف العربيّ)،
     * `false` = السابقة، و`null` = لم يبلغ بعد.
     */
    fun edgeFlip(pull: Float, widthPx: Int): Boolean? =
        if (widthPx > 0 && abs(pull) > widthPx * EDGE_PAGE_FRACTION) pull > 0f else null
}
