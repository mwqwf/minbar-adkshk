package com.ali.menbaradkshk.ui.adminbridge

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdminGoogleAuthTest {
    private fun identityToken(email: String): String {
        val payload = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("""{"email":"$email"}""".toByteArray(Charsets.UTF_8))
        return "eyJhbGciOiJub25lIn0.$payload.sig"
    }

    @Test fun parsesServerErrorCodeAndMessage() {
        val failure = parseAdminBridgeFailure(
            403,
            """{"error":"هذا الحساب غير معتمد للإشراف.","code":"not_authorized"}""",
        )
        assertEquals(403, failure.statusCode)
        assertEquals("not_authorized", failure.errorCode)
        assertEquals("هذا الحساب غير معتمد للإشراف.", failure.serverMessage)
    }

    @Test fun invalidBodyKeepsStatusOnly() {
        val failure = parseAdminBridgeFailure(500, "<html>")
        assertEquals(500, failure.statusCode)
        assertNull(failure.errorCode)
        assertNull(failure.serverMessage)
    }

    @Test fun exchangeFailuresAreClassifiedWithoutSwallowingTheReason() {
        val token = identityToken("owner@example.test")
        assertTrue(classifyAdminExchangeFailure(401, "invalid_identity", token) is AdminGoogleResult.TokenRejected)
        val approval = classifyAdminExchangeFailure(403, "not_authorized", token)
        assertTrue(approval is AdminGoogleResult.NeedsApproval)
        assertEquals(token, (approval as AdminGoogleResult.NeedsApproval).identity)
        assertTrue(classifyAdminExchangeFailure(403, "blocked", token) is AdminGoogleResult.Blocked)
        assertTrue(classifyAdminExchangeFailure(401, null, token) is AdminGoogleResult.TokenRejected)
        assertTrue(classifyAdminExchangeFailure(503, null, token) is AdminGoogleResult.Retry)
    }

    @Test fun credentialHintsMapToClearOutcomes() {
        assertTrue(
            classifyGoogleCredentialFailure(
                "GetCredentialCancellationException",
                "android.credentials.GetCredentialException.TYPE_USER_CANCELED",
            ) is AdminGoogleResult.Cancelled,
        )
        assertTrue(
            classifyGoogleCredentialFailure("NoCredentialException") is AdminGoogleResult.NoAccount,
        )
        assertTrue(
            classifyGoogleCredentialFailure(
                "GetCredentialUnknownException",
                hint = "During begin sign in, failure response from one tap: 10: Developer console is not set up correctly.",
            ) is AdminGoogleResult.Misconfigured,
        )
        assertTrue(
            classifyGoogleCredentialFailure(
                "GetCredentialInterruptedException",
                hint = "network timeout",
            ) is AdminGoogleResult.Retry,
        )
        assertTrue(
            classifyGoogleCredentialFailure("GetCredentialUnknownException") is AdminGoogleResult.Unavailable,
        )
    }

    @Test fun messagesNameTheReasonAndIncludeTheEmail() {
        val token = identityToken("Owner@example.test")
        val text = messageForAdminGoogleResult(AdminGoogleResult.NeedsApproval(token))
        assertTrue(text!!.contains("owner@example.test"))
        assertTrue(text.contains("غير معتمد"))
        assertEquals(
            "رفض الخادم رمز Google. غالباً إعداد عميل OAuth أو بصمة التوقيع غير صحيحة.",
            messageForAdminGoogleResult(AdminGoogleResult.TokenRejected),
        )
        assertTrue(messageForAdminGoogleResult(AdminGoogleResult.Misconfigured)!!.contains("SHA-1"))
        val cancelled = messageForAdminGoogleResult(AdminGoogleResult.Cancelled)!!
        assertTrue(cancelled.contains("أُلغي اختيار الحساب"))
        assertTrue(cancelled.contains("لم يُرفض الحساب"))
        val network = messageForAdminGoogleResult(AdminGoogleResult.Retry)!!
        assertTrue(network.contains("الشبكة"))
        assertTrue(network.contains("ليس رفضاً"))
        assertEquals(
            "الرمز غير صالح أو انتهت صلاحيته.",
            messageForAdminSignInHttpFailure(401),
        )
        assertEquals(network, messageForAdminSignInHttpFailure(503))
    }

    @Test fun signInRetriesNetworkButNotRejection() {
        assertEquals(400L, adminSignInBackoffMs(0))
        assertEquals(800L, adminSignInBackoffMs(1))
        assertEquals(1600L, adminSignInBackoffMs(2))
        assertTrue(shouldRetryAdminSignIn(java.io.IOException("timeout")))
        assertTrue(shouldRetryAdminSignIn(AdminBridgeFailure(503)))
        assertTrue(shouldRetryAdminSignIn(AdminBridgeFailure(429)))
        assertTrue(!shouldRetryAdminSignIn(AdminBridgeFailure(401, "invalid_identity")))
        assertTrue(!shouldRetryAdminSignIn(AdminBridgeFailure(403, "not_authorized")))
        assertTrue(!shouldRetryAdminSignIn(kotlinx.coroutines.CancellationException()))
    }

    @Test fun emailIsReadFromTheTokenPayloadOnly() {
        assertEquals("owner@example.test", emailFromIdentityToken(identityToken("Owner@example.test")))
        assertNull(emailFromIdentityToken("not-a-jwt"))
    }
}
