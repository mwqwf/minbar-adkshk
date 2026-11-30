package com.ali.ishaqiyin_admin.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun MushafakInboxScreen(onBack: () -> Unit) {
    AdminScaffold(title = "رسائل مصحفك", onBack = onBack) { padding ->
        Text("أُغلقت قناة الدعم في مصحفك.", modifier = Modifier.padding(padding).padding(16.dp))
    }
}
