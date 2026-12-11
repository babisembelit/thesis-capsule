package com.thesis_capsule.capsule

import org.junit.Assert.assertEquals
import org.junit.Test

class RecordTest {
    private fun capsule(openedAt: Long?, vararg marks: Pair<Int, Mark>) = sampleCapsule.copy(
        content = sampleCapsule.content.copy(id = "a"), // Two claims.
        openedAt = openedAt,
        results = marks.associate { (index, mark) -> index to ClaimResult(mark) },
    )

    @Test
    fun `counts the marks of open capsules`() {
        val all = listOf(capsule(1, 0 to Mark.RIGHT, 1 to Mark.WRONG), capsule(1, 0 to Mark.RIGHT), capsule(1))
        assertEquals(Record(right = 2, wrong = 1, unmarked = 3), all.record())
    }

    @Test
    fun `a closed capsule and the sample give nothing away`() {
        val all = listOf(capsule(null, 0 to Mark.RIGHT, 1 to Mark.WRONG), openedSample(sampleCapsule.content.opensAt))
        assertEquals(Record(0, 0, 0), all.record())
    }
}
