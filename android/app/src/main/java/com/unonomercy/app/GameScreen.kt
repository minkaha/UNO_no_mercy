package com.unonomercy.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.unonomercy.app.ui.theme.ProtestStrike
import com.unonomercy.app.ui.theme.UNO_no_mercyTheme
import com.unonomercy.app.ui.theme.UnoColors
import kotlinx.coroutines.delay
import kotlin.math.ceil
import kotlin.math.roundToInt

// Where the opponents sit, as (x, y) = percentages of the screen (the prototype's "positions"),
// listed in TURN ORDER starting from your left: with direction = 1 the next player
// is the first seat, then the turn goes around the table clockwise.
private val SEATS: Map<Int, List<Pair<Float, Float>>> = mapOf(
    1 to listOf(0.50f to 0.19f),
    2 to listOf(0.29f to 0.19f, 0.71f to 0.19f),
    3 to listOf(0.12f to 0.48f, 0.50f to 0.19f, 0.88f to 0.48f),
    4 to listOf(0.12f to 0.48f, 0.29f to 0.19f, 0.71f to 0.19f, 0.88f to 0.48f),
    5 to listOf(0.12f to 0.58f, 0.13f to 0.25f, 0.50f to 0.19f, 0.87f to 0.25f, 0.88f to 0.58f)
)

@Composable
fun GameScreen(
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
    // ---------- what only this screen remembers ----------
    var expanded by remember(game.code) { mutableStateOf(false) }
    var selectedIds by remember(game.code) { mutableStateOf<List<String>>(emptyList()) }
    var showColorDialog by remember(game.code) { mutableStateOf(false) }
    var showTargetDialog by remember(game.code) { mutableStateOf(false) }
    var eliminationSeen by remember(game.code) { mutableStateOf(false) }

    // ---------- values computed from the game state ----------
    val me = game.players.firstOrNull { it.id == myPlayerId }
    val iAmOut = me?.eliminated == true
    val isMyTurn = myPlayerId == game.currentTurnId && game.winnerId == null

    val canAct = actionsConnected && isMyTurn && !iAmOut && !leaving && !acting &&
            game.roulette == null && game.winnerId == null

    val canDraw = canAct

    val selectedCards = cardsOf(selectedIds, game.yourHand)
    val canPlaySelection = canAct && canPlayTogether(selectedCards, game.playableCardIds)
    val canAddMore = selectedCards.isNotEmpty() && game.yourHand.any { card ->
        card.id !in selectedIds && canPlayTogether(selectedCards + card, game.playableCardIds)
    }

    // 1 card at any moment, or 2 cards on your own turn (same rule as canCallUno() in room.ts)
    val handSize = game.yourHand.size
    val canCallUno = actionsConnected && !leaving && me != null && !me.eliminated && !me.calledUno &&
            game.winnerId == null &&
            (handSize == 1 || (handSize == 2 && isMyTurn && game.roulette == null))

    // the opponents in turn order, starting from the player after me
    val myIndex = game.players.indexOfFirst { it.id == myPlayerId }
    val opponents = if (myIndex >= 0) {
        game.players.drop(myIndex + 1) + game.players.take(myIndex)
    } else {
        game.players
    }

    // keep the selection valid when the hand or the playable cards change
    LaunchedEffect(game.yourHand, game.playableCardIds, isMyTurn) {
        selectedIds = if (!isMyTurn) emptyList()
        else cleanSelection(selectedIds, game.yourHand, game.playableCardIds)
    }

    // the FIRST card decides what else is needed (rules.ts checks the first one)
    fun playSelection() {
        val first = selectedCards.firstOrNull() ?: return
        // I'm playing my whole hand: I win, so there is nothing left to choose
        val goingOut = selectedCards.size == game.yourHand.size
        when {
            !goingOut && needsColorChoice(first) -> showColorDialog = true
            !goingOut && first.value == "7" -> showTargetDialog = true
            else -> {
                onPlayCards(selectedIds, null, null)
                expanded = false
            }
        }
    }

    // ---------- the texts in the middle of the table ----------
    val unoMessage = rememberUnoMessage(unoEvent, myPlayerId)
    val turnName = game.players.firstOrNull { it.id == game.currentTurnId }?.name?.uppercase() ?: "?"
    val roulette = game.roulette
    val victimName = game.players.firstOrNull { it.id == roulette?.victimId }?.name?.uppercase() ?: "THE NEXT PLAYER"

    val notice = unoMessage ?: when {
        game.winnerId != null -> if (game.winnerId == myPlayerId) "YOU WIN!" else "GAME OVER"
        game.currentTurnId.isBlank() -> "MATCH STOPPED"
        roulette != null && roulette.phase == "choosing" ->
            if (roulette.victimId == myPlayerId) "PICK THE ROULETTE COLOUR!" else "$victimName IS CHOOSING A COLOUR…"
        roulette != null -> "ROULETTE: $victimName IS DRAWING…"
        isMyTurn && game.pendingDraw > 0 -> "STACK OR DRAW ${game.pendingDraw}!"
        isMyTurn -> "IT'S YOUR TURN!"
        else -> "IT'S $turnName'S TURN!"
    }

    // the small line above your hand: an error first, otherwise a hint
    val handHint = when {
        error != null -> error
        !canAct -> null
        game.pendingDraw > 0 && game.pendingType == "wrd4" ->
            "Only a Wild Reverse +4 can be stacked. Otherwise press DRAW."
        game.pendingDraw > 0 && game.playableCardIds.isNotEmpty() ->
            "Stack a draw card, or press DRAW to take ${game.pendingDraw}."
        game.pendingDraw > 0 -> "Press DRAW to take ${game.pendingDraw} cards."
        game.playableCardIds.isEmpty() -> "No playable cards: press DRAW to take a card."
        game.hasDrawn -> "Draw again, or play a card."
        canAddMore -> "Tap more cards with the same value to play them together."
        else -> null
    }

    UnoScreen(modifier = modifier, showCards = false) {
        val u = LocalUnit.current

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val w = maxWidth
            val h = maxHeight

            // 1) top bar: EXIT | direction | seconds, and the timer bar under it
            GameHud(
                direction = game.direction,
                turnEndsAt = if (game.winnerId == null) game.turnEndsAt else 0L,
                exitEnabled = !leaving,
                onExit = onBack,
                modifier = Modifier
                    .padding(start = w * 0.03f, end = w * 0.03f, top = h * 0.015f)
                    .fillMaxWidth()
                    .height(h * 0.07f)
            )
            if (game.turnEndsAt > 0 && game.winnerId == null) {
                TimerBar(
                    turnEndsAt = game.turnEndsAt,
                    modifier = Modifier
                        .padding(start = w * 0.03f, end = w * 0.03f, top = h * 0.09f)
                        .fillMaxWidth()
                        .height(u * 0.65f)
                )
            }

            // 2) the opponents around the table
            val seats = SEATS[opponents.size.coerceIn(1, 5)] ?: emptyList()
            opponents.take(5).forEachIndexed { i, player ->
                val (x, y) = seats[i]
                OpponentSeat(
                    player = player,
                    isTurn = player.id == game.currentTurnId && game.winnerId == null,
                    onSide = x < 0.2f || x > 0.8f,
                    modifier = Modifier.centerAt(x, y)
                )
            }

            // 3) the middle of the table
            // the middle column, from top to bottom: notice, active colour, piles.
            // The y values leave about 8 dp of empty space between one element and the next.
            TableNotice(text = notice, modifier = Modifier.centerAt(0.5f, 0.307f).width(w * 0.58f))
            ActiveColorLabel(color = game.currentColor, modifier = Modifier.centerAt(0.5f, 0.36f))
            Piles(
                topCard = game.topCard,
                drawText = if (game.pendingDraw > 0) "DRAW ${game.pendingDraw}" else "DRAW",
                canDraw = canDraw,
                showDraw = !iAmOut,
                onDraw = onDrawCard,
                modifier = Modifier.centerAt(0.5f, 0.535f)
            )
            if (game.pendingDraw > 0) {
                PenaltyBadge(
                    amount = game.pendingDraw,
                    modifier = Modifier.centerAt(0.5f, 0.64f, offsetX = u * 19.5f)
                )
            }

            // 4) the bottom: your hand, or the spectator bar once you are out
            if (iAmOut) {
                SpectatorBar(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(h * 0.13f)
                )
            } else {
                HandBar(
                    me = me,
                    seatIndex = myIndex,
                    hand = game.yourHand,
                    isMyTurn = isMyTurn,
                    selectedIds = selectedIds,
                    playableIds = game.playableCardIds,
                    canAct = canAct,
                    hint = handHint,
                    isError = error != null,
                    canPlay = canPlaySelection,
                    canCallUno = canCallUno,
                    onTapCard = { card ->
                        selectedIds = toggleSelection(selectedIds, card, game.yourHand, game.playableCardIds)
                    },
                    onOpenHand = { expanded = true },
                    onPlay = { playSelection() },
                    onCallUno = onCallUno,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(h * 0.29f)
                )
            }

            // 5) the big hand, on top of the table
            if (expanded && !iAmOut) {
                ExpandedHand(
                    hand = game.yourHand,
                    selectedIds = selectedIds,
                    playableIds = game.playableCardIds,
                    canAct = canAct,
                    hint = handHint,
                    canPlay = canPlaySelection,
                    onTapCard = { card ->
                        selectedIds = toggleSelection(selectedIds, card, game.yourHand, game.playableCardIds)
                    },
                    onPlay = { playSelection() },
                    onClose = { expanded = false }
                )
            }

            // 6) dialogs (drawn last = on top of everything)
            if (showColorDialog) {
                ColorChoiceDialog(
                    title = "PICK A COLOR",
                    message = "Choose the next active colour.",
                    enabled = canAct,
                    onPick = { color ->
                        if (selectedIds.isNotEmpty()) onPlayCards(selectedIds, color, null)
                        showColorDialog = false
                        expanded = false
                    },
                    onClose = { showColorDialog = false }
                )
            }

            if (showTargetDialog) {
                TargetDialog(
                    // you cannot choose yourself or an eliminated player
                    targets = game.players.filter { it.id != myPlayerId && !it.eliminated },
                    enabled = canAct,
                    onPick = { target ->
                        if (selectedIds.isNotEmpty()) onPlayCards(selectedIds, null, target.id)
                        showTargetDialog = false
                        expanded = false
                    },
                    onClose = { showTargetDialog = false }
                )
            }

            if (roulette != null && roulette.phase == "choosing" && roulette.victimId == myPlayerId) {
                ColorChoiceDialog(
                    title = "COLOR ROULETTE",
                    message = "Pick a colour: you will draw until you find it!",
                    enabled = actionsConnected && !acting,
                    onPick = onChooseRouletteColor,
                    onClose = null
                )
            } else if (roulette != null && roulette.phase == "revealing") {
                RouletteRevealDialog(
                    victimName = if (roulette.victimId == myPlayerId) "YOU" else victimName,
                    color = roulette.color,
                    revealed = roulette.revealed
                )
            }

            if (iAmOut && !eliminationSeen && game.winnerId == null) {
                EliminatedDialog(
                    onKeepWatching = { eliminationSeen = true },
                    onLeave = {
                        eliminationSeen = true
                        onBack()
                    }
                )
            }
        }
    }
}

// ======================================================================
// Placement
// ======================================================================

// Puts the CENTER of this element at (x, y) = fractions of the parent's size.
// It is the CSS "left: x%; top: y%; transform: translate(-50%, -50%)".
// The parent must be a Box that fills the screen.
private fun Modifier.centerAt(x: Float, y: Float, offsetX: Dp = 0.dp): Modifier =
    this.layout { measurable, constraints ->
        // measure the element with its natural size
        val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
        // this element takes the whole parent...
        layout(constraints.maxWidth, constraints.maxHeight) {
            // ...and draws its content centered on (x, y)
            placeable.place(
                x = (constraints.maxWidth * x - placeable.width / 2f + offsetX.toPx()).roundToInt(),
                y = (constraints.maxHeight * y - placeable.height / 2f).roundToInt()
            )
        }
    }

// a line along the top edge (CSS "border-top")
private fun Modifier.topLine(width: Dp, color: Color) = this.drawBehind {
    val y = width.toPx() / 2
    drawLine(color, Offset(0f, y), Offset(size.width, y), width.toPx())
}

// a yellow outline drawn a little OUTSIDE the card (CSS outline + outline-offset)
private fun Modifier.selectedOutline(selected: Boolean, width: Dp, gap: Dp, corner: Dp) =
    this.drawWithContent {
        drawContent()
        if (selected) {
            val inset = gap.toPx() + width.toPx() / 2
            drawRoundRect(
                color = UnoColors.Yellow,
                topLeft = Offset(-inset, -inset),
                size = Size(size.width + inset * 2, size.height + inset * 2),
                cornerRadius = CornerRadius(corner.toPx() + inset),
                style = Stroke(width = width.toPx())
            )
        }
    }

// ======================================================================
// Top bar
// ======================================================================

@Composable
private fun GameHud(
    direction: Int,
    turnEndsAt: Long,
    exitEnabled: Boolean,
    onExit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val u = LocalUnit.current

    Box(modifier) {
        Text(
            text = "← EXIT",
            maxLines = 1,
            style = unoTextStyle(FontFamily.Default, unitSp(1.7f), Color.White, weight = FontWeight.Black),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .clickable(enabled = exitEnabled, onClick = onExit)
                .padding(u * 0.6f)
        )

        Row(
            modifier = Modifier.align(Alignment.Center),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(u * 0.7f)
        ) {
            Text(
                text = if (direction == 1) "↻" else "↺",
                style = unoTextStyle(FontFamily.Default, unitSp(3f), UnoColors.Yellow, weight = FontWeight.Black)
            )
            Text(
                text = if (direction == 1) "CLOCKWISE" else "COUNTERCLOCKWISE",
                style = unoTextStyle(FontFamily.Default, unitSp(1.5f), Color.White, weight = FontWeight.Black)
            )
        }

        if (turnEndsAt > 0) {
            SecondsLeft(turnEndsAt, Modifier.align(Alignment.CenterEnd))
        }
    }
}

// "20 SEC". It has its own clock, so only these two texts are redrawn every 250 ms
@Composable
private fun SecondsLeft(turnEndsAt: Long, modifier: Modifier = Modifier) {
    val u = LocalUnit.current
    val msLeft = rememberMsLeft(turnEndsAt)
    val seconds = ceil(msLeft / 1000.0).toInt()     // 19.2 s left -> "20"

    Row(modifier, verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(u * 0.4f)) {
        Text(
            text = "$seconds",
            style = unoTextStyle(FontFamily.Default, unitSp(2.9f), UnoColors.Yellow, weight = FontWeight.Black)
        )
        Text(
            text = "SEC",
            style = unoTextStyle(FontFamily.Default, unitSp(1.2f), UnoColors.Yellow, weight = FontWeight.Black),
            modifier = Modifier.padding(bottom = u * 0.3f)
        )
    }
}

// milliseconds until turnEndsAt, updated 4 times a second
@Composable
private fun rememberMsLeft(turnEndsAt: Long): Long {
    val msLeft by produceState(initialValue = turnEndsAt - System.currentTimeMillis(), turnEndsAt) {
        while (turnEndsAt > 0) {
            value = (turnEndsAt - System.currentTimeMillis()).coerceAtLeast(0L)
            delay(250)
        }
    }
    return msLeft.coerceAtLeast(0L)
}

// The yellow bar that empties during the turn (red in the last 5 seconds)
@Composable
private fun TimerBar(turnEndsAt: Long, modifier: Modifier = Modifier) {
    val u = LocalUnit.current
    val shape = RoundedCornerShape(u * 1f)

    // the server only says WHEN the turn ends. The length of the turn is
    // what was left when this turnEndsAt arrived (remember(turnEndsAt) = once per turn)
    val turnLength = remember(turnEndsAt) { (turnEndsAt - System.currentTimeMillis()).coerceAtLeast(1L) }
    val msLeft = rememberMsLeft(turnEndsAt)

    val target = if (turnEndsAt > 0) (msLeft.toFloat() / turnLength).coerceIn(0f, 1f) else 0f
    // animate between two updates, so the bar slides instead of jumping
    val fraction by animateFloatAsState(target, tween(250, easing = LinearEasing), label = "timer")

    Box(
        modifier = modifier
            .clip(shape)
            .background(UnoColors.Cream, shape)
            .border(u * 0.12f, UnoColors.Ink, shape)
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction)
                .background(if (turnEndsAt > 0 && msLeft <= 5000) Color(0xFFF84554) else UnoColors.Yellow)
        )
    }
}

// ======================================================================
// Opponents
// ======================================================================

@Composable
private fun OpponentSeat(
    player: GamePlayer,
    isTurn: Boolean,
    onSide: Boolean,
    modifier: Modifier = Modifier
) {
    val u = LocalUnit.current
    val shape = RoundedCornerShape(u * 1.2f)

    val seatModifier = modifier
        .graphicsLayer { alpha = if (player.eliminated) 0.45f else 1f }
        .then(
            if (isTurn) Modifier.background(UnoColors.Wine, shape).border(u * 0.28f, UnoColors.Yellow, shape)
            else Modifier
        )
        .padding(horizontal = u * 0.9f, vertical = u * 0.5f)
        .widthIn(min = if (onSide) u * 9f else u * 12f, max = u * 21f)

    val info: @Composable () -> Unit = {
        Column(horizontalAlignment = if (onSide) Alignment.CenterHorizontally else Alignment.Start) {
            Text(
                text = player.name.uppercase(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = unoTextStyle(ProtestStrike, unitSp(2.1f), Color.White),
                modifier = Modifier.widthIn(max = u * 13f)
            )
            Row(
                modifier = Modifier.padding(top = u * 0.3f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(u * 0.5f)
            ) {
                SmallText(
                    text = when {
                        player.eliminated -> "OUT"
                        player.cardCount == 1 -> "1 CARD"
                        else -> "${player.cardCount} CARDS"
                    },
                    sizeU = 1.3f
                )
                if (player.calledUno && !player.eliminated) {
                    Text(
                        text = "UNO!",
                        style = unoTextStyle(ProtestStrike, unitSp(1.1f), UnoColors.TextDark),
                        modifier = Modifier
                            .background(UnoColors.Yellow, RoundedCornerShape(50))
                            .padding(horizontal = u * 0.5f, vertical = u * 0.2f)
                    )
                }
                // on the same line as the cards, so the seat stays short
                // (whose turn it is, is already shown by the yellow frame)
                if (!player.connected && !player.eliminated) {
                    SmallText("OFFLINE", 0.9f, UnoColors.Yellow)
                }
            }
        }
    }

    if (onSide) {
        Column(seatModifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(u * 0.25f)) {
            CardFan(if (player.eliminated) 0 else player.cardCount)
            info()
        }
    } else {
        Row(seatModifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 0.85f)) {
            CardFan(if (player.eliminated) 0 else player.cardCount)
            info()
        }
    }
}

// up to 3 small card backs, opened like a fan
@Composable
private fun CardFan(count: Int) {
    val u = LocalUnit.current
    // (move left/right, rotation) of the 1st, 2nd and 3rd card: the prototype's .fan .mini
    val layout = listOf(-1.45f to -13f, 0f to -1f, 1.45f to 13f)

    Box(Modifier.size(u * 7f, u * 5.1f), contentAlignment = Alignment.TopCenter) {
        for (i in 0 until minOf(count, 3)) {
            val (dx, rotation) = layout[i]
            MiniCardBack(
                Modifier
                    .padding(top = u * 0.15f)
                    .offset(x = u * dx)
                    .graphicsLayer { rotationZ = rotation }
            )
        }
    }
}

@Composable
private fun MiniCardBack(modifier: Modifier = Modifier) {
    val u = LocalUnit.current
    val shape = RoundedCornerShape(u * 0.5f)

    Box(
        modifier
            .size(u * 3.35f, u * 4.7f)
            .hardShadow(Color(0xFF2B0007), u * 0.17f, u * 0.22f, shape)
            .background(Brush.linearGradient(listOf(Color(0xFFA50C2C), Color(0xFF650519))), shape)
            .border(u * 0.3f, UnoColors.Ink, shape)
    )
}

// ======================================================================
// Middle of the table
// ======================================================================

// "IT'S YOUR TURN!" — Crossfade fades from the old text to the new one
@Composable
private fun TableNotice(text: String, modifier: Modifier = Modifier) {
    val u = LocalUnit.current

    Crossfade(targetState = text, modifier = modifier, label = "notice") { current ->
        Text(
            text = current,
            maxLines = 2,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
            style = unoTextStyle(ProtestStrike, unitSp(2.45f), UnoColors.Yellow).copy(
                lineHeight = unitSp(2.6f),
                shadow = Shadow(
                    color = UnoColors.Ink,
                    offset = Offset(u.value * 0.18f * 2.75f, u.value * 0.23f * 2.75f),
                    blurRadius = 0f
                )
            )
        )
    }
}

// "● ACTIVE COLOUR · RED"
@Composable
private fun ActiveColorLabel(color: String, modifier: Modifier = Modifier) {
    val u = LocalUnit.current
    val known = color in PICKABLE_COLORS

    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 0.6f)) {
        if (known) {
            Box(
                Modifier
                    .size(u * 1.2f)
                    .background(cardColor(color), CircleShape)
                    .border(u * 0.15f, UnoColors.Ink, CircleShape)
            )
        }
        Text(
            text = "ACTIVE COLOUR · " + if (known) color.uppercase() else "—",
            style = unoTextStyle(FontFamily.Default, unitSp(1.15f), UnoColors.Yellow, unitSp(0.13f), FontWeight.Black)
        )
    }
}

// draw pile | DRAW button | discard pile
@Composable
private fun Piles(
    topCard: GameCard,
    drawText: String,
    canDraw: Boolean,
    showDraw: Boolean,
    onDraw: () -> Unit,
    modifier: Modifier = Modifier
) {
    val u = LocalUnit.current
    val pileWidth = u * 7.6f
    val pileShape = RoundedCornerShape(pileWidth * 0.08f)

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(u * if (showDraw) 2.4f else 4f)
    ) {
        UnoCardBack(
            Modifier
                .width(pileWidth)
                .graphicsLayer { rotationZ = -5f }
                .hardShadow(Color(0xFF160005), u * 0.6f, u * 0.65f, pileShape)
        )

        if (showDraw) {
            UnoButton(
                text = drawText,
                onClick = onDraw,
                modifier = Modifier.widthIn(min = u * 9.2f),
                style = UnoButtonStyles.Yellow,
                enabled = canDraw,
                heightU = 5.1f,
                fontSizeU = 2.3f,
                borderU = 0.42f
            )
        }

        UnoCardFace(
            card = topCard,
            modifier = Modifier
                .width(pileWidth)
                .graphicsLayer { rotationZ = 5f }
                .hardShadow(Color(0xFF160005), u * 0.45f, u * 0.5f, pileShape)
        )
    }
}

// "+8 STACK", next to the discard pile while a penalty is waiting
@Composable
private fun PenaltyBadge(amount: Int, modifier: Modifier = Modifier) {
    val u = LocalUnit.current
    val shape = RoundedCornerShape(u * 2f)

    Text(
        text = "+$amount STACK",
        maxLines = 1,
        style = unoTextStyle(FontFamily.Default, unitSp(1.6f), Color.White, weight = FontWeight.Black),
        modifier = modifier
            .hardShadow(Color(0xFF260008), 0.dp, u * 0.3f, shape)
            .background(Color(0xFFC7153F), shape)
            .border(u * 0.35f, UnoColors.Ink, shape)
            .padding(horizontal = u * 0.8f, vertical = u * 0.4f)
    )
}

// ======================================================================
// Bottom bar: you, your hand, your buttons
// ======================================================================

@Composable
private fun HandBar(
    me: GamePlayer?,
    seatIndex: Int,
    hand: List<GameCard>,
    isMyTurn: Boolean,
    selectedIds: List<String>,
    playableIds: List<String>,
    canAct: Boolean,
    hint: String?,
    isError: Boolean,
    canPlay: Boolean,
    canCallUno: Boolean,
    onTapCard: (GameCard) -> Unit,
    onOpenHand: () -> Unit,
    onPlay: () -> Unit,
    onCallUno: () -> Unit,
    modifier: Modifier = Modifier
) {
    val u = LocalUnit.current

    Row(
        modifier = modifier
            .background(Color(0xDC31000D))
            .topLine(u * 0.5f, Color(0xFF1D0007))
            .padding(horizontal = u * 1.5f, vertical = u * 0.65f),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // left: who you are (16%)
        LocalPlayerInfo(
            name = me?.name ?: "YOU",
            seatIndex = seatIndex,
            cards = hand.size,
            isMyTurn = isMyTurn,
            modifier = Modifier.weight(0.16f)
        )

        // middle: the cards (62%), with the hint line on top
        Box(
            modifier = Modifier
                .weight(0.62f)
                .fillMaxHeight()
        ) {
            HandFan(
                hand = hand,
                selectedIds = selectedIds,
                playableIds = playableIds,
                canAct = canAct,
                onTapCard = onTapCard,
                modifier = Modifier.fillMaxSize()
            )
            if (hint != null) {
                Text(
                    text = hint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    style = unoTextStyle(FontFamily.Default, unitSp(1.15f), UnoColors.Yellow, weight = FontWeight.Black)
                        .copy(shadow = Shadow(UnoColors.Ink, Offset(0f, 2f), 0f)),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .offset(y = -(u * 0.8f))
                        .zIndex(10f)
                        .then(if (isError) Modifier.background(Color(0xCC1D0007), RoundedCornerShape(u)) else Modifier)
                )
            }
        }

        // right: the buttons (22%)
        Row(
            modifier = Modifier
                .weight(0.22f)
                .padding(start = u * 0.65f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(u * 1.2f)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(u * 1f)
            ) {
                UnoButton(
                    text = "OPEN HAND",
                    onClick = onOpenHand,
                    modifier = Modifier.fillMaxWidth(),
                    style = UnoButtonStyles.Blue,
                    enabled = hand.isNotEmpty(),
                    heightU = 3.75f,
                    fontSizeU = 1.3f,
                    borderU = 0.42f
                )
                UnoButton(
                    text = if (selectedIds.size > 1) "PLAY (${selectedIds.size})" else "PLAY",
                    onClick = onPlay,
                    modifier = Modifier.fillMaxWidth(),
                    style = UnoButtonStyles.Green,
                    enabled = canPlay,
                    heightU = 3.75f,
                    fontSizeU = 1.3f,
                    borderU = 0.42f
                )
            }
            UnoRoundButton(
                enabled = canCallUno,
                called = me?.calledUno == true,
                onClick = onCallUno,
                sizeU = 7.4f
            )
        }
    }
}

@Composable
private fun LocalPlayerInfo(
    name: String,
    seatIndex: Int,
    cards: Int,
    isMyTurn: Boolean,
    modifier: Modifier = Modifier
) {
    val u = LocalUnit.current

    Column(modifier.padding(u * 0.25f), verticalArrangement = Arrangement.spacedBy(u * 0.35f)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 0.65f)) {
            Box(
                modifier = Modifier
                    .size(u * 3.4f)
                    .hardShadow(Color(0xFF140007), 0.dp, u * 0.3f, CircleShape)
                    .background(AvatarColors[seatIndex.coerceAtLeast(0) % AvatarColors.size], CircleShape)
                    .border(u * 0.32f, UnoColors.Ink, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = name.take(1).uppercase(),
                    style = unoTextStyle(ProtestStrike, unitSp(1.8f), Color.White)
                )
            }
            Text(
                text = name.uppercase(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = unoTextStyle(ProtestStrike, unitSp(1.95f), Color.White)
            )
        }
        SmallText("YOUR HAND · $cards ${if (cards == 1) "CARD" else "CARDS"}", 1.15f, maxLines = 2)
        SmallText(if (isMyTurn) "YOUR MOVE" else "WAITING FOR YOUR TURN", 1.1f, UnoColors.Yellow, maxLines = 2)
    }
}

// The cards in a row. With many cards they get smaller and then overlap, so the row never scrolls.
@Composable
private fun HandFan(
    hand: List<GameCard>,
    selectedIds: List<String>,
    playableIds: List<String>,
    canAct: Boolean,
    onTapCard: (GameCard) -> Unit,
    modifier: Modifier = Modifier
) {
    val u = LocalUnit.current

    BoxWithConstraints(modifier.padding(start = u * 0.35f, end = u * 0.35f, top = u * 0.9f, bottom = u * 0.2f)) {
        val n = hand.size
        if (n == 0) return@BoxWithConstraints

        val lift = u * 0.8f   // how much a selected card moves up

        // the prototype's size: 57 units shared by all the cards, between 3.35 and 7.5 units each...
        var cardWidth = u * (57f / n).coerceIn(3.35f, 7.5f)
        // ...but never taller than the space we have
        cardWidth = minOf(cardWidth, (maxHeight - lift) / CARD_RATIO)

        // distance from one card to the next: a small gap, or less (= overlap) if they don't fit
        val step = if (n == 1) 0.dp else minOf(cardWidth + u * 0.6f, (maxWidth - cardWidth) / (n - 1))
        val rowWidth = cardWidth + step * (n - 1)

        Box(
            Modifier
                .align(Alignment.Center)
                .size(rowWidth, cardWidth * CARD_RATIO + lift)
        ) {
            hand.forEachIndexed { i, card ->
                val selected = card.id in selectedIds
                HandCard(
                    card = card,
                    width = cardWidth,
                    selected = selected,
                    order = if (selectedIds.size > 1 && selected) selectedIds.indexOf(card.id) + 1 else null,
                    // on your turn, cards that a tap would not change are dimmed
                    dimmed = canAct && toggleSelection(selectedIds, card, hand, playableIds) == selectedIds,
                    enabled = canAct,
                    onClick = { onTapCard(card) },
                    modifier = Modifier
                        .offset(x = step * i, y = if (selected) 0.dp else lift)
                        .zIndex(if (selected) 100f + i else i.toFloat())
                )
            }
        }
    }
}

// One card of your hand (used by the bar and by the big hand)
@Composable
private fun HandCard(
    card: GameCard,
    width: Dp,
    selected: Boolean,
    order: Int?,
    dimmed: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val u = LocalUnit.current
    val corner = width * 0.08f
    val shape = RoundedCornerShape(corner)

    Box(
        modifier
            .width(width)
            .graphicsLayer { alpha = if (dimmed) 0.55f else 1f }
            .hardShadow(Color(0xFF130006), u * 0.15f, u * 0.3f, shape)
            .selectedOutline(selected, u * 0.5f, u * 0.14f, corner)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                onClick = onClick
            )
    ) {
        UnoCardFace(card, Modifier.fillMaxWidth())

        // 1, 2, 3...: the order the cards will be thrown in (the last one ends up on top)
        if (order != null) {
            Text(
                text = "$order",
                textAlign = TextAlign.Center,
                style = unoTextStyle(ProtestStrike, unitSp(1.3f), UnoColors.TextDark),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = u * 0.6f, y = -(u * 0.6f))
                    .size(u * 2.2f)
                    .background(UnoColors.Yellow, CircleShape)
                    .border(u * 0.2f, UnoColors.Ink, CircleShape)
                    .wrapContentHeight()
            )
        }
    }
}

// shown instead of the hand once you are eliminated
@Composable
private fun SpectatorBar(modifier: Modifier = Modifier) {
    val u = LocalUnit.current

    Row(
        modifier = modifier.background(Color(0xFF31000D)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(u * 2f, Alignment.CenterHorizontally)
    ) {
        Text("SPECTATOR MODE", style = unoTextStyle(ProtestStrike, unitSp(2.4f), UnoColors.Yellow))
        SmallText("Watching the match", 1.7f)
    }
}

// ======================================================================
// The big hand ("OPEN HAND")
// ======================================================================

@Composable
private fun ExpandedHand(
    hand: List<GameCard>,
    selectedIds: List<String>,
    playableIds: List<String>,
    canAct: Boolean,
    hint: String?,
    canPlay: Boolean,
    onTapCard: (GameCard) -> Unit,
    onPlay: () -> Unit,
    onClose: () -> Unit
) {
    val u = LocalUnit.current

    // the system Back button closes the big hand
    BackHandler(onBack = onClose)

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF620317))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = u * 3.2f, end = u * 3.2f, top = u * 2.1f, bottom = u * 1.6f),
            verticalArrangement = Arrangement.spacedBy(u * 1.2f)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(u * 0.4f)) {
                SmallText("YOUR HAND", 1.1f, UnoColors.Yellow, letterSpacingU = 0.2f)
                UnoHeading(text = "CHOOSE YOUR MOVE", sizeU = 3.5f, color = UnoColors.Yellow, outlineU = 0.75f)
            }

            SmallText(hint ?: "", 1.3f, UnoColors.Yellow, Modifier.heightIn(min = u * 1.5f))

            // the cards: one row up to 8 cards, two rows after that, always big enough to read
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                val n = hand.size.coerceAtLeast(1)
                val cols = if (n <= 8) n else (n + 1) / 2
                val rows = (n + cols - 1) / cols
                val gap = u * 1f
                val lift = u * 0.25f

                val byWidth = (maxWidth - gap * (cols - 1)) / cols
                val byHeight = ((maxHeight - gap * (rows - 1) - lift * 2) / rows) / CARD_RATIO
                val cardWidth = minOf(if (n <= 8) u * 15f else u * 8.9f, byWidth, byHeight)

                Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                    hand.chunked(cols).forEach { rowCards ->
                        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                            rowCards.forEach { card ->
                                val selected = card.id in selectedIds
                                HandCard(
                                    card = card,
                                    width = cardWidth,
                                    selected = selected,
                                    order = if (selectedIds.size > 1 && selected) selectedIds.indexOf(card.id) + 1 else null,
                                    dimmed = canAct && toggleSelection(selectedIds, card, hand, playableIds) == selectedIds,
                                    enabled = canAct,
                                    onClick = { onTapCard(card) },
                                    modifier = Modifier.offset(y = if (selected) -lift else 0.dp)
                                )
                            }
                        }
                    }
                }
            }

            // SELECT ONE OR MORE CARDS ................ PLAY (2)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = u * 5f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SmallText(
                    text = when (selectedIds.size) {
                        0 -> "SELECT ONE OR MORE CARDS"
                        1 -> "1 CARD SELECTED"
                        else -> "${selectedIds.size} CARDS SELECTED"
                    },
                    sizeU = 1.35f,
                    modifier = Modifier.weight(1f)
                )
                UnoButton(
                    text = if (selectedIds.size > 1) "PLAY (${selectedIds.size})" else "PLAY",
                    onClick = onPlay,
                    modifier = Modifier.widthIn(min = u * 20f),
                    style = UnoButtonStyles.Green,
                    enabled = canPlay,
                    heightU = 4.7f,
                    fontSizeU = 1.75f,
                    borderU = 0.42f
                )
            }
        }

        // close "x"
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = u * 1.3f, end = u * 2f)
                .size(u * 4.5f)
                .clickable(onClick = onClose),
            contentAlignment = Alignment.Center
        ) {
            Text("×", color = Color.White, fontSize = unitSp(3f), fontWeight = FontWeight.Black)
        }
    }
}

// small bold text in the default font (the prototype's "Cabin" texts)
@Composable
private fun SmallText(
    text: String,
    sizeU: Float,
    color: Color = Color.White,
    modifier: Modifier = Modifier,
    letterSpacingU: Float = 0f,
    maxLines: Int = 1
) {
    Text(
        text = text,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        style = unoTextStyle(FontFamily.Default, unitSp(sizeU), color, unitSp(letterSpacingU), FontWeight.Bold),
        modifier = modifier
    )
}

// ======================================================================
// Previews
// ======================================================================

private fun previewGame(players: Int, handSize: Int = 7, myTurn: Boolean = true): GameStartState {
    val names = listOf("Elisa", "Maya", "Leo", "Nova", "Kai", "Luca")
    val counts = listOf(7, 7, 4, 9, 6, 12)
    val sample = listOf(
        "red" to "5", "blue" to "draw2", "green" to "8", "yellow" to "discard_all",
        "wild" to "wild_draw6", "red" to "3", "blue" to "draw4", "green" to "skip_everyone",
        "wild" to "wild_draw10", "wild" to "wild_reverse_draw4", "wild" to "wild_color_roulette",
        "yellow" to "7", "red" to "0", "blue" to "9"
    )
    val hand = List(handSize) { i -> GameCard("c$i", sample[i % sample.size].first, sample[i % sample.size].second) }

    return GameStartState(
        code = "FURVX",
        currentTurnId = if (myTurn) "p0" else "p1",
        yourHand = hand,
        topCard = GameCard("top", "red", "9"),
        players = List(players) { i -> GamePlayer("p$i", names[i], if (i == 0) handSize else counts[i]) },
        drawPileCount = 60,
        currentColor = "red",
        turnEndsAt = System.currentTimeMillis() + 14_000,
        playableCardIds = hand.filter { it.color == "red" || it.color == "wild" || it.value == "9" }.map { it.id }
    )
}

@Preview(showBackground = true, widthDp = 851, heightDp = 393)
@Composable
fun GameScreenSixPlayersPreview() {
    UNO_no_mercyTheme {
        GameScreen(game = previewGame(6), myPlayerId = "p0", actionsConnected = true, onBack = {})
    }
}

@Preview(showBackground = true, widthDp = 851, heightDp = 393)
@Composable
fun GameScreenFourPlayersPreview() {
    UNO_no_mercyTheme {
        GameScreen(game = previewGame(4, handSize = 18), myPlayerId = "p0", actionsConnected = true, onBack = {})
    }
}

@Preview(showBackground = true, widthDp = 851, heightDp = 393)
@Composable
fun GameScreenTwoPlayersPreview() {
    UNO_no_mercyTheme {
        GameScreen(game = previewGame(2, handSize = 2, myTurn = false), myPlayerId = "p0", actionsConnected = true, onBack = {})
    }
}
