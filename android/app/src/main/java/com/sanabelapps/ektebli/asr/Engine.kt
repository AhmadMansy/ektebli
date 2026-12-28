package com.sanabelapps.ektebli.asr

import android.app.ActivityManager
import android.content.Context
import java.io.File
import java.util.zip.GZIPInputStream

/** Loads the bundled models and keeps them in memory while the app is in use. */
object Engine {
    const val SAMPLE_RATE = 16000

    /** Language code -> the model pack that has it. */
    private val packs = mapOf(
        "ar" to "ar", "en" to "en-es-it-pt", "es" to "en-es-it-pt", "it" to "en-es-it-pt", "pt" to "en-es-it-pt",
    )
    val languages: Set<String> get() = packs.keys

    private val loaded = HashMap<String, Long>()

    /** A model from the APK, unpacked once (the engine reads files). */
    private fun file(ctx: Context, name: String): String {
        val dir = File(ctx.noBackupFilesDir, "models-1").apply { mkdirs() }
        val out = File(dir, name)
        if (!out.exists()) {
            val tmp = File(dir, "$name.tmp")
            GZIPInputStream(ctx.assets.open("models/$name.z"), 1 shl 16).use { i -> tmp.outputStream().use { i.copyTo(it, 1 shl 16) } }
            check(tmp.renameTo(out)) { "Not enough storage" }
        }
        return out.path
    }

    /** Call from the thread that will do the recognizing, after [Native.pinThread]. */
    @Synchronized
    private fun <T> withModels(ctx: Context, lang: String, bigCores: Int, use: (Long) -> T): T {
        val pack = requireNotNull(packs[lang]) { "Unknown language: $lang" }
        val h = loaded.getOrPut(pack) {
            val threads = if (bigCores > 0) bigCores else (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
            Native.loadModels(file(ctx, "$pack.tzf"), file(ctx, "silero_vad.onnx"), file(ctx, "tinypar.tpar"), threads)
        }
        return use(h)
    }

    internal fun live(ctx: Context, lang: String, bigCores: Int): Long {
        val lowEnd = ctx.getSystemService(ActivityManager::class.java).isLowRamDevice || Runtime.getRuntime().availableProcessors() < 6
        return withModels(ctx, lang, bigCores) { Native.liveNew(it, lang, lowEnd) }
    }

    internal fun recording(ctx: Context, lang: String, bigCores: Int): Long =
        withModels(ctx, lang, bigCores) { Native.fileNew(it, lang) }

    /** The language spoken in [pcm] among [candidates], or null when nobody speaks. */
    fun detect(ctx: Context, pcm: FloatArray, n: Int, candidates: Collection<String>): String? {
        val (lid, vad) = synchronized(this) { file(ctx, "tinylid.bin") to file(ctx, "silero_vad.onnx") }
        return Native.detectLanguage(lid, vad, pcm, n, candidates.joinToString(",")).ifEmpty { null }
    }

    /** Gives memory back. Running recognitions hold their own reference and go on. */
    @Synchronized
    fun release() {
        loaded.values.forEach(Native::freeModels)
        loaded.clear()
    }
}
