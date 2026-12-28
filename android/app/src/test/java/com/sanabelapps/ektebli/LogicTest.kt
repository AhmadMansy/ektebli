package com.sanabelapps.ektebli

import com.sanabelapps.ektebli.asr.Resampler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

class LogicTest {
    private fun tone(hz: Double, rate: Int, seconds: Int) = FloatArray(rate * seconds) { (0.5 * sin(2 * PI * hz * it / rate)).toFloat() }

    private fun resample(x: FloatArray, rate: Int, chunk: Int): FloatArray {
        val r = Resampler(rate)
        val out = ArrayList<Float>()
        for (at in x.indices step chunk) {
            val c = x.copyOfRange(at, minOf(at + chunk, x.size))
            r.push(c, c.size) { out += it.toList() }
        }
        return out.toFloatArray()
    }

    private fun rms(x: FloatArray) = sqrt(x.drop(2000).dropLast(2000).sumOf { (it * it).toDouble() } / (x.size - 4000))

    @Test
    fun keepsSpeechAndLength() {
        for (rate in listOf(8000, 11025, 22050, 32000, 44100, 48000, 96000)) {
            val y = resample(tone(440.0, rate, 2), rate, 1152)
            assertTrue("$rate: ${y.size}", abs(y.size - 32000) < 60)
            assertEquals("$rate", 0.5 / sqrt(2.0), rms(y), 0.005)
            // the wave itself, not only its loudness
            for (i in 2000 until 30000 step 97) assertEquals(0.5 * sin(2 * PI * 440 * i / 16000), y[i].toDouble(), 0.01)
        }
    }

    @Test
    fun removesWhatWouldAlias() {
        assertTrue(rms(resample(tone(11000.0, 48000, 2), 48000, 1000)) < 0.001)
        assertTrue(rms(resample(tone(12000.0, 44100, 2), 44100, 1000)) < 0.001)
    }

    @Test
    fun chunksDoNotMatter() {
        val x = tone(1000.0, 44100, 1)
        assertTrue(resample(x, 44100, 1).contentEquals(resample(x, 44100, 9999)))
    }

    @Test
    fun arabicSearch() {
        assertEquals(Notes.fold("مكتبه الاسكندريه"), Notes.fold("مَكتَبة الإسكندريّة"))
        assertEquals("علي", Notes.fold("على"))
    }

    @Test
    fun subtitles() {
        assertEquals(
            "1\n00:00:00,500 --> 00:00:02,000\nأهلا\n\n2\n01:01:01,250 --> 01:01:03,000\nb\n\n",
            Notes.toSrt(listOf("0.5\t2.0\tأهلا", "3.0\t4.0\t", "3661.25\t3663.0\tb")),
        )
    }
}
