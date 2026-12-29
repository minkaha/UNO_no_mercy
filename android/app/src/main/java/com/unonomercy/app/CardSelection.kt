package com.unonomercy.app

// cards that can only be played one at a time
private val SINGLE_ONLY = setOf("wild_color_roulette", "wild_reverse_draw4")

// wild cards where the player who plays them chooses the color
fun needsColorChoice(card: GameCard): Boolean =
    card.value == "wild_draw6" ||
            card.value == "wild_draw10" ||
            card.value == "wild_reverse_draw4"

// Can these cards be thrown together?
//  - the first card must be playable on the current top card
//  - all the others must have the same value
//  - roulette and wild reverse +4 only one at a time
//  - several Discard All only if they are all of the same color
fun canPlayTogether(cards: List<GameCard>, playableIds: List<String>): Boolean {
    val first = cards.firstOrNull() ?: return false

    if (first.id !in playableIds) return false
    if (cards.size == 1) return true

    if (cards.any { it.value != first.value }) return false
    if (first.value in SINGLE_ONLY) return false
    if (first.value == "discard_all" && cards.any { it.color != first.color }) return false

    return true
}

// turns a list of ids into the matching cards of the hand (ids that are no longer in the hand are dropped)
fun cardsOf(ids: List<String>, hand: List<GameCard>): List<GameCard> =
    ids.mapNotNull { id -> hand.firstOrNull { it.id == id } }

// The player tapped a card: returns the NEW selection (ids, in the order they were tapped)
fun toggleSelection(
    selectedIds: List<String>,
    tapped: GameCard,
    hand: List<GameCard>,
    playableIds: List<String>
): List<String> {
    // 1) tapping a selected card takes it out
    if (tapped.id in selectedIds) {
        return cleanSelection(selectedIds - tapped.id, hand, playableIds)
    }

    // 2) it fits with the cards already selected: add it at the end
    val withTapped = selectedIds + tapped.id
    if (canPlayTogether(cardsOf(withTapped, hand), playableIds)) return withTapped

    // 3) it doesn't fit, but it can be played alone: start a new selection with it
    if (tapped.id in playableIds) return listOf(tapped.id)

    // 4) it can't be played at all: nothing changes
    return selectedIds
}

// Keeps a selection valid after the hand or the playable cards changed (or a card was taken out):
// drops cards no longer in the hand, and if the first card is not playable anymore,
// moves a playable one to the front. If nothing can be saved, the selection is emptied.
fun cleanSelection(
    selectedIds: List<String>,
    hand: List<GameCard>,
    playableIds: List<String>
): List<String> {
    val ids = cardsOf(selectedIds, hand).map { it.id }
    if (ids.isEmpty() || canPlayTogether(cardsOf(ids, hand), playableIds)) return ids

    val legal = ids.firstOrNull { it in playableIds } ?: return emptyList()
    val reordered = listOf(legal) + (ids - legal)

    return if (canPlayTogether(cardsOf(reordered, hand), playableIds)) reordered else emptyList()
}

// What the app has to ask before playing the selected cards
enum class PlayChoice { NONE, COLOR, TARGET }

// The FIRST card decides what is needed. If these are my last cards I have already won: nothing to ask.
fun choiceNeeded(selected: List<GameCard>, handSize: Int): PlayChoice {
    val first = selected.firstOrNull() ?: return PlayChoice.NONE
    return when {
        selected.size == handSize -> PlayChoice.NONE
        needsColorChoice(first) -> PlayChoice.COLOR
        first.value == "7" -> PlayChoice.TARGET
        else -> PlayChoice.NONE
    }
}