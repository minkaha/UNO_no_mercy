package com.unonomercy.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unonomercy.app.ui.theme.UNO_no_mercyTheme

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
    val winner = game.players.firstOrNull{ it.id == game.winnerId}
    val iWon = game.winnerId == myPlayerId

    val title = if(iWon) "YOU WIN!" else "GAME OVER"

    val headline = when{
        iWon -> "Congratulations!"
        winner != null -> "${winner.name} wins!"
        else -> "The match is over"
    }

    // a player wins by playing the last card or being the last one not eliminated
    val reason = when {
        winner == null -> ""
        winner.cardCount == 0 -> "Played the last card"
        else -> "Last player standing"
    }

    // sorting the players by a boolean (puts false before true):
    // 1. the winner
    // 2. players still in the game, fewer cards fisrt
    // 3. eliminated players
    val ranking = game.players.sortedWith(
        compareBy<GamePlayer>(
            {it.id != game.winnerId},
            {it.eliminated},
            {it.cardCount}
        )
    )

    Row(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // LEFT: the result and the buttons
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                color = Color(0xFFFFCC00),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = title,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp),
                    color = Color.Black,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Black
                )
            }

            Text(
                text = headline,
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center
            )

            if (reason.isNotEmpty()) {
                Text(text = reason, style = MaterialTheme.typography.bodyMedium)
            }

            Spacer(modifier = Modifier.height(8.dp))

            // only the host can start a new game: the server refuses it from anybody else
            if (isHost) {
                Button(
                    onClick = onPlayAgain,
                    enabled = !playingAgain && !leaving && !reconnecting,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (playingAgain) "Going back to the lobby..." else "Play again")
                }
            } else {
                Text(
                    text = "Waiting for the host to start a new game...",
                    textAlign = TextAlign.Center
                )
            }

            OutlinedButton(
                onClick = onLeave,
                enabled = !playingAgain && !leaving && !reconnecting,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (leaving) "Leaving room..." else "Leave room")
            }

            if (error != null) {
                Text(
                    text = error,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
            }
        }

        // RIGHT: final standings
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Final standings",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            HorizontalDivider()

            ranking.forEachIndexed { index, player ->
                val isWinner = player.id == game.winnerId

                val detail = when {
                    isWinner -> "WINNER"
                    player.eliminated -> "Eliminated"
                    player.cardCount == 1 -> "1 card"
                    else -> "${player.cardCount} cards"
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "${index + 1}. ${player.name}" +
                                if (player.id == myPlayerId) " (you)" else "",
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = if (isWinner) FontWeight.Bold else FontWeight.Normal
                    )

                    Text(
                        text = detail,
                        fontWeight = if (isWinner) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }
    }
}

// to remove
// example data to see the screen without a server
private fun exampleGameOver(winnerId: String) = GameStartState(
    code = "ABCDK",
    currentTurnId = "",
    yourHand = emptyList(),
    topCard = GameCard("c8", "red", "9"),
    players = listOf(
        GamePlayer("p1", "You", if (winnerId == "p1") 0 else 4),
        GamePlayer("p2", "Elisa", if (winnerId == "p2") 0 else 5),
        GamePlayer("p3", "Marco", 25, eliminated = true),
        GamePlayer("p4", "Amina", 2)
    ),
    drawPileCount = 80,
    winnerId = winnerId
)

@Preview(name = "I win (host)", showBackground = true, widthDp = 851, heightDp = 393)
@Composable
fun GameOverWinnerHostPreview() {
    UNO_no_mercyTheme {
        GameOverScreen(
            game = exampleGameOver("p1"),
            myPlayerId = "p1",
            isHost = true,
            onPlayAgain = {},
            onLeave = {}
        )
    }
}

@Preview(name = "Someone else wins (guest)", showBackground = true, widthDp = 851, heightDp = 393)
@Composable
fun GameOverOtherWinnerGuestPreview() {
    UNO_no_mercyTheme {
        GameOverScreen(
            game = exampleGameOver("p2"),
            myPlayerId = "p1",
            isHost = false,
            onPlayAgain = {},
            onLeave = {}
        )
    }
}