package com.ali.ishaqiyin_admin.core

import com.ali.ishaqiyin_admin.data.AdminSession
import java.io.IOException
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient

internal object AdminPrivateMedia {
    private val origin = MinbarAdminApi.BASE.toHttpUrl()
    private const val RAW_PATH = "/admin/media/raw"
    private val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build()

    fun privateKey(value: String): Boolean {
        val prefix = value.startsWith("support/") || value.startsWith("user/") ||
            value.startsWith("originals/") || value.startsWith("images/lesson_transcripts/")
        return prefix && value.none { it == '\\' || it.isISOControl() } &&
            value.split('/').all { it.isNotEmpty() && it != "." && it != ".." }
    }

    /** ترسل النسخ القديمة المفتاح أو رابط /media، والجديدة قد ترسل رابط القراءة المصادقة. */
    fun url(value: String): String? {
        val key = if (privateKey(value)) value else {
            val parsed = value.toHttpUrlOrNull() ?: return null
            if (!sameOrigin(parsed) || parsed.fragment != null) return null
            when {
                parsed.encodedPath == RAW_PATH && parsed.querySize == 1 -> parsed.queryParameter("key")
                parsed.pathSegments.firstOrNull() == "media" && parsed.query == null ->
                    parsed.pathSegments.drop(1).joinToString("/")
                else -> null
            } ?: return null
        }
        if (!privateKey(key)) return null
        return origin.newBuilder().encodedPath(RAW_PATH).addQueryParameter("key", key).build().toString()
    }

    fun uploadPath(key: String): String {
        val kind = key.substringBefore('/')
        val name = key.substringAfter('/', "")
        val route = when {
            privateKey(key) && kind in setOf("originals", "support", "images") -> "private-upload"
            kind == "serving" && name.matches(Regex("[0-9a-f]{64}\\.ogg")) -> "upload"
            else -> throw IllegalArgumentException("مسار رفع المرفق غير صالح.")
        }
        return origin.newBuilder().addPathSegments("admin/$route/$kind").addPathSegment(name).build().encodedPath
    }

    private fun sameOrigin(url: HttpUrl) =
        url.scheme == origin.scheme && url.host == origin.host && url.port == origin.port &&
            url.username.isEmpty() && url.password.isEmpty()

    fun sessionHeader(address: String, account: String): String {
        if (address != url(address) || account.isBlank() || AdminSession.accountKey() != account) {
            throw IOException("تغيّر حساب الإشراف أو عنوان المرفق.")
        }
        val token = AdminSession.token?.takeIf { it.isNotBlank() } ?: throw IOException("انتهت جلسة الدخول. سجّل الخروج ثم ادخل بحساب Google مجدّداً.")
        return "Bearer $token"
    }

    fun client(account: String): OkHttpClient = http.newBuilder().addInterceptor { chain ->
        val request = chain.request()
        if (request.method != "GET" && request.method != "HEAD") throw IOException("طلب قراءة غير صالح.")
        val auth = sessionHeader(request.url.toString(), account)
        chain.proceed(request.newBuilder().header("Authorization", auth).header("Cache-Control", "no-store").build())
    }.build()
}
