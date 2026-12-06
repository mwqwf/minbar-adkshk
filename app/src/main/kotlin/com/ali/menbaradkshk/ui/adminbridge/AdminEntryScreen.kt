package com.ali.menbaradkshk.ui.adminbridge

import androidx.activity.compose.BackHandler
import com.ali.ishaqiyin_admin.ui.AdminLeaveConfirmDialog
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ali.menbaradkshk.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Never mounts protected content while backgrounded or until the server has verified this session. */
@Composable
internal fun AdminEntryScreen(
    onBack: () -> Unit,
    allowInteractiveSignIn: Boolean = true,
    content: @Composable (VerifiedAdminSession, onSignOut: () -> Unit) -> Unit,
) {
    val activity = LocalActivity.current
    val googleWebClientId = BuildConfig.ADMIN_GOOGLE_WEB_CLIENT_ID
    val ctx = LocalContext.current.applicationContext
    val vault = remember(ctx) { AdminTokenVault(ctx) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    var resumed by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    var generation by remember { mutableIntStateOf(0) }
    var verified by remember { mutableStateOf<VerifiedAdminSession?>(null) }
    var unlockedToken by remember { mutableStateOf<String?>(null) }
    var pendingToken by remember { mutableStateOf<String?>(null) }
    var logoutFailed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var blocked by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var retryable by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var identity by remember { mutableStateOf<String?>(null) }
    var code by remember { mutableStateOf("") }
    var codeMode by remember { mutableStateOf(false) }

    fun closeLease() {
        verified?.close()
        verified = null
    }

    fun startCheck() {
        // الجلسة المتحقَّق منها سابقاً تبقى معروضة أثناء إعادة التحقق؛ الدوّار قبل أوّل نجاح فقط.
        loading = verified == null && !logoutFailed && pendingToken == null
        retryable = false
        generation++
    }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    resumed = true
                    startCheck()
                }
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    // لا يُغلق شيء هنا: المحتوى يبقى ظاهراً، ولا تُمسح الجلسة إلا بتسجيل الخروج.
                    resumed = false
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            closeLease()
        }
    }

    LaunchedEffect(resumed, generation, busy) {
        if (!resumed || busy || logoutFailed || pendingToken != null) return@LaunchedEffect
        val checking = generation
        loading = verified == null
        retryable = false
        try {
            val token = unlockedToken ?: withContext(Dispatchers.IO) { vault.read() }
            if (generation != checking || !resumed) return@LaunchedEffect
            if (token == null) return@LaunchedEffect
            unlockedToken = token
            val grant = try {
                AdminBridgeApi.verify(token)
            } catch (e: AdminBridgeFailure) {
                if (e.statusCode != 401 && e.statusCode != 403) throw e
                null
            }
            if (generation != checking || !resumed) return@LaunchedEffect
            if (grant == null) {
                // 401/403 أثناء إعادة التحقق لا يُسقط من كان داخل اللوحة؛ غيره يرى الحجب.
                if (verified == null) {
                    blocked = true
                    message = "لا تحمل هذه الجلسة صلاحية إشراف سارية."
                }
            } else {
                blocked = false
                message = null
                val current = verified
                // الجلسة المطابقة تبقى كما هي حتى لا يُعاد تركيب المحتوى.
                if (current == null || !current.matches(grant, token)) {
                    verified = grant.openVerifiedSession(token) {
                        scope.launch {
                            if (generation == checking && resumed) startCheck()
                        }
                    }
                    current?.close()
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            // فشل الشبكة العابر لا يُسقط جلسةً سبق التحقق منها ولا يُظهر خطأً فوقها.
            if (generation == checking && resumed && verified == null) {
                retryable = true
                message = "تعذّر التحقق من الجلسة الآن. أعد المحاولة."
            }
        } finally {
            if (generation == checking) loading = false
        }
    }

    fun signOut() {
        val old = unlockedToken ?: pendingToken
        closeLease()
        loading = false
        busy = true
        blocked = false
        retryable = false
        message = null
        generation++
        scope.launch {
            try {
                withContext(NonCancellable + Dispatchers.IO) { vault.clear() }
                enableModeratorSharing(ctx, false)
                ctx.getSharedPreferences("moderator_workspace", 0).edit()
                    .remove("binding").remove("email").remove("owner").apply()
                logoutFailed = false
                pendingToken = null
                unlockedToken = null
                if (old != null) scope.launch { runCatching { AdminBridgeApi.revoke(old) } }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                logoutFailed = true
                blocked = true
                message = "تعذّر مسح الجلسة من الجهاز. أعد محاولة تسجيل الخروج."
            } finally {
                busy = false
            }
        }
    }

    suspend fun persistToken(token: String) {
        pendingToken = token
        withContext(NonCancellable + Dispatchers.IO) { vault.write(token) }
        pendingToken = null
        unlockedToken = token
        startCheck()
    }

    val active = verified
    val showingLogin = active == null && allowInteractiveSignIn
    var confirmLeave by remember { mutableStateOf(false) }
    BackHandler(enabled = showingLogin && !busy) { confirmLeave = true }
    if (confirmLeave && showingLogin) {
        AdminLeaveConfirmDialog(
            onConfirm = {
                confirmLeave = false
                onBack()
            },
            onDismiss = { confirmLeave = false },
        )
    }

    if (active != null) {
        content(active, ::signOut)
        return
    }

    if (!allowInteractiveSignIn) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("مشاركة خاصة بالمشرفين", style = MaterialTheme.typography.headlineSmall)
            if (loading) {
                CircularProgressIndicator()
                Text("نتحقق من جلسة الإشراف. لم نفتح التسجيل.")
            } else {
                Text("لم نفتح التسجيل. ادخل إلى لوحة الإشراف في منبر، ثم أعد مشاركة الملف من التطبيق الآخر.")
            }
            TextButton(onClick = onBack) { Text("إغلاق") }
        }
        return
    }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            val formBusy = loading || busy
            val candidate = identity
            com.ali.ishaqiyin_admin.ui.AdminLoginForm(
                loading = formBusy,
                error = message.orEmpty(),
                codeMode = codeMode,
                code = code,
                onGoogleClick = googleClick@{
                    if (googleWebClientId.isEmpty()) {
                        message = "الدخول بـ Google غير متاح في هذه النسخة."
                        return@googleClick
                    }
                    identity = null
                    code = ""
                    busy = true
                    message = null
                    scope.launch {
                        try {
                            when (val result = signInExistingAdminWithGoogle(activity, googleWebClientId)) {
                                is AdminGoogleResult.Issued -> persistToken(result.token)
                                is AdminGoogleResult.NeedsApproval -> {
                                    identity = result.identity
                                    codeMode = true
                                    message = messageForAdminGoogleResult(result)
                                }
                                else -> message = messageForAdminGoogleResult(result)
                            }
                        } catch (cancel: CancellationException) {
                            throw cancel
                        } catch (_: Exception) {
                            message = "تعذّر حفظ الجلسة. أعد محاولة حفظها."
                        } finally {
                            busy = false
                        }
                    }
                },
                onShowCode = { codeMode = true; message = null },
                onCodeChange = { code = it },
                onRedeemClick = redeemClick@{
                    val input = code.trim()
                    if (candidate == null && !redeemWorksWithoutIdentity(input)) {
                        message = "اختر حساب Google أولاً ثم أدخل الرمز."
                        return@redeemClick
                    }
                    code = ""
                    busy = true
                    message = null
                    scope.launch {
                        try {
                            val token = if (isAdminApprovalPin(input)) {
                                val identity = candidate
                                    ?: throw IllegalStateException("approval pin requires identity")
                                val result = AdminBridgeApi.send("POST", "/access/verify-code",
                                    org.json.JSONObject().put("code", input), identity).optString("result")
                                if (result !in setOf("ok", "already_authorized")) {
                                    message = if (result == "blocked") "هذا الحساب موقوف. راجع المالك."
                                    else "تعذّر اعتماد الرمز. تحقّق منه أو اطلب رمزًا جديدًا."
                                    return@launch
                                }
                                AdminBridgeApi.exchangeIdentity(identity)
                            } else AdminBridgeApi.redeem(input, candidate)
                            persistToken(token)
                        } catch (cancel: CancellationException) {
                            throw cancel
                        } catch (error: AdminBridgeFailure) {
                            message = messageForAdminSignInHttpFailure(error.statusCode)
                        } catch (_: Exception) {
                            message = messageForAdminGoogleResult(AdminGoogleResult.Retry)
                        } finally {
                            busy = false
                        }
                    }
                },
                googleEnabled = !formBusy && resumed && activity != null,
                redeemEnabled = !formBusy && (
                    code.length == 8 || (candidate != null && code.trim().matches(Regex("[0-9]{6}")))
                ),
                trailing = {
                    // حالات وظيفية بعد محاولة الدخول فقط — لا تظهر في الشاشة الأولى.
                    if (candidate != null && codeMode && !formBusy) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                busy = true
                                scope.launch {
                                    try {
                                        val result = AdminBridgeApi.send("POST", "/access/request-code",
                                            org.json.JSONObject(), candidate).optString("result")
                                        message = when (result) {
                                            "ok" -> "أُرسل الطلب إلى المالك. أدخل الرمز الذي يعطيه لك."
                                            "rate_limited" -> "لديك طلب حديث. انتظر رمز المالك."
                                            "already_authorized" -> "حسابك معتمد. تابع بحساب Google مجددًا."
                                            "blocked" -> "هذا الحساب موقوف. راجع المالك."
                                            else -> "تعذّر إرسال الطلب."
                                        }
                                    } catch (cancel: CancellationException) {
                                        throw cancel
                                    } catch (_: Exception) {
                                        message = "تعذّر إرسال الطلب. حاول تسجيل الدخول مجددًا."
                                    } finally {
                                        busy = false
                                    }
                                }
                            },
                            enabled = resumed,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("إرسال طلب اعتماد إلى المالك") }
                    }
                    if (!formBusy && pendingToken != null && !logoutFailed) {
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = {
                            val token = pendingToken ?: return@TextButton
                            busy = true
                            scope.launch {
                                try {
                                    persistToken(token)
                                } catch (cancel: CancellationException) {
                                    throw cancel
                                } catch (_: Exception) {
                                    message = "تعذّر حفظ الجلسة. تحقّق من مساحة الجهاز ثم أعد المحاولة."
                                } finally {
                                    busy = false
                                }
                            }
                        }) { Text("إعادة حفظ الجلسة") }
                    }
                    if (!formBusy && retryable) {
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = ::startCheck) { Text("إعادة التحقق") }
                    }
                    if (!formBusy && (blocked || unlockedToken != null || pendingToken != null || retryable)) {
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = ::signOut) { Text("مسح الجلسة من هذا الجهاز") }
                    }
                },
            )
        }
    }
}
