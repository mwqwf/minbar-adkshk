package com.ali.menbaradkshk.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerTranscriptLayoutPolicyTest {

    @Test
    fun displayPositionNeverExceedsKnownDuration() {
        assertEquals(18_000L, playbackPositionForDisplay(49_000L, 18_000L))
        assertEquals(0L, playbackPositionForDisplay(-5L, 18_000L))
        assertEquals(49_000L, playbackPositionForDisplay(49_000L, 0L))
        assertEquals(12_000L, playbackPositionForDisplay(12_000L, 49_000L))
    }
}
