package com.unonomercy.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CardSelectionTest {

    // top card: red 5. Playable: everything red, every 5, every wild
    private val red3 = GameCard("r3", "red", "3")
    private val blue3 = GameCard("b3", "blue", "3")
    private val green3 = GameCard("g3", "green", "3")
    private val blue5 = GameCard("b5", "blue", "5")
    private val redAll = GameCard("ra", "red", "discard_all")
    private val blueAll = GameCard("ba", "blue", "discard_all")
    private val redAll2 = GameCard("ra2", "red", "discard_all")
    private val roulette1 = GameCard("w1", "wild", "wild_color_roulette")
    private val roulette2 = GameCard("w2", "wild", "wild_color_roulette")
    private val six1 = GameCard("s1", "wild", "wild_draw6")
    private val six2 = GameCard("s2", "wild", "wild_draw6")

    private val hand = listOf(red3, blue3, green3, blue5, redAll, blueAll, redAll2, roulette1, roulette2, six1, six2)
    private val playable = listOf("r3", "b5", "ra", "ra2", "w1", "w2", "s1", "s2")

    @Test
    fun sameValueAfterAPlayableFirstCard() {
        assertTrue(canPlayTogether(listOf(red3, blue3, green3), playable))
    }

    @Test
    fun firstCardMustBePlayable() {
        assertFalse(canPlayTogether(listOf(blue3, red3), playable))
    }

    @Test
    fun differentValuesAreRefused() {
        assertFalse(canPlayTogether(listOf(red3, blue5), playable))
    }

    @Test
    fun singleOnlyCards() {
        assertTrue(canPlayTogether(listOf(roulette1), playable))
        assertFalse(canPlayTogether(listOf(roulette1, roulette2), playable))
        assertTrue(canPlayTogether(listOf(six1, six2), playable))
    }

    @Test
    fun discardAllNeedsTheSameColour() {
        assertTrue(canPlayTogether(listOf(redAll, redAll2), playable))
        assertFalse(canPlayTogether(listOf(redAll, blueAll), playable))
    }

    @Test
    fun tappingBuildsTheSelectionInOrder() {
        var sel = toggleSelection(emptyList(), red3, hand, playable)
        sel = toggleSelection(sel, green3, hand, playable)
        sel = toggleSelection(sel, blue3, hand, playable)
        assertEquals(listOf("r3", "g3", "b3"), sel)
    }

    @Test
    fun aNotPlayableCardCannotStartASelection() {
        assertEquals(emptyList<String>(), toggleSelection(emptyList(), blue3, hand, playable))
    }

    @Test
    fun aCardThatDoesNotFitStartsANewSelection() {
        val sel = toggleSelection(listOf("r3", "b3"), blue5, hand, playable)
        assertEquals(listOf("b5"), sel)
    }

    @Test
    fun aCardThatCannotBePlayedAtAllChangesNothing() {
        // blue discard all: not playable (top is red 5) and different value from the 3s
        val sel = toggleSelection(listOf("r3"), blueAll, hand, playable)
        assertEquals(listOf("r3"), sel)
    }

    @Test
    fun removingTheOnlyPlayableCardEmptiesTheSelection() {
        // red 3 was the only playable one: blue 3 and green 3 can't stay alone
        val sel = toggleSelection(listOf("r3", "b3", "g3"), red3, hand, playable)
        assertEquals(emptyList<String>(), sel)
    }

    @Test
    fun removingTheFirstMovesAPlayableOneToTheFront() {
        val sel = toggleSelection(listOf("ra", "ra2"), redAll, hand, playable)
        assertEquals(listOf("ra2"), sel)
    }

    @Test
    fun cardsThatLeftTheHandAreDropped() {
        val smallerHand = hand - green3
        assertEquals(listOf("r3", "b3"), cleanSelection(listOf("r3", "g3", "b3"), smallerHand, playable))
    }

    // ---------- which question the app asks before playing ----------

    private val red7 = GameCard("r7", "red", "7")
    private val blue7 = GameCard("b7", "blue", "7")
    private val ten = GameCard("t1", "wild", "wild_draw10")
    private val reverse4 = GameCard("v1", "wild", "wild_reverse_draw4")

    @Test
    fun withOtherCardsInHandTheChoiceIsAsked() {
        for (wild in listOf(six1, ten, reverse4)) {
            assertEquals(PlayChoice.COLOR, choiceNeeded(listOf(wild), handSize = 2))
        }
        assertEquals(PlayChoice.TARGET, choiceNeeded(listOf(red7), handSize = 2))
        assertEquals(PlayChoice.TARGET, choiceNeeded(listOf(red7, blue7), handSize = 3))
    }

    @Test
    fun theLastCardsNeverAskAnything() {
        for (last in listOf(six1, ten, reverse4, red7)) {
            assertEquals(PlayChoice.NONE, choiceNeeded(listOf(last), handSize = 1))
        }
        assertEquals(PlayChoice.NONE, choiceNeeded(listOf(red7, blue7), handSize = 2))
        assertEquals(PlayChoice.NONE, choiceNeeded(listOf(six1, six2), handSize = 2))
    }

    @Test
    fun otherCardsNeverAskAnything() {
        // the colour of the roulette is chosen by the NEXT player
        for (card in listOf(red3, redAll, roulette1)) {
            assertEquals(PlayChoice.NONE, choiceNeeded(listOf(card), handSize = 5))
        }
        assertEquals(PlayChoice.NONE, choiceNeeded(emptyList(), handSize = 5))
    }

    @Test
    fun severalSkipsCanBeThrownTogether() {
        val skips = listOf("red", "blue", "green").map { GameCard("$it-skip", it, "skip") }
        assertTrue(canPlayTogether(skips, listOf("red-skip")))
    }
}
