package com.ali.menbaradkshk.ui

/**
 * 🎨 **ثيمُ صفحة المصحف** (موجة 2026-09-22 · ملحق `07_MUSHAF_THEMES.md`).
 *
 * الثيمُ **مُعامِلاتٌ لا صور**: ورقٌ وحبرٌ ولونُ زينة (accent) وإطارٌ مرسوم — فلا يزن في الحزمة شيئاً،
 * ويُطبَّق على الأوضاع الثلاثة (المكتوب · المطبوعة الحية · المصوَّر) بمعادلةٍ واحدة.
 *
 * ⛔ **كوتلن خالص بلا Compose**: الألوانُ `Int` بصيغة ARGB كي يُختبر التباينُ على JVM بلا جهاز
 * (`MushafThemeContrastTest`)، والتحويلُ إلى `Color` في طبقة الواجهة وحدها ([MushafPalette]).
 *
 * ولا حقلَ «ملمس» عمداً (خفّةً أوّلاً — القرارُ في التكليف): يُضاف يومَ يُبنى، لا قبله.
 */
data class MushafTheme(
    /// معرّفٌ ثابت يُحفظ في التفضيلات — ⛔ لا يُعاد تسميته (D-038).
    val id: String,
    val paper: Int,
    val ink: Int,
    val accent: Int,
    val frame: FrameStyle = FrameStyle.NONE,
    val isDark: Boolean,
    /// 🖼️ شكلُ الصفحة المصوَّرة («فجر ٢»): بلا شيء (الورقُ يملأ) · إطارٌ مزدوج · ورقةٌ عائمة · حبرٌ صافٍ بأقصى عرض.
    val layout: PageLayout = PageLayout.NONE,
    /// لونُ الإطار المزدوج (للمؤطَّر وحده) — لونٌ مستقلٌّ عن الزينة كي لا يُثقل الإطارُ ويبقى رقيقاً.
    val frameColor: Int = accent,
) {
    /** ثيمٌ مخصّص (ورقٌ × حبرٌ × زينة من المنسّقات) لا مضمّن. */
    val isCustom: Boolean get() = id.startsWith(MushafThemes.CUSTOM_PREFIX)
}

/** إطارُ الصفحة المرسوم بـ`Path` ولونِ الزينة — للمكتوب والمطبوعة (المصوَّر يحمل إطاره في الصورة). */
enum class FrameStyle(val key: String) {
    NONE("none"),
    LINE("line"),
    MADANI("madani");

    companion object {
        fun of(key: String?): FrameStyle = entries.firstOrNull { it.key == key } ?: NONE
    }
}

/**
 * 🖼️ **شكلُ صفحة المصحف المصوَّرة** (أمر المالك 2026-11-10 — خمسةُ أشكالٍ يختار منها المستخدم):
 * - [NONE] ورقٌ يملأ الشاشة بلا شيءٍ حول الصفحة (الثيماتُ القديمة كلُّها).
 * - [FRAMED] «ورقٌ مؤطَّر»: خطٌّ 1.5dp وخطٌّ شعريٌّ داخله بلون [MushafTheme.frameColor] حول الصفحة.
 * - [FLOATING] «صفحةٌ عائمة»: ورقةٌ بزوايا 22dp وظلٍّ ناعمٍ فوق سماء «فجر».
 * - [PLAIN] «حبرٌ صافٍ»: بلا إطارٍ وبأقصى عرضٍ (هامش 6dp).
 * والمقاسُ والرسمُ في [pageInsetDp] و`Modifier.mushafPageChrome`.
 */
enum class PageLayout(val key: String, val insetDp: Int) {
    NONE("none", 0),
    FRAMED("framed", 16),
    FLOATING("floating", 20),
    PLAIN("plain", 6);

    /** هل الورقةُ (لون الصفحة) بطاقةٌ فوق خلفيةٍ أخرى (سماء)؟ */
    val floats: Boolean get() = this == FLOATING
}

/** كيف يُختار أحدُ الزوجين (نهار/ليل) تلقائياً. */
enum class ThemeAutoMode(val key: String) {
    /** يتبع سمةَ التطبيق (وهي تتبع النظام افتراضاً). */
    SYSTEM("system"),

    /** ليلٌ من المغرب إلى الفجر المحسوبَين محلياً في «يومي» — وبلا موضعٍ محفوظ يسقط إلى [SYSTEM]. */
    PRAYER("prayer");

    companion object {
        fun of(key: String?): ThemeAutoMode = entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

/** 📐 تباينُ WCAG 2.x بين لونين (1..21). */
object MushafContrast {
    private fun channel(v: Int): Double {
        val c = v / 255.0
        return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
    }

    /** الإضاءةُ النسبية (0..1) للون ARGB — الشفافيةُ تُهمل. */
    fun luminance(argb: Int): Double =
        0.2126 * channel((argb shr 16) and 0xFF) +
            0.7152 * channel((argb shr 8) and 0xFF) +
            0.0722 * channel(argb and 0xFF)

    fun ratio(a: Int, b: Int): Double {
        val la = luminance(a)
        val lb = luminance(b)
        val hi = maxOf(la, lb)
        val lo = minOf(la, lb)
        return (hi + 0.05) / (lo + 0.05)
    }

    /** حدُّ الحبر على الورق (AAA للنصّ العادي) وحدُّ الزينة على الورق (AA). */
    const val INK_MIN = 7.0
    const val ACCENT_MIN = 4.5
}

/** فحصُ التباين وقت التشغيل — يُستعمل لتصفية المخصّص ولحراسة المضمّن في الاختبار. */
fun MushafTheme.contrastInk(): Double = MushafContrast.ratio(ink, paper)
fun MushafTheme.contrastAccent(): Double = MushafContrast.ratio(accent, paper)
fun MushafTheme.passesContrast(): Boolean =
    contrastInk() >= MushafContrast.INK_MIN && contrastAccent() >= MushafContrast.ACCENT_MIN

/**
 * 📚 الثيماتُ المضمّنة (١٢ من جدول الملحق §٤ بقيمها الست عشرية حرفياً + «تباينٌ عالٍ» ٢١:١)
 * ولوحاتُ المخصّص (١٢ ورقاً × ٦ أحبار × ٨ ألوان زينة).
 */
object MushafThemes {
    const val CUSTOM_PREFIX = "c:"

    /** افتراضُ النهار (#1) وافتراضُ الليل (#12) كما في الملحق. */
    /** ⭐ «فجر ٢» (2026-11-10): الافتراضُ نهاراً «ورقٌ مؤطَّر» وليلاً «بنّيٌّ دافئ». */
    const val DEFAULT_DAY = "paper_framed"
    const val DEFAULT_NIGHT = "brown_warm"
    const val HIGH_CONTRAST = "high_contrast"

    private fun light(id: String, paper: Long, ink: Long, accent: Long) =
        MushafTheme(id, paper.toInt(), ink.toInt(), accent.toInt(), isDark = false)

    private fun dark(id: String, paper: Long, ink: Long, accent: Long) =
        MushafTheme(id, paper.toInt(), ink.toInt(), accent.toInt(), isDark = true)

    private fun shape(
        id: String, paper: Long, ink: Long, accent: Long, dark: Boolean, layout: PageLayout, frame: Long = accent,
    ) = MushafTheme(id, paper.toInt(), ink.toInt(), accent.toInt(), isDark = dark, layout = layout, frameColor = frame.toInt())

    // 🖼️ الأشكالُ الخمسة (أمر المالك 2026-11-10، من سكربت المعاينة الذي اعتمده): لا أسودَ خالصاً في أيٍّ منها.
    //    `paper` هو لونُ **الصفحة** نفسِها (وفي العائمتين بطاقتُها)، وخلفيةُ الشاشة سماءُ «فجر» لهما.
    /** نهار 1 «ورقٌ مؤطَّر» — الافتراضُ نهاراً. */
    val PAPER_FRAMED = shape("paper_framed", 0xFFF4ECDC, 0xFF261E18, 0xFF7C2D0B, false, PageLayout.FRAMED, frame = 0xFFB09669)
    /** نهار 2 «صفحةٌ عائمة». */
    val PAGE_FLOATING = shape("page_floating", 0xFFFBF7EE, 0xFF1E2032, 0xFF7C2D0B, false, PageLayout.FLOATING)
    /** نهار 3 «حبرٌ صافٍ». */
    val INK_PURE = shape("ink_pure", 0xFFFCF9F2, 0xFF101010, 0xFF7C2D0B, false, PageLayout.PLAIN)
    /** ليل 1 «بنّيٌّ دافئ» — الافتراضُ ليلاً. */
    val BROWN_WARM = shape("brown_warm", 0xFF1E1814, 0xFFE9DFC8, 0xFFF2A67C, true, PageLayout.FRAMED, frame = 0xFF78644A)
    /** ليل 2 «لوحٌ ليلي». */
    val SLATE_NIGHT = shape("slate_night", 0xFF1C1E36, 0xFFE2E2EC, 0xFFF2A67C, true, PageLayout.FLOATING)

    /** الأشكالُ الخمسة بترتيب المنتقي: ثلاثةُ نهارٍ ثم اثنان ليلاً. */
    val SHAPES: List<MushafTheme> = listOf(PAPER_FRAMED, PAGE_FLOATING, INK_PURE, BROWN_WARM, SLATE_NIGHT)

    /**
     * ↩️ ترحيلُ المعرّفات القديمة إلى الأشكال الجديدة بلا فقد اختيار: «cream» (نهاريُّ الافتراض القديم) ← نهار 1،
     * و«blue_night» (ليليُّه) ← ليل 1. وسائرُ الثيمات القديمة (والمخصّص) تبقى صالحةً بحالها تحت «ألوانٌ أخرى» فلا يُنقل أحدٌ عن اختياره.
     * نقيٌّ ويُنادى في الفكّ فلا كتابةَ في التفضيلات.
     */
    fun migrateId(id: String?): String? = when (id) {
        "cream" -> PAPER_FRAMED.id
        "blue_night" -> BROWN_WARM.id
        else -> id
    }

    // 🎨 «فجر ٢»: ورقٌ وحبرٌ فقط — نهاراً #F6F0E4 بحبر #171A24 (15.3)، وأفقٌ عميقٌ (#7C2D0B) زينةً لتمييز الآية الجارية.
    val CREAM = light("cream", 0xFFF6F0E4, 0xFF171A24, 0xFF7C2D0B)
    val WHITE = light("white", 0xFFFFFFFF, 0xFF111111, 0xFF0F6B5C)
    val PARCHMENT = light("parchment", 0xFFEBDDBD, 0xFF2B1D0E, 0xFF7C4219)
    val SEPIA = light("sepia", 0xFFF4ECD8, 0xFF3B2A1A, 0xFF7A4E1D)
    val SAND = light("sand", 0xFFE9DFCB, 0xFF2A2419, 0xFF7A4A17)
    val GREEN_LIGHT = light("green_light", 0xFFE6F0E2, 0xFF14261B, 0xFF1F6B3A)
    val ROSE = light("rose", 0xFFF7ECEA, 0xFF2A1B1E, 0xFF9C4A5A)
    val STONE = light("stone", 0xFFE4E4E0, 0xFF1E2124, 0xFF3F5866)
    val AMOLED = dark("amoled", 0xFF000000, 0xFFD9D4C7, 0xFFC9A24B)
    val GREEN_DARK = dark("green_dark", 0xFF0F2A22, 0xFFE8E2CF, 0xFFD4B45A)
    // «فجر ٢» ليلاً: ورقٌ #0E1224 بحبر #E8EBF6 (15.6) — وهو افتراضُ الليل.
    val BLUE_NIGHT = dark("blue_night", 0xFF0E1224, 0xFFE8EBF6, 0xFFF2A67C)
    // ليلاً #1A1814 بحبر #D8CFB8 (11.43) وذهبيُّ الهوية الليليّ زينةً (7.79).
    val CHARCOAL = dark("charcoal", 0xFF1A1814, 0xFFD8CFB8, 0xFFC9A85A)

    /** ♿ أبيضُ نقيّ على أسود نقيّ (٢١:١) بلا إطار — للوصول لا للجمال. */
    val HIGH_CONTRAST_THEME = light(HIGH_CONTRAST, 0xFFFFFFFF, 0xFF000000, 0xFF000000)

    /** بترتيب الملحق؛ الفاتحة أوّلاً ثم الداكنة ثم التباين العالي. */
    val BUILT_IN: List<MushafTheme> = SHAPES + listOf(
        WHITE, PARCHMENT, SEPIA, SAND, GREEN_LIGHT, ROSE, STONE,
        AMOLED, GREEN_DARK, CHARCOAL, HIGH_CONTRAST_THEME,
    )

    /** ما عدا الأشكال الخمسة: «ألوانٌ أخرى» بلا إطار (الورقُ يملأ الشاشة). */
    val OTHERS: List<MushafTheme> = BUILT_IN.filter { it !in SHAPES }

    /** أوراقُ المخصّص المنسّقة — أوراقُ الثيمات الاثني عشر نفسُها. */
    val PAPERS: List<Int> = listOf(
        CREAM, WHITE, PARCHMENT, SEPIA, SAND, GREEN_LIGHT, ROSE, STONE,
        AMOLED, GREEN_DARK, BLUE_NIGHT, CHARCOAL,
    ).map { it.paper }

    /** أحبارُ المخصّص: أربعةٌ داكنة للورق الفاتح واثنان فاتحان للداكن. */
    val INKS: List<Int> = listOf(
        0xFF1C1A17, 0xFF2B1D0E, 0xFF14261B, 0xFF1E2124, 0xFFD9D4C7, 0xFFDDE3EC,
    ).map { it.toInt() }

    /** ألوانُ زينة المخصّص. */
    val ACCENTS: List<Int> = listOf(
        0xFF1E6B4E, 0xFF0F6B5C, 0xFF7C4219, 0xFF3F5866, 0xFF9C4A5A, 0xFFC9A24B, 0xFFD4B45A, 0xFF7FB0E0,
    ).map { it.toInt() }

    /** ثيمٌ مخصّص من فهارس اللوحات — `null` إن خرج فهرسٌ عن مداه. */
    fun custom(paperIndex: Int, inkIndex: Int, accentIndex: Int): MushafTheme? {
        val paper = PAPERS.getOrNull(paperIndex) ?: return null
        val ink = INKS.getOrNull(inkIndex) ?: return null
        val accent = ACCENTS.getOrNull(accentIndex) ?: return null
        return MushafTheme(
            id = "$CUSTOM_PREFIX$paperIndex:$inkIndex:$accentIndex",
            paper = paper,
            ink = ink,
            accent = accent,
            isDark = MushafContrast.luminance(paper) < 0.5,
        )
    }

    /** أحبارُ المخصّص المتاحة لهذا الورق (≥ ٧:١) — ما دونها لا يُعرض أصلاً. */
    fun inksFor(paperIndex: Int): List<Int> {
        val paper = PAPERS.getOrNull(paperIndex) ?: return emptyList()
        return INKS.indices.filter { MushafContrast.ratio(INKS[it], paper) >= MushafContrast.INK_MIN }
    }

    /** ألوانُ الزينة المتاحة لهذا الورق (≥ ٤٫٥:١). */
    fun accentsFor(paperIndex: Int): List<Int> {
        val paper = PAPERS.getOrNull(paperIndex) ?: return emptyList()
        return ACCENTS.indices.filter { MushafContrast.ratio(ACCENTS[it], paper) >= MushafContrast.ACCENT_MIN }
    }

    /**
     * فكُّ معرّفٍ محفوظ: مضمّنٌ باسمه أو مخصّصٌ `c:p:i:a` (~٨ بايت) — وأيُّ خللٍ يعود [fallback].
     * ⛔ ولا يُقبل مخصّصٌ لا يجتاز التباين ولو حُفظ يوماً (تغيّرت اللوحة مثلاً).
     */
    fun decode(id: String?, fallback: MushafTheme): MushafTheme {
        if (id.isNullOrBlank()) return fallback
        val key = migrateId(id)!!
        BUILT_IN.firstOrNull { it.id == key }?.let { return it }
        if (!key.startsWith(CUSTOM_PREFIX)) return fallback
        val parts = key.removePrefix(CUSTOM_PREFIX).split(':')
        if (parts.size != 3) return fallback
        val p = parts[0].toIntOrNull() ?: return fallback
        val i = parts[1].toIntOrNull() ?: return fallback
        val a = parts[2].toIntOrNull() ?: return fallback
        val theme = custom(p, i, a) ?: return fallback
        return if (theme.passesContrast()) theme else fallback
    }

    /** فهارسُ المخصّص من معرّفه — `null` لغير المخصّص. */
    fun customIndices(id: String): Triple<Int, Int, Int>? {
        if (!id.startsWith(CUSTOM_PREFIX)) return null
        val parts = id.removePrefix(CUSTOM_PREFIX).split(':')
        if (parts.size != 3) return null
        val p = parts[0].toIntOrNull() ?: return null
        val i = parts[1].toIntOrNull() ?: return null
        val a = parts[2].toIntOrNull() ?: return null
        return Triple(p, i, a)
    }

    /**
     * 🔆 حبرُ الثيم بعد شريط «سطوع النص» (٦٠..١٠٠٪) — **للداكنة وحدها**: في الفاتحة الحبرُ داكنٌ
     * وتخفيتُه تُضعف التباين. تُضرب القنواتُ الثلاث بالنسبة فيبقى اللونُ على درجته.
     */
    fun inkWithBrightness(theme: MushafTheme, brightnessPercent: Int): Int {
        if (!theme.isDark) return theme.ink
        val f = brightnessPercent.coerceIn(BRIGHTNESS_MIN, BRIGHTNESS_MAX) / 100.0
        val r = (((theme.ink shr 16) and 0xFF) * f).toInt().coerceIn(0, 255)
        val g = (((theme.ink shr 8) and 0xFF) * f).toInt().coerceIn(0, 255)
        val b = ((theme.ink and 0xFF) * f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    const val BRIGHTNESS_MIN = 60
    const val BRIGHTNESS_MAX = 100

    /** الدفءُ: خفضُ الأزرق حتى ٣٠٪ فوق الصفحة وحدها. */
    const val WARMTH_MIN = 0
    const val WARMTH_MAX = 30
}

/**
 * 🌙 **هل الوقتُ ليلٌ بحساب المغرب/الفجر؟** — نقيٌّ ليُختبر.
 *
 * [fajrToday] و[maghribToday] لحظتان مطلقتان بالمللي لليوم المحلي الجاري. الليلُ ما بعد المغرب
 * أو ما قبل الفجر. وحين تغيب اللحظتان (لا موضعَ محفوظاً) يعود `null` ليسقط المستدعي إلى النظام.
 */
fun isNightByPrayer(nowMs: Long, fajrToday: Long?, maghribToday: Long?): Boolean? {
    if (fajrToday == null || maghribToday == null) return null
    return nowMs < fajrToday || nowMs >= maghribToday
}

/**
 * ⏲️ **متى يُعاد فحصُ الليل؟** (MUS-P6) — حتى أقرب تبديلٍ قادم (الفجرُ ثم المغرب) لا كلَّ دقيقة: كانت الحلقةُ تحسب أوقاتَ
 * الصلاة مرّتين كلَّ ٦٠ ثانيةً طوالَ فتح المصحف. سقفُها ساعةٌ (يتغيّر الموضعُ أو يمرّ منتصفُ الليل فيُعاد الحساب)،
 * وأدناها ثانيةٌ. نقيٌّ ليُختبر.
 */
fun nextPrayerCheckDelayMs(nowMs: Long, fajrToday: Long?, maghribToday: Long?): Long {
    val hour = 3_600_000L
    if (fajrToday == null || maghribToday == null) return hour
    val next = when {
        nowMs < fajrToday -> fajrToday
        nowMs < maghribToday -> maghribToday
        else -> return hour
    }
    return (next - nowMs + 1_000L).coerceIn(1_000L, hour)
}
