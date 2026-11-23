package com.zike.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.zike.app.core.audio.AndroidSpeech
import com.zike.app.core.audio.AudioStore
import com.zike.app.core.audio.Speech
import android.content.ContentValues
import com.zike.app.core.backup.BackupManager
import com.zike.app.core.db.Db
import com.zike.app.core.db.DictStore
import com.zike.app.core.dict.DictEntry
import com.zike.app.core.dict.DictMatcher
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
import com.zike.app.core.pinyin.Pinyin
import com.zike.app.core.pinyin.PinyinForms
import com.zike.app.core.produce.ProduceCheck
import com.zike.app.core.produce.ProduceVerdict
import com.zike.app.core.srs.EditWordResult
import com.zike.app.core.srs.Rating
import com.zike.app.core.srs.ReviewCard
import com.zike.app.core.srs.SrsRepository
import com.zike.app.core.srs.VocabularyRepository
import com.zike.app.core.srs.WordEditor
import com.zike.app.core.srs.WordSummary
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.time.Instant

enum class Screen { HOME, PASTE, REVIEW, RETIRED, FIX, WORDS, WORD, SETTINGS }

/** One dictionary entry offered for manual add from an English/meaning search. */
data class DictionaryHit(
    val entry: DictEntry,
    val displayGloss: String,
    val alreadyAdded: Boolean,
)

data class PendingWordMerge(
    val sourceId: Long,
    val targetId: Long,
    val targetLabel: String,
    val plan: WordEditor.EditPlan,
)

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
    /** Vocabulary browser: list, search text and the opened word. */
    val words: List<WordSummary> = emptyList(),
    val wordQuery: String = "",
    /** Dictionary matches for the current query, so English words can be added. */
    val dictionaryHits: List<DictionaryHit> = emptyList(),
    val word: WordSummary? = null,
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
    /** Export/import progress and results shown on the Settings screen. */
    val backupBusy: Boolean = false,
    val backupMessage: String? = null,
    val backupIsError: Boolean = false,
    val pendingRestoreUri: Uri? = null,
    val restoreNeedsRestart: Boolean = false,
    val pendingWordMerge: PendingWordMerge? = null,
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
    private val vocabRepo = VocabularyRepository(db)
    private val backup = BackupManager(app)

    private val speech: Speech = audio ?: AndroidSpeech(
        app,
        AudioStore(File(app.filesDir, "audio")),
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var queue: List<ReviewCard> = emptyList()

    /** Set while practising one word, so the session never drifts to others. */
    private var sessionWordId: Long? = null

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
            Screen.WORDS -> viewModelScope.launch(io) {
                val q = _state.value.wordQuery
                val list = vocabRepo.list(q)
                val hits = dictionaryHits(q)
                _state.update { it.copy(words = list, dictionaryHits = hits) }
            }
            Screen.WORD -> Unit // opened through openWord(wordId)
            Screen.SETTINGS -> _state.update {
                it.copy(
                    backupBusy = false,
                    backupMessage = null,
                    backupIsError = false,
                    pendingRestoreUri = null,
                )
            }
        }
    }

    /** Search as the learner types; stale results for an old query are dropped. */
    fun searchWords(query: String) {
        _state.update { it.copy(wordQuery = query) }
        viewModelScope.launch(io) {
            val list = vocabRepo.list(query)
            val hits = dictionaryHits(query)
            _state.update {
                if (it.wordQuery == query) it.copy(words = list, dictionaryHits = hits) else it
            }
        }
    }

    private fun dictionaryHits(query: String): List<DictionaryHit> {
        val q = query.trim()
        if (q.length < 2) return emptyList()
        return dictStore.searchGloss(q).map { entry ->
            DictionaryHit(
                entry = entry,
                displayGloss = DictMatcher.primaryGloss(entry.glosses) ?: entry.glosses,
                alreadyAdded = ingestRepo.findWord(entry.simp, entry.pinyinNum) != null,
            )
        }
    }

    /** Add a dictionary entry to the learner's collection and create its cards. */
    fun addDictionaryWord(entry: DictEntry) {
        viewModelScope.launch(io) {
            val existing = ingestRepo.findWord(entry.simp, entry.pinyinNum)
            val wordId = if (existing != null) {
                existing
            } else {
                val canon = Pinyin.canon(entry.pinyinNum)
                val forms = PinyinForms(
                    display = Pinyin.marksFromNumbers(canon),
                    plain = canon.replace(Regex("[0-5]"), "").replace(" ", ""),
                    num = canon,
                )
                val gloss = DictMatcher.primaryGloss(entry.glosses) ?: entry.glosses
                db.insertOrThrow("words", null, ContentValues().apply {
                    put("hanzi", entry.simp)
                    put("pinyin", forms.display)
                    put("pinyin_plain", forms.plain)
                    put("pinyin_num", forms.num)
                    put("gloss", gloss)
                    put("status", "ok")
                    put("origin", "manual")
                    put("created_at", Instant.now().toString())
                })
            }

            IMPORT_SKILLS.forEach { srsRepo.createCards(it, listOf(wordId)) }

            val q = _state.value.wordQuery
            val list = vocabRepo.list(q)
            val hits = dictionaryHits(q)
            refresh()
            _state.update { it.copy(words = list, dictionaryHits = hits) }
        }
    }

    fun openWord(wordId: Long) {
        viewModelScope.launch(io) {
            val word = vocabRepo.find(wordId)
            _state.update {
                it.copy(
                    screen = Screen.WORD,
                    word = word,
                    error = if (word == null) "That word no longer exists." else null,
                )
            }
        }
    }

    /** Updates the meaning of the currently opened word (gloss-only edit). */
    fun updateWordGloss(gloss: String) {
        val word = _state.value.word ?: return
        viewModelScope.launch(io) {
            vocabRepo.updateGloss(word.wordId, gloss)
            val updated = vocabRepo.find(word.wordId)
            val q = _state.value.wordQuery
            val list = vocabRepo.list(q)
            val hits = dictionaryHits(q)
            _state.update { it.copy(word = updated, words = list, dictionaryHits = hits) }
        }
    }

    /** Edits the currently opened word's hanzi/pinyin/meaning, merging safely if needed. */
    fun editWord(hanzi: String, pinyin: String, gloss: String) {
        val word = _state.value.word ?: return
        viewModelScope.launch(io) {
            val editor = WordEditor(db)
            val plan = editor.plan(word.wordId, hanzi, pinyin, gloss).getOrElse {
                _state.update { s -> s.copy(error = it.message ?: "Invalid edit.") }
                return@launch
            }
            val mergeTarget = plan.mergeTargetId?.let { vocabRepo.find(it) }
            if (mergeTarget != null) {
                _state.update {
                    it.copy(
                        pendingWordMerge = PendingWordMerge(
                            sourceId = plan.wordId,
                            targetId = mergeTarget.wordId,
                            targetLabel = "${mergeTarget.hanzi.ifBlank { mergeTarget.pinyin }} (${mergeTarget.pinyin})",
                            plan = plan,
                        )
                    )
                }
                return@launch
            }
            applyWordEdit(editor, plan)
        }
    }

    fun confirmWordMerge() {
        val pending = _state.value.pendingWordMerge ?: return
        _state.update { it.copy(pendingWordMerge = null) }
        viewModelScope.launch(io) {
            applyWordEdit(WordEditor(db), pending.plan)
        }
    }

    fun dismissWordMerge() {
        _state.update { it.copy(pendingWordMerge = null) }
    }

    private fun applyWordEdit(editor: WordEditor, plan: WordEditor.EditPlan) {
        when (val result = editor.apply(plan)) {
            is EditWordResult.Saved -> {
                val updated = vocabRepo.find(result.wordId)
                val q = _state.value.wordQuery
                val list = vocabRepo.list(q)
                val hits = dictionaryHits(q)
                refresh()
                _state.update {
                    it.copy(
                        word = updated,
                        words = list,
                        dictionaryHits = hits,
                        error = if (result.merged) "Saved and merged into the existing word with that reading." else null,
                    )
                }
            }
            is EditWordResult.Invalid -> _state.update { it.copy(error = result.message) }
        }
    }

    /**
     * Opens a review session for one word. Due cards first; if nothing is due,
     * the detail screen offers practice ahead and this honours that choice.
     * Ratings still reschedule the cards — practice is not a sandbox.
     */
    fun practiceWord() {
        val word = _state.value.word ?: return
        viewModelScope.launch(io) {
            val now = Instant.now()
            val all = srsRepo.cardsForWord(word.wordId)
            val due = all.filter { it.state.dueAt == null || !it.state.dueAt.isAfter(now) }
            val cards = if (due.isNotEmpty()) due else all

            if (cards.isEmpty()) {
                _state.update {
                    it.copy(error = "This word has no cards left — restore it from the retired shelf.")
                }
                return@launch
            }

            queue = cards
            sessionWordId = word.wordId
            val next = cards.first()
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
            sessionWordId = null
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
            val next = queue.firstOrNull()
                ?: if (sessionWordId == null) srsRepo.due().firstOrNull() else null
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

    fun exportBackup(uri: Uri) {
        viewModelScope.launch(io) {
            _state.update { it.copy(backupBusy = true, backupMessage = null, backupIsError = false) }
            try {
                val resolver = getApplication<Application>().contentResolver
                val bytes = resolver.openOutputStream(uri)?.use { out -> backup.export(out) }
                    ?: error("Could not open the destination for writing.")
                val mb = bytes / 1_000_000.0
                _state.update {
                    it.copy(
                        backupBusy = false,
                        backupIsError = false,
                        backupMessage = "Backup saved (${String.format("%.1f", mb)} MB). " +
                            "Keep this file somewhere safe.",
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        backupBusy = false,
                        backupIsError = true,
                        backupMessage = e.message ?: "Export failed.",
                    )
                }
            }
        }
    }

    /** User picked a file to restore; ask for confirmation before replacing data. */
    fun requestRestore(uri: Uri) {
        _state.update { it.copy(pendingRestoreUri = uri, backupMessage = null, backupIsError = false) }
    }

    fun cancelRestore() {
        _state.update { it.copy(pendingRestoreUri = null) }
    }

    fun confirmRestore() {
        val uri = _state.value.pendingRestoreUri ?: return
        viewModelScope.launch(io) {
            _state.update {
                it.copy(backupBusy = true, backupMessage = null, backupIsError = false, pendingRestoreUri = null)
            }
            try {
                val resolver = getApplication<Application>().contentResolver
                val result = resolver.openInputStream(uri)?.use { input -> backup.restore(input) }
                    ?: BackupManager.ImportResult.Invalid("Could not open the selected file.")
                when (result) {
                    is BackupManager.ImportResult.Restored -> _state.update {
                        it.copy(
                            backupBusy = false,
                            backupIsError = false,
                            restoreNeedsRestart = true,
                            backupMessage = "Backup restored. Restart ZiKe to use it.",
                        )
                    }
                    is BackupManager.ImportResult.Invalid -> _state.update {
                        it.copy(backupBusy = false, backupIsError = true, backupMessage = result.reason)
                    }
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        backupBusy = false,
                        backupIsError = true,
                        backupMessage = e.message ?: "Restore failed.",
                    )
                }
            }
        }
    }

    fun dismissBackupMessage() {
        _state.update { it.copy(backupMessage = null, backupIsError = false) }
    }

    override fun onCleared() {
        speech.close()
        super.onCleared()
    }

    fun statusCounts(preview: IngestPreview): Map<WordStatus, Int> =
        WordStatus.entries.associateWith { preview.count(it) }.filterValues { it > 0 }
}
