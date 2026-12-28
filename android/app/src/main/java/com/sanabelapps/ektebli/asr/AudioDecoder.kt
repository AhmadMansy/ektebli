package com.sanabelapps.ektebli.asr

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.FileDescriptor
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Any audio or video file Android can play -> 16 kHz mono, piece by piece (a book of hours never sits in memory). */
object AudioDecoder {
    class NoAudio : Exception("no audio")

    /** [onPcm] returns false to stop. [onLength]: seconds, when the file says so. */
    fun decode(fd: FileDescriptor, offset: Long, length: Long, onLength: (Double) -> Unit, onPcm: (FloatArray) -> Boolean) {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            ex.setDataSource(fd, offset, length)
            val track = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("audio/") }
                ?: throw NoAudio()
            ex.selectTrack(track)
            val format = ex.getTrackFormat(track)
            if (format.containsKey(MediaFormat.KEY_DURATION)) onLength(format.getLong(MediaFormat.KEY_DURATION) / 1e6)
            codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec.configure(format, null, null, 0)
            codec.start()
            run(ex, codec, onPcm)
        } finally {
            codec?.release()
            ex.release()
        }
    }

    private fun run(ex: MediaExtractor, codec: MediaCodec, onPcm: (FloatArray) -> Boolean) {
        val info = MediaCodec.BufferInfo()
        var fed = false
        var out = codec.outputFormat
        var resampler: Resampler? = null
        var go = true
        while (go) {
            if (!fed) {
                val i = codec.dequeueInputBuffer(5_000)
                if (i >= 0) {
                    val n = ex.readSampleData(codec.getInputBuffer(i)!!, 0)
                    if (n < 0) {
                        codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        fed = true
                    } else {
                        codec.queueInputBuffer(i, 0, n, ex.sampleTime, 0)
                        ex.advance()
                    }
                }
            }
            val o = codec.dequeueOutputBuffer(info, 5_000)
            if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                out = codec.outputFormat
                resampler = null
            } else if (o >= 0) {
                if (info.size > 0) {
                    val b = codec.getOutputBuffer(o)!!
                    b.position(info.offset).limit(info.offset + info.size)
                    val mono = mono(b, out)
                    val r = resampler ?: Resampler(out.getInteger(MediaFormat.KEY_SAMPLE_RATE)).also { resampler = it }
                    r.push(mono, mono.size) { go = go && onPcm(it) }
                }
                codec.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
            }
        }
    }

    private fun mono(b: ByteBuffer, f: MediaFormat): FloatArray {
        val ch = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val enc = if (f.containsKey(MediaFormat.KEY_PCM_ENCODING)) f.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT
        b.order(ByteOrder.nativeOrder())
        if (enc == AudioFormat.ENCODING_PCM_FLOAT) {
            val s = b.asFloatBuffer()
            return FloatArray(s.remaining() / ch) { i -> var v = 0f; for (c in 0 until ch) v += s.get(i * ch + c); v / ch }
        }
        check(enc == AudioFormat.ENCODING_PCM_16BIT) { "Unsupported audio" }
        val s = b.asShortBuffer()
        return FloatArray(s.remaining() / ch) { i -> var v = 0f; for (c in 0 until ch) v += s.get(i * ch + c); v / (ch * 32768f) }
    }
}
