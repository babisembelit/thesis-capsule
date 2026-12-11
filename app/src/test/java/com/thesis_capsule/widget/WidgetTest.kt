package com.thesis_capsule.widget

import com.thesis_capsule.capsule.openedSample
import com.thesis_capsule.capsule.sampleCapsule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class WidgetTest {
    private fun at(text: String) = Instant.parse(text).toEpochMilli()
    private fun opens(now: String, at: String) = opensText(at(now), at(at), ZoneOffset.UTC)

    @Test
    fun `counts whole days and names the date`() {
        assertEquals("30 days left, opens 9 Jan 2027", opens("2026-12-10T22:00:00Z", "2027-01-09T09:00:00Z"))
        assertEquals("2 days left, opens 12 Dec 2026", opens("2026-12-10T22:00:00Z", "2026-12-12T01:00:00Z"))
        assertEquals("Opens 11 Dec 2026, 23:00", opens("2026-12-10T22:00:00Z", "2026-12-11T23:00:00Z"))
        assertEquals("Ready to open", opens("2026-12-10T22:00:00Z", "2026-12-10T22:00:00Z"))
    }

    @Test
    fun `shows the closed capsule that opens first`() {
        fun capsule(id: String, opensAt: Long) = sampleCapsule.copy(content = sampleCapsule.content.copy(id = id, opensAt = opensAt))
        val opened = openedSample(now = 5)
        assertEquals("b", listOf(opened, capsule("a", 9), capsule("b", 3)).nextToOpen()?.id)
        assertNull(listOf(opened).nextToOpen())
    }

    @Test
    fun `hides the claim when asked`() {
        assertEquals("Volume goes up +1 more", claimText(sampleCapsule, showClaim = true))
        assertEquals("2 claims sealed", claimText(sampleCapsule, showClaim = false))
    }

    @Test
    fun `moves the seal one step each day`() {
        fun passed(now: String, opens: String = "2027-01-09T09:00:00Z") = timePassed(at("2026-12-10T22:00:00Z"), at(now), at(opens), ZoneOffset.UTC)
        assertEquals(0f, passed("2026-12-10T22:00:00Z"), 0.001f)
        assertEquals(0.5f, passed("2026-12-25T01:00:00Z"), 0.001f)
        assertEquals(0.5f, passed("2026-12-25T23:00:00Z"), 0.001f)
        assertEquals(0.94f, passed("2027-01-09T08:00:00Z"), 0.001f)
        assertEquals(1f, passed("2027-01-09T09:00:00Z"), 0.001f)
        assertEquals(0f, passed("2026-12-10T22:30:00Z", opens = "2026-12-10T23:00:00Z"), 0.001f)
    }

    @Test
    fun `says what is left under the bar`() {
        fun labels(now: String) = barLabels(at(now), at("2027-01-09T09:00:00Z"), ZoneOffset.UTC)
        assertEquals("12 days left" to "9 Jan", labels("2026-12-28T22:00:00Z"))
        assertEquals("1 day left" to "9 Jan", labels("2027-01-08T22:00:00Z"))
        assertEquals("Opens today" to "09:00", labels("2027-01-09T08:00:00Z"))
        assertEquals("Ready to open" to "", labels("2027-01-09T09:00:00Z"))
    }

    @Test
    fun `names the day of an older price`() {
        fun time(now: String) = shortTime(at(now), at("2026-12-11T16:01:00Z"), ZoneOffset.UTC)
        assertEquals("16:01", time("2026-12-11T23:00:00Z"))
        assertEquals("11 Dec", time("2026-12-12T01:00:00Z"))
    }
}
