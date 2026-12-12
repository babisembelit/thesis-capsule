package com.thesis_capsule.capsule

import android.app.Application
import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.thesis_capsule.ThesisCapsuleApp
import com.thesis_capsule.server.ServerException
import com.thesis_capsule.server.SuggestedClaim
import com.thesis_capsule.server.Suggestions
import com.thesis_capsule.server.TokenNumbers
import com.thesis_capsule.voice.VoicePlayer
import com.thesis_capsule.voice.VoiceRecorder
import com.thesis_capsule.voice.readLevels
import com.thesis_capsule.wallet.WalletApp
import com.thesis_capsule.wallet.WalletException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** CoinGecko has a new price about every 5 minutes, so anything sooner could not be marked. */
const val MIN_WAIT_MINUTES = 15L

const val MAX_CLAIMS = 5

/** One bar of the recording on the screen. */
const val LEVEL_STEP_MS = 500

fun LocalDateTime.toMillis(): Long = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

fun LocalDateTime.isTooSoon(now: LocalDateTime = LocalDateTime.now()) = isBefore(now.plusMinutes(MIN_WAIT_MINUTES))

/** A claim before it has a date: it is always checked when the capsule opens. */
data class DraftClaim(val metric: Metric, val rule: Rule, val amount: Double?) {
    fun toClaim(dueAt: Long) = Claim(metric, rule, amount, dueAt)
    fun describe() = toClaim(0).describe()

    /** A dollar target that is already met says nothing about the future. */
    fun isAlreadyMet(numbers: TokenNumbers) = rule == Rule.REACHES && (metric.of(numbers) ?: 0.0) >= amount!!
}

/** The claim already in [Draft.claims] that says the opposite of [claim], if any. */
fun Draft.opposite(claim: DraftClaim) = claims.find { it.metric == claim.metric && opposes(it.rule, claim.rule) }

private fun oppositeError(other: DraftClaim) =
    "This capsule already says \"${other.describe()}\", so it can't also say the opposite."

data class Draft(
    val numbers: TokenNumbers,
    val note: String = "",
    val recordingMs: Int? = null,
    val isRecording: Boolean = false,
    val opensAt: LocalDateTime = LocalDate.now().plusDays(1).atTime(9, 0),
    /** All checked when the capsule opens. */
    val claims: List<DraftClaim> = emptyList(),
    val isSuggesting: Boolean = false,
    /** AI's ideas that the user has not decided on yet. */
    val suggestions: Suggestions? = null,
    /** What the app is doing while it seals, in words. */
    val progress: String? = null,
    val error: String? = null,
) {
    val hasReason get() = note.isNotBlank() || recordingMs != null
    val canSeal get() = hasReason && claims.isNotEmpty() && !isRecording && !isSuggesting && progress == null
}

enum class SealCheck(val label: String) {
    CHECKING("Checking the seal…"),
    INTACT("Nothing has changed since it was sealed"),
    CHANGED("This capsule does not match its seal"),
    NOT_FOUND("Solana has no record of this seal yet"),
    UNKNOWN("Could not check the seal"),
}

/** What an open capsule shows beside its saved content. */
data class Findings(
    val seal: SealCheck = SealCheck.CHECKING,
    val now: TokenNumbers? = null,
    val marks: Map<Int, ClaimResult> = emptyMap(),
    val isLoading: Boolean = true,
    val error: String? = null,
)

class CapsuleViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as ThesisCapsuleApp
    private val server get() = app.server
    private val store get() = app.store
    private val recorder = VoiceRecorder(application)
    private val player = VoicePlayer()
    private val draftRecording = application.cacheDir.resolve("draft.m4a")
    private val settings = application.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private var findingsJob: Job? = null
    private var suggestJob: Job? = null
    private var levelsJob: Job? = null

    val dialogs get() = app.wallet.dialogs
    val address = app.wallet.address.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val capsules = store.capsules

    /** Sealed again each time the app starts, so that anyone can try opening it. */
    private val _sample = MutableStateFlow(sampleCapsule)
    val sample = _sample.asStateFlow()

    private val _draft = MutableStateFlow<Draft?>(null)
    val draft = _draft.asStateFlow()

    private val _findings = MutableStateFlow(Findings())
    val findings = _findings.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying = _isPlaying.asStateFlow()

    private val _walletError = MutableStateFlow<String?>(null)
    val walletError = _walletError.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                app.wallet.restore()
            } catch (e: WalletException) {
                Log.w(TAG, "wallet not restored", e)
            }
        }
        viewModelScope.launch {
            store.load()
            store.capsules.value.orEmpty().filter { it.sealedAt == null }.forEach { launch { confirm(it, tries = 1) } }
        }
    }

    // Wallet

    fun connect(host: ComponentActivity, other: WalletApp?) = walletAction { app.wallet.connect(host, other) }
    fun disconnect() = walletAction { app.wallet.disconnect() }

    private fun walletAction(action: suspend () -> Unit) {
        viewModelScope.launch {
            _walletError.value = null
            try {
                action()
            } catch (e: WalletException) {
                Log.w(TAG, "wallet failed", e)
                _walletError.value = e.message
            }
        }
    }

    // Making a capsule

    /** Keeps the current draft if it is for the same token. */
    fun startDraft(numbers: TokenNumbers) {
        if (_draft.value?.numbers?.id == numbers.id) return
        discardDraft()
        _draft.value = Draft(numbers)
    }

    private fun discardDraft() {
        suggestJob?.cancel()
        levelsJob?.cancel()
        recorder.release()
        stopPlaying()
        draftRecording.delete()
        _draft.value = null
    }

    private fun edit(change: (Draft) -> Draft) = _draft.update { it?.takeIf { it.progress == null }?.let(change) ?: it }

    fun setNote(note: String) {
        if (_draft.value?.recordingMs == null) dismissSuggestions()
        edit { it.copy(note = note.take(1_000), error = null) }
    }

    fun setOpensAt(time: LocalDateTime) = edit { it.copy(opensAt = time, error = null) }

    fun addClaim(claim: DraftClaim) = edit {
        it.opposite(claim)?.let { other -> it.copy(error = oppositeError(other)) } ?: it.copy(claims = it.claims + claim, error = null)
    }
    fun removeClaim(index: Int) = edit { it.copy(claims = it.claims.filterIndexed { i, _ -> i != index }) }

    // Suggested claims

    /** Whether the user has agreed to send recordings and notes to our server for AI. */
    private val _mayUseAi = MutableStateFlow(settings.getBoolean(MAY_USE_AI, false))
    val mayUseAi = _mayUseAi.asStateFlow()

    fun setMayUseAi(allowed: Boolean) {
        settings.edit { putBoolean(MAY_USE_AI, allowed) }
        _mayUseAi.value = allowed
    }

    /** Sends the recording, or the written note if there is none, and shows what AI makes of it. */
    fun suggestClaims() {
        val draft = _draft.value?.takeIf { mayUseAi.value && it.hasReason && !it.isRecording && it.progress == null } ?: return
        suggestJob?.cancel()
        edit { it.copy(isSuggesting = true, suggestions = null, error = null) }
        suggestJob = viewModelScope.launch {
            try {
                val recording = if (draft.recordingMs == null) null else withContext(Dispatchers.IO) { draftRecording.readBytes() }
                val suggestions = server.suggestClaims(draft.numbers, recording, draft.note)
                edit { it.copy(isSuggesting = false, suggestions = suggestions) }
            } catch (e: IOException) {
                Log.w(TAG, "no suggestions", e)
                edit { it.copy(isSuggesting = false, error = if (e is ServerException) e.message else "The recording could not be read.") }
            }
        }
    }

    /** Stops waiting for suggestions and removes those that are shown. */
    fun dismissSuggestions() {
        suggestJob?.cancel()
        edit { it.copy(isSuggesting = false, suggestions = null) }
    }

    /** Takes [suggestion] off the list, and adds [claim] if the user approved one. */
    fun decide(suggestion: SuggestedClaim, claim: DraftClaim?) = edit {
        val other = claim?.let(it::opposite)
        it.copy(
            claims = if (claim == null || claim in it.claims || other != null) it.claims else it.claims + claim,
            suggestions = it.suggestions?.copy(claims = it.suggestions.claims - suggestion),
            error = other?.let(::oppositeError),
        )
    }

    // Recording

    /** How loud each half second of the current recording is so far, from 0 to 1. */
    private val _levels = MutableStateFlow<List<Float>>(emptyList())
    val levels = _levels.asStateFlow()

    private fun followLevels() {
        levelsJob?.cancel()
        _levels.value = emptyList()
        val start = SystemClock.elapsedRealtime()
        levelsJob = viewModelScope.launch {
            while (true) {
                delay(80)
                val level = recorder.level()
                val step = (SystemClock.elapsedRealtime() - start) / LEVEL_STEP_MS
                _levels.update { if (step < it.size) it.dropLast(1) + maxOf(it.last(), level) else it + level }
            }
        }
    }

    fun startRecording() {
        stopPlaying()
        dismissSuggestions()
        try {
            recorder.start(draftRecording, onLimit = ::stopRecording)
            followLevels()
            edit { it.copy(isRecording = true, recordingMs = null, error = null) }
        } catch (e: Exception) {
            Log.w(TAG, "microphone failed", e)
            edit { it.copy(error = "The microphone could not start. You can type your reason instead.") }
        }
    }

    fun stopRecording() {
        if (_draft.value?.isRecording != true) return
        levelsJob?.cancel()
        val length = recorder.stop()
        edit {
            it.copy(
                isRecording = false,
                recordingMs = length,
                error = if (length == null) "That recording was too short. Please try again." else null,
            )
        }
    }

    fun deleteRecording() {
        stopPlaying()
        dismissSuggestions()
        draftRecording.delete()
        edit { it.copy(recordingMs = null) }
    }

    fun microphoneDenied() = edit {
        it.copy(error = "Without the microphone permission you can still type your reason.")
    }

    fun seal(host: ComponentActivity, onSealed: (String) -> Unit) {
        val draft = _draft.value?.takeIf { it.canSeal } ?: return
        if (draft.opensAt.isTooSoon()) {
            _draft.update { it?.copy(error = "The opening time must be at least $MIN_WAIT_MINUTES minutes from now.") }
            return
        }
        stopPlaying()
        fun progress(text: String) = _draft.update { it?.copy(progress = text, error = null) }
        progress("Getting today's numbers…")
        viewModelScope.launch {
            try {
                val owner = address.value ?: run {
                    progress("Connect your wallet…")
                    app.wallet.connect(host)
                }
                progress("Getting today's numbers…")
                val numbers = server.token(draft.numbers.id)
                val opensAt = draft.opensAt.toMillis()
                val claims = draft.claims.map { it.toClaim(opensAt) }
                claims.find { it.metric.of(numbers) == null }?.let {
                    throw ServerException("CoinGecko has no ${it.metric.label.lowercase()} for this token right now. Remove that claim, or try later.")
                }
                val now = System.currentTimeMillis()

                val recording = draftRecording.takeIf { draft.recordingMs != null }
                val content = CapsuleContent(
                    id = randomHex(8),
                    owner = owner,
                    numbers = numbers,
                    note = draft.note.trim(),
                    audioSha256 = recording?.let { file -> withContext(Dispatchers.IO) { sha256(file.readBytes()) } },
                    claims = claims,
                    createdAt = now,
                    opensAt = opensAt,
                    salt = randomHex(32),
                )
                val unsigned = server.prepareSeal(owner, content.fingerprint())
                progress("Approve the seal in your wallet…")
                val signed = app.wallet.sign(host, unsigned)
                progress("Sealing on Solana devnet…")
                val capsule = Capsule(content, signature = server.submitSeal(signed))
                store.add(capsule, recording)
                Log.i(TAG, "sealed ${capsule.signature}")
                discardDraft()
                onSealed(capsule.id)
                confirm(capsule, tries = 20)
            } catch (e: WalletException) {
                fail(e)
            } catch (e: IOException) {
                fail(e)
            }
        }
    }

    private fun fail(e: Exception) {
        Log.w(TAG, "sealing failed", e)
        _draft.update { it?.copy(progress = null, error = e.message) }
    }

    /** Waits for Solana to confirm the seal, then saves when it did. */
    private suspend fun confirm(capsule: Capsule, tries: Int) {
        repeat(tries) { attempt ->
            if (attempt > 0) delay(1_500)
            val proof = try {
                server.sealProof(capsule.signature)
            } catch (e: ServerException) {
                return@repeat
            }
            if (proof.status == "confirmed" && proof.blockTime != null) {
                store.update(capsule.id) { it.copy(sealedAt = proof.blockTime * 1_000) }
                return
            }
        }
    }

    // Opening a capsule

    fun open(id: String) {
        if (id == sampleCapsule.id) {
            _sample.value = openedSample(System.currentTimeMillis())
            return check(id)
        }
        viewModelScope.launch {
            app.reminders.clear(id)
            store.update(id) { it.copy(openedAt = it.openedAt ?: System.currentTimeMillis()) }
            check(id)
        }
    }

    /** Checks the seal, reads today's numbers and marks every claim that is due. */
    fun check(id: String) {
        findingsJob?.cancel()
        _findings.value = Findings()
        findingsJob = viewModelScope.launch {
            val all = store.capsules.first { it != null }!! + sample.value
            val capsule = all.find { it.id == id }?.takeIf { it.isOpen } ?: return@launch
            if (!capsule.isSample) launch {
                val seal = checkSeal(capsule)
                _findings.update { it.copy(seal = seal) }
            }
            try {
                val now = server.token(capsule.content.numbers.id)
                _findings.update { it.copy(now = now) }
                val marks = app.marker.mark(capsule, today = { now })
                _findings.update { it.copy(marks = marks, isLoading = false) }
            } catch (e: ServerException) {
                _findings.update { it.copy(isLoading = false, error = e.message) }
            }
        }
    }

    private suspend fun checkSeal(capsule: Capsule): SealCheck {
        val content = capsule.content
        val audioMatches = content.audioSha256 == null || withContext(Dispatchers.IO) {
            val file = store.audio(content.id)
            file.exists() && sha256(file.readBytes()) == content.audioSha256
        }
        if (!audioMatches) return SealCheck.CHANGED
        val proof = try {
            server.sealProof(capsule.signature)
        } catch (e: ServerException) {
            return SealCheck.UNKNOWN
        }
        return when {
            proof.status != "confirmed" -> SealCheck.NOT_FOUND
            proof.memo == MEMO_PREFIX + content.fingerprint() && content.owner in proof.signers -> SealCheck.INTACT
            else -> SealCheck.CHANGED
        }
    }

    // Playing a recording

    /** Plays the draft's recording, or that of capsule [id]. */
    fun play(id: String? = null) {
        _isPlaying.value = true
        player.play(if (id == null) draftRecording else store.audio(id)) { _isPlaying.value = false }
    }

    val playProgress get() = player.progress

    /** The shape of the draft's recording, or that of capsule [id], as [count] steps from 0 to 1. */
    suspend fun shape(id: String?, count: Int) = readLevels(if (id == null) draftRecording else store.audio(id), count)

    fun stopPlaying() {
        player.stop()
        _isPlaying.value = false
    }

    override fun onCleared() {
        recorder.release()
        player.stop()
    }

    private companion object {
        const val TAG = "ThesisCapsule"
        const val MAY_USE_AI = "may_use_ai"
    }
}
