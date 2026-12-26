package com.unonomercy.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import com.unonomercy.app.ui.theme.ProtestStrike
import com.unonomercy.app.ui.theme.UNO_no_mercyTheme
import com.unonomercy.app.ui.theme.UnoColors

// The end of the match, like the prototype's result dialog ("YOU WIN!" / "YOU LOST!"),
// drawn ON TOP of the game table. We keep what our old screen had:
// the final standings, PLAY AGAIN for the host and LEAVE ROOM for everybody.
@Composable
fun GameOverScreen(
    modifier: Modifier = Modifier,
    game: GameStartState,
    myPlayerId: String?,
    isHost: Boolean,
    playingAgain: Boolean = false,
    leaving: Boolean = false,
    reconnecting: Boolean = false,
    error: String? = null,
    onPlayAgain: () -> Unit,
    onLeave: () -> Unit
) {
    // the winner can be missing from the list if they left the room right after winning
    val winner = game.players.firstOrNull { it.id == game.winnerId }
    val iWon = game.winnerId == myPlayerId

    val title = when {
        iWon -> "YOU WIN!"
        winner != null -> "YOU LOST!"
        else -> "MATCH OVER"
    }

    // a player wins by playing the last card or by being the last one not eliminated
    val lastCard = winner?.cardCount == 0
    val message = when {
        iWon && lastCard -> "Congratulations! You played your last card."
        iWon -> "Congratulations! You are the last one standing."
        winner != null && lastCard -> "The winner is ${winner.name.uppercase()}: played the last card."
        winner != null -> "The winner is ${winner.name.uppercase()}: last player standing."
        else -> "The match is over."
    }

    // sorting by a boolean puts false before true:
    // 1. the winner  2. players still in the game, fewer cards first  3. eliminated players
    val ranking = game.players.sortedWith(
        compareBy<GamePlayer>(
            { it.id != game.winnerId },
            { it.eliminated },
            { it.cardCount }
        )
    )

    val busy = playingAgain || leaving || reconnecting

    // we are drawn outside UnoScreen (on top of the game), so we work out the unit ourselves
    BoxWithConstraints(modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalUnit provides unoUnit(maxWidth, maxHeight)) {
            val u = LocalUnit.current

            GameDialog(
                title = title,
                message = message,
                onClose = null,          // there is no "x": you choose with the buttons
                widthU = 60f,
                titleColor = if (iWon) UnoColors.Yellow else Color.White
            ) {
                // FINAL STANDINGS: two players per row
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(u * 0.8f)
                ) {
                    Text(
                        text = "FINAL STANDINGS",
                        style = unoTextStyle(FontFamily.Default, unitSp(1.1f), UnoColors.Yellow, unitSp(0.2f), FontWeight.Black)
                    )
                    ranking.chunked(2).forEachIndexed { row, pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(u * 1f)
                        ) {
                            pair.forEachIndexed { column, player ->
                                StandingRow(
                                    position = row * 2 + column + 1,
                                    player = player,
                                    // the same avatar colour as in the lobby and in the hand bar
                                    color = AvatarColors[game.players.indexOf(player) % AvatarColors.size],
                                    isWinner = player.id == game.winnerId,
                                    isMe = player.id == myPlayerId,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            // odd number of players: an empty half keeps the last row aligned
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }

                // the buttons, side by side like the prototype's .dialogactions
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = u * 0.4f),
                    horizontalArrangement = Arrangement.spacedBy(u * 1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // only the host can start a new game: the server refuses it from anybody else
                    if (isHost) {
                        UnoButton(
                            text = if (playingAgain) "GOING TO THE LOBBY…" else "PLAY AGAIN",
                            onClick = onPlayAgain,
                            modifier = Modifier.weight(1f),
                            style = UnoButtonStyles.Yellow,
                            enabled = !busy,
                            heightU = 5f,
                            fontSizeU = 1.6f,
                            borderU = 0.42f
                        )
                    } else {
                        Text(
                            text = "WAITING FOR THE HOST\nTO START A NEW GAME…",
                            textAlign = TextAlign.Center,
                            style = unoTextStyle(FontFamily.Default, unitSp(1.2f), UnoColors.SoftWhite, weight = FontWeight.Black),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    UnoButton(
                        text = if (leaving) "LEAVING…" else "LEAVE ROOM",
                        onClick = onLeave,
                        modifier = Modifier.weight(1f),
                        style = UnoButtonStyles.Blue,
                        enabled = !busy,
                        heightU = 5f,
                        fontSizeU = 1.6f,
                        borderU = 0.42f
                    )
                }

                if (error != null) {
                    UnoText(text = error, sizeU = 1.5f, color = UnoColors.Yellow, weight = FontWeight.Bold)
                }
            }
        }
    }
}

// One player in the standings: position, avatar, name, and WINNER / OUT / N CARDS
@Composable
private fun StandingRow(
    position: Int,
    player: GamePlayer,
    color: Color,
    isWinner: Boolean,
    isMe: Boolean,
    modifier: Modifier = Modifier
) {
    val u = LocalUnit.current
    val shape = RoundedCornerShape(u * 1.2f)

    Row(
        modifier = modifier
            .height(u * 4.2f)
            .background(UnoColors.Wine, shape)
            .border(u * 0.3f, if (isWinner) UnoColors.Yellow else UnoColors.Ink, shape)
            .padding(horizontal = u * 1f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(u * 0.8f)
    ) {
        Text(
            text = "$position",
            style = unoTextStyle(ProtestStrike, unitSp(2f), if (isWinner) UnoColors.Yellow else Color.White)
        )
        Box(
            modifier = Modifier
                .size(u * 2.7f)
                .background(color, CircleShape)
                .border(u * 0.25f, UnoColors.Ink, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = player.name.take(1).uppercase(),
                style = unoTextStyle(ProtestStrike, unitSp(1.4f), Color.White)
            )
        }
        Text(
            text = player.name.uppercase() + if (isMe) " (YOU)" else "",
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = unoTextStyle(ProtestStrike, unitSp(1.6f), if (player.eliminated) UnoColors.SoftWhite else Color.White),
            modifier = Modifier.weight(1f)
        )

        // on the right: a yellow WINNER label, or a small text
        if (isWinner) {
            Text(
                text = "WINNER",
                style = unoTextStyle(ProtestStrike, unitSp(1.2f), UnoColors.TextDark),
                modifier = Modifier
                    .background(UnoColors.Yellow, RoundedCornerShape(50))
                    .border(u * 0.2f, UnoColors.Ink, RoundedCornerShape(50))
                    .padding(horizontal = u * 0.8f, vertical = u * 0.25f)
            )
        } else {
            Text(
                text = when {
                    player.eliminated -> "OUT"
                    player.cardCount == 1 -> "1 CARD"
                    else -> "${player.cardCount} CARDS"
                },
                style = unoTextStyle(
                    FontFamily.Default,
                    unitSp(1.15f),
                    if (player.eliminated) Color(0xFFFF8A9A) else UnoColors.SoftWhite,
                    weight = FontWeight.Black
                )
            )
        }
    }
}

// example data to see the screen without a server
private fun exampleGameOver(winnerId: String) = GameStartState(
    code = "ABCDK",
    currentTurnId = "",
    yourHand = emptyList(),
    topCard = GameCard("c8", "red", "9"),
    players = listOf(
        GamePlayer("p1", "Elisa", if (winnerId == "p1") 0 else 4),
        GamePlayer("p2", "Maya", if (winnerId == "p2") 0 else 5),
        // GamePlayer("p3", "Marco", 25, eliminated = true),
        // GamePlayer("p4", "Amina", 2),
        // GamePlayer("p5", "Leo", 9)
    ),
    drawPileCount = 80,
    winnerId = winnerId
)

@Preview(name = "I win (host)", showBackground = true, widthDp = 851, heightDp = 393)
@Composable
fun GameOverWinnerHostPreview() {
    UNO_no_mercyTheme {
        Box(Modifier.fillMaxSize()) {
            UnoScreen { }      // in the app, the game table is behind the dialog
            GameOverScreen(
                game = exampleGameOver("p1"),
                myPlayerId = "p1",
                isHost = true,
                onPlayAgain = {},
                onLeave = {}
            )
        }
    }
}

@Preview(name = "Someone else wins (guest)", showBackground = true, widthDp = 851, heightDp = 393)
@Composable
fun GameOverOtherWinnerGuestPreview() {
    UNO_no_mercyTheme {
        Box(Modifier.fillMaxSize()) {
            UnoScreen { }
            GameOverScreen(
                game = exampleGameOver("p2"),
                myPlayerId = "p1",
                isHost = false,
                onPlayAgain = {},
                onLeave = {}
            )
        }
    }
}
