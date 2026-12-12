package com.thesis_capsule.capsule

import kotlin.math.min
import kotlin.math.roundToInt

/*
 * Points: a right claim earns points, a wrong one loses them, and a harder or longer claim counts for more.
 * Plain rules, no AI. Points have no money value and stay on this phone.
 */

private const val DAY_MS = 86_400_000L

/** A longer wait is a bigger promise: it counts more both ways. From sealing to the due time. */
fun timeMultiplier(sealedAt: Long, dueAt: Long): Double {
    val waited = dueAt - sealedAt
    return when {
        waited < DAY_MS -> 0.5
        waited <= 7 * DAY_MS -> 1.0
        waited <= 30 * DAY_MS -> 1.5
        else -> 2.0
    }
}

/**
 * What a right claim earns before the time multiplier: 10 for "goes up" or "goes down", and 10 plus half
 * the percentage for a target, at most 100. Null for a dollar target already met at sealing, which can't
 * earn or lose anything.
 */
fun Claim.basePoints(sealed: Double?): Double? = when (rule) {
    Rule.UP, Rule.DOWN -> 10.0
    Rule.RISES, Rule.FALLS -> min(10 + amount!! / 2, 100.0)
    Rule.REACHES -> when {
        sealed == null || !sealed.isFinite() || sealed <= 0 -> 10.0
        sealed >= amount!! -> null
        else -> min(10 + (amount / sealed - 1) * 100 / 2, 100.0)
    }
}

/** Points for one claim with [mark]. Wrong always costs 10 before the multiplier; anything else is 0. */
fun Claim.points(mark: Mark?, sealed: Double?, sealedAt: Long): Int {
    val base = basePoints(sealed) ?: return 0
    val sign = when (mark) {
        Mark.RIGHT -> base
        Mark.WRONG -> -10.0
        else -> return 0
    }
    // Half points round away from zero, so 52.5 is 53 and −7.5 is −8.
    val value = sign * timeMultiplier(sealedAt, dueAt)
    return if (value >= 0) (value + 1e-9).roundToInt() else -((-value + 1e-9).roundToInt())
}

/** A capsule's points from its marked claims, before the score's floor. Zero for the sample. */
fun Capsule.points(): Int = if (isSample) 0 else content.claims.withIndex().sumOf { (i, claim) ->
    claim.points(results[i]?.mark, claim.metric.of(content.numbers), content.createdAt)
}

/** Whether a capsule has any marked claim, so its points mean something. */
val Capsule.hasMarks get() = results.values.any { it.mark == Mark.RIGHT || it.mark == Mark.WRONG }

enum class Title(val label: String, val points: Int, val marked: Int = 0, val percentRight: Int = 0) {
    NEWCOMER("Newcomer", 0),
    WATCHER("Watcher", 50),
    ANALYST("Analyst", 150, marked = 10),
    SHARP("Sharp", 400, marked = 20, percentRight = 55),
    ORACLE("Oracle", 1_000, marked = 40, percentRight = 60);

    fun isMet(points: Int, record: Record) =
        points >= this.points && record.marked >= marked && record.right * 100 >= percentRight * record.marked

    val next get() = entries.getOrNull(ordinal + 1)
}

data class Score(val points: Int, val record: Record) {
    val title get() = Title.entries.last { it.isMet(points, record) }
    val next get() = title.next
    val pointsToNext get() = next?.let { maxOf(0, it.points - points) }

    /** How far from this title's points to the next title's, from 0 to 1. */
    val progress: Float get() {
        val next = next ?: return 1f
        return ((points - title.points).toFloat() / (next.points - title.points)).coerceIn(0f, 1f)
    }

    /** The hit rate in whole percent, or null with nothing marked. */
    val percentRight get() = if (record.marked == 0) null else (100.0 * record.right / record.marked).roundToInt()
}

/**
 * The score from every opened capsule except the sample. It starts at 0 and never goes below 0. Capsules
 * are added in the order their claims were due, one capsule at a time, so the result is always the same.
 */
fun List<Capsule>.score(): Score {
    val counted = filter { it.isOpen && !it.isSample }.sortedWith(compareBy({ it.lastDueAt }, { it.content.createdAt }, { it.id }))
    val points = counted.fold(0) { score, capsule -> maxOf(0, score + capsule.points()) }
    return Score(points, record())
}

/** "Goes up" and "goes down" on the same measure can't both be in one capsule: one of them must come true. */
fun opposes(a: Rule, b: Rule) = (a == Rule.UP && b == Rule.DOWN) || (a == Rule.DOWN && b == Rule.UP)

fun formatPoints(points: Int) = when {
    points > 0 -> "+$points points"
    points < 0 -> "−${-points} points"
    else -> "0 points"
}
