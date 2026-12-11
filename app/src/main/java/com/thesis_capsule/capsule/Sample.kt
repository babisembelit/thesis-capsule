package com.thesis_capsule.capsule

import com.thesis_capsule.server.PastNumbers
import com.thesis_capsule.server.TokenNumbers

private const val SAMPLE_ID = "sample"

/**
 * An example for people who can't wait weeks for their own capsule to open. It was written later
 * and never sealed, and the app says so. The numbers are CoinGecko's real past numbers, read on
 * 10 December 2026, and its claims are marked by the same code as everyone else's.
 */
val sampleCapsule = Capsule(
    content = CapsuleContent(
        id = SAMPLE_ID,
        owner = "",
        numbers = TokenNumbers(
            id = "jupiter-exchange-solana",
            symbol = "JUP",
            name = "Jupiter",
            image = "https://coin-images.coingecko.com/coins/images/34188/large/jup.png?1704266489",
            solanaAddress = "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN",
            time = 1_794_016_800_000, // 7 November 2026, 02:00 UTC
            price = 0.24291544710232058,
            marketCap = 806_326_054.3772126,
            volume7d = 45_436_249.80868088,
        ),
        note = "More people will trade JUP this month. I think volume goes up, and the price rises at least 10%.",
        claims = listOf(
            Claim(Metric.VOLUME, Rule.UP, dueAt = SAMPLE_OPENS_AT),
            Claim(Metric.PRICE, Rule.RISES, 10.0, SAMPLE_OPENS_AT),
        ),
        createdAt = 1_794_016_800_000,
        opensAt = SAMPLE_OPENS_AT,
        salt = "",
    ),
    signature = "",
)

private const val SAMPLE_OPENS_AT = 1_796_608_800_000 // 7 December 2026, 02:00 UTC

/** CoinGecko's numbers for the sample's opening time. */
private val sampleOutcome = PastNumbers(
    time = SAMPLE_OPENS_AT,
    price = 0.21061666416409022,
    marketCap = 699_114_468.9534197,
    volume7d = 54_216_698.39895047,
)

val Capsule.isSample get() = id == SAMPLE_ID

/** The sample as it looks once opened at [now], marked by the usual rules. */
fun openedSample(now: Long): Capsule = sampleCapsule.copy(
    openedAt = now,
    results = sampleCapsule.content.claims.withIndex().associate { (index, claim) ->
        val sealed = sampleCapsule.content.numbers
        index to claim.result(claim.metric.of(sealed), sealed.time, claim.metric.of(sampleOutcome), sampleOutcome.time, now)
    },
)
