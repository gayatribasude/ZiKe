package com.zike.app.core.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AudioStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `same text and voice always map to the same file`() {
        val a = AudioNames.fileName("学生", "android-zh-CN")
        val b = AudioNames.fileName("学生", "android-zh-CN")
        assertEquals(a, b)
        assertTrue(a.endsWith(".wav"))
    }

    @Test
    fun `changing the voice invalidates the cache entry`() {
        assertNotEquals(
            AudioNames.fileName("学生", "android-zh-CN"),
            AudioNames.fileName("学生", "other-voice"),
        )
    }

    @Test
    fun `different text is a different key`() {
        assertNotEquals(
            AudioNames.key("学生", "v"),
            AudioNames.key("学", "v"),
        )
    }

    @Test
    fun `store reports existence and total size`() {
        val store = AudioStore(tmp.newFolder("audio"))
        assertFalse(store.exists("学生", "v"))

        store.fileFor("学生", "v").writeText("fake wav")
        assertTrue(store.exists("学生", "v"))
        assertEquals(8L, store.cachedBytes())
    }

    @Test
    fun `clear deletes clips but keeps the directory`() {
        val root = tmp.newFolder("audio")
        val store = AudioStore(root)
        store.fileFor("学生", "v").writeText("a")
        store.fileFor("银行", "v").writeText("b")

        assertEquals(2, store.clear())
        assertEquals(0L, store.cachedBytes())
        assertTrue(root.isDirectory)
    }
}
