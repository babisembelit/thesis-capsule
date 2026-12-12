package com.thesis_capsule.capsule

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PointsTest {
    private val day = 86_400_000L
    private val start = 1_790_000_000_000L

    private fun claim(rule: Rule, amount: Double? = null, days: Double = 3.0, metric: Metric = Metric.PRICE) =
        Claim(metric, rule, amount, start + (days * day).toLong())

    @Test
    fun `the time multiplier edges`() {
        assertEquals(0.5, timeMultiplier(start, start + day - 1), 0.0)
        assertEquals(1.0, timeMultiplier(start, start + day), 0.0)
        assertEquals(1.0, timeMultiplier(start, start + 7 * day), 0.0)
        assertEquals(1.5, timeMultiplier(start, start + 7 * day + 1), 0.0)
        assertEquals(1.5, timeMultiplier(start, start + 30 * day), 0.0)
        assertEquals(2.0, timeMultiplier(start, start + 30 * day + 1), 0.0)
    }

    @Test
    fun `the plan's worked examples`() {
        assertEquals(10, claim(Rule.UP).points(Mark.RIGHT, 1.0, start))
        assertEquals(-10, claim(Rule.UP).points(Mark.WRONG, 1.0, start))
        assertEquals(53, claim(Rule.RISES, 50.0, days = 20.0).points(Mark.RIGHT, 1.0, start))
        assertEquals(-15, claim(Rule.RISES, 50.0, days = 20.0).points(Mark.WRONG, 1.0, start))
        assertEquals(120, claim(Rule.RISES, 100.0, days = 60.0, metric = Metric.MARKET_CAP).points(Mark.RIGHT, 1.0, start))
        assertEquals(5, claim(Rule.DOWN, days = 2.0 / 24).points(Mark.RIGHT, 1.0, start))
        assertEquals(0, claim(Rule.UP).points(Mark.CANT_CHECK, 1.0, start))
        assertEquals(0, claim(Rule.UP).points(null, 1.0, start))
    }

    @Test
    fun `a big target is capped at 100 before the multiplier`() {
        assertEquals(100, claim(Rule.RISES, 200.0).points(Mark.RIGHT, 1.0, start))
        assertEquals(100, claim(Rule.RISES, 10_000.0).points(Mark.RIGHT, 1.0, start))
        assertEquals(200, claim(Rule.RISES, 10_000.0, days = 40.0).points(Mark.RIGHT, 1.0, start))
    }

    @Test
    fun `a dollar target counts how far it was above the sealed number`() {
        // $1.50 when sealed at $1 is a 50% rise: 10 + 25 = 35.
        assertEquals(35, claim(Rule.REACHES, 1.5).points(Mark.RIGHT, 1.0, start))
        assertEquals(-10, claim(Rule.REACHES, 1.5).points(Mark.WRONG, 1.0, start))
    }

    @Test
    fun `already true at sealing is 0 either way`() {
        assertNull(claim(Rule.REACHES, 1.0).basePoints(1.2))
        assertEquals(0, claim(Rule.REACHES, 1.0).points(Mark.RIGHT, 1.2, start))
        assertEquals(0, claim(Rule.REACHES, 1.0).points(Mark.WRONG, 1.2, start))
    }

    private fun capsule(id: String, dueDays: Double, opened: Boolean = true, vararg marks: Mark?): Capsule {
        val claims = marks.indices.map { Claim(Metric.PRICE, Rule.UP, null, start + (dueDays * day).toLong()) }
        val base = sampleCapsule.content
        return Capsule(
            content = base.copy(id = id, claims = claims, createdAt = start, opensAt = claims.first().dueAt),
            signature = "s",
            openedAt = if (opened) claims.first().dueAt else null,
            results = marks.withIndex().filter { it.value != null }.associate { (i, mark) -> i to ClaimResult(mark!!) },
        )
    }

    @Test
    fun `the score never goes below 0, and capsules count in due order`() {
        val lost = capsule("a", 2.0, true, Mark.WRONG, Mark.WRONG) // −20 first, stops at 0
        val won = capsule("b", 3.0, true, Mark.RIGHT) // then +10
        assertEquals(10, listOf(won, lost).score().points)
        // The other way round: +10, then −20 stops at 0.
        val wonFirst = capsule("b", 1.0, true, Mark.RIGHT)
        assertEquals(0, listOf(lost, wonFirst).score().points)
    }

    @Test
    fun `one capsule's claims are added together before the floor`() {
        val start10 = capsule("a", 1.0, true, Mark.RIGHT)
        val mixed = capsule("b", 2.0, true, Mark.WRONG, Mark.RIGHT, Mark.WRONG) // −10 together
        assertEquals(0, listOf(start10, mixed).score().points)
        val evenly = capsule("c", 2.0, true, Mark.WRONG, Mark.RIGHT) // 0 together
        assertEquals(10, listOf(start10, evenly).score().points)
    }

    @Test
    fun `only opened capsules count, and never the sample`() {
        val closed = capsule("a", 2.0, false, Mark.RIGHT)
        assertEquals(0, listOf(closed, openedSample(sampleCapsule.content.opensAt)).score().points)
        assertEquals(0, openedSample(sampleCapsule.content.opensAt).points())
        assertEquals(Record(0, 0, 0), listOf(closed, openedSample(sampleCapsule.content.opensAt)).score().record)
    }

    @Test
    fun `titles need points, marked claims and a hit rate`() {
        assertEquals(Title.NEWCOMER, Score(49, Record(3, 0, 0)).title)
        assertEquals(Title.WATCHER, Score(50, Record(1, 0, 0)).title)
        assertEquals(Title.WATCHER, Score(200, Record(9, 0, 0)).title) // Analyst needs 10 marked.
        assertEquals(Title.ANALYST, Score(200, Record(6, 4, 0)).title)
        assertEquals(Title.ANALYST, Score(500, Record(10, 10, 0)).title) // Sharp needs 55% right.
        assertEquals(Title.SHARP, Score(500, Record(11, 9, 0)).title)
        assertEquals(Title.ORACLE, Score(1_000, Record(24, 16, 0)).title)
        assertEquals(Title.SHARP, Score(1_000, Record(23, 17, 0)).title)
    }

    @Test
    fun `what the next title needs`() {
        val score = Score(230, Record(14, 8, 0))
        assertEquals(Title.ANALYST, score.title)
        assertEquals(Title.SHARP, score.next)
        assertEquals(170, score.pointsToNext)
        assertEquals(0.32f, score.progress, 0.001f)
        assertEquals(64, score.percentRight)
        assertNull(Score(2_000, Record(40, 0, 0)).next)
    }

    @Test
    fun `up and down on one measure oppose`() {
        assertTrue(opposes(Rule.UP, Rule.DOWN))
        assertFalse(opposes(Rule.UP, Rule.RISES))
        assertFalse(opposes(Rule.UP, Rule.UP))
    }

    @Test
    fun `a draft can't hold up and down on the same measure`() {
        val draft = Draft(com.thesis_capsule.server.TokenNumbers("t", "T", "Token", time = 0, price = 1.0), claims = listOf(DraftClaim(Metric.PRICE, Rule.UP, null)))
        assertEquals(Rule.UP, draft.opposite(DraftClaim(Metric.PRICE, Rule.DOWN, null))?.rule)
        assertNull(draft.opposite(DraftClaim(Metric.VOLUME, Rule.DOWN, null)))
        assertNull(draft.opposite(DraftClaim(Metric.PRICE, Rule.FALLS, 10.0)))
    }
}
