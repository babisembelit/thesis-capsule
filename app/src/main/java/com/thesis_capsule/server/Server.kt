package com.thesis_capsule.server

import com.thesis_capsule.BuildConfig
import com.thesis_capsule.capsule.Metric
import com.thesis_capsule.capsule.Rule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import android.util.Log
import okhttp3.ConnectionPool
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.ConnectException
import java.net.UnknownHostException
import java.time.Duration
import java.time.LocalDate
import java.util.Base64
import java.util.concurrent.TimeUnit

/** The message is written for the user. */
class ServerException(message: String) : IOException(message)

@Serializable
data class TokenSummary(
    val id: String,
    val symbol: String,
    val name: String,
    val image: String? = null,
    val rank: Int? = null,
)

/** CoinGecko's numbers at [time], in US dollars. Null means CoinGecko has no value. */
@Serializable
data class TokenNumbers(
    val id: String,
    val symbol: String,
    val name: String,
    val image: String? = null,
    val rank: Int? = null,
    val solanaAddress: String? = null,
    val time: Long,
    val price: Double,
    val marketCap: Double? = null,
    val volume7d: Double? = null,
    val poolUsd: Double? = null,
    val poolTime: Long? = null,
)

@Serializable
data class Price(val price: Double, val time: Long)

/** CoinGecko's last numbers before a past date, from [time]. Null means CoinGecko has none. */
@Serializable
data class PastNumbers(
    val time: Long? = null,
    val price: Double? = null,
    val marketCap: Double? = null,
    val volume7d: Double? = null,
)

@Serializable
data class SuggestedClaim(
    val metric: Metric,
    val rule: Rule,
    val amount: Double? = null,
    /** The user's own words behind it. */
    val quote: String? = null,
)

/** What AI understood from a recording or a note. Nothing here counts until the user approves it. */
@Serializable
data class Suggestions(
    /** What was heard. Empty if there were no words. */
    val transcript: String,
    val claims: List<SuggestedClaim>,
    /** The user's words that CoinGecko's numbers can't check. */
    val skipped: List<String>,
    /** The day the user named, as YYYY-MM-DD. */
    val date: String? = null,
)

@Serializable
data class SealProof(
    val status: String,
    val slot: Long? = null,
    val blockTime: Long? = null,
    val feePayer: String? = null,
    val signers: List<String> = emptyList(),
    val memo: String? = null,
)

/** Our own server: CoinGecko data, and the devnet seal whose fee it pays. The app holds no keys. */
class Server(
    baseUrl: String = BuildConfig.SERVER_URL,
    // A short keep-alive: after the phone sleeps, an old connection may be dead without knowing it.
    private val http: OkHttpClient = OkHttpClient.Builder().connectionPool(ConnectionPool(5, 1, TimeUnit.MINUTES)).build(),
) {
    @Serializable private data class SearchResponse(val tokens: List<TokenSummary>)
    @Serializable private data class SuggestRequest(
        val name: String,
        val symbol: String,
        val today: String,
        val audio: String? = null,
        val text: String? = null,
    )
    @Serializable private data class PrepareRequest(val owner: String, val fingerprint: String)
    @Serializable private data class PrepareResponse(val transaction: String)
    @Serializable private data class SubmitRequest(val transaction: String)
    @Serializable private data class SubmitResponse(val signature: String)
    @Serializable private data class ErrorResponse(val error: String)

    private val base: HttpUrl by lazy { baseUrl.toHttpUrl() }
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * The server answers a read in about a second. On a phone, a request now and then gets stuck on the
     * way, so the first try gives up early and a second one goes out on a fresh connection.
     */
    private val quickHttp by lazy { http.newBuilder().connectTimeout(Duration.ofSeconds(5)).readTimeout(Duration.ofSeconds(5)).build() }

    /** AI can take longer than the usual 10 seconds. */
    private val patientHttp by lazy { http.newBuilder().readTimeout(Duration.ofSeconds(45)).build() }

    suspend fun searchTokens(query: String): List<TokenSummary> =
        call<SearchResponse>(listOf("v1", "tokens"), query = "q" to query).tokens

    suspend fun token(id: String): TokenNumbers = call(listOf("v1", "tokens", id))

    suspend fun price(id: String): Price = call(listOf("v1", "tokens", id, "price"))

    suspend fun tokenAt(id: String, time: Long): PastNumbers =
        call(listOf("v1", "tokens", id, "at", time.toString()))

    /** Asks AI for claims from a [recording], or from a written [note]. The server keeps no copy. */
    suspend fun suggestClaims(token: TokenNumbers, recording: ByteArray?, note: String): Suggestions {
        val audio = recording?.let { Base64.getEncoder().encodeToString(it) }
        val body = SuggestRequest(token.name, token.symbol, LocalDate.now().toString(), audio, note.takeIf { audio == null })
        return call(listOf("v1", "claims"), json.encodeToString(body), http = patientHttp)
    }

    /** An unsigned transaction for [owner] to sign in their wallet. */
    suspend fun prepareSeal(owner: String, fingerprint: String): ByteArray {
        val body = json.encodeToString(PrepareRequest(owner, fingerprint))
        return Base64.getDecoder().decode(call<PrepareResponse>(listOf("v1", "seal", "prepare"), body).transaction)
    }

    /** Sends the wallet-signed transaction and returns its Solana signature. */
    suspend fun submitSeal(signedTransaction: ByteArray): String {
        val body = json.encodeToString(SubmitRequest(Base64.getEncoder().encodeToString(signedTransaction)))
        return call<SubmitResponse>(listOf("v1", "seal", "submit"), body).signature
    }

    suspend fun sealProof(signature: String): SealProof = call(listOf("v1", "seal", signature))

    private suspend inline fun <reified T> call(
        path: List<String>,
        body: String? = null,
        query: Pair<String, String>? = null,
        http: OkHttpClient = this.http,
    ): T {
        val url = base.newBuilder()
            .apply { path.forEach(::addPathSegment) }
            .apply { query?.let { addQueryParameter(it.first, it.second) } }
            .build()
        val text = send(url, body, http)
        return try {
            json.decodeFromString(text)
        } catch (e: SerializationException) {
            throw ServerException("The server sent an answer the app can't read")
        }
    }

    private suspend fun send(url: HttpUrl, body: String?, http: OkHttpClient): String = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url)
            .apply { body?.let { post(it.toRequestBody("application/json".toMediaType())) } }
            .build()
        val started = System.currentTimeMillis()
        val response = try {
            connecting { (if (body == null && http === this@Server.http) quickHttp else http).newCall(request).execute() }
        } catch (e: IOException) {
            Log.w(TAG, "Request failed after ${System.currentTimeMillis() - started} ms: ${url.encodedPath} ${e.javaClass.simpleName} ${e.message}")
            if (body != null) throw ServerException("Can't reach the server. Check your connection.").initCause(e)
            // Reading is safe to repeat. The connection used may have been dead, so start with fresh ones.
            http.connectionPool.evictAll()
            try {
                connecting { http.newCall(request).execute() }
            } catch (e: IOException) {
                Log.w(TAG, "Request failed again: ${url.encodedPath} ${e.javaClass.simpleName} ${e.message}")
                throw ServerException("Can't reach the server. Check your connection.").initCause(e)
            }
        }
        response.use {
            val text = it.body.string()
            if (!it.isSuccessful) {
                val reason = runCatching { json.decodeFromString<ErrorResponse>(text).error }.getOrNull()
                throw ServerException(reason ?: "Server error ${it.code}")
            }
            text
        }
    }

    /**
     * Tries again for a moment if there was no connection, as the phone may need a little time to give
     * it back to an app that returns to the screen. Nothing was sent in these cases, so nothing happens twice.
     */
    private companion object {
        const val TAG = "ThesisCapsule"
    }

    private suspend fun <T> connecting(action: () -> T): T {
        repeat(3) {
            try {
                return action()
            } catch (_: UnknownHostException) {
            } catch (_: ConnectException) {
            }
            delay(700)
        }
        return action()
    }
}
