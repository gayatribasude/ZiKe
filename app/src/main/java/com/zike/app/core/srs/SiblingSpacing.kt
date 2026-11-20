package com.zike.app.core.srs

/**
 * Keeps sibling cards apart (TECHNICAL §11).
 *
 * Import creates a `read` and a `listen` card for every word. Left alone they
 * arrive back-to-back and the second one tests one-minute memory instead of
 * retention. A card is deferred when its word appeared among the previous
 * [gap] cards; after [maxDeferrals] attempts it is accepted anyway, so a queue
 * made mostly of one word can never starve.
 */
object SiblingSpacing {

    fun space(
        cards: List<ReviewCard>,
        gap: Int = 2,
        maxDeferrals: Int = 2,
    ): List<ReviewCard> {
        if (cards.size < 2) return cards

        val pending = ArrayDeque(cards.map { it to 0 })
        val out = ArrayList<ReviewCard>(cards.size)

        while (pending.isNotEmpty()) {
            val (card, deferrals) = pending.removeFirst()
            val siblingNearby = out.takeLast(gap).any { it.wordId == card.wordId }
            if (siblingNearby && deferrals < maxDeferrals) {
                pending.addLast(card to deferrals + 1)
            } else {
                out.add(card)
            }
        }
        return out
    }
}
