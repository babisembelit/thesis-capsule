package com.thesis_capsule.capsule

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupsTest {
    private val due = sampleCapsule.content.opensAt // Both sample claims are due when it opens.

    private fun capsule(id: String, openedAt: Long?, vararg marks: Pair<Int, Mark>) = sampleCapsule.copy(
        content = sampleCapsule.content.copy(id = id),
        openedAt = openedAt,
        results = marks.associate { (index, mark) -> index to ClaimResult(mark) },
    )

    @Test
    fun `a capsule opened early waits until its claims are due`() {
        val early = capsule("a", due - 86_400_000)
        assertFalse(early.isFinished(due - 1))
        assertFalse(early.isFinished(due + 60_000)) // Still settling.
        assertTrue(early.isFinished(due + SETTLING_MS))
    }

    @Test
    fun `a capsule with every claim marked is finished`() {
        assertTrue(capsule("a", due, 0 to Mark.RIGHT, 1 to Mark.WRONG).isFinished(due))
        assertFalse(capsule("a", null, 0 to Mark.RIGHT, 1 to Mark.WRONG).isFinished(due + SETTLING_MS))
    }

    @Test
    fun `endings`() {
        assertEquals(Outcome.MIXED, capsule("a", due, 0 to Mark.RIGHT, 1 to Mark.WRONG).ending().outcome)
        assertEquals(Outcome.RIGHT, capsule("a", due, 0 to Mark.RIGHT).ending().outcome)
        assertEquals(Ending(0, 2, 0), capsule("a", due, 0 to Mark.WRONG, 1 to Mark.WRONG).ending())
        assertEquals(Outcome.CANT_CHECK, capsule("a", due).ending().outcome)
    }

    @Test
    fun `waiting soonest first, finished newest first, no sample`() {
        val now = due + SETTLING_MS
        val sealedLater = capsule("sealed", null).let { it.copy(content = it.content.copy(opensAt = now + 5_000)) }
        val sealedSoon = capsule("soon", null).let { it.copy(content = it.content.copy(opensAt = now + 1_000)) }
        val old = capsule("old", due, 0 to Mark.RIGHT, 1 to Mark.RIGHT)
        val new = capsule("new", now, 0 to Mark.RIGHT, 1 to Mark.RIGHT)
        val groups = listOf(sealedLater, old, openedSample(due), new, sealedSoon).groups(now)
        assertEquals(listOf("soon", "sealed"), groups.waiting.map { it.id })
        assertEquals(listOf("new", "old"), groups.finished.map { it.id })
    }
}
