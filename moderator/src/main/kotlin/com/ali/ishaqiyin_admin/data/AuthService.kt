package com.ali.ishaqiyin_admin.data

import android.content.Context

data class AdminIdentity(
    val email: String,
    val displayName: String,
    val photoUrl: String,
) {
    /** معرّف مستقرّ للمقارنات المحلية (البريد نفسه). */
    val uid: String get() = email
}

object AuthService {
    val currentUser: AdminIdentity? get() = AdminSession.identity()
    val isLoggedIn: Boolean get() = currentUser != null
    fun isOwnerEmail(email: String?): Boolean =
        email != null && email == currentUser?.email && AdminSession.isOwner()
    suspend fun signOut(context: Context) {
        AdminSession.logout()
    }
}
