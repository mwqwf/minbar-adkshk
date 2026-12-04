package com.ali.menbaradkshk.data

import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.SecureRandom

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
