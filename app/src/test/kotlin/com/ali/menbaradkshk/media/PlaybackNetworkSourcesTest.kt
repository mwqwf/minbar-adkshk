package com.ali.menbaradkshk.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackNetworkSourcesTest {
    @Test fun weakNetworkTimeoutsExceedMedia3Defaults() {
        assertTrue(PlaybackNetworkSources.CONNECT_TIMEOUT_MS >= 15_000)
        assertTrue(PlaybackNetworkSources.READ_TIMEOUT_MS >= 30_000)
        assertTrue(PlaybackNetworkSources.READ_TIMEOUT_MS > PlaybackNetworkSources.CONNECT_TIMEOUT_MS)
    }

    @Test fun userAgentCarriesAppVersion() {
        val agent = PlaybackNetworkSources.userAgent()
        assertTrue(agent.startsWith("MinbarAdkassahk/"))
        assertEquals("MinbarAdkassahk/${com.ali.menbaradkshk.BuildConfig.VERSION_NAME}", agent)
    }
}
