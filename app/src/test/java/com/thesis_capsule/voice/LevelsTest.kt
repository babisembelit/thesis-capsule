package com.thesis_capsule.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LevelsTest {
    @Test
    fun silenceIsFlatAndTheLoudestSampleIsFull() {
        assertEquals(0f, loudness(0), 0f)
        assertEquals(1f, loudness(32_767), 0f)
        assertEquals(1f, loudness(32_768), 0f) // What -32768 becomes.
    }

    @Test
    fun quietSpeechStillShows() = assertTrue(loudness(3_000) > 0.2f)
}
