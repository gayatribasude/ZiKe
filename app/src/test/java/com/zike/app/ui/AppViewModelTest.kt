package com.zike.app.ui

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zike.app.core.db.Db
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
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
        vm = AppViewModel(app, io = dispatcher)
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
        assertEquals(3, state.dueCount)
        assertNull(state.error)
        assertNotNull(state.lastImport)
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
        assertEquals(2, after.dueCount)
    }

    @Test
    fun `limit errors surface as dialogue text, not crashes`() {
        val huge = "学".repeat(40_001)
        vm.preview(huge)
        assertTrue(vm.state.value.error!!.contains("limit is 40000"))
        assertNull(vm.state.value.preview)
    }
}
