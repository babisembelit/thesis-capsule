package com.thesis_capsule.capsule

import com.thesis_capsule.capsule.Mark.CANT_CHECK
import com.thesis_capsule.capsule.Mark.NOT_DUE
import com.thesis_capsule.capsule.Mark.RIGHT
import com.thesis_capsule.capsule.Mark.WRONG
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ClaimTest {
    private val due = 1_000L
    private fun claim(rule: Rule, amount: Double? = null) = Claim(Metric.PRICE, rule, amount, due)
    private fun Claim.at(sealed: Double?, value: Double?) = mark(sealed, value, now = due)

    @Test
    fun `up and down compare with the sealed number`() {
        assertEquals(RIGHT, claim(Rule.UP).at(1.0, 1.0001))
        assertEquals(WRONG, claim(Rule.UP).at(1.0, 0.9))
        assertEquals(RIGHT, claim(Rule.DOWN).at(1.0, 0.9999))
        assertEquals(WRONG, claim(Rule.DOWN).at(1.0, 1.1))
    }

    @Test
    fun `no change is neither up nor down`() {
        assertEquals(WRONG, claim(Rule.UP).at(1.0, 1.0))
        assertEquals(WRONG, claim(Rule.DOWN).at(1.0, 1.0))
    }

    @Test
    fun `percentages include the exact target`() {
        assertEquals(RIGHT, claim(Rule.RISES, 100.0).at(0.2, 0.4))
        assertEquals(WRONG, claim(Rule.RISES, 100.0).at(0.2, 0.3999))
        assertEquals(RIGHT, claim(Rule.RISES, 10.0).at(0.1, 0.11)) // 0.1 * 1.1 is just above 0.11 in a computer
        assertEquals(RIGHT, claim(Rule.FALLS, 30.0).at(10.0, 7.0))
        assertEquals(WRONG, claim(Rule.FALLS, 30.0).at(10.0, 7.01))
        assertEquals(WRONG, claim(Rule.FALLS, 100.0).at(10.0, 0.0001))
    }

    @Test
    fun `percentages work for very small prices`() {
        assertEquals(RIGHT, claim(Rule.RISES, 50.0).at(0.000001895, 0.0000028425))
        assertEquals(WRONG, claim(Rule.RISES, 50.0).at(0.000001895, 0.0000028424))
    }

    @Test
    fun `a target value does not need the sealed number`() {
        assertEquals(RIGHT, claim(Rule.REACHES, 1.0).at(null, 1.0))
        assertEquals(WRONG, claim(Rule.REACHES, 1.0).at(0.5, 0.99))
    }

    @Test
    fun `nothing is marked before the due date, whatever the number is`() {
        assertEquals(NOT_DUE, claim(Rule.UP).mark(1.0, 5.0, now = due - 1))
        assertEquals(NOT_DUE, claim(Rule.UP).mark(null, null, now = due - 1))
        assertEquals(RIGHT, claim(Rule.UP).mark(1.0, 5.0, now = due))
    }

    @Test
    fun `missing or unusable numbers can't be checked`() {
        assertEquals(CANT_CHECK, claim(Rule.UP).at(1.0, null))
        assertEquals(CANT_CHECK, claim(Rule.UP).at(null, 1.0))
        assertEquals(CANT_CHECK, claim(Rule.DOWN).at(1.0, 0.0))
        assertEquals(CANT_CHECK, claim(Rule.UP).at(0.0, 1.0))
        assertEquals(CANT_CHECK, claim(Rule.UP).at(1.0, Double.NaN))
        assertEquals(CANT_CHECK, claim(Rule.REACHES, 1.0).at(1.0, null))
    }

    @Test
    fun `a number from before the seal does not count`() {
        val up = claim(Rule.UP)
        assertEquals(ClaimResult(RIGHT, 2.0, 901), up.result(1.0, sealedTime = 900, value = 2.0, valueTime = 901, now = due))
        assertEquals(ClaimResult(CANT_CHECK), up.result(1.0, sealedTime = 900, value = 2.0, valueTime = 900, now = due))
        assertEquals(ClaimResult(CANT_CHECK), up.result(1.0, sealedTime = 900, value = 2.0, valueTime = null, now = due))
        assertEquals(CANT_CHECK, claim(Rule.REACHES, 1.0).result(null, 900, 2.0, 899, due).mark)
    }

    @Test
    fun `a mark is final once the numbers have settled`() {
        val right = ClaimResult(RIGHT, 2.0, 999)
        assertEquals(false, claim(Rule.UP).isFinal(right, now = due + SETTLING_MS - 1))
        assertEquals(true, claim(Rule.UP).isFinal(right, now = due + SETTLING_MS))
        assertEquals(true, Claim(Metric.POOL, Rule.UP, dueAt = due).isFinal(right, now = due))
        assertEquals(false, claim(Rule.UP).isFinal(ClaimResult(CANT_CHECK), now = due + SETTLING_MS))
        assertEquals(false, claim(Rule.UP).isFinal(ClaimResult(NOT_DUE), now = due + SETTLING_MS))
    }

    @Test
    fun `claims that make no sense can't be made`() {
        assertThrows(IllegalArgumentException::class.java) { claim(Rule.RISES) }
        assertThrows(IllegalArgumentException::class.java) { claim(Rule.RISES, 0.0) }
        assertThrows(IllegalArgumentException::class.java) { claim(Rule.FALLS, 101.0) }
        assertThrows(IllegalArgumentException::class.java) { claim(Rule.REACHES, -1.0) }
        assertThrows(IllegalArgumentException::class.java) { claim(Rule.UP, 5.0) }
    }

    @Test
    fun `claims read as plain sentences`() {
        assertEquals("Price goes up", claim(Rule.UP).describe())
        assertEquals("Volume rises at least 100%", Claim(Metric.VOLUME, Rule.RISES, 100.0, due).describe())
        assertEquals("Price falls at least 12.5%", claim(Rule.FALLS, 12.5).describe())
        assertEquals("Market cap is at least $1.0B", Claim(Metric.MARKET_CAP, Rule.REACHES, 1e9, due).describe())
    }
}
