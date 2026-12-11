package com.thesis_capsule.voice

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import java.io.File

const val MAX_RECORDING_MS = 30_000

/** Records speech to an .m4a file. */
class VoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var startedAt = 0L

    /** Throws if the microphone can't be used. [onLimit] runs when 30 seconds are reached. */
    fun start(file: File, onLimit: () -> Unit) {
        release()
        @Suppress("DEPRECATION")
        val new = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else MediaRecorder()
        recorder = new
        try {
            new.setAudioSource(MediaRecorder.AudioSource.MIC)
            new.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            new.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            new.setAudioChannels(1)
            new.setAudioSamplingRate(44_100)
            new.setAudioEncodingBitRate(64_000)
            new.setMaxDuration(MAX_RECORDING_MS)
            new.setOutputFile(file.path)
            new.setOnInfoListener { _, what, _ ->
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) onLimit()
            }
            new.prepare()
            new.start()
            startedAt = SystemClock.elapsedRealtime()
        } catch (e: Exception) {
            release()
            throw e
        }
    }

    /** How loud the voice was since the last call, from 0 to 1. */
    fun level(): Float = try {
        loudness(recorder?.maxAmplitude ?: 0)
    } catch (_: IllegalStateException) {
        0f
    }

    /** The length in milliseconds, or null if nothing usable was recorded. */
    fun stop(): Int? {
        val active = recorder ?: return null
        val length = (SystemClock.elapsedRealtime() - startedAt).toInt().coerceAtMost(MAX_RECORDING_MS)
        return try {
            active.stop()
            length.takeIf { it >= 500 }
        } catch (_: RuntimeException) {
            null // stop() throws when no sound was saved yet.
        } finally {
            release()
        }
    }

    fun release() {
        recorder?.release()
        recorder = null
    }
}

class VoicePlayer {
    private var player: MediaPlayer? = null

    /** How far the playback is, from 0 to 1. */
    val progress: Float get() = player?.let { it.currentPosition.toFloat() / it.duration.coerceAtLeast(1) } ?: 0f

    /** [onEnd] also runs when the file can't be played. */
    fun play(file: File, onEnd: () -> Unit) {
        stop()
        val new = MediaPlayer()
        player = new
        new.setOnCompletionListener { stop(); onEnd() }
        new.setOnErrorListener { _, _, _ -> stop(); onEnd(); true }
        try {
            new.setDataSource(file.path)
            new.prepare()
            new.start()
        } catch (_: Exception) {
            stop()
            onEnd()
        }
    }

    fun stop() {
        player?.release()
        player = null
    }
}
