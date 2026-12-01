package com.ali.ishaqiyin_admin.data

import android.content.Context

/**
 * رسائل مصحفك في لوحة منبر داخل التطبيق العام.
 *
 * التطبيق العام يدخل اللوحة بجلسة منبر (Google / رمز ربط) ولا يهيّئ Firebase،
 * وخادم مصحفك يطلب هويّة Firebase. لذا [hasIdentity] تُرجع false وتُعرض
 * الشاشةُ نفسَ نص تطبيق الإدارة في هذه الحالة — بلا نص «أُغلقت القناة».
 *
 * عندما يدعم خادم مصحفك جلسة منبر، يُستبدل الجلب هنا بنفس عقود الواجهة.
 */
object MushafakSupport {

    data class Ticket(
        val id: String,
        val kind: String,
        val body: String,
        val status: String,
        val updatedAt: Long,
        val context: String,
    ) {
        val kindLabel: String
            get() = when (kind) {
                "bug" -> "عطب"
                "feature" -> "اقتراح"
                "content" -> "مشكلة محتوى"
                else -> "ملاحظة"
            }
    }

    fun hasIdentity(): Boolean = false

    suspend fun tickets(context: Context): List<Ticket>? = null

    suspend fun reply(context: Context, ticketId: String, body: String): Boolean = false
}
