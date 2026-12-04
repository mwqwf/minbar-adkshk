package com.ali.menbaradkshk.data

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ListenerMediaTest {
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
