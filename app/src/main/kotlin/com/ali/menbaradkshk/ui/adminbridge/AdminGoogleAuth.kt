package com.ali.menbaradkshk.ui.adminbridge

import java.io.IOException
import kotlinx.coroutines.CancellationException
import org.json.JSONException

internal const val ADMIN_SIGNIN_CONNECT_TIMEOUT_MS = 15_000
internal const val ADMIN_SIGNIN_READ_TIMEOUT_MS = 20_000
internal const val ADMIN_SIGNIN_ATTEMPTS = 3

internal val ADMIN_GOOGLE_WEB_CLIENT_ID_PATTERN =
    Regex("[0-9]+-[A-Za-z0-9_-]+\\.apps\\.googleusercontent\\.com")

/** فارغ أو غير صالح ⇒ الزر يُعطل أو يصمت كما في 2.9.0. بناء الإصدار يجب ألا يصل إلى هنا. */
internal fun isAdminGoogleWebClientIdConfigured(id: String): Boolean =
    id.isNotBlank() && ADMIN_GOOGLE_WEB_CLIENT_ID_PATTERN.matches(id.trim())


internal fun adminSignInBackoffMs(attempt: Int): Long =
    400L * (1L shl attempt.coerceIn(0, 4))

internal fun shouldRetryAdminSignIn(error: Throwable): Boolean =
    when (error) {
        is CancellationException -> false
        is AdminBridgeFailure -> error.statusCode == 429 || error.statusCode in 500..599
        is IOException, is JSONException -> true
        else -> false
    }

internal fun messageForAdminSignInHttpFailure(statusCode: Int): String = when (statusCode) {
    400, 401, 403 -> "الرمز غير صالح أو انتهت صلاحيته."
    429 -> "محاولات كثيرة. انتظر قليلًا ثم أعد المحاولة."
    else -> messageForAdminGoogleResult(AdminGoogleResult.Retry)!!
}


private fun jsonStringField(body: String, key: String): String? {
    val match = Regex("\"" + Regex.escape(key) + "\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").find(body)
        ?: return null
    return match.groupValues[1]
        .replace("\\\"", "\"")
        .replace("\\\\", "\\")
        .trim()
        .takeIf { it.isNotEmpty() }
}

internal fun parseAdminBridgeFailure(statusCode: Int, body: String?): AdminBridgeFailure {
    val raw = body?.trim()?.takeIf { it.startsWith("{") }
    return AdminBridgeFailure(
        statusCode = statusCode,
        errorCode = raw?.let { jsonStringField(it, "code") },
        serverMessage = raw?.let { jsonStringField(it, "error") },
    )
}

internal fun emailFromIdentityToken(token: String): String? {
    val parts = token.split('.')
    if (parts.size != 3 || parts[1].isEmpty()) return null
    return runCatching {
        val payload = String(decodeBase64Url(parts[1]), Charsets.UTF_8)
        val email = jsonStringField(payload, "email")?.lowercase()
        email.takeIf { it != null && '@' in it && it.length in 3..254 && ' ' !in it }
    }.getOrNull()
}

internal fun classifyAdminExchangeFailure(
    statusCode: Int,
    errorCode: String?,
    identityToken: String,
): AdminGoogleResult = when {
    errorCode == "blocked" -> AdminGoogleResult.Blocked
    errorCode == "not_authorized" || statusCode == 403 -> AdminGoogleResult.NeedsApproval(identityToken)
    errorCode == "invalid_identity" || statusCode == 401 -> AdminGoogleResult.TokenRejected
    else -> AdminGoogleResult.Retry
}

internal fun classifyGoogleCredentialFailure(
    className: String,
    type: String = "",
    hint: String = "",
): AdminGoogleResult {
    val name = className.substringAfterLast('.')
    val t = type.lowercase()
    val h = hint.lowercase()
    if (name == "GetCredentialCancellationException" || t.endsWith("type_user_canceled")) {
        return AdminGoogleResult.Cancelled
    }
    if (name == "NoCredentialException" || t.endsWith("type_no_credential")) {
        return AdminGoogleResult.NoAccount
    }
    if (name == "GetCredentialInterruptedException" || t.endsWith("type_interrupted") ||
        "network" in h || "timeout" in h || "unable to resolve host" in h
    ) {
        return AdminGoogleResult.Retry
    }
    val setupHint = "console is not set up" in h ||
        "developer console" in h ||
        "not set up correctly" in h ||
        "package name" in h ||
        "sha-1" in h ||
        "sha1" in h ||
        "caller not" in h ||
        h.contains(" 10:") ||
        h.contains(":10:") ||
        h.startsWith("10:") ||
        h.contains(" 16:") ||
        h.contains(":16:") ||
        h.startsWith("16:")
    val misconfigured = name == "GetCredentialProviderConfigurationException" ||
        name == "GetCredentialUnsupportedException" ||
        setupHint
    return if (misconfigured) AdminGoogleResult.Misconfigured else AdminGoogleResult.Unavailable
}

internal fun messageForAdminGoogleResult(result: AdminGoogleResult): String? = when (result) {
    is AdminGoogleResult.Issued -> null
    AdminGoogleResult.Cancelled -> "أُلغي اختيار الحساب. لم يُرفض الحساب؛ يمكنك إعادة المحاولة متى شئت."
    AdminGoogleResult.NoAccount -> "لم يُعثر على حساب Google على هذا الجهاز."
    is AdminGoogleResult.NeedsApproval -> {
        val email = emailFromIdentityToken(result.identity)
        if (email != null) {
            "الحساب $email غير معتمد للإشراف. يمكنك طلب الاعتماد أو إدخال رمز المالك."
        } else {
            "هذا الحساب غير معتمد للإشراف. يمكنك طلب الاعتماد أو إدخال رمز المالك."
        }
    }
    AdminGoogleResult.Unavailable -> "تعذّر استخدام Google في هذه النسخة أو على هذا الجهاز."
    AdminGoogleResult.Retry -> "تعذّر الاتصال بخادم منبر بسبب الشبكة أو بطئها. هذا ليس رفضاً للحساب. تحقق من الاتصال ثم أعد المحاولة."
    AdminGoogleResult.TokenRejected ->
        "رفض الخادم رمز Google. غالباً إعداد عميل OAuth أو بصمة التوقيع غير صحيحة."
    AdminGoogleResult.Blocked -> "هذا الحساب موقوف. راجع المالك."
    AdminGoogleResult.Misconfigured ->
        "تعذّر إعداد تسجيل Google في هذه النسخة. سجّل حزمة com.ali.menbaradkshk وبصمة SHA-1 لتوقيع Play في مشروع Google Cloud رقم 502388954405 ثم أعد المحاولة."
}

/**
 * فكّ Base64 (نسخة URL) يدوياً: `java.util.Base64` من API 26 وحدّنا الأدنى 24
 * فكان يرمي `NoClassDefFoundError` (خطأ لا يمسكه `runCatching`) على أندرويد 7،
 * و`android.util.Base64` لا يعمل في اختبارات JVM المجرّدة.
 */
internal fun decodeBase64Url(input: String): ByteArray {
    val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
    val out = java.io.ByteArrayOutputStream(input.length * 3 / 4)
    var buffer = 0
    var bits = 0
    for (c in input.trimEnd('=')) {
        val v = alphabet.indexOf(c)
        require(v >= 0) { "حرف Base64 غير صالح" }
        buffer = (buffer shl 6) or v
        bits += 6
        if (bits >= 8) {
            bits -= 8
            out.write((buffer shr bits) and 0xFF)
            buffer = buffer and ((1 shl bits) - 1)
        }
    }
    return out.toByteArray()
}
