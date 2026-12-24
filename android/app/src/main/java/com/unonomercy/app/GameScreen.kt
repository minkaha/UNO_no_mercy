package com.unonomercy.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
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
import com.unonomercy.app.ui.theme.UnoColors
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
    onPlayCards: (List<String>, String?, String?) -> Unit = { _, _, _ -> },
    onChooseRouletteColor: (String) -> Unit = {},
    onDrawCard: () -> Unit = {},
    unoEvent: UnoEvent? = null,
    onCallUno: () -> Unit = {}
) {
    // local interface state: is the hand expanded?
    var expanded by remember(game.code) {
        mutableStateOf(false)
    }

    // the selected cards, in the order they were tapped (the last one will end up on top)
    var selectedIds by remember(game.code) {
        mutableStateOf<List<String>>(emptyList())
    }

    var showColorDialog by remember(game.code) {
        mutableStateOf(false)
    }

    // Controls the opponent-selection dialog for a 7
    var showTargetDialog by remember(game.code) {
        mutableStateOf(false)
    }

    val isMyTurn =
        myPlayerId == game.currentTurnId &&
                game.winnerId == null

    var secondsLeft by remember { mutableStateOf(0L) } // 0L is a Long integer

    LaunchedEffect(game.turnEndsAt) {
        while (game.turnEndsAt > 0 && game.winnerId == null) {
            secondsLeft = maxOf(0L, (game.turnEndsAt - System.currentTimeMillis()) / 1000)
            delay(1000)
        }
        if (game.turnEndsAt == 0L) secondsLeft = 0
    }

    val currentTurnName = game.players.firstOrNull {
        it.id == game.currentTurnId
    }?.name ?: "Unknown player"

    val isMyPlayerEliminated = game.players.firstOrNull {
        it.id == myPlayerId
    }?.eliminated == true

    val canAct =
        actionsConnected &&
                isMyTurn &&
                !isMyPlayerEliminated &&
                !leaving &&
                !acting &&
                game.roulette == null &&
                game.winnerId == null

    val me = game.players.firstOrNull { it.id == myPlayerId }
    val handSize = game.yourHand.size

    // 1 card at any moment, or 2 cards on your own turn (calling before you play)
    val canCallUno =
        actionsConnected &&
                !leaving &&
                me != null && !me.eliminated && !me.calledUno &&
                game.winnerId == null &&
                (handSize == 1 || (handSize == 2 && isMyTurn && game.roulette == null))

    val selectedCards = cardsOf(selectedIds, game.yourHand)
    val canPlaySelection = canPlayTogether(selectedCards, game.playableCardIds)

    // after picking one card: are there others that could join it?
    val canAddMore = selectedCards.isNotEmpty() && game.yourHand.any { card ->
        card.id !in selectedIds && canPlayTogether(selectedCards + card, game.playableCardIds)
    }

    val canDraw =
        canAct &&
                (
                        game.pendingDraw > 0 ||
                                (!game.hasDrawn && game.playableCardIds.isEmpty())
                        )

    // arrange the player relative to their own position
    val myIndex = game.players.indexOfFirst { it.id == myPlayerId }

    val opponents = if (myIndex >= 0) {
        game.players.drop(myIndex + 1) +
                game.players.take(myIndex)
    } else {
        game.players
    }

    // with 3 or more opponents, use side positions
    val useSides = opponents.size >= 3

    val topPlayers = if (useSides) {
        opponents.drop(1).dropLast(1)
    } else {
        opponents
    }

    val leftPlayer = if (useSides) {
        opponents.first()
    } else {
        null
    }

    val rightPlayer = if (useSides) {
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

    // keep the selection valid when the hand or the playable cards change
    LaunchedEffect(game.yourHand, game.playableCardIds, isMyTurn) {
        selectedIds = if (!isMyTurn) emptyList()
        else cleanSelection(selectedIds, game.yourHand, game.playableCardIds)
    }


Box(modifier = modifier.fillMaxSize()) {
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
                val winnerName = game.players.firstOrNull {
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
                text = if (game.turnEndsAt > 0 && game.winnerId == null)
                    "$turnMessage (${secondsLeft}s)"
                else turnMessage,
                modifier = Modifier.padding(12.dp),
                color = Color.Black,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
        }

        if (isMyPlayerEliminated) {
            Text(
                text = "You have been eliminated!",
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.error,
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
                leftPlayer?.let { player ->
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
                    UnoCardBack(
                        modifier = Modifier
                            .width(64.dp)
                            .clickable(enabled = canDraw, onClick = onDrawCard)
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
                rightPlayer?.let { player ->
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
            enabled = canDraw
        ) {
            Text(
                when {
                    game.pendingDraw > 0 -> "Take penalty (${game.pendingDraw})"
                    game.hasDrawn -> "Already drawn"
                    else -> "Draw until playable"
                }
            )
        }

        if (isMyTurn && game.roulette == null) {

            when {
                game.pendingDraw > 0 -> {
                    Text(
                        text = when {
                            game.pendingType == "wrd4" ->
                                "Wild Reverse Draw 4 penalty: " +
                                        "only another Wild Reverse Draw 4 can be stacked. " +
                                        "Otherwise, take ${game.pendingDraw} cards."

                            game.playableCardIds.isNotEmpty() ->
                                "Draw penalty: stack a valid draw card " +
                                        "or take ${game.pendingDraw} cards."

                            else ->
                                "You must take ${game.pendingDraw} cards."
                        },
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                }

                game.hasDrawn -> {
                    Text(
                        "You have drawn. Play a playable card to finish your turn.",
                        textAlign = TextAlign.Center
                    )
                }

                canAct && game.playableCardIds.isEmpty() -> {
                    Text(
                        "No playable cards. Draw until you find one.",
                        textAlign = TextAlign.Center
                    )
                }
            }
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
                onClick = { expanded = !expanded }
            ) {
                Text(
                    if (expanded) "Close" else "Expand"
                )
            }
        }

        if (expanded) {
            // expand hand -> scrollable grid
            LazyVerticalGrid(
                columns = GridCells.Adaptive(
                    minSize = handCardWidth + 8.dp
                ),
                modifier = Modifier.fillMaxWidth().height(210.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(
                    items = game.yourHand,
                    key = { it.id }
                ) { card ->
                    Box(
                        contentAlignment = Alignment.Center
                    ) {
                        UnoCard(
                            card = card,
                            width = handCardWidth,
                            selected = card.id in selectedIds,
                            order = if (selectedIds.size > 1) selectedIds.indexOf(card.id) + 1 else null,
                            enabled = canAct,
                            onClick = {
                                selectedIds = toggleSelection(selectedIds, card, game.yourHand, game.playableCardIds)
                            }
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
                    key = { it.id }
                ) { card ->
                    UnoCard(
                        card = card,
                        width = handCardWidth,
                        selected = card.id in selectedIds,
                        order = if (selectedIds.size > 1) selectedIds.indexOf(card.id) + 1 else null,
                        enabled = canAct,
                        onClick = {
                            selectedIds = toggleSelection(selectedIds, card, game.yourHand, game.playableCardIds)
                        }
                    )
                }
            }
        }

        // 6. play selected card
        Button(
            onClick = {
                // the FIRST card decides what else is needed (rules.ts checks the first one)
                val first = selectedCards.firstOrNull()
                when {
                    first == null -> {}
                    needsColorChoice(first) -> showColorDialog = true
                    first.value == "7" -> showTargetDialog = true
                    else -> onPlayCards(selectedIds, null, null)
                }
            },
            enabled = canAct && canPlaySelection,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                when {
                    acting -> "Waiting for server..."
                    selectedIds.size > 1 -> "Play ${selectedIds.size} cards"
                    else -> "Play selected card"
                }
            )
        }

        // a hint, only when more cards could join the selection
        if (canAct && canAddMore) {
            Text(
                text = "Tap more cards with the same value to play them together. The last one you tap ends up on top.",
                fontSize = 12.sp,
                textAlign = TextAlign.Center
            )
        }

        // 7. UNO! (also works right after your turn, when it's already someone else's turn)
        UnoCallButton(
            enabled = canCallUno,
            called = me?.calledUno == true,
            onClick = onCallUno,
            modifier = Modifier.fillMaxWidth()
        )

        if (error != null) {
            Text(
                text = error,
                color = MaterialTheme.colorScheme.error
            )
        }
    }

    UnoNotice(
        event = unoEvent,
        myPlayerId = myPlayerId,
        modifier = Modifier
            .align(Alignment.TopCenter)
            .padding(top = 48.dp)
    )
}

    // color section dialogue
    if(showColorDialog) {

        val colorOptions = listOf(
            Triple("Red", "red", Color(0xFFD62828)),
            Triple("Yellow", "yellow", Color(0xFFEAB308)),
            Triple("Green", "green", Color(0xFF15803D)),
            Triple("Blue", "blue", Color(0xFF2563EB))
        )

        AlertDialog(
            onDismissRequest = {
                showColorDialog = false
            },

            title = {
                Text("Choose a color")
            },

            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Select the color you want.")
                    colorOptions.forEach{(label, value, color) ->
                        Button(
                            onClick = {
                                if (selectedIds.isNotEmpty()) onPlayCards(selectedIds, value, null)
                                showColorDialog = false
                            },
                            modifier = Modifier.fillMaxWidth(),

                            colors = ButtonDefaults.buttonColors(
                                containerColor = color,
                                contentColor = Color.White
                            )
                        ) {
                            Text(label)
                        }
                    }
                }
            },

            confirmButton = {},

            dismissButton = {
                TextButton(
                    onClick = {
                        showColorDialog = false
                    }
                ) {
                    Text("Cancel")
                }
            }
        )
    }


    // Opponent selection dialog for the 7 card
    if (showTargetDialog) {

        // You cannot choose yourself or an eliminated player
        val eligibleTargets = game.players.filter { player ->
            player.id != myPlayerId && !player.eliminated
        }

        AlertDialog(
            onDismissRequest = {
                showTargetDialog = false
            },

            title = {
                Text("Choose a player")
            },

            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "Choose the opponent with whom you want to swap hands."
                    )

                    if (eligibleTargets.isEmpty()) {
                        Text("No eligible opponents available.")
                    }

                    eligibleTargets.forEach { target ->

                        Button(
                            onClick = {
                                if (selectedIds.isNotEmpty()) onPlayCards(selectedIds, null, target.id)
                                showTargetDialog = false
                            },

                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                "${target.name} (${target.cardCount} cards)"
                            )
                        }
                    }
                }
            },

            confirmButton = {},

            dismissButton = {
                TextButton(
                    onClick = {
                        showTargetDialog = false
                    }
                ) {
                    Text("Cancel")
                }
            }
        )
    }


    game.roulette?.let { roulette ->

        val victimName = game.players
            .firstOrNull { it.id == roulette.victimId }
            ?.name ?: "The next player"

        when (roulette.phase) {

            "choosing" -> {

                if (roulette.victimId == myPlayerId) {

                    AlertDialog(
                        onDismissRequest = {},
                        title = {
                            Text("Color Roulette")
                        },
                        text = {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("Choose a color for the Roulette.")

                                Button(
                                    onClick = {
                                        onChooseRouletteColor("red")
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Red")
                                }

                                Button(
                                    onClick = {
                                        onChooseRouletteColor("yellow")
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Yellow")
                                }

                                Button(
                                    onClick = {
                                        onChooseRouletteColor("green")
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Green")
                                }

                                Button(
                                    onClick = {
                                        onChooseRouletteColor("blue")
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Blue")
                                }
                            }
                        },
                        confirmButton = {}
                    )

                } else {

                    AlertDialog(
                        onDismissRequest = {},
                        title = {
                            Text("Color Roulette")
                        },
                        text = {
                            Text("$victimName is choosing a color...")
                        },
                        confirmButton = {}
                    )
                }
            }

            "revealing" -> {

                AlertDialog(
                    onDismissRequest = {},
                    title = {
                        Text("Roulette Results")
                    },
                    text = {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "Chosen color: ${
                                    roulette.color?.uppercase() ?: "Unknown"
                                }"
                            )

                            Text("Revealed cards:")

                            if (roulette.revealed.isEmpty()) {
                                Text("Waiting for cards...")
                            }

                            roulette.revealed.forEach { card ->
                                Text(
                                    "${card.color.uppercase()} - ${card.value}"
                                )
                            }
                        }
                    },
                    confirmButton = {}
                )
            }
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
    val backgroundColor = when {
        player.eliminated ->
            MaterialTheme.colorScheme.errorContainer

        isCurrentTurn ->
            Color(0xFFFFCC00)

        else ->
            MaterialTheme.colorScheme.surfaceVariant
    }

    val contentColor = when {
        player.eliminated ->
            MaterialTheme.colorScheme.onErrorContainer

        isCurrentTurn ->
            Color.Black

        else ->
            MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        color = backgroundColor,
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
                color = contentColor
            )

            Text(
                text = player.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = FontWeight.Bold,
                color = contentColor
            )

            Text(
                text = if (player.eliminated) {
                    "ELIMINATED"
                } else {
                    "${player.cardCount} cards"
                },
                fontSize = 12.sp,
                fontWeight = if (player.eliminated) {
                    FontWeight.Bold
                } else {
                    FontWeight.Normal
                },
                color = contentColor
            )

            if(!player.connected && !player.eliminated) {
                Text(
                    text = "OFFLINE",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = contentColor
                )
            }
        }
    }
}


//create card components
//create card components
@Composable
private fun UnoCard(
    card: GameCard,
    width: Dp,
    selected: Boolean = false,
    enabled: Boolean = false,
    order: Int? = null,
    onClick: () -> Unit = {}
) {
    val shape = RoundedCornerShape(width * 0.08f)

    Box {
        UnoCardFace(
            card = card,
            modifier = Modifier
                .width(width)
                // a yellow outline only on the selected card
                .then(if (selected) Modifier.border(3.dp, UnoColors.Yellow, shape) else Modifier)
                .clickable(enabled = enabled, onClick = onClick)
        )

        if (order != null && order > 0) {
            Text(
                text = "$order",
                color = UnoColors.TextDark,
                fontWeight = FontWeight.Black,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .size(20.dp)
                    .background(UnoColors.Yellow, CircleShape)
                    .border(2.dp, UnoColors.Ink, CircleShape)
                    .wrapContentHeight()      // centers the number vertically in the circle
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