package com.ali.menbaradkshk.ui.adminbridge

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdminSignInRegressionTest {

    private fun arabic(text: String?) {
        assertFalse("صامت: $text", text.isNullOrBlank())
        assertTrue("ليست عربية: $text", text!!.any { it in '\u0600'..'\u06FF' })
    }

    @Test
    fun configuredClientIdMustBeWellFormed() {
        assertFalse(isAdminGoogleWebClientIdConfigured(""))
        assertFalse(isAdminGoogleWebClientIdConfigured("   "))
        assertFalse(isAdminGoogleWebClientIdConfigured("not-a-client"))
        assertTrue(
            isAdminGoogleWebClientIdConfigured(
                "502388954405-gak0aso996p37run9ohovjbinv31r3vk.apps.googleusercontent.com",
            ),
        )
    }

    @Test
    fun everyNonIssuedSignInResultHasClearArabicMessageNeverSilent() {
        val cases = listOf(
            AdminGoogleResult.Cancelled,
            AdminGoogleResult.NoAccount,
            AdminGoogleResult.Unavailable,
            AdminGoogleResult.Retry,
            AdminGoogleResult.TokenRejected,
            AdminGoogleResult.Blocked,
            AdminGoogleResult.Misconfigured,
            AdminGoogleResult.NeedsApproval("not-a-jwt"),
        )
        for (result in cases) {
            arabic(messageForAdminGoogleResult(result))
        }
        assertNull(messageForAdminGoogleResult(AdminGoogleResult.Issued("tok")))
    }

    @Test
    fun weakNetworkAndTimeoutsMapToRetryWithArabicNetworkMessage() {
        val timeout = classifyGoogleCredentialFailure(
            "GetCredentialInterruptedException",
            hint = "network timeout",
        )
        val offline = classifyGoogleCredentialFailure(
            "GetCredentialInterruptedException",
            hint = "Unable to resolve host",
        )
        assertTrue(timeout is AdminGoogleResult.Retry)
        assertTrue(offline is AdminGoogleResult.Retry)
        val text = messageForAdminGoogleResult(AdminGoogleResult.Retry)!!
        arabic(text)
        assertTrue(text, "الشبكة" in text || "بطئها" in text)
        assertTrue(shouldRetryAdminSignIn(SocketTimeoutException("read timed out")))
        assertTrue(shouldRetryAdminSignIn(UnknownHostException("dns")))
        assertTrue(shouldRetryAdminSignIn(IOException("unexpected end of stream")))
        assertTrue(shouldRetryAdminSignIn(JSONException("truncated")))
    }

    @Test
    fun noCredentialIsArabicAndNotSilent() {
        val none = classifyGoogleCredentialFailure("NoCredentialException")
        assertTrue(none is AdminGoogleResult.NoAccount)
        val text = messageForAdminGoogleResult(none)!!
        arabic(text)
        assertTrue(text, "حساب" in text)
    }

    @Test
    fun wrongShaOrMisconfiguredClientIsArabicAndMentionsFingerprint() {
        val sha = classifyGoogleCredentialFailure(
            "GetCredentialUnknownException",
            hint = "During begin sign in, failure response from one tap: 10: Developer console is not set up correctly. SHA-1",
        )
        assertTrue(sha is AdminGoogleResult.Misconfigured)
        val text = messageForAdminGoogleResult(sha)!!
        arabic(text)
        assertTrue(text, "SHA-1" in text)
        arabic(messageForAdminGoogleResult(AdminGoogleResult.TokenRejected))
    }

    @Test
    fun server4xxAnd5xxEachYieldArabic() {
        for (status in listOf(400, 401, 403, 429, 500, 502, 503)) {
            arabic(messageForAdminSignInHttpFailure(status))
        }
        assertEquals("الرمز غير صالح أو انتهت صلاحيته.", messageForAdminSignInHttpFailure(400))
        assertEquals(messageForAdminGoogleResult(AdminGoogleResult.Retry), messageForAdminSignInHttpFailure(500))
        assertTrue(classifyAdminExchangeFailure(500, null, "tok") is AdminGoogleResult.Retry)
        assertTrue(classifyAdminExchangeFailure(401, "invalid_identity", "tok") is AdminGoogleResult.TokenRejected)
        arabic(messageForAdminGoogleResult(classifyAdminExchangeFailure(401, "invalid_identity", "tok")))
    }

    @Test
    fun ownerLinkCodeRedeemsWithoutIdentityApprovalPinDoesNot() {
        assertTrue(redeemWorksWithoutIdentity("AB2CD3EF"))
        assertFalse(redeemWorksWithoutIdentity("123456"))
        assertFalse(redeemWorksWithoutIdentity(""))
        assertTrue(isAdminApprovalPin("123456"))
        assertFalse(isAdminApprovalPin("AB2CD3EF"))
    }
}
