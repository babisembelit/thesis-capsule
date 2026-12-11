package com.thesis_capsule.capsule

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SampleTest {
    @Test
    fun `the usual rules mark volume right and price wrong`() {
        val opened = openedSample(now = sampleCapsule.content.opensAt + 1)
        assertEquals(listOf(Mark.RIGHT, Mark.WRONG), opened.results.toSortedMap().values.map { it.mark })
        assertFalse(opened.openedEarly)
    }

    @Test
    fun `it never looks like a sealed capsule`() {
        assertTrue(sampleCapsule.isSample)
        assertNull(sampleCapsule.sealedAt)
        assertEquals("", sampleCapsule.signature)
    }
}
