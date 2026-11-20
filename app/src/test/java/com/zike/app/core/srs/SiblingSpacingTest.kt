package com.zike.app.core.srs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SiblingSpacingTest {

    private fun card(id: Long, wordId: Long) = ReviewCard(
        cardId = id,
        wordId = wordId,
        hanzi = "字$wordId",
        pinyin = "zi",
        pinyinPlain = "zi",
        gloss = null,
        skill = "read",
        state = SrsCard(),
    )

    @Test
    fun `siblings are pushed behind other words`() {
        val spaced = SiblingSpacing.space(
            listOf(card(1, 1), card(2, 1), card(3, 2), card(4, 2)),
        )
        assertEquals(listOf(1L, 2L, 1L, 2L), spaced.map { it.wordId })
    }

    @Test
    fun `nothing is lost when every card belongs to one word`() {
        val input = (1L..5L).map { card(it, 1) }
        val spaced = SiblingSpacing.space(input)
        assertEquals(input.map { it.cardId }.toSet(), spaced.map { it.cardId }.toSet())
        assertEquals(input.size, spaced.size)
    }

    @Test
    fun `cards with different words keep their order`() {
        val input = listOf(card(1, 1), card(2, 2), card(3, 3))
        assertEquals(input, SiblingSpacing.space(input))
    }

    @Test
    fun `a queue of one card is untouched`() {
        val only = card(1, 1)
        assertEquals(listOf(only), SiblingSpacing.space(listOf(only)))
    }

    @Test
    fun `deferral is bounded, so spacing always terminates`() {
        val input = (1L..20L).map { card(it, 1) }
        assertTrue(SiblingSpacing.space(input, gap = 2, maxDeferrals = 2).size == 20)
    }
}
