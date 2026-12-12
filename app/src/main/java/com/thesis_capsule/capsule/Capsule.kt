package com.thesis_capsule.capsule

import com.thesis_capsule.server.TokenNumbers
import kotlinx.serialization.Serializable
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Everything the seal protects. Changing any of it after sealing changes the fingerprint.
 * [salt] is random and never leaves the phone, so nobody can guess the note from the fingerprint.
 */
@Serializable
data class CapsuleContent(
    val id: String,
    /** The wallet that signs the seal. */
    val owner: String,
    /** The token and its CoinGecko numbers when the capsule was sealed. */
    val numbers: TokenNumbers,
    val note: String,
    /** SHA-256 of the voice recording, if there is one. */
    val audioSha256: String? = null,
    val claims: List<Claim>,
    val createdAt: Long,
    val opensAt: Long,
    val salt: String,
) {
    /** SHA-256 over every field. Each value carries its length, so two capsules can't look the same. */
    fun fingerprint(): String {
        val text = buildString {
            fun field(name: String, value: Any?) {
                // A number's exact bits: its decimal text can differ between Android versions.
                val string = if (value is Double) value.toBits().toULong().toString(16) else value?.toString()
                if (string == null) append("$name=none\n")
                else append("$name=${string.encodeToByteArray().size}:$string\n")
            }
            field("format", "thesis-capsule:v1")
            field("id", id)
            field("owner", owner)
            field("token.id", numbers.id)
            field("token.symbol", numbers.symbol)
            field("token.name", numbers.name)
            field("token.solanaAddress", numbers.solanaAddress)
            field("numbers.time", numbers.time)
            field("numbers.price", numbers.price)
            field("numbers.marketCap", numbers.marketCap)
            field("numbers.volume7d", numbers.volume7d)
            field("numbers.poolUsd", numbers.poolUsd)
            field("numbers.poolTime", numbers.poolTime)
            field("note", note)
            field("audioSha256", audioSha256)
            field("claims", claims.size)
            claims.forEachIndexed { i, claim ->
                field("claim.$i.metric", claim.metric.name)
                field("claim.$i.rule", claim.rule.name)
                field("claim.$i.amount", claim.amount)
                field("claim.$i.dueAt", claim.dueAt)
            }
            field("createdAt", createdAt)
            field("opensAt", opensAt)
            field("salt", salt)
        }
        return sha256(text.encodeToByteArray())
    }
}

/** A sealed capsule: the protected [content], and what happened to it since. */
@Serializable
data class Capsule(
    val content: CapsuleContent,
    /** The Solana devnet transaction that holds the fingerprint. */
    val signature: String,
    /** When Solana confirmed the seal, in milliseconds. */
    val sealedAt: Long? = null,
    val openedAt: Long? = null,
    /** Final marks by claim index, with the number each was marked on. */
    val results: Map<Int, ClaimResult> = emptyMap(),
) {
    val id get() = content.id
    val isOpen get() = openedAt != null
    val openedEarly get() = openedAt != null && openedAt < content.opensAt
}

/** How often the user's claims came true. */
data class Record(val right: Int, val wrong: Int, val unmarked: Int) {
    val marked get() = right + wrong
}

/** Only open capsules count: a closed one must not give away its marks. */
fun List<Capsule>.record(): Record {
    val opened = filter { it.isOpen && !it.isSample }
    val marks = opened.flatMap { it.results.values }.map { it.mark }
    val right = marks.count { it == Mark.RIGHT }
    val wrong = marks.count { it == Mark.WRONG }
    return Record(right, wrong, opened.sumOf { it.content.claims.size } - right - wrong)
}

/** When the last claim is due. */
val Capsule.lastDueAt get() = content.claims.maxOf { it.dueAt }

/**
 * Open, and nothing left to wait for: every claim has its mark, or is past due and settled. A claim
 * that is past due without a mark by then had no CoinGecko number, so it can't be checked.
 * A capsule opened early stays out of the archive until its claims are due.
 */
fun Capsule.isFinished(now: Long): Boolean = isOpen &&
    content.claims.indices.all { results[it] != null || now >= content.claims[it].dueAt + SETTLING_MS }

/** The day a finished capsule ended: when its last claim was due, or when it was opened, if later. */
val Capsule.finishedAt get() = maxOf(lastDueAt, openedAt ?: 0L)

enum class Outcome { RIGHT, WRONG, MIXED, CANT_CHECK }

/** How a finished capsule ended, and its counts. Claims without a mark are the ones that can't be checked. */
data class Ending(val right: Int, val wrong: Int, val unchecked: Int) {
    val outcome get() = when {
        right > 0 && wrong > 0 -> Outcome.MIXED
        right > 0 -> Outcome.RIGHT
        wrong > 0 -> Outcome.WRONG
        else -> Outcome.CANT_CHECK
    }
}

fun Capsule.ending(): Ending {
    val marks = results.values.map { it.mark }
    val right = marks.count { it == Mark.RIGHT }
    val wrong = marks.count { it == Mark.WRONG }
    return Ending(right, wrong, content.claims.size - right - wrong)
}

/** The home page's groups. Waiting soonest first, finished newest first. The sample is in neither. */
data class Groups(val waiting: List<Capsule>, val finished: List<Capsule>)

fun List<Capsule>.groups(now: Long): Groups {
    val (finished, waiting) = filter { !it.isSample }.partition { it.isFinished(now) }
    return Groups(
        waiting.sortedBy { if (it.isOpen) it.lastDueAt else it.content.opensAt },
        finished.sortedByDescending { it.finishedAt },
    )
}

const val MEMO_PREFIX = "thesis-capsule:v1:"

fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).toHex()

fun randomHex(bytes: Int): String = ByteArray(bytes).also(SecureRandom()::nextBytes).toHex()

private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
