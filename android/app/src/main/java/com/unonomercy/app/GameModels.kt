package com.unonomercy.app

// represents a single card
data class GameCard(
    val id: String,
    val color: String,
    val value: String
)

// public info about a player
// it does not contain player's actual cards
data class GamePlayer(
    val id: String,
    val name: String,
    val cardCount: Int
)

// all info necessary to display the game on one player's screen
data class GameStartState(
    val code: String,
    val currentTurnId: String,
    val yourHand: List<GameCard>,
    val topCard: GameCard,
    val players: List<GamePlayer>,
    val drawPileCount: Int,
    val winnerId: String? = null,

    val currentColor: String = "wild",
    val direction: Int = 1,
    val turnEndsAt: Long = 0
)