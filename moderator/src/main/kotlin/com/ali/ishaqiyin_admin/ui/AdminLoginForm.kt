package com.ali.ishaqiyin_admin.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * مصدر واحد لواجهة دخول اللوحة — يستخدمها تطبيق الإدارة والتطبيق العام.
 * لا أزرار استضافة هنا: الرجوع يؤكد الإغلاق من جذر اللوحة، وطلب حذف حساب
 * المشرف في إعدادات التطبيق العام لا على شاشة الدخول.
 */
@Composable
fun AdminLoginForm(
    loading: Boolean,
    error: String,
    codeMode: Boolean,
    code: String,
    onGoogleClick: () -> Unit,
    onShowCode: () -> Unit,
    onCodeChange: (String) -> Unit,
    onRedeemClick: () -> Unit,
    googleEnabled: Boolean = !loading,
    redeemEnabled: Boolean = !loading && code.length == 8,
    trailing: @Composable () -> Unit = {},
) {
    androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(
            Icons.Filled.AdminPanelSettings,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(72.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "لوحة إدارة منبر ادكصهك",
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "سجّل الدخول بحساب Google. المالك يدخل مباشرة، " +
                "وأي حساب جديد يحتاج رمز اعتماد من المالك.",
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
            lineHeight = 22.sp,
        )
        Spacer(Modifier.height(28.dp))
        Button(
            onClick = onGoogleClick,
            enabled = googleEnabled,
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            if (loading) Spin(size = 18) else Icon(
                Icons.AutoMirrored.Filled.Login,
                contentDescription = null,
            )
            Spacer(Modifier.size(8.dp))
            Text(if (loading) "جارٍ الدخول..." else "تسجيل الدخول بـ Google")
        }
        Spacer(Modifier.height(8.dp))
        if (!codeMode) {
            TextButton(onClick = onShowCode, enabled = !loading) {
                Text("لديّ رمز دخول")
            }
        } else {
            OutlinedTextField(
                value = code,
                onValueChange = { raw ->
                    onCodeChange(raw.uppercase().filter { it.isLetterOrDigit() }.take(8))
                },
                label = { Text("رمز الدخول (٨ خانات)") },
                singleLine = true,
                enabled = !loading,
                textStyle = TextStyle(fontSize = 22.sp, letterSpacing = 4.sp, textAlign = TextAlign.Center),
                colors = adminFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = onRedeemClick,
                enabled = redeemEnabled,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) { Text("دخول بالرمز") }
            Text(
                "رمز دعوة من المالك أو رمز ربط من جهازك الآخر.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (error.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Text(error, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
        }
        trailing()
    }
}
