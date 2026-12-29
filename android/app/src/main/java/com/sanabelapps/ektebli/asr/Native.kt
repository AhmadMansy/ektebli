package com.sanabelapps.ektebli.asr

/** The Rust engine (native/src/android.rs). Use a handle from one thread at a time. */
internal object Native {
    init { System.loadLibrary("ektebli") }

    /** Pins this thread to the fastest cores; returns how many there are, 0 if unknown. */
    @JvmStatic external fun pinThread(): Int
    @JvmStatic external fun loadModels(asr: String, vad: String, para: String, threads: Int): Long
    @JvmStatic external fun freeModels(h: Long)

    @JvmStatic external fun liveNew(models: Long, lang: String, lowCpu: Boolean): Long
    @JvmStatic external fun livePush(h: Long, pcm: FloatArray, n: Int): String?
    @JvmStatic external fun liveFinish(h: Long): String
    @JvmStatic external fun liveFree(h: Long)

    @JvmStatic external fun fileNew(models: Long, lang: String): Long
    @JvmStatic external fun filePush(h: Long, pcm: FloatArray, n: Int)
    @JvmStatic external fun fileNext(h: Long): String?
    @JvmStatic external fun fileFree(h: Long)

    @JvmStatic external fun detectLanguage(lid: String, vad: String, pcm: FloatArray, n: Int, candidates: String): String

    /** Arabic text with tashkeel added; slow for long text, so not on the main thread. */
    @JvmStatic external fun tashkeel(text: String): String
}
