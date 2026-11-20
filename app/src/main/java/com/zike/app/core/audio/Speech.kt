package com.zike.app.core.audio

import android.content.Context
import android.media.MediaPlayer
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale

/**
 * Anything that can say a hanzi out loud. Narrow on purpose: the scheduler and
 * the UI never need to know which engine spoke.
 */
interface Speech {
    /** False when the device has no Chinese voice; the card still works, silently. */
    val available: Boolean

    /** Synthesises on first use, then plays. Returns false on an unusable engine. */
    suspend fun play(text: String): Boolean

    fun stop()

    fun close()
}

/**
 * Offline speech through Android's built-in TTS engine.
 *
 * Audio is synthesised from **hanzi**, never from the pinyin field (PLAN P2), so
 * a pinyin typo can never leak into what the learner hears. Every clip is cached
 * by (voice, text); the cache is safe to delete.
 */
class AndroidSpeech(
    context: Context,
    private val store: AudioStore,
    private val voice: String = DEFAULT_VOICE,
) : Speech {

    companion object {
        const val DEFAULT_VOICE = "android-zh-CN"

        /** TTS engines can take a few seconds on a cold start. */
        private const val INIT_TIMEOUT_MS = 5_000L
        private const val SYNTH_TIMEOUT_MS = 15_000L
    }

    private val appContext = context.applicationContext
    private val ready = CompletableDeferred<Boolean>()
    private val synthLock = Mutex()
    private var player: MediaPlayer? = null

    private var tts: TextToSpeech? = null

    init {
        store.ensureRoot()
        tts = TextToSpeech(appContext) { status -> onInit(status) }
    }

    override val available: Boolean
        get() = ready.isCompleted && ready.getCompleted()

    private fun onInit(status: Int) {
        val engine = tts
        if (status != TextToSpeech.SUCCESS || engine == null) {
            ready.complete(false)
            return
        }
        val language = engine.setLanguage(Locale.SIMPLIFIED_CHINESE)
        engine.setSpeechRate(1.0f)
        ready.complete(
            language != TextToSpeech.LANG_MISSING_DATA &&
                language != TextToSpeech.LANG_NOT_SUPPORTED,
        )
    }

    override suspend fun play(text: String): Boolean {
        if (text.isBlank() || !awaitReady()) return false

        val file = store.fileFor(text, voice)
        if (file.isFile) return playFile(file)

        val synth = synthesise(text, file)
        if (synth && file.isFile) return playFile(file)

        // Synthesis failed (some engines refuse unknown words). Speaking the
        // text directly at least keeps the review usable, just uncached.
        file.delete()
        return speakDirect(text)
    }

    private suspend fun awaitReady(): Boolean =
        ready.isCompleted && ready.getCompleted() ||
            withTimeoutOrNull(INIT_TIMEOUT_MS) { ready.await() } == true

    private suspend fun synthesise(text: String, file: File): Boolean = synthLock.withLock {
        val engine = tts ?: return@withLock false
        val done = CompletableDeferred<Boolean>()

        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String) = Unit

            override fun onDone(utteranceId: String) {
                done.complete(true)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String) {
                done.complete(false)
            }

            override fun onError(utteranceId: String, errorCode: Int) {
                done.complete(false)
            }
        })

        val id = AudioNames.key(text, voice)
        val started = engine.synthesizeToFile(text, Bundle(), file, id)
        if (started != TextToSpeech.SUCCESS) return@withLock false

        withTimeoutOrNull(SYNTH_TIMEOUT_MS) { done.await() } == true
    }

    private suspend fun playFile(file: File): Boolean = withContext(Dispatchers.Main) {
        stop()
        val mp = MediaPlayer()
        try {
            mp.setDataSource(file.absolutePath)
            mp.setOnCompletionListener { finished ->
                finished.release()
                if (player === finished) player = null
            }
            mp.setOnErrorListener { failed, _, _ ->
                failed.release()
                if (player === failed) player = null
                true
            }
            mp.prepare()
            mp.start()
            player = mp
            true
        } catch (_: Exception) {
            mp.release()
            false
        }
    }

    private suspend fun speakDirect(text: String): Boolean = withContext(Dispatchers.Main) {
        val engine = tts ?: return@withContext false
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, AudioNames.key(text, voice)) ==
            TextToSpeech.SUCCESS
    }

    override fun stop() {
        tts?.stop()
        player?.let { mp ->
            runCatching { mp.stop() }
            mp.release()
        }
        player = null
    }

    override fun close() {
        stop()
        tts?.shutdown()
        tts = null
    }
}
