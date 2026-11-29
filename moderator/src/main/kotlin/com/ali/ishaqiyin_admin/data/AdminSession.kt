package com.ali.ishaqiyin_admin.data

/** تعتمد اللوحة على جلسة التطبيق العام، ولا تحتفظ بنسخة ثانية من الرمز. */
object AdminSession {
    lateinit var readToken: () -> String?
    lateinit var identity: () -> AdminIdentity?
    lateinit var isOwner: () -> Boolean
    lateinit var logout: suspend () -> Unit
    val token: String? get() = readToken()
}
