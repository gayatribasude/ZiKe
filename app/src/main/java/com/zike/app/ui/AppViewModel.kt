package com.zike.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.zike.app.core.db.Db
import com.zike.app.core.db.DictStore
import com.zike.app.core.dict.Dictionary
import com.zike.app.core.ingest.CommitResult
import com.zike.app.core.ingest.IngestException
import com.zike.app.core.ingest.IngestPreview
import com.zike.app.core.ingest.IngestRepository
import com.zike.app.core.ingest.Limits
import com.zike.app.core.ingest.Pipeline
import com.zike.app.core.ingest.WordStatus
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
import kotlinx.coroutines.withContext

enum class Screen { HOME, PASTE, REVIEW, RETIRED }

data class UiState(
    val ready: Boolean = false,
    val screen: Screen = Screen.HOME,
    val wordCount: Int = 0,
    val dueCount: Int = 0,
    val retiredCount: Int = 0,
    val preview: IngestPreview? = null,
    val lastImport: CommitResult? = null,
    val error: String? = null,
    val card: ReviewCard? = null,
    val revealed: Boolean = false,
    val retired: List<ReviewCard> = emptyList(),
    val reviewed: Int = 0,
) {
    val reviewDone: Boolean get() = screen == Screen.REVIEW && card == null
}

class AppViewModel @JvmOverloads constructor(
    app: Application,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : AndroidViewModel(app) {

    private val db = Db.get(app)
    private val dictStore = DictStore(db)
    private val dictionary = Dictionary { dictStore.lookup(it) }

    // Deliberately conservative defaults; settings UI can override later.
    private val pipeline = Pipeline(dictionary, Limits(bulk = false))
    private val ingestRepo = IngestRepository(db)
    private val srsRepo = SrsRepository(db)

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var queue: List<ReviewCard> = emptyList()

    init {
        viewModelScope.launch(io) {
            ensureDictionary()
            refresh()
            _state.update { it.copy(ready = true) }
        }
    }

    /** First launch: 125k rows, ~0.5 s. Done once, never again. */
    private fun ensureDictionary() {
        if (!dictStore.isEmpty()) return
        dictStore.importBundled(getApplication<Application>().assets)
    }

    private fun refresh() {
        val words = ingestRepo.wordCount()
        val due = srsRepo.dueCount()
        val retired = srsRepo.retired().size
        _state.update { it.copy(wordCount = words, dueCount = due, retiredCount = retired) }
    }

    fun go(screen: Screen) {
        _state.update { it.copy(screen = screen, error = null) }
        when (screen) {
            Screen.HOME -> refresh()
            Screen.RETIRED -> viewModelScope.launch(io) {
                val list = srsRepo.retired()
                _state.update { it.copy(retired = list) }
            }
            Screen.REVIEW -> startReview()
            Screen.PASTE -> Unit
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
                _state.update { it.copy(preview = preview, error = null) }
            } catch (e: IngestException) {
                _state.update { it.copy(preview = null, error = e.message) }
            }
        }
    }

    fun importNow(text: String, title: String? = null) {
        viewModelScope.launch(io) {
            try {
                val preview = _state.value.preview ?: pipeline.preview(text)
                val result = ingestRepo.commit(text, preview, title)
                val created = if (result.wordIds.isNotEmpty()) {
                    srsRepo.createCards("read", result.wordIds)
                } else {
                    0
                }
                refresh()
                _state.update {
                    it.copy(
                        preview = null,
                        lastImport = result.copy(occurrences = created),
                        error = if (created == 0 && !result.alreadyImported) {
                            "No card was created — every row needed review or was already known."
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

    fun dismissError() = _state.update { it.copy(error = null) }

    fun dismissImport() = _state.update { it.copy(lastImport = null) }

    fun startReview() {
        viewModelScope.launch(io) {
            queue = srsRepo.due()
            _state.update {
                it.copy(screen = Screen.REVIEW, card = queue.firstOrNull(), revealed = false, reviewed = 0)
            }
        }
    }

    fun reveal() = _state.update { it.copy(revealed = true) }

    fun rate(rating: Rating) {
        val card = _state.value.card ?: return
        viewModelScope.launch(io) {
            srsRepo.rate(card.cardId, rating)
            queue = queue.drop(1)
            val next = queue.firstOrNull() ?: srsRepo.due().firstOrNull()
            refresh()
            _state.update {
                it.copy(card = next, revealed = false, reviewed = it.reviewed + 1)
            }
        }
    }

    fun retireCurrent() {
        val card = _state.value.card ?: return
        viewModelScope.launch(io) {
            srsRepo.retire(card.cardId)
            queue = queue.drop(1)
            refresh()
            _state.update {
                it.copy(card = queue.firstOrNull(), revealed = false)
            }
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

    fun statusCounts(preview: IngestPreview): Map<WordStatus, Int> =
        WordStatus.entries.associateWith { preview.count(it) }.filterValues { it > 0 }
}
