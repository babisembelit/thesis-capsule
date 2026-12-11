package com.thesis_capsule.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId

class FormatTest {
    @Test
    fun prices() {
        assertEquals("$64,231.50", formatPrice(64231.5))
        assertEquals("$1.00", formatPrice(1.0))
        assertEquals("$0.2025", formatPrice(0.20247232475232704))
        assertEquals("$0.00001234", formatPrice(0.0000123412))
        assertEquals("$0.5", formatPrice(0.5))
    }

    @Test
    fun amounts() {
        assertEquals("$672.1M", formatAmount(672_080_399.5))
        assertEquals("$1.3T", formatAmount(1.26e12))
        assertEquals("$3.1M", formatAmount(3_145_326.0))
        assertEquals("$1.0M", formatAmount(999_960.0))
        assertEquals("$999.9K", formatAmount(999_900.0))
        assertEquals("$812", formatAmount(812.4))
    }

    @Test
    fun percentages() {
        assertEquals("100%", formatPercent(100.0))
        assertEquals("12.5%", formatPercent(12.5))
        assertEquals("+100%", formatChange(1.0, 2.0))
        assertEquals("−25%", formatChange(4.0, 3.0))
        assertEquals("0%", formatChange(1.0, 1.000001))
    }

    @Test
    fun times() {
        assertEquals("10 Dec 2026, 20:32", formatTime(1_796_909_550_000, ZoneId.of("Asia/Jakarta")))
    }

    @Test
    fun timeLeft() {
        val zone = ZoneId.of("Asia/Jakarta")
        val now = 1_796_909_550_000 // 10 Dec 2026, 20:32:30
        val minute = 60_000L
        assertEquals("now", formatTimeLeft(now, now, zone))
        assertEquals("in 1 min", formatTimeLeft(now, now + 1, zone))
        assertEquals("in 59 min", formatTimeLeft(now, now + 59 * minute, zone))
        assertEquals("in 2 h", formatTimeLeft(now, now + 179 * minute, zone))
        assertEquals("tomorrow", formatTimeLeft(now, now + 25 * 60 * minute, zone))
        assertEquals("in 30 days", formatTimeLeft(now, now + 30 * 24 * 60 * minute, zone))
    }

    @Test
    fun timeLeftInParts() {
        val zone = ZoneId.of("Asia/Jakarta")
        val now = 1_796_909_550_000 // 10 Dec 2026, 20:32:30
        val hour = 3_600_000L
        assertEquals("Ready" to "", timeLeftParts(now, now, zone))
        assertEquals("30" to "min", timeLeftParts(now, now + hour / 2, zone))
        assertEquals("1" to "hour", timeLeftParts(now, now + hour, zone))
        assertEquals("1" to "day", timeLeftParts(now, now + 25 * hour, zone))
        assertEquals("30" to "days", timeLeftParts(now, now + 30 * 24 * hour, zone))
    }
}
