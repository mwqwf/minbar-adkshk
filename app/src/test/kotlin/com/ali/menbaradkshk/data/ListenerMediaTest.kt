package com.ali.menbaradkshk.data

import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ListenerMediaTest {
    private val headers = mapOf("X-Device-Id" to "test-install", "X-Install-Proof" to "a".repeat(64))
    private val key = "support/test-thread/صورة & 1.jpg"

    @Test fun keyStaysInOneQueryParameterAndProofIsNeverInTheUrl() {
        val request = ListenerMedia.request(key, headers)
        assertEquals("https", request.url.scheme)
        assertEquals("minbar-api.mushafak.workers.dev", request.url.host)
        assertEquals("/v1/me/media", request.url.encodedPath)
        assertEquals(setOf("key"), request.url.queryParameterNames)
        assertEquals(key, request.url.queryParameter("key"))
        assertEquals(headers["X-Install-Proof"], request.header("X-Install-Proof"))
        assertFalse(request.url.toString().contains(headers.getValue("X-Install-Proof")))
        assertFalse(ListenerMedia.client.followRedirects)
        assertFalse(ListenerMedia.client.followSslRedirects)
        assertThrows(IllegalArgumentException::class.java) {
            ListenerMedia.request("https://outside.invalid/image", headers)
        }
    }

    @Test fun acceptsCompleteContentAndRejectsDenialsRedirectsAndOversizeBodies() {
        val request = ListenerMedia.request(key, headers)
        fun read(status: Int, bytes: ByteArray) = Response.Builder().request(request)
            .protocol(Protocol.HTTP_1_1).code(status).message("test").body(bytes.toResponseBody())
            .build().use(ListenerMedia::readResponse)
        assertArrayEquals(byteArrayOf(4, 7), read(200, byteArrayOf(4, 7)))
        assertThrows(ListenerMediaUnavailable::class.java) { read(403, byteArrayOf(1)) }
        assertThrows(IOException::class.java) { read(302, byteArrayOf(1)) }
        assertThrows(IOException::class.java) { read(200, byteArrayOf()) }
        assertThrows(IOException::class.java) { read(200, ByteArray(SUPPORT_AUDIO_MAX_BYTES.toInt() + 1)) }
    }

    @Test fun acceptedDeletionDistinguishesPendingCleanupFromCompletion() {
        assertTrue(requireSupportDeletionReceipt(true, true))
        assertFalse(requireSupportDeletionReceipt(true, false))
        assertFalse(requireSupportDeletionReceipt(true))
        assertThrows(IOException::class.java) { requireSupportDeletionReceipt(false, true) }
        assertThrows(IOException::class.java) { requireSupportDeletionReceipt(true, "false") }
    }

    @Test fun proofSurvivesRestartAndRotatesWithTheInstallationOrErasure() {
        val root = Files.createTempDirectory("listener-proof").toFile()
        try {
            val first = ListenerMediaProof(root).forInstallation("one")
            assertTrue(first.matches(Regex("[0-9a-f]{64}")))
            val reopened = ListenerMediaProof(root)
            assertEquals(first, reopened.forInstallation("one"))
            val second = reopened.forInstallation("two")
            assertNotEquals(first, second)
            reopened.clear()
            assertNotEquals(second, reopened.forInstallation("two"))
        } finally { root.deleteRecursively() }
    }
}
