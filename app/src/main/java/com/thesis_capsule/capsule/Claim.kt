package com.thesis_capsule.capsule

import com.thesis_capsule.server.PastNumbers
import com.thesis_capsule.server.TokenNumbers
import com.thesis_capsule.ui.formatAmount
import com.thesis_capsule.ui.formatPercent
import com.thesis_capsule.ui.formatPrice
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class Metric(val label: String) {
    @SerialName("price") PRICE("Price"),
    @SerialName("market_cap") MARKET_CAP("Market cap"),
    @SerialName("volume") VOLUME("Volume"),
    @SerialName("pool") POOL("Pool size");

    fun format(value: Double): String = if (this == PRICE) formatPrice(value) else formatAmount(value)

    fun of(numbers: TokenNumbers): Double? = when (this) {
        PRICE -> numbers.price
        MARKET_CAP -> numbers.marketCap
        VOLUME -> numbers.volume7d
        POOL -> numbers.poolUsd
    }

    /** CoinGecko keeps no past pool sizes. */
    fun of(numbers: PastNumbers): Double? = when (this) {
        PRICE -> numbers.price
        MARKET_CAP -> numbers.marketCap
        VOLUME -> numbers.volume7d
        POOL -> null
    }
}

@Serializable
enum class Rule(val label: String) {
    @SerialName("up") UP("Goes up"),
    @SerialName("down") DOWN("Goes down"),
    @SerialName("rises") RISES("Rises at least"),
    @SerialName("falls") FALLS("Falls at least"),
    @SerialName("reaches") REACHES("Is at least");

    /** What the claim's amount means for this rule, if it has one. */
    val needsPercent get() = this == RISES || this == FALLS
    val needsValue get() = this == REACHES
}

/** One thing the user says will be true at [dueAt]. [amount] is a percentage or a dollar value. */
@Serializable
data class Claim(val metric: Metric, val rule: Rule, val amount: Double? = null, val dueAt: Long) {
    init {
        when {
            rule.needsPercent -> require(amount != null && amount > 0 && (rule != Rule.FALLS || amount <= 100))
            rule.needsValue -> require(amount != null && amount > 0)
            else -> require(amount == null)
        }
    }

    fun describe(): String = when (rule) {
        Rule.UP -> "${metric.label} goes up"
        Rule.DOWN -> "${metric.label} goes down"
        Rule.RISES -> "${metric.label} rises at least ${formatPercent(amount!!)}"
        Rule.FALLS -> "${metric.label} falls at least ${formatPercent(amount!!)}"
        Rule.REACHES -> "${metric.label} is at least ${metric.format(amount!!)}"
    }
}

@Serializable
enum class Mark(val label: String) {
    @SerialName("right") RIGHT("Right"),
    @SerialName("wrong") WRONG("Wrong"),
    @SerialName("not_due") NOT_DUE("Not due yet"),
    @SerialName("cant_check") CANT_CHECK("Can't check"),
}

/**
 * Marks a claim with fixed rules; no AI and no judgement.
 * [sealed] is the number saved at sealing and [due] the number for the due date. Only the due date
 * counts: a price that doubled earlier and fell back is wrong. No change is neither up nor down.
 */
fun Claim.mark(sealed: Double?, due: Double?, now: Long): Mark {
    if (now < dueAt) return Mark.NOT_DUE
    if (due == null || !due.isFinite() || due <= 0) return Mark.CANT_CHECK
    if (rule == Rule.REACHES) return markIf(atLeast(due, amount!!))
    if (sealed == null || !sealed.isFinite() || sealed <= 0) return Mark.CANT_CHECK
    return markIf(
        when (rule) {
            Rule.UP -> due > sealed
            Rule.DOWN -> due < sealed
            Rule.RISES -> atLeast(due, sealed * (1 + amount!! / 100))
            Rule.FALLS -> atLeast(sealed * (1 - amount!! / 100), due)
            Rule.REACHES -> error("handled above")
        },
    )
}

@Serializable
data class ClaimResult(
    val mark: Mark,
    val value: Double? = null,
    /** When CoinGecko's number is from. */
    val valueTime: Long? = null,
)

/**
 * Marks a claim on CoinGecko's [value] from [valueTime]. A number that is not newer than the one
 * saved at sealing ([sealedTime]) says nothing about what happened since, so it does not count.
 */
fun Claim.result(sealed: Double?, sealedTime: Long, value: Double?, valueTime: Long?, now: Long): ClaimResult {
    val usable = value?.takeIf { valueTime != null && valueTime > sealedTime }
    return ClaimResult(mark(sealed, usable, now), usable, valueTime.takeIf { usable != null })
}

/**
 * Whether [result] can be kept for good. CoinGecko's numbers arrive a few minutes late, so a mark
 * made right after the due time is checked again. Pool size has no past values: its first reading stays.
 */
fun Claim.isFinal(result: ClaimResult, now: Long): Boolean =
    (result.mark == Mark.RIGHT || result.mark == Mark.WRONG) &&
        (metric == Metric.POOL || now >= dueAt + SETTLING_MS)

const val SETTLING_MS = 15 * 60_000L

private fun markIf(isRight: Boolean) = if (isRight) Mark.RIGHT else Mark.WRONG

/** A tiny allowance so that rounding inside the computer can't turn "exactly doubled" into wrong. */
private fun atLeast(value: Double, target: Double) = value >= target - target * 1e-12
