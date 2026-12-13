package com.unonomercy.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.tooling.preview.Preview
import com.unonomercy.app.ui.theme.UNO_no_mercyTheme
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.delay

@Composable
fun GameScreen (
    modifier: Modifier = Modifier,
    game: GameStartState,
    myPlayerId: String?,
    leaving: Boolean = false,
    acting: Boolean = false,
    error: String? = null,
    actionsConnected: Boolean = false,
    onBack: () -> Unit,
    onPlayCard: (String) -> Unit = {},
    onDrawCard: () -> Unit = {}
) {
    // local interface state: is the hand expanded?
    var expanded by remember(game.code) {
        mutableStateOf(false)
    }

    //Local interface state: which card was selected?
    var selectedCardId by remember(game.code) {
        mutableStateOf<String?>(null)
    }

    val isMyTurn =
        myPlayerId == game.currentTurnId &&
        game.winnerId == null

    var secondsLeft by remember { mutableStateOf(0L)} // 0L is a Long integer

    LaunchedEffect(game.turnEndsAt){
        while(game.turnEndsAt > 0 && game.winnerId == null){
            secondsLeft = maxOf(0L, (game.turnEndsAt - System.currentTimeMillis()) / 1000)
            delay(1000)
        }
        if(game.turnEndsAt == 0L) secondsLeft = 0
    }

    val currentTurnName = game.players.firstOrNull {
        it.id == game.currentTurnId
    }?.name ?: "Unknown player"

    val canAct =
        actionsConnected &&
        isMyTurn &&
        !leaving &&
        !acting

    // arrange the player relative to their own position
    val myIndex = game.players.indexOfFirst { it.id == myPlayerId }

    val opponents = if(myIndex >= 0) {
        game.players.drop(myIndex + 1) +
                game.players.take(myIndex)
    } else {
        game.players
    }

    // with 3 or more opponents, use side positions
    val useSides = opponents.size >= 3

    val topPlayers = if(useSides) {
        opponents.drop(1).dropLast(1)
    } else {
        opponents
    }

    val leftPlayer = if (useSides) {
        opponents.first()
    } else {
        null
    }

    val rightPlayer = if(useSides) {
        opponents.last()
    } else {
        null
    }

    // Make cards smaller when the hand gets larger
    val handCardWidth = when {
        expanded -> 66.dp
        game.yourHand.size <= 7 -> 66.dp
        game.yourHand.size <= 14 -> 56.dp
        else -> 48.dp
    }

    //clear the section if the selected card is no longer in your hand
    LaunchedEffect(game.yourHand, isMyTurn) {
        if(!isMyTurn || game.yourHand.none {
            it.id == selectedCardId
            }
        ) {
            selectedCardId = null
        }
    }


    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),

        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {

        // 1. room information
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Room: ${game.code}",
                fontWeight = FontWeight.Bold
            )

            TextButton(
                onClick = onBack,
                enabled = !leaving && !acting
            ) {
                Text(if (leaving) "Leaving..." else "Leave")
            }
        }

        // 2. current turn
        val turnMessage = when {
            game.winnerId != null -> {
                val winnerName = game.players.firstOrNull{
                    it.id == game.winnerId
                }?.name

                when {
                    game.winnerId == myPlayerId -> "You win!"
                    winnerName != null -> "$winnerName wins!"
                    else -> "Game over"
                }
            }

            game.currentTurnId.isBlank() -> "Match stopped"
            isMyTurn -> "It's your turn!"
            else -> "$currentTurnName's turn"
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = Color(0xFFFFCC00),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text(
                text = if(game.turnEndsAt > 0 && game.winnerId == null) 
                    "$turnMessage (${secondsLeft}s)"
                else turnMessage,
                modifier = Modifier.padding(12.dp),
                color = Color.Black,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
        }

        // 3. opponents at the top
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            topPlayers.forEach { player ->
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    OpponentSeat(
                        player = player,
                        isCurrentTurn =
                            player.id == game.currentTurnId
                    )
                }
            }
        }

        // 4. central playing area
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.Center
            ) {
                leftPlayer?.let{ player ->
                    OpponentSeat(
                        player = player,
                        isCurrentTurn =
                            player.id == game.currentTurnId
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                //Draw pile
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CardFace(
                        label="UNO",
                        background = Color(0xFF202020),
                        width = 64.dp,
                        enabled = canAct,
                        onClick = onDrawCard
                    )

                    Text("Draw")
                    // don't know if this is really necessary
                    Text(
                        "${game.drawPileCount} left",
                        fontSize = 12.sp
                    )
                }

                //Discard pile
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    UnoCard(
                        card = game.topCard,
                        width = 64.dp
                    )
                    Text("Discard")
                    Text(
                        "Color: ${game.currentColor}",
                        fontSize = 12.sp
                    )
                }
            }

            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.Center
            ) {
                rightPlayer?.let{ player ->
                    OpponentSeat(
                        player = player,
                        isCurrentTurn =
                            player.id == game.currentTurnId
                    )
                }
            }
        }

        Button(
            onClick = onDrawCard,
            enabled = canAct
        ) {
            Text("Draw card")
        }

        HorizontalDivider()

        // 5. your hand

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Your hand (${game.yourHand.size})",
                fontWeight = FontWeight.Bold
            )

            TextButton(
                onClick = {expanded = !expanded}
            ) {
                Text(
                    if (expanded) "Close" else "Expand"
                )
            }
        }

        if(expanded) {
            // expand hand -> scrollable grid
            LazyVerticalGrid(
                columns = GridCells.Adaptive(
                    minSize = handCardWidth + 8.dp
                ),
                modifier = Modifier.fillMaxWidth().height(210.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ){
                items(
                    items = game.yourHand,
                    key = {it.id}
                ) { card ->
                    Box(
                        contentAlignment = Alignment.Center
                    ) {
                        UnoCard(
                            card = card,
                            width = handCardWidth,
                            selected = selectedCardId == card.id,
                            enabled = isMyTurn && !acting && !leaving,
                            onClick = {selectedCardId = card.id}
                        )
                    }
                }
            }
        } else {
            // Normal hand: a horizontally scrollable row
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(
                    items = game.yourHand,
                    key = {it.id}
                ) { card ->
                    UnoCard(
                        card = card,
                        width = handCardWidth,
                        selected = selectedCardId == card.id,
                        enabled = isMyTurn && !acting && !leaving,
                        onClick = { selectedCardId = card.id }
                    )
                }
            }
        }

        // 6. play selected card
        Button(
            onClick = {
                selectedCardId?.let{ cardId ->
                    onPlayCard(cardId)
                }
            },
            enabled = canAct && selectedCardId != null,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                if(acting) "Waiting for server..."
                else "Play selected card"
            )
        }

        if(error != null) {
            Text(
                text = error,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
// reusable component that receives different player info
// the palyer whose turn it is will have a yellow background
private fun OpponentSeat(
    player: GamePlayer,
    isCurrentTurn: Boolean
) {
    Surface(
        color = if(isCurrentTurn) {
            Color(0xFFFFCC00)
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = player.name.take(1).uppercase(),
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = if(isCurrentTurn) Color.Black
                else MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text(
                text = player.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = FontWeight.Bold,
                color = if (isCurrentTurn) Color.Black
                else MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text(
                text = "${player.cardCount} cards",
                fontSize = 12.sp,
                color = if (isCurrentTurn) Color.Black
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

//create card components
@Composable
private fun UnoCard(
    card: GameCard,
    width: Dp,
    selected: Boolean = false,
    enabled: Boolean = false,
    onClick: () -> Unit = {}
) {
    val background = when (card.color) {
        "red" -> Color(0xFFD62828)
        "yellow" -> Color(0xFFEAB308)
        "green" -> Color(0xFF15803D)
        "blue" -> Color(0xFF2563EB)
        else -> Color(0xFF202020)
    }

    // values correspond to the ones in deck.ts
    val label = when (card.value) {
        "skip" -> "SKIP"
        "reverse" -> "REV"
        "draw2" -> "+2"
        "draw4" -> "+4"
        "discard_all" -> "ALL"
        "skip_everyone" -> "SKIP ALL"
        "wild_reverse_draw4" -> "REV +4"
        "wild_draw6" -> "+6"
        "wild_draw10" -> "+10"
        "wild_color_roulette" -> "ROULETTE"
        else -> card.value
    }

    CardFace(
        label = label,
        background = background,
        width = width,
        selected = selected,
        enabled = enabled,
        onClick = onClick
    )
}

@Composable
private fun CardFace(
    label: String,
    background: Color,
    width: Dp,
    selected: Boolean = false,
    enabled: Boolean = false,
    onClick: () -> Unit = {}
) {
    Surface(
        modifier = Modifier
            .width(width)
            .height(width * 1.5f)
            .clickable(
                enabled = enabled,
                onClick = onClick
            ),
        shape = RoundedCornerShape(8.dp),
        color = background,
        border = androidx.compose.foundation.BorderStroke(
            width = if (selected) 4.dp else 2.dp,
            color = if (selected) {
                Color(0xFFFFD54F)
            } else {
                Color.White
            }
        )
    ) {
        Box(
            modifier = Modifier.padding(5.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = Color.White,
                fontWeight = FontWeight.Black,
                fontSize = when {
                    label.length > 4 -> 10.sp
                    label.length > 2 -> 14.sp
                    else -> 24.sp
                },
                textAlign = TextAlign.Center
            )
        }
    }
}

// testing and seeing if it works
@Composable
private fun PreviewGameScreen(playerCount: Int) {

    val examplePlayers = listOf(
        GamePlayer("p1", "You", 7),
        GamePlayer("p2", "Elisa", 7),
        GamePlayer("p3", "Marco", 7),
        GamePlayer("p4", "Amina", 7),
        GamePlayer("p5", "Luca", 7),
        GamePlayer("p6", "Anna", 7)
    )

    val exampleHand = listOf(
        GameCard("c1", "red", "5"),
        GameCard("c2", "blue", "3"),
        GameCard("c3", "green", "8"),
        GameCard("c4", "yellow", "draw2"),
        GameCard("c5", "wild", "wild_draw6"),
        GameCard("c6", "red", "7"),
        GameCard("c7", "blue", "reverse")
    )

    val exampleGame = GameStartState(
        code = "ABCDK",
        currentTurnId = "p1",
        yourHand = exampleHand,
        topCard = GameCard("c8", "red", "9"),
        players = examplePlayers.take(playerCount),
        drawPileCount = 168 - playerCount * 7 - 1
    )

    UNO_no_mercyTheme {
        GameScreen(
            game = exampleGame,
            myPlayerId = "p1",
            onBack = {}
        )
    }
}

@Preview(
    name = "Two players",
    showBackground = true,
    widthDp = 393,
    heightDp = 850
)
@Composable
fun GameScreenTwoPlayersPreview() {
    PreviewGameScreen(2)
}

@Preview(
    name = "Three players",
    showBackground = true,
    widthDp = 393,
    heightDp = 850
)
@Composable
fun GameScreenThreePlayersPreview() {
    PreviewGameScreen(3)
}

@Preview(
    name = "Four players",
    showBackground = true,
    widthDp = 393,
    heightDp = 850
)
@Composable
fun GameScreenFourPlayersPreview() {
    PreviewGameScreen(4)
}

@Preview(
    name = "Five players",
    showBackground = true,
    widthDp = 393,
    heightDp = 850
)
@Composable
fun GameScreenFivePlayersPreview() {
    PreviewGameScreen(5)
}

@Preview(
    name = "Six players",
    showBackground = true,
    widthDp = 393,
    heightDp = 850
)
@Composable
fun GameScreenSixPlayersPreview() {
    PreviewGameScreen(6)
}