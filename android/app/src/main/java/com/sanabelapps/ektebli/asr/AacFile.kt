package com.sanabelapps.ektebli.asr

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile

/**
 * Keeps a recording, about 14 MB an hour. ADTS and not MP4: each frame stands alone, so what is written is safe if
 * the app is killed, and a continued note just goes on at the end of its file.
 */
class AacFile(file: File) : AutoCloseable {
    /** Length of what the file held before, then of all of it. */
    var seconds = seconds(file)
        private set
    private val out = FileOutputStream(file, true)
    private val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
    private val info = MediaCodec.BufferInfo()
    private var samples = 0L
    private var closed = false

    init {
        codec.configure(
            MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, Engine.SAMPLE_RATE, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 32_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 8192)
            },
            null, null, MediaCodec.CONFIGURE_FLAG_ENCODE,
        )
        codec.start()
    }

    @Synchronized
    fun write(pcm: FloatArray, n: Int) {
        if (closed) return
        var at = 0
        while (at < n) {
            val i = codec.dequeueInputBuffer(20_000)
            if (i >= 0) {
                val b = codec.getInputBuffer(i)!!
                val m = minOf(n - at, b.remaining() / 2)
                for (k in 0 until m) (pcm[at + k].coerceIn(-1f, 1f) * 32767).toInt().let { b.put(it.toByte()); b.put((it shr 8).toByte()) }
                codec.queueInputBuffer(i, 0, m * 2, samples * 1_000_000 / Engine.SAMPLE_RATE, 0)
                samples += m
                at += m
            }
            drain(false)
        }
        seconds += n.toDouble() / Engine.SAMPLE_RATE
    }

    private fun drain(toEnd: Boolean) {
        while (true) {
            val i = codec.dequeueOutputBuffer(info, if (toEnd) 100_000 else 0)
            if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) continue
            if (i < 0) return
            if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                val frame = ByteArray(info.size + 7)
                header(frame)
                codec.getOutputBuffer(i)!!.apply { position(info.offset) }.get(frame, 7, info.size)
                out.write(frame)
            }
            codec.releaseOutputBuffer(i, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
        }
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        runCatching {
            val i = codec.dequeueInputBuffer(200_000)
            if (i >= 0) { codec.queueInputBuffer(i, 0, 0, samples * 1_000_000 / Engine.SAMPLE_RATE, MediaCodec.BUFFER_FLAG_END_OF_STREAM); drain(true) }
            codec.stop()
        }
        codec.release()
        out.close()
    }

    companion object {
        /** AAC-LC, 16 kHz, one channel. */
        private fun header(f: ByteArray) {
            val n = f.size
            f[0] = 0xFF.toByte(); f[1] = 0xF1.toByte()
            f[2] = (1 shl 6 or (8 shl 2)).toByte()
            f[3] = (1 shl 6 or (n shr 11)).toByte()
            f[4] = (n shr 3).toByte()
            f[5] = (n and 7 shl 5 or 0x1F).toByte()
            f[6] = 0xFC.toByte()
        }

        /** Counts the frames; cuts off half of one, left when the app was killed. */
        fun seconds(file: File): Double {
            if (!file.exists()) return 0.0
            var frames = 0
            RandomAccessFile(file, "rw").use { r ->
                val b = r.length().let { ByteArray(it.toInt()).also(r::readFully) }
                var at = 0
                while (at + 7 <= b.size && b[at] == 0xFF.toByte()) {
                    val n = (b[at + 3].toInt() and 3 shl 11) or (b[at + 4].toInt() and 255 shl 3) or (b[at + 5].toInt() and 255 shr 5)
                    if (n < 7 || at + n > b.size) break
                    at += n
                    frames++
                }
                if (at < b.size) r.setLength(at.toLong())
            }
            return frames * 1024.0 / Engine.SAMPLE_RATE
        }
    }
}
