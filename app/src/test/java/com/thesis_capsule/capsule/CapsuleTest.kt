package com.thesis_capsule.capsule

import com.thesis_capsule.server.TokenNumbers
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CapsuleTest {
    private val content = CapsuleContent(
        id = "a1",
        owner = "wallet",
        numbers = TokenNumbers(
            id = "bonk", symbol = "BONK", name = "Bonk", image = "https://example.com/a.jpg", rank = 160,
            solanaAddress = "Dez", time = 1, price = 0.000001895253935498403, marketCap = 166757629.9,
            volume7d = 23736090.0, poolUsd = 1311387.8, poolTime = 2,
        ),
        note = "Volume is growing 📈",
        audioSha256 = "ff",
        claims = listOf(Claim(Metric.PRICE, Rule.RISES, 100.0, 50), Claim(Metric.VOLUME, Rule.UP, dueAt = 50)),
        createdAt = 10,
        opensAt = 50,
        salt = "00",
    )

    @Test
    fun `the fingerprint is a SHA-256 that stays the same for the same capsule`() {
        assertTrue(content.fingerprint().matches(Regex("[0-9a-f]{64}")))
        assertEquals(content.fingerprint(), content.copy().fingerprint())
        // Pinned: if this changes, capsules that are already sealed would look edited.
        assertEquals("964e8c79cfb8e107e36a02762c5c7d3bef53fa42ef20373ce3cc33f9af90bacd", content.fingerprint())
    }

    @Test
    fun `the fingerprint survives saving and loading`() {
        val loaded = Json.decodeFromString<CapsuleContent>(Json.encodeToString(content))
        assertEquals(content.fingerprint(), loaded.fingerprint())
    }

    @Test
    fun `every protected field changes the fingerprint`() {
        val numbers = content.numbers
        val (first, second) = content.claims
        val edits = listOf(
            content.copy(id = "a2"),
            content.copy(owner = "other"),
            content.copy(note = "Volume is growing"),
            content.copy(audioSha256 = "fe"),
            content.copy(audioSha256 = null),
            content.copy(createdAt = 11),
            content.copy(opensAt = 51),
            content.copy(salt = "01"),
            content.copy(claims = listOf(first)),
            content.copy(claims = listOf(second, first)),
            content.copy(claims = listOf(first.copy(metric = Metric.POOL), second)),
            content.copy(claims = listOf(first.copy(rule = Rule.FALLS), second)),
            content.copy(claims = listOf(first.copy(amount = 99.0), second)),
            content.copy(claims = listOf(first.copy(dueAt = 49), second)),
            content.copy(numbers = numbers.copy(id = "bonk2")),
            content.copy(numbers = numbers.copy(symbol = "B")),
            content.copy(numbers = numbers.copy(name = "B")),
            content.copy(numbers = numbers.copy(solanaAddress = null)),
            content.copy(numbers = numbers.copy(time = 3)),
            content.copy(numbers = numbers.copy(price = 0.0000019)),
            content.copy(numbers = numbers.copy(marketCap = null)),
            content.copy(numbers = numbers.copy(volume7d = 1.0)),
            content.copy(numbers = numbers.copy(poolUsd = 1.0)),
            content.copy(numbers = numbers.copy(poolTime = 3)),
        ).map { it.fingerprint() }
        assertEquals(edits.size + 1, (edits + content.fingerprint()).toSet().size)
    }

    @Test
    fun `text can't be moved between fields`() {
        val a = content.copy(note = "x\naudioSha256=2:ff", audioSha256 = null)
        val b = content.copy(note = "x", audioSha256 = "ff")
        assertFalse(a.fingerprint() == b.fingerprint())
        assertFalse(content.copy(audioSha256 = null).fingerprint() == content.copy(audioSha256 = "none").fingerprint())
    }

    @Test
    fun `opening before the date counts as early`() {
        val sealed = Capsule(content, "sig")
        assertFalse(sealed.isOpen)
        assertFalse(sealed.openedEarly)
        assertTrue(sealed.copy(openedAt = 49).openedEarly)
        assertFalse(sealed.copy(openedAt = 50).openedEarly)
    }
}
