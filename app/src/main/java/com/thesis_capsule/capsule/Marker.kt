package com.thesis_capsule.capsule

import com.thesis_capsule.server.PastNumbers
import com.thesis_capsule.server.Server
import com.thesis_capsule.server.TokenNumbers

/** Marks a capsule's claims with CoinGecko's numbers and saves the marks that are final. */
class Marker(private val server: Server, private val store: CapsuleStore) {

    /** [today] gives today's numbers. It is only asked for a pool size, which has no past values. */
    suspend fun mark(capsule: Capsule, today: suspend () -> TokenNumbers): Map<Int, ClaimResult> {
        val sealedNumbers = capsule.content.numbers
        val past = mutableMapOf<Long, PastNumbers>()
        val now = System.currentTimeMillis()
        val marks = capsule.content.claims.withIndex().associate { (index, claim) ->
            val sealed = claim.metric.of(sealedNumbers)
            index to (capsule.results[index] ?: when {
                now < claim.dueAt -> ClaimResult(Mark.NOT_DUE)
                claim.metric == Metric.POOL -> today().let {
                    claim.result(sealed, sealedNumbers.poolTime ?: sealedNumbers.time, it.poolUsd, it.poolTime, now)
                }
                else -> past.getOrPut(claim.dueAt) { server.tokenAt(sealedNumbers.id, claim.dueAt) }.let {
                    claim.result(sealed, sealedNumbers.time, claim.metric.of(it), it.time, now)
                }
            })
        }
        val final = marks.filter { (index, result) -> capsule.content.claims[index].isFinal(result, now) }
        store.update(capsule.id) { it.copy(results = final + it.results) }
        return marks
    }
}
