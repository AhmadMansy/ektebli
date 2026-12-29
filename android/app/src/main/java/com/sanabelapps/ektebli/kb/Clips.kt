package com.sanabelapps.ektebli.kb

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

/** What was copied, newest first; pinned ones stay on top until unpinned. */
class Clips(private val file: File) {
    data class Clip(val text: String, val time: Long, val pinned: Boolean)

    private var all = listOf<Clip>()

    init {
        if (file.exists()) all = runCatching {
            DataInputStream(file.inputStream().buffered()).use { d ->
                List(d.readInt()) { Clip(ByteArray(d.readInt()).also(d::readFully).decodeToString(), d.readLong(), d.readBoolean()) }
            }
        }.getOrDefault(emptyList())
    }

    fun list() = all.sortedWith(compareBy<Clip> { !it.pinned }.thenByDescending { it.time })

    fun add(text: String, now: Long) {
        if (text.isBlank() || text.length > 50_000) return
        val pinned = all.any { it.text == text && it.pinned }
        val next = (listOf(Clip(text, now, pinned)) + all.filter { it.text != text })
        val keep = next.filter { !it.pinned }.sortedByDescending { it.time }.take(MOST).toSet()
        set(next.filter { it.pinned || it in keep })
    }

    /** Drops what was copied longer ago than [life], in milliseconds; pinned ones stay. */
    fun expire(life: Long, now: Long) {
        if (all.any { !it.pinned && now - it.time >= life }) set(all.filter { it.pinned || now - it.time < life })
    }

    /** Pinned texts from a backup. */
    fun addPinned(texts: List<String>, now: Long) = set(texts.filter { t -> t.isNotBlank() && all.none { it.text == t && it.pinned } }.map { Clip(it, now, true) } + all.filter { it.pinned || it.text !in texts })

    fun pin(text: String) = set(all.map { if (it.text == text) it.copy(pinned = !it.pinned) else it })
    fun remove(text: String) = set(all.filter { it.text != text })
    fun clear() = set(all.filter { it.pinned })

    private fun set(next: List<Clip>) {
        all = next
        val out = ByteArrayOutputStream()
        DataOutputStream(out).use { d ->
            d.writeInt(next.size)
            for (c in next) {
                val b = c.text.toByteArray()
                d.writeInt(b.size); d.write(b); d.writeLong(c.time); d.writeBoolean(c.pinned)
            }
        }
        Learned.replace(file, out.toByteArray())
    }

    companion object { const val MOST = 50 }
}
