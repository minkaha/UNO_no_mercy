package com.unonomercy.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.unonomercy.app.ui.theme.UnoColors

// The four colours a player can choose, in the order of the prototype
val PICKABLE_COLORS = listOf("red", "blue", "green", "yellow")

// The game dialog of the prototype (.overlay .dialog): dark layer + crimson box.
// onClose == null means the dialog can't be closed (for example the roulette colour).
@Composable
fun GameDialog(
    title: String,
    message: String?,
    onClose: (() -> Unit)?,
    modifier: Modifier = Modifier,
    widthU: Float = 43f,
    titleColor: Color = Color.White,
    content: @Composable ColumnScope.() -> Unit = {}
) {
    val u = LocalUnit.current
    val shape = RoundedCornerShape(u * 2f)

    // the system Back button closes the dialog (only if it can be closed)
    BackHandler(enabled = onClose != null) { onClose?.invoke() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xB9100006))
            // eats the taps, so nothing behind the dialog can be pressed
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(u * widthU)
                .hardShadow(Color(0xFF180006), u * 0.8f, u * 0.9f, shape)
                .background(UnoColors.CrimsonLight, shape)
                .border(u * 0.6f, UnoColors.Ink, shape)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = u * 2.8f, vertical = u * 2.6f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(u * 1.3f)
            ) {
                Text(
                    text = "UNO SHOW 'EM NO MERCY",
                    style = unoTextStyle(FontFamily.Default, unitSp(1.1f), UnoColors.Yellow, unitSp(0.2f), FontWeight.Black)
                )
                UnoHeading(text = title, sizeU = 3.8f, outlineU = 0.75f, color = titleColor)

                if (message != null) {
                    UnoText(text = message, sizeU = 1.8f, weight = FontWeight.Bold)
                }

                content()
            }

            // the "x" in the corner
            if (onClose != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = u * 0.5f, end = u * 0.7f)
                        .size(u * 4f)
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "×",
                        color = Color.White,
                        fontSize = unitSp(3f),
                        fontWeight = FontWeight.Black
                    )
                }
            }
        }
    }
}

// Buttons two by two, like the prototype's .dialogactions grid
@Composable
private fun ChoiceGrid(
    labels: List<String>,
    styles: List<UnoButtonStyle>,
    enabled: Boolean = true,
    onChoose: (Int) -> Unit
) {
    val u = LocalUnit.current

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(u * 1f)
    ) {
        labels.indices.chunked(2).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(u * 1f)
            ) {
                row.forEach { i ->
                    UnoButton(
                        text = labels[i],
                        onClick = { onChoose(i) },
                        modifier = Modifier.weight(1f),
                        style = styles[i],
                        enabled = enabled,
                        heightU = 5f,
                        fontSizeU = 1.6f,
                        borderU = 0.42f
                    )
                }
                // an odd number of buttons: keep the last one half wide
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

// a button painted in a card colour
private fun colorButtonStyle(color: String) = UnoButtonStyle(
    container = cardColor(color),
    content = if (color == "yellow") UnoColors.TextDark else Color.White,
    disabledContainer = Color(0xFF8C8182),
    disabledContent = Color(0xFFE5DFE2)
)

// "PICK A COLOR" after a wild card (and for the roulette victim)
@Composable
fun ColorChoiceDialog(
    title: String,
    message: String,
    enabled: Boolean,
    onPick: (String) -> Unit,
    onClose: (() -> Unit)?
) {
    GameDialog(title = title, message = message, onClose = onClose) {
        ChoiceGrid(
            labels = PICKABLE_COLORS.map { it.uppercase() },
            styles = PICKABLE_COLORS.map { colorButtonStyle(it) },
            enabled = enabled,
            onChoose = { i -> onPick(PICKABLE_COLORS[i]) }
        )
    }
}

// "CHOOSE A PLAYER" for a 7 (swap hands)
@Composable
fun TargetDialog(
    targets: List<GamePlayer>,
    enabled: Boolean,
    onPick: (GamePlayer) -> Unit,
    onClose: () -> Unit
) {
    GameDialog(
        title = "CHOOSE A PLAYER",
        message = if (targets.isEmpty()) "No player to swap with." else "Select a player to swap hands with.",
        onClose = onClose
    ) {
        ChoiceGrid(
            labels = targets.map { p ->
                "${p.name.uppercase()} · ${p.cardCount} ${if (p.cardCount == 1) "CARD" else "CARDS"}"
            },
            styles = targets.map { UnoButtonStyles.Yellow },
            enabled = enabled,
            onChoose = { i -> onPick(targets[i]) }
        )
    }
}

// The roulette while the cards are revealed: everybody watches the victim draw
@Composable
fun RouletteRevealDialog(
    victimName: String,
    color: String?,
    revealed: List<GameCard>
) {
    val u = LocalUnit.current

    GameDialog(
        title = "ROULETTE!",
        message = "$victimName draws until a ${color?.uppercase() ?: "?"} card shows up.",
        onClose = null
    ) {
        if (revealed.isEmpty()) {
            UnoText(text = "Drawing…", sizeU = 1.6f, color = UnoColors.Yellow)
        } else {
            // the cards overlap more and more, so even 10+ cards fit in the box
            val step = minOf(u * 4.6f, (u * 36f) / revealed.size.coerceAtLeast(1))
            Box(Modifier.width(step * (revealed.size - 1) + u * 4.4f)) {
                revealed.forEachIndexed { i, card ->
                    UnoCardFace(
                        card = card,
                        modifier = Modifier
                            .padding(start = step * i)
                            .width(u * 4.4f)
                    )
                }
            }
        }
    }
}

// Shown once, when THIS player is knocked out
@Composable
fun EliminatedDialog(
    onKeepWatching: () -> Unit,
    onLeave: () -> Unit
) {
    GameDialog(
        title = "NO MERCY!",
        message = "You're out of the match. Would you like to keep watching?",
        onClose = null
    ) {
        ChoiceGrid(
            labels = listOf("KEEP WATCHING", "LEAVE ROOM"),
            styles = listOf(UnoButtonStyles.Green, UnoButtonStyles.Yellow),
            onChoose = { i -> if (i == 0) onKeepWatching() else onLeave() }
        )
    }
}
