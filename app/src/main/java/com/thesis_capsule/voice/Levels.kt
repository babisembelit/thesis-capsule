package com.thesis_capsule.voice

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.abs
import kotlin.math.pow

/** How tall to draw a sample peak of 0 to 32767, from 0 to 1. Quiet speech is lifted so that it shows. */
fun loudness(peak: Int): Float = (peak.coerceIn(0, 32_767) / 32_767f).pow(0.6f)

/**
 * Reads how loud [file] is on average in [count] equal steps, to draw it. The loudest step is 1.
 * Empty if the file can't be read.
 */
suspend fun readLevels(file: File, count: Int): List<Float> = withContext(Dispatchers.Default) {
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    try {
        extractor.setDataSource(file.path)
        extractor.selectTrack(0)
        val format = extractor.getTrackFormat(0)
        val duration = format.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(1)
        codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        codec.configure(format, null, null, 0)
        codec.start()

        val sums = LongArray(count)
        val counts = IntArray(count)
        val info = MediaCodec.BufferInfo()
        var isRead = false
        while (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM == 0) {
            ensureActive()
            if (!isRead) {
                val input = codec.dequeueInputBuffer(10_000)
                if (input >= 0) {
                    val size = extractor.readSampleData(codec.getInputBuffer(input)!!, 0)
                    isRead = size < 0
                    if (isRead) codec.queueInputBuffer(input, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    else codec.queueInputBuffer(input, 0, size, extractor.sampleTime, 0)
                    extractor.advance()
                }
            }
            val output = codec.dequeueOutputBuffer(info, 10_000)
            if (output < 0) continue
            val samples = codec.getOutputBuffer(output)!!.asShortBuffer()
            val perSecond = codec.outputFormat.run { getInteger(MediaFormat.KEY_SAMPLE_RATE) * getInteger(MediaFormat.KEY_CHANNEL_COUNT) }
            for (i in 0 until samples.remaining()) {
                val time = info.presentationTimeUs + i * 1_000_000L / perSecond
                val step = (time * count / duration).toInt()
                if (step !in sums.indices) continue
                sums[step] += abs(samples[i].toInt()).toLong()
                counts[step]++
            }
            codec.releaseOutputBuffer(output, false)
        }
        val averages = List(count) { if (counts[it] == 0) 0f else sums[it].toFloat() / counts[it] }
        // Below this it is only noise, which must not be blown up to look like speech.
        val loudest = averages.max().coerceAtLeast(150f)
        averages.map { it / loudest }
    } catch (_: IOException) {
        emptyList()
    } catch (_: IllegalStateException) { // Also what a broken file makes the decoder throw.
        emptyList()
    } catch (_: IllegalArgumentException) {
        emptyList()
    } finally {
        codec?.release()
        extractor.release()
    }
}
