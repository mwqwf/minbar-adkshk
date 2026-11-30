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

internal fun enableModeratorSharing(context: android.content.Context, enabled: Boolean) {
    val state = if (enabled) android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        else android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED
    // Both moderator share targets stay hidden from listeners until a verified moderator session exists.
    listOf(
        com.ali.ishaqiyin_admin.ModeratorShareActivity::class.java,
        com.ali.menbaradkshk.ui.adminbridge.share.ModeratorAudioShareActivity::class.java,
    ).forEach { target ->
        val component = android.content.ComponentName(context, target)
        if (context.packageManager.getComponentEnabledSetting(component) != state) {
            context.packageManager.setComponentEnabledSetting(component, state, android.content.pm.PackageManager.DONT_KILL_APP)
        }
    }
}

internal fun installModeratorWorkspace(application: Application) {
    val settings = application.getSharedPreferences("moderator_workspace", 0)
    val vault = AdminTokenVault(application)
    fun fingerprint(token: String) = MessageDigest.getInstance("SHA-256")
        .digest(token.toByteArray()).joinToString("") { "%02x".format(it) }

    AdminSession.accountKey = { settings.getString("account", "").orEmpty() }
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
        val screens = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
        AdminEntryScreen(onBack = activity::finish, allowInteractiveSignIn = !activity.sharedLaunch) { session, signOut ->
            key(session) {
                var ready by remember { mutableStateOf(false) }
                LaunchedEffect(session) {
                    val previous = AdminSession.accountKey()
                    if (previous.isNotEmpty() && previous != session.accountKey) {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            androidx.work.WorkManager.getInstance(application)
                                .cancelUniqueWork(com.ali.ishaqiyin_admin.data.LessonUploadWorker.WORK_NAME).result.get()
                        }
                    }
                    settings.edit().putString("account", session.accountKey).putString("binding", session.tokenFingerprint())
                        .putString("email", session.email)
                        .putBoolean("owner", session.role == AdminRole.Owner).apply()
                    ModeratorRuntime.start(application)
                    enableModeratorSharing(activity, true)
                    ready = true
                    activity.acceptVerifiedLaunch()
                    if (!activity.sharedLaunch && !settings.getBoolean("askedNotifications", false)) {
                        settings.edit().putBoolean("askedNotifications", true).apply()
                        activity.requestNotificationPermission()
                    }
                    com.ali.ishaqiyin_admin.data.AdminNotificationService.registerCurrentDevice(session.role == AdminRole.Owner)
                }
                DisposableEffect(session) {
                    AdminSession.logout = {
                        settings.edit().remove("email").remove("binding").remove("owner").apply()
                        signOut()
                    }
                    onDispose { AdminSession.logout = {} }
                }
                if (ready) screens.SaveableStateProvider(session.accountKey + session.role.name) { AdminApp(session.role == AdminRole.Owner) }
            }
        }
    }
}
