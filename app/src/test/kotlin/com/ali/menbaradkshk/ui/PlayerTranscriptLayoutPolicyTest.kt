package com.ali.menbaradkshk.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerTranscriptLayoutPolicyTest {

    @Test
    fun smallPhoneReservesAtLeastTheFloorForAnnotatedText() {
        val height = playerTranscriptMinVisibleHeight(640.dp)
        assertTrue("المتوقع ≥ ١٦٠dp على 360×640، حُسب $height", height >= 160.dp)
    }

    @Test
    fun normalPhoneKeepsAGenerousShareForAnnotatedText() {
        val height = playerTranscriptMinVisibleHeight(800.dp)
        assertTrue(height >= 160.dp)
        assertTrue(height >= 240.dp) // 30% من 800
    }

    @Test
    fun tallControlsStillLeaveRoomForAnnotatedText() {
        val height = playerTranscriptMinVisibleHeight(640.dp, controlsHeight = 280.dp)
        assertTrue(height >= 96.dp)
        assertTrue(height + 280.dp <= 640.dp)
    }

    @Test
    fun displayPositionNeverExceedsKnownDuration() {
        assertEquals(18_000L, playbackPositionForDisplay(49_000L, 18_000L))
        assertEquals(0L, playbackPositionForDisplay(-5L, 18_000L))
        assertEquals(49_000L, playbackPositionForDisplay(49_000L, 0L))
        assertEquals(12_000L, playbackPositionForDisplay(12_000L, 49_000L))
    }
}
