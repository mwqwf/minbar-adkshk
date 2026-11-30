package com.ali.ishaqiyin_admin.data

/** تعتمد اللوحة على جلسة التطبيق العام، ولا تحتفظ بنسخة ثانية من الرمز. */
object AdminSession {
    class WorkAccount(val id: String) : kotlin.coroutines.AbstractCoroutineContextElement(Key) {
        companion object Key : kotlin.coroutines.CoroutineContext.Key<WorkAccount>
    }
    lateinit var accountKey: () -> String
    fun scopedName(name: String) = name + "_" + accountKey()
    lateinit var readToken: () -> String?
    lateinit var identity: () -> AdminIdentity?
    lateinit var isOwner: () -> Boolean
    lateinit var logout: suspend () -> Unit
    val token: String? get() = readToken()
}
