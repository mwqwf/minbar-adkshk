package com.ali.menbaradkshk.ui.adminbridge

import android.app.Application
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.ali.ishaqiyin_admin.ModeratorHost
import com.ali.ishaqiyin_admin.ModeratorRuntime
import com.ali.ishaqiyin_admin.data.AdminIdentity
import com.ali.ishaqiyin_admin.data.AdminSession
import com.ali.ishaqiyin_admin.ui.AdminApp
import java.security.MessageDigest

internal fun installModeratorWorkspace(application: Application) {
    val settings = application.getSharedPreferences("moderator_workspace", 0)
    val vault = AdminTokenVault(application)
    fun fingerprint(token: String) = MessageDigest.getInstance("SHA-256")
        .digest(token.toByteArray()).joinToString("") { "%02x".format(it) }

    AdminSession.readToken = {
        runCatching { vault.read() }.getOrNull()?.takeIf { fingerprint(it) == settings.getString("binding", null) }
    }
    AdminSession.identity = {
        settings.getString("email", null)?.let { AdminIdentity(it, "", "") }
    }
    AdminSession.isOwner = { settings.getBoolean("owner", false) }
    AdminSession.logout = {}
    if (settings.contains("binding")) ModeratorRuntime.start(application)
    ModeratorHost.gate = { activity ->
        AdminEntryScreen(onBack = activity::finish) { session, signOut ->
            key(session) {
                var ready by remember { mutableStateOf(false) }
                LaunchedEffect(session) {
                    settings.edit().putString("binding", session.tokenFingerprint())
                        .putString("email", session.email)
                        .putBoolean("owner", session.role == AdminRole.Owner).apply()
                    ModeratorRuntime.start(application)
                    ready = true
                }
                DisposableEffect(session) {
                    AdminSession.logout = {
                        settings.edit().clear().apply()
                        signOut()
                    }
                    onDispose { AdminSession.logout = {} }
                }
                if (ready) AdminApp(session.role == AdminRole.Owner)
            }
        }
    }
}
