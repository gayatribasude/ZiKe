package com.zike.app.ui

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zike.app.core.audio.Speech
import com.zike.app.core.db.Db
import com.zike.app.core.produce.ProduceVerdict
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * End-to-end wiring: paste text → preview → import → cards → review.
 * Uses the real database and the real 125k dictionary asset.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AppViewModelTest {

    private lateinit var app: Application
    private lateinit var vm: AppViewModel
    private val dispatcher = UnconfinedTestDispatcher()
    private val speech = RecordingSpeech()

    private val lecture = """
        | 银行 | yínháng | bank |
        | 学生 | xuesheng | student |
        | 在见 | zàijiàn | goodbye |
    """.trimIndent()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        app = ApplicationProvider.getApplicationContext()
        app.deleteDatabase("zike.db")
        Db.close()
        vm = AppViewModel(app, io = dispatcher, audio = speech)
    }

    @After
    fun tearDown() {
        Db.close()
        app.deleteDatabase("zike.db")
        Dispatchers.resetMain()
    }

    @Test
    fun `starts ready with the dictionary imported and no words`() {
        val state = vm.state.value
        assertTrue(state.ready)
        assertEquals(0, state.wordCount)
        assertEquals(0, state.dueCount)
    }

    @Test
    fun `preview classifies rows before writing anything`() {
        vm.preview(lecture)

        val preview = vm.state.value.preview
        assertNotNull(preview)
        assertEquals(3, preview!!.items.size)
        assertEquals(0, vm.state.value.wordCount) // nothing written yet
    }

    @Test
    fun `import creates words and immediately reviewable cards`() {
        vm.preview(lecture)
        vm.importNow(lecture, title = "第三课")

        val state = vm.state.value
        assertEquals(3, state.wordCount)
        // read + listen + produce for every word.
        assertEquals(9, state.dueCount)
        assertNull(state.error)
        assertNotNull(state.lastImport)
    }

    @Test
    fun `pinyin-only notes import as produce cards with no read or listen cards`() {
        val notes = """
            Day1
            1. juede - to think
            2. yi xia (isha) - a little
            3. shang ke - taking a class
            4. yinwein - because
        """.trimIndent()

        vm.importNow(notes, title = "Day1")

        val state = vm.state.value
        assertEquals(4, state.wordCount)
        assertEquals(4, state.dueCount)
        assertNull(state.error)

        val bySkill = Db.get(app).rawQuery(
            "SELECT skill, COUNT(*) FROM cards GROUP BY skill",
            null,
        ).use { c -> buildMap { while (c.moveToNext()) put(c.getString(0), c.getInt(1)) } }
        assertEquals(mapOf("produce" to 4), bySkill)
    }

    @Test
    fun `startup backfills cards for words imported by an older version`() {
        vm.preview(lecture)
        vm.importNow(lecture, title = "第三课")

        // Simulate the previous release: words exist, cards are gone.
        Db.get(app).delete("cards", null, null)
        Db.close()

        val reopened = AppViewModel(app, io = dispatcher, audio = speech)
        assertEquals(9, reopened.state.value.dueCount)
    }

    @Test
    fun `same paste twice does not duplicate cards`() {
        vm.preview(lecture)
        vm.importNow(lecture, title = "第三课")
        val firstDue = vm.state.value.dueCount

        vm.preview(lecture)
        vm.importNow(lecture, title = "第三课")

        assertEquals(firstDue, vm.state.value.dueCount)
        assertTrue(vm.state.value.lastImport!!.alreadyImported)
    }

    @Test
    fun `review flow rates a card and moves to the next`() {
        vm.preview(lecture)
        vm.importNow(lecture, title = "第三课")

        vm.go(Screen.REVIEW)
        val first = vm.state.value.card
        assertNotNull(first)

        vm.reveal()
        assertTrue(vm.state.value.revealed)

        vm.rate(com.zike.app.core.srs.Rating.GOOD)

        val after = vm.state.value
        assertTrue(after.reviewed == 1)
        assertTrue(after.card == null || after.card!!.cardId != first!!.cardId)
        assertEquals(8, after.dueCount)
    }

    @Test
    fun `import creates read, listen and produce cards for every word`() {
        vm.preview(lecture)
        vm.importNow(lecture, title = "第三课")

        val bySkill = Db.get(app).rawQuery(
            "SELECT skill, COUNT(*) FROM cards GROUP BY skill",
            null,
        ).use { c ->
            buildMap { while (c.moveToNext()) put(c.getString(0), c.getInt(1)) }
        }
        assertEquals(mapOf("read" to 3, "listen" to 3, "produce" to 3), bySkill)
    }

    @Test
    fun `produce card resolves typed pinyin to the hanzi`() {
        vm.preview(lecture)
        vm.importNow(lecture, title = "第三课")
        vm.go(Screen.REVIEW)

        // Skip the read and listen cards.
        repeat(6) { vm.rate(com.zike.app.core.srs.Rating.GOOD) }
        val produce = vm.state.value.card!!
        assertEquals("produce", produce.skill)

        vm.checkProduce(produce.pinyinPlain)

        val after = vm.state.value
        assertTrue(after.revealed)
        assertEquals(ProduceVerdict.CORRECT, after.produceVerdict)
        assertEquals(produce.hanzi, after.card!!.hanzi)
    }

    @Test
    fun `a wrong produce answer still reveals the right word`() {
        vm.preview(lecture)
        vm.importNow(lecture, title = "第三课")
        vm.go(Screen.REVIEW)
        repeat(6) { vm.rate(com.zike.app.core.srs.Rating.GOOD) }

        vm.checkProduce("zzzz")

        assertEquals(ProduceVerdict.WRONG, vm.state.value.produceVerdict)
        assertTrue(vm.state.value.revealed)
    }

    @Test
    fun `speaking the current card asks the engine for the hanzi`() {
        vm.preview(lecture)
        vm.importNow(lecture, title = "第三课")
        vm.go(Screen.REVIEW)

        val current = vm.state.value.card!!
        vm.speakCurrent()

        assertEquals(current.hanzi, speech.played.last())
    }

    @Test
    fun `a silent engine is surfaced instead of hiding the failure`() {
        vm.preview(lecture)
        vm.importNow(lecture, title = "第三课")
        vm.go(Screen.REVIEW)

        speech.succeeds = false
        vm.speakCurrent()

        assertFalse(vm.state.value.audioAvailable)
    }

    @Test
    fun `a listening card auto-plays when it comes up`() {
        vm.preview(lecture)
        vm.importNow(lecture, title = "第三课")
        vm.go(Screen.REVIEW)

        // Three read cards are created first, then three listening cards.
        repeat(3) { vm.rate(com.zike.app.core.srs.Rating.GOOD) }

        val current = vm.state.value.card!!
        assertEquals("listen", current.skill)
        assertTrue(speech.played.contains(current.hanzi))
    }

    @Test
    fun `limit errors surface as dialogue text, not crashes`() {
        val huge = "学".repeat(40_001)
        vm.preview(huge)
        assertTrue(vm.state.value.error!!.contains("limit is 40000"))
        assertNull(vm.state.value.preview)
    }

    private val mixedNotes = """
        | 行 | xue2 sheng5 | row |
        | 银行 | yínháng | bank |
    """.trimIndent()

    @Test
    fun `needs-review rows wait on the shelf, then become cards once fixed`() {
        vm.importNow(mixedNotes, title = "第一课")

        assertEquals(1, vm.state.value.wordCount)
        assertEquals(1, vm.state.value.pendingCount)
        assertEquals(3, vm.state.value.dueCount)

        vm.go(Screen.FIX)
        val row = vm.state.value.pending.single()
        assertEquals("行", row.hanzi)

        vm.fixPending(row, "行", "hang2", "row")

        assertEquals(0, vm.state.value.pendingCount)
        assertEquals(2, vm.state.value.wordCount)
        assertEquals(6, vm.state.value.dueCount)
        assertNull(vm.state.value.pendingErrors[row.id])
    }

    @Test
    fun `an ambiguous fix stays on the shelf with a reason`() {
        vm.importNow(mixedNotes, title = "第一课")
        vm.go(Screen.FIX)
        val row = vm.state.value.pending.single()

        vm.fixPending(row, "行", "", "row")

        assertEquals(1, vm.state.value.pendingCount)
        assertEquals(1, vm.state.value.wordCount)
        assertTrue(vm.state.value.pendingErrors.getValue(row.id).contains("reading"))
    }

    @Test
    fun `a paste with only malformed rows points at the shelf`() {
        vm.importNow("| 行 | xue2 sheng5 | row |", title = "第一课")

        assertEquals(0, vm.state.value.wordCount)
        assertEquals(1, vm.state.value.pendingCount)
        assertTrue(vm.state.value.error!!.contains("needs-review shelf"))
    }

    @Test
    fun `discarding a malformed row clears the shelf`() {
        vm.importNow(mixedNotes, title = "第一课")
        vm.go(Screen.FIX)
        val row = vm.state.value.pending.single()

        vm.discardPending(row)

        assertEquals(0, vm.state.value.pendingCount)
        assertTrue(vm.state.value.pending.isEmpty())
        assertEquals(1, vm.state.value.wordCount)
    }

    @Test
    fun `typing an English word offers dictionary matches that can be added`() {
        vm.searchWords("bank")

        val hit = vm.state.value.dictionaryHits.firstOrNull {
            it.entry.simp == "银行" && it.entry.pinyinNum == "yin2 hang2"
        }
        assertNotNull(hit)
        assertFalse(hit!!.alreadyAdded)

        vm.addDictionaryWord(hit.entry)

        assertEquals(1, vm.state.value.wordCount)
        assertEquals(3, vm.state.value.dueCount)
        assertTrue(vm.state.value.words.any { it.hanzi == "银行" })
        assertTrue(
            vm.state.value.dictionaryHits.first {
                it.entry.simp == "银行" && it.entry.pinyinNum == "yin2 hang2"
            }.alreadyAdded,
        )

        val beforeWords = vm.state.value.wordCount
        val beforeDue = vm.state.value.dueCount
        vm.addDictionaryWord(hit.entry)
        assertEquals(beforeWords, vm.state.value.wordCount)
        assertEquals(beforeDue, vm.state.value.dueCount)
    }

    @Test
    fun `editing a word meaning updates the opened word and the list`() {
        vm.importNow(lecture, title = "第三课")
        val wordId = Db.get(app).rawQuery(
            "SELECT id FROM words WHERE hanzi = '银行'",
            null,
        ).use { c ->
            c.moveToFirst()
            c.getLong(0)
        }

        vm.openWord(wordId)
        assertEquals("bank", vm.state.value.word?.gloss)

        vm.updateWordGloss("a financial institution")

        assertEquals("a financial institution", vm.state.value.word?.gloss)
        vm.go(Screen.WORDS)
        assertTrue(
            vm.state.value.words.any {
                it.hanzi == "银行" && it.gloss == "a financial institution"
            },
        )
    }
}

private class RecordingSpeech : Speech {
    val played = mutableListOf<String>()
    var succeeds = true
    override val available: Boolean = true

    override suspend fun play(text: String): Boolean {
        played += text
        return succeeds
    }

    override fun stop() = Unit
    override fun close() = Unit
}
