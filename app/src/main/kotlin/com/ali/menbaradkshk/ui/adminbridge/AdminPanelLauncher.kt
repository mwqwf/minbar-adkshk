package com.ali.menbaradkshk.ui.adminbridge

import android.content.Context
import android.content.Intent
import com.ali.ishaqiyin_admin.MainActivity

/** Opens the current admin panel as its own activity, never the legacy in-app workspace. */
internal object AdminPanelLauncher {
    fun intent(context: Context): Intent =
        Intent(context, MainActivity::class.java)
}

internal fun Context.openAdminPanel() {
    startActivity(AdminPanelLauncher.intent(this))
}
