package com.ali.ishaqiyin_admin.core

import com.ali.ishaqiyin_admin.data.AdminSession
import java.io.IOException
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class AdminPrivateMediaTest {
    private var account = "test-owner"

    @Before fun signIn() {
        AdminSession.accountKey = { account }
        AdminSession.readToken = { "test-session" }
    }

    @After fun signOut() {
        AdminSession.readToken = { null }
        AdminSession.accountKey = { "" }
    }

    @Test fun legacyAndCurrentKeysResolveToOnePrivateUrl() {
        val key = "support/t/درس 1+.ogg"
        val address = requireNotNull(AdminPrivateMedia.url(key))
        assertEquals(address, AdminPrivateMedia.url(MinbarAdminApi.BASE + "/media/support/t/درس%201+.ogg"))
        assertEquals(address, AdminPrivateMedia.url(address))
        assertFalse(address.contains("test-session"))
        for (path in listOf("user/d/transcripts/page.jpg", "originals/audio.opus", "images/lesson_transcripts/l/page.jpg")) {
            assertNotNull(AdminPrivateMedia.url(path))
        }
        assertNull(AdminPrivateMedia.url("images/published/123"))
        assertNull(AdminPrivateMedia.url("https://example.test/media/support/t/a.ogg"))
        assertNull(AdminPrivateMedia.url("support/../lesson"))
    }

    @Test fun privateUploadsCannotFallBackToAnOlderPublicNamespace() {
        assertEquals("/admin/private-upload/support/t%2Fvoice%20name.ogg", AdminPrivateMedia.uploadPath("support/t/voice name.ogg"))
        assertTrue(AdminPrivateMedia.uploadPath("images/lesson_transcripts/l/page.jpg").startsWith("/admin/private-upload/images/"))
        assertTrue(AdminPrivateMedia.uploadPath("originals/dev.ogg").startsWith("/admin/private-upload/originals/"))
        assertTrue(AdminPrivateMedia.uploadPath("serving/" + "a".repeat(64) + ".ogg").startsWith("/admin/upload/serving/"))
        assertThrows(IllegalArgumentException::class.java) { AdminPrivateMedia.uploadPath("support/../name") }
    }

    @Test fun rawRangeAndHeadUseOnlyTheActiveAccount() {
        val raw = requireNotNull(AdminPrivateMedia.url("user/demo/submissions/lesson.ogg"))
        val client = AdminPrivateMedia.client(account).newBuilder().addInterceptor { chain ->
            assertEquals("Bearer test-session",chain.request().header("Authorization"))
            assertEquals("no-store",chain.request().header("Cache-Control"))
            if (chain.request().method == "GET") assertEquals("bytes=2-",chain.request().header("Range"))
            fixture(chain.request(), 206)
        }.build()
        assertFalse(client.followRedirects)
        assertFalse(client.followSslRedirects)
        client.newCall(Request.Builder().url(raw).head().build()).execute().use { assertEquals(206,it.code) }
        val read = Request.Builder().url(raw).header("Range","bytes=2-").build()
        client.newCall(read).execute().use { assertEquals("sample",it.body?.string()) }
        account = "second-account"
        assertThrows(IOException::class.java) { client.newCall(read).execute() }
    }

    @Test fun foreignOriginsAndPublishedPathsNeverReceiveTheSession() {
        val client = AdminPrivateMedia.client(account).newBuilder().addInterceptor {
            throw AssertionError("The transport must not be invoked.")
        }.build()
        listOf("https://example.test/admin/media/raw?key=support%2Ft%2Ftest",
            MinbarAdminApi.BASE + "/media/images/published/test",
            MinbarAdminApi.BASE + "/v1/catalog").forEach { address ->
            assertThrows(IOException::class.java) {
                client.newCall(Request.Builder().url(address).build()).execute()
            }
        }
    }

    private fun fixture(request: Request, code: Int) = Response.Builder().request(request)
        .protocol(Protocol.HTTP_1_1).code(code).message("fixture").body("sample".toResponseBody()).build()
}
