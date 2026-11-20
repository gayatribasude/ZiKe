package com.zike.app.core.audio

import java.io.File
import java.security.MessageDigest

/**
 * Content-addressed audio names.
 *
 * Keyed by (voice, text) rather than by word: 学生 said by the same voice is the
 * same bytes forever, and changing voice must regenerate instead of silently
 * replaying the old one.
 */
object AudioNames {

    fun key(text: String, voice: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$voice\u0000$text".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    fun fileName(text: String, voice: String): String = "${key(text, voice)}.wav"
}

/** Where generated audio lives. Deletable at any time; nothing else depends on it. */
class AudioStore(private val root: File) {

    fun fileFor(text: String, voice: String): File = File(root, AudioNames.fileName(text, voice))

    fun exists(text: String, voice: String): Boolean = fileFor(text, voice).isFile

    fun ensureRoot(): File = root.apply { mkdirs() }

    fun cachedBytes(): Long =
        root.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L

    fun clear(): Int {
        val files = root.listFiles()?.filter { it.isFile }.orEmpty()
        files.forEach { it.delete() }
        return files.size
    }
}
