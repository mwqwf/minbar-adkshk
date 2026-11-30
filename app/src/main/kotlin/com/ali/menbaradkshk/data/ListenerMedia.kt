package com.ali.menbaradkshk.data

import android.util.AtomicFile
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

/** The proof stays with this installation across restarts and never enters Android Backup. */
internal class ListenerMediaProof(directory: File) {
    private val file = AtomicFile(File(directory, "listener-media-proof"))
    private val proofPattern = Regex("[a-f0-9]{64}")

    @Synchronized
    fun forInstallation(id: String): String {
        val existing = try {
            file.readFully().toString(Charsets.US_ASCII).split('\n')
        } catch (_: FileNotFoundException) {
            emptyList()
        }
        if (existing.firstOrNull() == id) {
            return existing.getOrNull(1)?.takeIf(proofPattern::matches)
                ?: throw IOException("Invalid local media proof")
        }
        val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val proof = bytes.joinToString("") { "%02x".format(it.toInt() and 255) }
        val output = file.startWrite()
        try {
            output.write("$id\n$proof".toByteArray(Charsets.US_ASCII))
            file.finishWrite(output)
        } catch (e: Exception) {
            file.failWrite(output)
            throw e
        }
        return proof
    }

    @Synchronized fun clear() = file.delete()
}

internal class ListenerMediaUnavailable : IOException()

/** Only the canonical Worker receives installation credentials. A key is an opaque query value. */
internal object ListenerMedia {
    private val endpoint = "https://minbar-api.mushafak.workers.dev/v1/me/media".toHttpUrl()
    internal val client = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .callTimeout(65, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    internal fun request(key: String, headers: Map<String, String>): Request {
        require(key.isNotBlank() && key.length <= 1024 && !key.startsWith('/') && "://" !in key)
        return Request.Builder()
            .url(endpoint.newBuilder().addQueryParameter("key", key).build())
            .header("X-Device-Id", headers.getValue("X-Device-Id"))
            .header("X-Install-Proof", headers.getValue("X-Install-Proof"))
            .header("Cache-Control", "no-store")
            .header("Accept-Encoding", "identity")
            .build()
    }

    fun read(key: String, headers: Map<String, String>): ByteArray {
        return client.newCall(request(key, headers)).execute().use(::readResponse)
    }

    internal fun readResponse(response: Response): ByteArray {
        if (response.code in setOf(401, 403, 404, 410)) throw ListenerMediaUnavailable()
        if (response.code != 200) throw IOException("Media request failed")
        val body = response.body ?: throw IOException("Empty media")
        if (body.contentLength() > SUPPORT_AUDIO_MAX_BYTES) throw IOException("Media too large")
        val source = body.source()
        if (source.request(SUPPORT_AUDIO_MAX_BYTES + 1)) throw IOException("Media too large")
        val bytes = source.readByteArray()
        if (bytes.isEmpty() || (body.contentLength() >= 0 && bytes.size.toLong() != body.contentLength())) {
            throw IOException("Incomplete media")
        }
        return bytes
    }
}
