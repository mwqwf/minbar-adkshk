package com.ali.menbaradkshk.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.InterruptedIOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * ☁️ عميل واجهة منبر (`minbar-api` على Cloudflare Workers + D1) — بديل قراءات
 * Firestore ودوال Functions كلّها (قرار المالك 2026-09-10 بعد عطل الفوترة).
 *
 * **قاعدتان:**
 * - **قاعدتان للنطاق لا واحدة**: الأولى `minbar-api` على Cloudflare، والثانية
 *   مرآة قراءة عبر نطاق الموقع (Vercel) تُعيد الاستجابة نفسها حرفياً. بعض
 *   الشبكات الجزائرية تحجب عناوين Cloudflare (حادثة 2026-08-30)، فمن وصله
 *   الموقع وصلته المكتبة. النطاق الناجح يُذكر لبقيّة الجلسة.
 * - **لا كاش خفيّ**: كل نداء يسأل الخادم فعلاً؛ ما كان يفعله Firestore SDK
 *   من إعادة الكاش عند سقوط الخادم جعل جهازاً يظنّ «لا جديد» أياماً.
 */
object MinbarApi {
    private val BASES = listOf(
        "https://minbar-api.mushafak.workers.dev",
        "https://minbar-adkassahk.vercel.app",
    )
    private const val UA = "MinbarAdkassahk/${com.ali.menbaradkshk.BuildConfig.VERSION_NAME}"
    private const val CONNECT_TIMEOUT_MS = 12_000
    private const val READ_TIMEOUT_MS = 30_000
    /// المسبار والنبض جسم صغير؛ مهلة أقصر حتى يُلغى عامل WorkManager بسرعة.
    private const val PROBE_CONNECT_TIMEOUT_MS = 8_000
    private const val PROBE_READ_TIMEOUT_MS = 10_000

    private val openConnections = ConcurrentHashMap<Thread, HttpURLConnection>()

    private const val SEALED_AUDIO_PREFIX = "https://minbar-api.mushafak.workers.dev/v1/sealed-lesson-audio/"
    private val SEALED_AUDIO_FILE = Regex("[a-f0-9]{64}\\.ogg")

    /**
     * Sealed audio is only published on its canonical Worker read route and has no legacy mirror.
     * The route shape is intentional: old feeds do not have to add a catalog flag, and a stale or
     * absent cache key must never turn a canonical sealed URL into legacy fallback eligibility.
     */
    internal fun legacyAudioFallbackUrl(primaryUrl: String, sha256: String): String? {
        val sealed = primaryUrl.startsWith(SEALED_AUDIO_PREFIX) &&
            SEALED_AUDIO_FILE.matches(primaryUrl.substring(SEALED_AUDIO_PREFIX.length))
        if (sha256.isBlank() || sealed || isMirrorUrl(primaryUrl)) return null
        return "https://minbar-adkassahk.vercel.app/audio/$sha256.ogg"
    }

    /** الرابط الأصلي للصوت على R2 من البصمة (للتراجع عن المرآة أيضاً). */
    fun audioPrimaryUrl(sha256: String): String = "https://media.menbar.app/serving/$sha256.ogg"

    fun isMirrorUrl(url: String): Boolean = url.contains("vercel.app/audio/")

    @Volatile private var preferred = 0

    class ApiException(val code: Int, message: String, internal val serverCode: String? = null) :
        IOException(message)

    private fun apiClientError(status: Int, body: String): ApiException {
        val machineCode = if (status == 410) runCatching {
            JSONObject(body).opt("code") as? String
        }.getOrNull() else null
        return ApiException(status, serverError(body), machineCode)
    }

    private fun open(
        base: String,
        path: String,
        method: String,
        body: String?,
        headers: Map<String, String> = emptyMap(),
        connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = READ_TIMEOUT_MS,
    ): HttpURLConnection {
        val connection = (URL(base + path).openConnection() as HttpURLConnection).apply {
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            instanceFollowRedirects = headers.isEmpty() && method != "DELETE"
            requestMethod = method
            setRequestProperty("User-Agent", UA)
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Accept-Encoding", "gzip")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        bindConnection(connection)
        abortIfInterrupted(connection)
        if (body != null) connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        return connection
    }

    private fun bindConnection(connection: HttpURLConnection) {
        openConnections[Thread.currentThread()] = connection
    }

    private fun unbindConnection(connection: HttpURLConnection?) {
        if (connection != null) openConnections.remove(Thread.currentThread(), connection)
    }

    private fun abortIfInterrupted(connection: HttpURLConnection) {
        if (!Thread.currentThread().isInterrupted) return
        connection.disconnect()
        throw InterruptedIOException("أُلغي طلب الشبكة")
    }

    /**
     * يقطع اتصال HTTP الجاري عند إلغاء الكوروتين، حتى لا يبقى عامل WorkManager
     * أو المزامنة معلّقين على مهلة الثلاثين ثانية بعد `onStop`.
     *
     * يُنفَّذ الجسم في خيط خاص حتى يمكن قطعه بـ`disconnect`/`interrupt` فور
     * بدء الإلغاء (لا بعد انتهاء الجسم الحاجب).
     */
    suspend fun <T> cancellable(block: () -> T): T =
        suspendCancellableCoroutine { cont ->
            val worker = Thread({
                try {
                    val value = block()
                    if (cont.isActive) cont.resume(value)
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                    if (cont.isActive) cont.cancel()
                } catch (e: InterruptedIOException) {
                    if (cont.isActive) cont.cancel()
                } catch (e: Throwable) {
                    if (cont.isActive) cont.resumeWithException(e)
                }
            }, "minbar-api")
            cont.invokeOnCancellation {
                openConnections[worker]?.disconnect()
                worker.interrupt()
            }
            worker.start()
        }

    private fun readBody(connection: HttpURLConnection): String {
        val stream = (if (connection.responseCode >= 400) connection.errorStream else connection.inputStream)
            ?: return ""
        val raw = if (connection.contentEncoding == "gzip") GZIPInputStream(stream) else stream
        return raw.use { it.readBytes().toString(Charsets.UTF_8) }
    }

    /**
     * ينفّذ الطلب على النطاق المفضَّل ثم البديل. الأخطاء ذات المعنى (404، 4xx)
     * لا تُعاد على النطاق الآخر — الخادم أجاب فعلاً؛ الانقطاع وحده يُبدِّل النطاق.
     */
    private fun request(
        path: String,
        method: String = "GET",
        body: String? = null,
        headers: Map<String, String> = emptyMap(),
        connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = READ_TIMEOUT_MS,
    ): String {
        var last: IOException? = null
        val order = baseOrder(method, headers)
        for (index in order) {
            val base = BASES[index]
            var connection: HttpURLConnection? = null
            try {
                connection = open(base, path, method, body, headers, connectTimeoutMs, readTimeoutMs)
                abortIfInterrupted(connection)
                val code = connection.responseCode
                val text = readBody(connection)
                if (code in 200..299 && (method != "DELETE" || code == 200)) {
                    preferred = index
                    return text
                }
                if (code in 400..499) throw apiClientError(code, text)
                last = ApiException(code, "HTTP $code من $base")
            } catch (e: ApiException) {
                throw e
            } catch (e: IOException) {
                last = e
            } finally {
                unbindConnection(connection)
                connection?.disconnect()
            }
        }
        throw last ?: IOException("تعذّر الاتصال بخادم منبر")
    }

    /**
     * ترتيب النطاقين لطلبٍ بعينه.
     *
     * ⚠️ المرآة (`menbar-site/api/proxy.js`) **قراءةٌ عامّة فقط**: تردّ 405 على كل
     * ما ليس GET، ولا تمرّر ترويسة `X-Device-Id` فيردّ الخادم 400 على مسارات
     * المستخدم. ورفضُ 4xx لا يُعاد على النطاق الآخر، فكانت انقطاعةٌ واحدة
     * للنطاق الأول (تجعل المرآة مفضَّلة لبقيّة الجلسة) تُفشل كل كتابة —
     * الإرسال والمراسلة والمساهمات — وتُفرغ «مساهماتي» حتى يُعاد تشغيل التطبيق.
     * فالكتابة وطلبات الهويّة تذهب إلى `minbar-api` وحده.
     */
    private fun baseOrder(method: String, headers: Map<String, String>): List<Int> = when {
        method != "GET" || headers.isNotEmpty() -> listOf(0)
        preferred == 0 -> listOf(0, 1)
        else -> listOf(1, 0)
    }

    /** نصّ الرفض كما كتبه الخادم (`{"error": "…"}`) لا جسم JSON خاماً يُعرض للمستخدم. */
    private fun serverError(text: String): String =
        runCatching { JSONObject(text).optString("error") }.getOrNull()
            ?.takeIf(String::isNotBlank)
            ?: text.take(300)


    /** للاختبار: طلب مسار على أساس واحد، بنفس ربط الإلغاء. */
    internal fun requestAtForTest(base: String, path: String): String {
        var connection: HttpURLConnection? = null
        try {
            connection = open(base, path, "GET", null)
            abortIfInterrupted(connection)
            val code = connection.responseCode
            val text = readBody(connection)
            if (code in 200..299) return text
            throw ApiException(code, "HTTP $code من $base")
        } finally {
            unbindConnection(connection)
            connection?.disconnect()
        }
    }

    private fun getJson(path: String): JSONObject = JSONObject(request(path))
    private fun postJson(path: String, body: JSONObject): JSONObject =
        JSONObject(request(path, "POST", body.toString()).ifBlank { "{}" })

    // ---------- المحتوى ----------

    /** الكتالوج كاملاً (نفس عقد `/api/catalog`). */
    fun catalog(): JSONObject = getJson("/v1/catalog")

    /** علامات الخادم: الأعداد الثلاثة وأحدث طابع في كل مجموعة + أرضية الدلتا. */
    fun probe(): JSONObject = JSONObject(
        request("/v1/probe", connectTimeoutMs = PROBE_CONNECT_TIMEOUT_MS, readTimeoutMs = PROBE_READ_TIMEOUT_MS),
    )

    /** 💓 نبض الخادم: آخر تغيير في المحتوى والإشعارات والتنبيهات (بالمللي ثانية). */
    data class Pulse(val contentMs: Long, val notifMs: Long, val alertsMs: Long)

    /// ملف النبض على CDN — يكتبه الخادم عند كل تغيير؛ ≤ 1 ك.ب ومكاش دقيقة،
    /// ولا يمرّ بالـWorker فلا يكلّف شيئاً. (امتداد `.js` عمداً: CDN يكاشه
    /// افتراضياً؛ والمحتوى JSON صرف: contentMs · lessonsCount · notifMs · alertsMs · at.)
    private const val PULSE_URL = "https://media.menbar.app/pulse.js"

    /**
     * يقرأ النبض من CDN، وعند الحجب أو الفشل يسقط إلى `GET /v1/pulse` على
     * قاعدتَي `MinbarApi` (المحتوى نفسه). `null` = تعذّر المصدران معاً.
     */
    fun pulse(): Pulse? {
        runCatching {
            val connection = (URL(PULSE_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = PROBE_CONNECT_TIMEOUT_MS
                readTimeout = PROBE_READ_TIMEOUT_MS
                setRequestProperty("User-Agent", UA)
                setRequestProperty("Accept", "application/json")
            }
            bindConnection(connection)
            try {
                abortIfInterrupted(connection)
                if (connection.responseCode in 200..299) {
                    val json = JSONObject(readBody(connection))
                    return Pulse(json.optLong("contentMs"), json.optLong("notifMs"), json.optLong("alertsMs"))
                }
            } finally {
                unbindConnection(connection)
                connection.disconnect()
            }
        }
        return runCatching {
            val json = getJson("/v1/pulse")
            Pulse(json.optLong("contentMs"), json.optLong("notifMs"), json.optLong("alertsMs"))
        }.getOrNull()
    }

    /** ما تغيّر منذ العلامات المحفوظة (وسجلّ الحذف منذ علامته). */
    fun delta(
        lessonsSince: Long,
        categoriesSince: Long,
        subcategoriesSince: Long,
        deletedSince: Long,
    ): JSONObject = getJson(
        "/v1/delta?since=$lessonsSince&categoriesSince=$categoriesSince" +
            "&subcategoriesSince=$subcategoriesSince&deletedSince=$deletedSince",
    )

    /** النص المشروح للدرس؛ `null` إن لم يكن له نصّ. */
    fun transcript(lessonId: String): JSONObject? = try {
        getJson("/v1/transcripts/${encode(lessonId)}")
    } catch (e: ApiException) {
        if (e.code == 404) null else throw e
    }

    /** بحث في النصوص المشروحة: `[{lessonId}]` للدروس التي يرد فيها النصّ. */
    fun searchTranscripts(query: String, limit: Int = 25): JSONArray =
        getJson("/v1/transcripts/search?q=${encode(query)}&limit=$limit").optJSONArray("items") ?: JSONArray()

    /** إعداد بعينه (مثل `android` لتذكير التحديث)؛ `null` إن لم يُضبط. */
    fun config(key: String): JSONObject? = try {
        getJson("/v1/config/$key")
    } catch (e: ApiException) {
        if (e.code == 404) null else throw e
    }

    /** خلاصة الإشعارات العامة منذ لحظة. */
    fun notifications(sinceMs: Long, limit: Int = 30): JSONArray =
        getJson("/v1/notifications?since=$sinceMs&limit=$limit").optJSONArray("items") ?: JSONArray()

    // ---------- الكتابة ----------

    fun incrementView(lessonId: String) {
        request("/v1/lessons/${encode(lessonId)}/view", "POST", "{}")
    }

    fun feedback(lessonId: String, kind: String, text: String, contact: String = "") {
        postJson(
            "/v1/feedback",
            JSONObject().put("lessonId", lessonId).put("kind", kind).put("text", text).put("contact", contact),
        )
    }

    /**
     * تسجيل الجهاز (رمز FCM + الإصدار + المواضيع). يعوّض `reportAppVersion`:
     * الخادم نفسه يطبّق حرّاس الإعلان (حزمة المتجر · مثبَّت من Play · مهلة ساعة).
     */
    fun registerDevice(context: Context, token: String, summary: String): JSONObject {
        val app = context.applicationContext
        val installer = runCatching {
            val pm = app.packageManager
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                pm.getInstallSourceInfo(app.packageName).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                pm.getInstallerPackageName(app.packageName)
            }
        }.getOrNull().orEmpty()
        val store = LocalStore.get(app)
        val topics = JSONArray()
        if (store.notificationsEnabled()) {
            topics.put("content")
            store.followedSubcategories().forEach { topics.put("sec_$it") }
        }
        return postJson(
            "/v1/devices",
            JSONObject()
                .put("token", token)
                .put("platform", "android")
                .put("packageName", app.packageName)
                .put("versionCode", com.ali.menbaradkshk.BuildConfig.VERSION_CODE)
                .put("versionName", com.ali.menbaradkshk.BuildConfig.VERSION_NAME)
                .put("installer", installer)
                .put("summary", summary)
                .put("topics", topics),
        )
    }

    private fun encode(value: String): String = java.net.URLEncoder.encode(value, "UTF-8")

    // ---------- مجتمع المستمعين: بمعرّف الجهاز (X-Device-Id) ----------

    /** معرّف التثبيت المستقرّ — نفس ما يسجّله [AppConfigRepository.installId]. */
    fun deviceId(context: Context): String = AppConfigRepository.get(context).installId()

    /** رابط الوسائط العام للمواد المنشورة فقط. */
    fun mediaUrl(key: String): String = "${BASES[0]}/media/$key"

    private fun requestUser(context: Context, path: String, method: String, body: String?): String =
        request(path, method, body, AppConfigRepository.get(context).privateMediaHeaders())

    fun getUser(context: Context, path: String): JSONObject = JSONObject(requestUser(context, path, "GET", null))
    fun postUser(context: Context, path: String, body: JSONObject): JSONObject =
        JSONObject(requestUser(context, path, "POST", body.toString()).ifBlank { "{}" })
    fun putUser(context: Context, path: String, body: JSONObject): JSONObject =
        JSONObject(requestUser(context, path, "PUT", body.toString()).ifBlank { "{}" })
    fun deleteUser(context: Context, path: String): Boolean {
        val receipt = JSONObject(requestUser(context, path, "DELETE", null).ifBlank { "{}" })
        // Unlike optBoolean(), opt() does not coerce a JSON string to a Boolean.
        return requireSupportDeletionReceipt(receipt.opt("ok"), receipt.opt("attachmentCleanupPending"))
    }

    /**
     * رفع مرفق المستخدم (`PUT /v1/private-upload/{kind}/{name}`) ببثّ ثابت الطول وتبليغ
     * النسبة. يعيد `{key, sha256, sizeBytes}`. إلى `minbar-api` وحده: المرآة
     * لا تقبل غير GET (انظر [baseOrder]).
     */
    fun uploadUser(
        context: Context,
        kind: String,
        name: String,
        uri: android.net.Uri,
        contentType: String,
        onProgress: (Int) -> Unit = {},
    ): JSONObject {
        val resolver = context.contentResolver
        val total = resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        require(total > 0L) { "تعذّر قراءة الملف." }
        require(kind in setOf("support", "submissions", "transcripts"))
        val path = "/v1/private-upload/$kind/" + encode(name)
        var last: IOException? = null
        // المرآة لا تقبل PUT (انظر [baseOrder]) — الرفع إلى `minbar-api` وحده.
        for (index in listOf(0)) {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(BASES[index] + path).openConnection() as HttpURLConnection).apply {
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = 120_000
                    requestMethod = "PUT"
                    doOutput = true
                    setFixedLengthStreamingMode(total)
                    setRequestProperty("User-Agent", UA)
                    setRequestProperty("Content-Type", contentType)
                    instanceFollowRedirects = false
                    AppConfigRepository.get(context).privateMediaHeaders().forEach { (name, value) ->
                        setRequestProperty(name, value)
                    }
                }
                connection.outputStream.use { output ->
                    (resolver.openInputStream(uri) ?: throw IOException("تعذّر فتح المرفق")).use { input ->
                        val buffer = ByteArray(64 * 1024)
                        var sent = 0L
                        var lastPercent = -1
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            sent += count
                            val percent = ((sent * 100L) / total).toInt()
                            if (percent != lastPercent) {
                                lastPercent = percent
                                onProgress(percent)
                            }
                        }
                    }
                }
                val code = connection.responseCode
                val text = readBody(connection)
                if (code in 200..299) {
                    return JSONObject(text)
                }
                if (code in 400..499) throw apiClientError(code, text)
                last = ApiException(code, "HTTP $code")
            } catch (e: ApiException) {
                throw e
            } catch (e: IOException) {
                last = e
            } finally {
                connection?.disconnect()
            }
        }
        throw last ?: IOException("تعذّر رفع الملف")
    }
}
