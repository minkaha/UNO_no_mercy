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
    val cardCount: Int,
    val eliminated: Boolean = false,
    val connected: Boolean = true, // false when player is reconnecting
    val calledUno: Boolean = false // the server sends true once the player said UNO
)

// info about a wild color roulette
data class RouletteState(
    val playerId: String,
    val victimId: String,
    val phase: String,
    val color: String? = null,
    val revealed: List<GameCard> = emptyList()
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
    val turnEndsAt: Long = 0,

    val playableCardIds: List<String> = emptyList(),
    val pendingDraw: Int = 0,
    val pendingType: String? = null,
    val hasDrawn: Boolean = false,
    val roulette: RouletteState? = null
)

// to show that someone called UNO for a moment on the game screen
data class UnoEvent(
    val playerId: String,
    val name: String,
    val penaltyCards: Int = 0,
    // time is necessary bc otherwise two events would be the same
    val time: Long = System.currentTimeMillis() // when it arrived
)
