package com.ali.menbaradkshk.util

import com.ali.menbaradkshk.data.Lesson
import java.text.Normalizer
import java.util.Locale
import kotlin.math.max

private val tashkeel = Regex("[\\u064B-\\u065F\\u0670\\u06D6-\\u06ED]")
private val tatweel = Regex("\\u0640")

fun normalizeArabic(input: String): String {
    return Normalizer.normalize(input.trim().lowercase(Locale.ROOT), Normalizer.Form.NFKC)
        .replace(tashkeel, "")
        .replace(tatweel, "")
        .replace(Regex("[أإآٱ]"), "ا")
        .replace("ى", "ي")
        .replace("ة", "ه")
        .replace("ؤ", "و")
        .replace("ئ", "ي")
}

fun arabicContains(haystack: String, needle: String): Boolean =
    needle.isBlank() || normalizeArabic(haystack).contains(normalizeArabic(needle))

fun formatDuration(milliseconds: Long): String {
    if (milliseconds <= 0L) return ""
    val totalSeconds = milliseconds / 1_000
    val hours = totalSeconds / 3_600
    val minutes = (totalSeconds % 3_600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(Locale.ROOT, hours, minutes, seconds)
    } else {
        "%d:%02d".format(Locale.ROOT, minutes, seconds)
    }
}

fun lessonShareLink(lesson: Lesson, startAtSeconds: Long? = null): String {
    val base = "https://minbar-adkassahk.vercel.app/lesson/${lesson.id}"
    return if ((startAtSeconds ?: 0L) > 0L) "$base?t=$startAtSeconds" else base
}

/// سطر ختامي يعرّف بالتطبيق ويقود إلى صفحته في المتجر — كل مستدعٍ
/// لـ`lessonShareText` يستفيد منه تلقائياً (المشاركة كانت بلا أي ذكر للتطبيق).
internal const val lessonShareFooter =
    "استمع إليه في تطبيق منبر ادكصهك\n" +
        "https://play.google.com/store/apps/details?id=com.ali.menbaradkshk"

/// [momentLabel] سطر «من الدقيقة …» الاختياري — يُدرج قبل السطر التعريفي
/// كي يبقى ختام الرسالة اسمَ التطبيق ورابط متجره.
fun lessonShareText(
    lesson: Lesson,
    categoryName: String? = null,
    subcategoryName: String? = null,
    startAtSeconds: Long? = null,
    momentLabel: String? = null,
): String = buildList {
    add(lesson.displayTitle)
    subcategoryName?.takeIf(String::isNotBlank)?.let { add("القسم: $it") }
    categoryName?.takeIf(String::isNotBlank)?.let { add("($it)") }
    add(lessonShareLink(lesson, startAtSeconds))
    momentLabel?.takeIf(String::isNotBlank)?.let { add(it) }
    add(lessonShareFooter)
}.joinToString("\n")

/**
 * 🔢 قاعدة العدد العربيّة الواحدة لكل معدود في التطبيق: المفرد المسمّى،
 * والمثنّى، وجمع القلّة (٣..١٠ «$count $few»)، وما فوقها بتمييز المفرد
 * («$count $many»). دالّة واحدة تتقاسمها «الصفحات» و«الأقسام» ونحوهما،
 * فلا تتكرّر القاعدة بصيغ متفرّقة تتنافر عند أوّل تعديل.
 */
fun arabicCountLabel(count: Int, one: String, two: String, few: String, many: String): String =
    when {
        // الصفر نفيٌ لا عدد: «لا دروس» لا «0 درساً» (كانت تظهر لكلّ مثبّتٍ جديد
        // في الإعدادات و«تنزيلاتي»).
        count <= 0 -> "لا $few"
        count == 1 -> one
        count == 2 -> two
        count in 3..10 -> "$count $few"
        else -> "$count $many"
    }

/// عدد الدروس («درسٌ واحد» لا «1 درساً») — تتقاسمه المكتبة والتنزيلات
/// وأوراق التحميل والإعدادات، فلا يقرأ المستخدم عدداً بصيغة خاطئة في مكان
/// وصحيحة في آخر.
fun lessonsCountLabel(count: Int): String =
    arabicCountLabel(count, "درسٌ واحد", "درسان", "دروس", "درساً")

/// عدد الأقسام الفرعيّة — كانت بطاقة القسم تقول «1 أقسام فرعية» و«2 أقسام
/// فرعية»، وهو لحنٌ ظاهر لكل قارئ عربيّ في أوّل شاشة يفتحها.
fun subcategoriesCountLabel(count: Int): String =
    arabicCountLabel(count, "قسمٌ فرعيٌّ واحد", "قسمان فرعيّان", "أقسام فرعيّة", "قسماً فرعيّاً")

/// عدد الآيات في السورة — «آيةٌ واحدة»/«آيتان»/«٦ آيات»/«٢٨٦ آية».
fun ayahsCountLabel(count: Int): String =
    arabicCountLabel(count, "آيةٌ واحدة", "آيتان", "آيات", "آية")

/// عدد الملفّات الصوتيّة في مساهمة واحدة.
fun filesCountLabel(count: Int): String =
    arabicCountLabel(count, "ملفٌّ واحد", "ملفّان", "ملفّات", "ملفاً")

/// عدد الصور المرفقة بالنصّ المشروح.
fun imagesCountLabel(count: Int): String =
    arabicCountLabel(count, "صورةٌ واحدة", "صورتان", "صور", "صورة")

/// عدد صفحات المصحف («صفحتان» لا «2 صفحة») — يتقاسمه سطرُ وِرد الفهرس
/// وإشعارُ التذكير وورقة الإعدادات، فلا يفترق لفظُ ما يُرى عمّا يُقال.
fun quranPagesLabel(count: Int): String =
    arabicCountLabel(count, "صفحة واحدة", "صفحتان", "صفحات", "صفحة")

/// عدد الدقائق — «٥ دقائق»/«١٥ دقيقة»/«دقيقة واحدة»: كان مؤقّت النوم وملخّص
/// «حصادك» يقولان «5 دقيقة» و«2 دقيقة»، وهو لحنٌ يقرؤه المستخدم في كل مرّة
/// يضبط فيها المؤقّت.
fun minutesCountLabel(count: Int): String =
    arabicCountLabel(count, "دقيقة واحدة", "دقيقتان", "دقائق", "دقيقة")

/// عدد «اللحظات» المحفوظة داخل الدروس.
fun momentsCountLabel(count: Int): String =
    arabicCountLabel(count, "لحظةٌ واحدة", "لحظتان", "لحظات", "لحظة")

/// عدد الصوتيات في قائمة تشغيل — «صوتيتان» لا «2 صوتية».
fun audiosCountLabel(count: Int): String =
    arabicCountLabel(count, "صوتيةٌ واحدة", "صوتيتان", "صوتيات", "صوتية")

fun progress(positionMs: Long, durationMs: Long): Float {
    if (durationMs <= 0L) return 0f
    return (positionMs.toDouble() / max(1L, durationMs)).coerceIn(0.0, 1.0).toFloat()
}

/**
 * 🎧 عدد مرّات الاستماع كما يُعرض بجانب الدرس.
 *
 * **لماذا يُعرض أصلاً؟** الرقم موجود في كل درس ويُستعمل داخلياً في «الرائج»
 * و«المقترح»، لكنّه لم يكن يُعرض لأحد. وإظهاره يفيد المستمع فعلاً: بين درسين
 * لا يعرف عنهما شيئاً، عددُ من سبقوه إليهما دليلٌ يُعتدّ به.
 *
 * والصيغة «استُمع كذا مرّة» لا «كذا استماعاً»: الأولى تصحّ مع كل عدد بلا
 * استثناء (١ و٢ و١١ و١٠٠)، والثانية تحتاج ثلاث صيغ جمع عربيّة مختلفة.
 * والآلاف تُختصر كي لا يطول السطر: «استُمع ١٢٫٣ ألف مرّة».
 *
 * يُرجع `null` حين لا استماع بعد — فلا يُعرض «٠ مرّة» على درس جديد، وهو
 * انطباعٌ سلبيّ بلا فائدة.
 */
fun listenCountLabel(views: Long): String? = when {
    views <= 0L -> null
    // المثنّى «مرّتين» وجمع القلّة «مرّات» — لا «استُمع 2 مرّة».
    views < 1_000L -> "استُمع " + arabicCountLabel(views.toInt(), "مرّة واحدة", "مرّتين", "مرّات", "مرّة")
    views < 1_000_000L -> "استُمع ${"%.1f".format(Locale.US, views / 1_000.0).removeSuffix(".0")} ألف مرّة"
    else -> "استُمع ${"%.1f".format(Locale.US, views / 1_000_000.0).removeSuffix(".0")} مليون مرّة"
}
