package com.zike.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.zike.app.core.audio.AndroidSpeech
import com.zike.app.core.audio.AudioStore
import com.zike.app.core.audio.Speech
import com.zike.app.core.db.Db
import com.zike.app.core.db.DictStore
import com.zike.app.core.dict.Dictionary
import com.zike.app.core.ingest.CommitResult
import com.zike.app.core.ingest.FixOutcome
import com.zike.app.core.ingest.IngestException
import com.zike.app.core.ingest.IngestPreview
import com.zike.app.core.ingest.IngestRepository
import com.zike.app.core.ingest.Limits
import com.zike.app.core.ingest.PendingRepository
import com.zike.app.core.ingest.PendingRow
import com.zike.app.core.ingest.Pipeline
import com.zike.app.core.ingest.Validator
import com.zike.app.core.ingest.WordStatus
import com.zike.app.core.produce.ProduceCheck
import com.zike.app.core.produce.ProduceVerdict
import com.zike.app.core.srs.Rating
import com.zike.app.core.srs.ReviewCard
import com.zike.app.core.srs.SrsRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

enum class Screen { HOME, PASTE, REVIEW, RETIRED, FIX }

data class UiState(
    val ready: Boolean = false,
    val screen: Screen = Screen.HOME,
    val wordCount: Int = 0,
    val dueCount: Int = 0,
    val retiredCount: Int = 0,
    /** Malformed rows waiting for a human decision. */
    val pendingCount: Int = 0,
    val pending: List<PendingRow> = emptyList(),
    /** Per-row error from the last fix attempt, keyed by pending row id. */
    val pendingErrors: Map<Long, String> = emptyMap(),
    val preview: IngestPreview? = null,
    val lastImport: CommitResult? = null,
    val error: String? = null,
    val card: ReviewCard? = null,
    val revealed: Boolean = false,
    /** Set when a produce card has been checked; null for other skills. */
    val produceVerdict: ProduceVerdict? = null,
    val retired: List<ReviewCard> = emptyList(),
    val reviewed: Int = 0,
    /** Flips false the first time the device cannot speak Chinese. */
    val audioAvailable: Boolean = true,
) {
    val reviewDone: Boolean get() = screen == Screen.REVIEW && card == null
}

class AppViewModel @JvmOverloads constructor(
    app: Application,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    audio: Speech? = null,
) : AndroidViewModel(app) {

    companion object {
        /** Skills a fresh import is ready to train. `handwrite`/`speak` follow. */
        private val IMPORT_SKILLS = listOf("read", "listen", "produce")
        private const val LISTEN = "listen"
        private const val PRODUCE = "produce"
    }

    private val db = Db.get(app)
    private val dictStore = DictStore(db)
    private val dictionary = Dictionary { dictStore.lookup(it) }

    // Deliberately conservative defaults; settings UI can override later.
    private val pipeline = Pipeline(dictionary, Limits(bulk = false))
    private val ingestRepo = IngestRepository(db)
    private val pendingRepo = PendingRepository(db, Validator(dictionary))
    private val srsRepo = SrsRepository(db)

    private val speech: Speech = audio ?: AndroidSpeech(
        app,
        AudioStore(File(app.filesDir, "audio")),
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var queue: List<ReviewCard> = emptyList()

    init {
        viewModelScope.launch(io) {
            ensureDictionary()
            ensureCards()
            refresh()
            _state.update { it.copy(ready = true) }
        }
    }

    /** First launch: 125k rows, ~0.5 s. Done once, never again. */
    private fun ensureDictionary() {
        if (!dictStore.isEmpty()) return
        dictStore.importBundled(getApplication<Application>().assets)
    }

    /**
     * Backfill cards for words imported by an older version. `createCards` is
     * idempotent and only inserts missing (word, skill) pairs, so this is safe
     * on every start and makes new skills reach existing vocabulary.
     */
    private fun ensureCards() {
        IMPORT_SKILLS.forEach { srsRepo.createCards(it) }
    }

    private fun refresh() {
        val words = ingestRepo.wordCount()
        val due = srsRepo.dueCount()
        val retired = srsRepo.retired().size
        val pending = pendingRepo.count()
        _state.update {
            it.copy(
                wordCount = words,
                dueCount = due,
                retiredCount = retired,
                pendingCount = pending,
            )
        }
    }

    fun go(screen: Screen) {
        _state.update { it.copy(screen = screen, error = null) }
        when (screen) {
            Screen.HOME -> refresh()
            Screen.RETIRED -> viewModelScope.launch(io) {
                val list = srsRepo.retired()
                _state.update { it.copy(retired = list) }
            }
            Screen.FIX -> viewModelScope.launch(io) {
                val list = pendingRepo.list()
                _state.update { it.copy(pending = list, pendingErrors = emptyMap()) }
            }
            Screen.REVIEW -> startReview()
            Screen.PASTE -> _state.update { it.copy(lastImport = null, preview = null) }
        }
    }

    /**
     * Re-validates a corrected row through the same path as import. Only an
     * `ok`/`fixed`/`unverified` result becomes a word; anything else stays a
     * question with a message, so the shelf can never smuggle bad data in.
     */
    fun fixPending(row: PendingRow, hanzi: String, pinyin: String, gloss: String) {
        viewModelScope.launch(io) {
            when (val outcome = pendingRepo.accept(row.id, hanzi, pinyin, gloss)) {
                is FixOutcome.Added -> {
                    IMPORT_SKILLS.forEach { srsRepo.createCards(it, listOf(outcome.wordId)) }
                    val list = pendingRepo.list()
                    refresh()
                    _state.update {
                        it.copy(pending = list, pendingErrors = it.pendingErrors - row.id)
                    }
                }
                is FixOutcome.StillNeedsReview -> _state.update {
                    it.copy(pendingErrors = it.pendingErrors + (row.id to outcome.message))
                }
                is FixOutcome.Invalid -> _state.update {
                    it.copy(pendingErrors = it.pendingErrors + (row.id to outcome.message))
                }
            }
        }
    }

    fun discardPending(row: PendingRow) {
        viewModelScope.launch(io) {
            pendingRepo.discard(row.id)
            val list = pendingRepo.list()
            refresh()
            _state.update {
                it.copy(pending = list, pendingErrors = it.pendingErrors - row.id)
            }
        }
    }

    fun preview(text: String) {
        if (text.isBlank()) {
            _state.update { it.copy(error = "Nothing to import — paste the lecture first.") }
            return
        }
        viewModelScope.launch(io) {
            try {
                val preview = pipeline.preview(text)
                _state.update {
                    it.copy(
                        preview = preview,
                        error = if (preview.totalCandidates == 0) emptyPasteMessage() else null,
                    )
                }
            } catch (e: IngestException) {
                _state.update { it.copy(preview = null, error = e.message) }
            }
        }
    }

    fun importNow(text: String, title: String? = null) {
        viewModelScope.launch(io) {
            try {
                // Always preview the text being imported. A cached preview may
                // belong to an older version of the box after an edit.
                val preview = pipeline.preview(text)
                val result = ingestRepo.commit(text, preview, title)
                val created = if (result.wordIds.isEmpty()) {
                    0
                } else {
                    IMPORT_SKILLS.sumOf { srsRepo.createCards(it, result.wordIds) }
                }
                refresh()
                _state.update {
                    it.copy(
                        preview = null,
                        lastImport = result.copy(cardsCreated = created),
                        error = if (created == 0 && !result.alreadyImported) {
                            when {
                                preview.totalCandidates == 0 -> emptyPasteMessage()
                                result.skipped > 0 ->
                                    "Nothing imported yet: ${result.skipped} row(s) need review. " +
                                        "They are on the needs-review shelf — fix or discard them there."
                                else ->
                                    "No card was created — every row needed review or was already known."
                            }
                        } else {
                            null
                        },
                    )
                }
            } catch (e: IngestException) {
                _state.update { it.copy(error = e.message) }
            }
        }
    }

    private fun emptyPasteMessage(): String =
        "No vocabulary rows found. Each line needs either hanzi " +
            "(觉得 juede to think) or `pinyin - meaning` (juede - to think)."

    fun dismissError() = _state.update { it.copy(error = null) }

    fun dismissImport() = _state.update { it.copy(lastImport = null) }

    fun startReview() {
        viewModelScope.launch(io) {
            queue = srsRepo.due()
            val next = queue.firstOrNull()
            _state.update {
                it.copy(
                    screen = Screen.REVIEW,
                    card = next,
                    revealed = false,
                    produceVerdict = null,
                    reviewed = 0,
                )
            }
            playIfListening(next)
        }
    }

    fun reveal() = _state.update { it.copy(revealed = true) }

    /**
     * Grades a produce card's typed answer and reveals it. The FSRS rating is
     * still chosen by the learner: a correct answer they guessed is not Easy.
     */
    fun checkProduce(input: String) {
        val card = _state.value.card ?: return
        if (card.skill != PRODUCE) return
        val answer = card.pinyinNum.ifBlank {
            com.zike.app.core.pinyin.Pinyin.parseLoose(card.pinyin).joinToString(" ")
        }
        val verdict = ProduceCheck.check(input, card.hanzi, answer)
        _state.update { it.copy(revealed = true, produceVerdict = verdict) }
    }

    fun rate(rating: Rating) {
        val card = _state.value.card ?: return
        viewModelScope.launch(io) {
            srsRepo.rate(card.cardId, rating)
            queue = queue.drop(1)
            val next = queue.firstOrNull() ?: srsRepo.due().firstOrNull()
            refresh()
            _state.update {
                it.copy(
                    card = next,
                    revealed = false,
                    produceVerdict = null,
                    reviewed = it.reviewed + 1,
                )
            }
            playIfListening(next)
        }
    }

    fun retireCurrent() {
        val card = _state.value.card ?: return
        viewModelScope.launch(io) {
            srsRepo.retire(card.cardId)
            queue = queue.drop(1)
            val next = queue.firstOrNull()
            refresh()
            _state.update {
                it.copy(card = next, revealed = false, produceVerdict = null)
            }
            playIfListening(next)
        }
    }

    fun restore(cardId: Long) {
        viewModelScope.launch(io) {
            srsRepo.unretire(cardId)
            val list = srsRepo.retired()
            refresh()
            _state.update { it.copy(retired = list) }
        }
    }

    /** Play the visible word, on demand. Listening cards also auto-play. */
    fun speakCurrent() {
        _state.value.card?.let { speak(it.hanzi) }
    }

    private fun playIfListening(card: ReviewCard?) {
        if (card?.skill == LISTEN) speak(card.hanzi)
    }

    private fun speak(hanzi: String) {
        viewModelScope.launch(io) {
            val played = runCatching { speech.play(hanzi) }.getOrDefault(false)
            if (!played) _state.update { it.copy(audioAvailable = false) }
        }
    }

    override fun onCleared() {
        speech.close()
        super.onCleared()
    }

    fun statusCounts(preview: IngestPreview): Map<WordStatus, Int> =
        WordStatus.entries.associateWith { preview.count(it) }.filterValues { it > 0 }
}
