package com.ali.menbaradkshk.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.ali.menbaradkshk.ui.adminbridge.openAdminPanel

/**
 * مدخل قديم من تنقّل التطبيق العام. يفتح نشاط اللوحة الحالية
 * (`AdminApp`) ثم يعود عن هذا المسار حتى لا تُعرض اللوحة القديمة
 * ولا شريط التطبيق العام الذي كان يُخرج المستخدم فوراً إلى الرئيسية.
 */
@Composable
internal fun MinbarAdminRoute(onBack: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        context.openAdminPanel()
        onBack()
    }
}
