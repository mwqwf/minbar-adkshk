package com.ali.menbaradkshk.ui.adminbridge

import java.util.Base64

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
        val payload = String(Base64.getUrlDecoder().decode(parts[1]), Charsets.UTF_8)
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
    AdminGoogleResult.Cancelled -> "أُلغي تسجيل الدخول."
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
    AdminGoogleResult.Retry -> "تعذّر الاتصال بخادم منبر. تحقق من الشبكة ثم أعد المحاولة."
    AdminGoogleResult.TokenRejected ->
        "رفض الخادم رمز Google. غالباً إعداد عميل OAuth أو بصمة التوقيع غير صحيحة."
    AdminGoogleResult.Blocked -> "هذا الحساب موقوف. راجع المالك."
    AdminGoogleResult.Misconfigured ->
        "تعذّر إعداد تسجيل Google في هذه النسخة. سجّل حزمة com.ali.menbaradkshk وبصمة SHA-1 لتوقيع Play في مشروع Google Cloud رقم 502388954405 ثم أعد المحاولة."
}
