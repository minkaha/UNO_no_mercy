package com.unonomercy.app

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.unonomercy.app.ui.theme.ProtestStrike
import com.unonomercy.app.ui.theme.UNO_no_mercyTheme
import com.unonomercy.app.ui.theme.UnoColors
import kotlinx.coroutines.delay

// how long a UNO message stays on screen
private const val NOTICE_MS = 2500L

// The text of a UNO event, from the point of view of THIS phone
fun unoEventText(event: UnoEvent, myPlayerId: String?): String {
    val who = if (event.playerId == myPlayerId) "YOU" else event.name.uppercase()

    return if (event.penaltyCards > 0) {
        val cards = if (event.penaltyCards == 1) "1 CARD" else "${event.penaltyCards} CARDS"
        "$who FORGOT UNO! +$cards"
    } else {
        "$who SAID UNO!"
    }
}

// The text of the last UNO event while it is "fresh" (2.5 seconds), otherwise null.
// The game screen shows it in the middle of the table, instead of "IT'S YOUR TURN!".
@Composable
fun rememberUnoMessage(event: UnoEvent?, myPlayerId: String?): String? {
    var message by remember { mutableStateOf<String?>(null) }

    // runs again every time a NEW event arrives (and cancels the previous wait)
    LaunchedEffect(event) {
        if (event == null) return@LaunchedEffect

        // an old event (for example from before this screen opened) is not shown again
        if (System.currentTimeMillis() - event.time > NOTICE_MS) return@LaunchedEffect

        message = unoEventText(event, myPlayerId)
        delay(NOTICE_MS)
        message = null
    }
    return message
}

// The round UNO! button: yellow and pulsing while you can (and should) press it,
// green once you called UNO, grey when you can't call it.
@Composable
fun UnoRoundButton(
    enabled: Boolean,
    called: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    sizeU: Float = 8f
) {
    val u = LocalUnit.current
    val active = enabled && !called

    val face = when {
        called -> UnoColors.Green
        active -> UnoColors.Yellow
        else -> Color(0xFF8C8182)
    }
    val textColor = when {
        called -> Color.White
        active -> UnoColors.TextDark
        else -> Color(0xFFE5DFE2)
    }

    // an animation that never stops: 1 -> 1.08 -> 1 -> 1.08 ...
    val pulse = rememberInfiniteTransition(label = "uno-pulse")
    val pulseScale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(tween(350), RepeatMode.Reverse),
        label = "uno-scale"
    )

    // a small "push" when the finger is down (same idea as UnoButton)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(if (pressed && active) 0.94f else 1f, label = "uno-press")

    Box(
        modifier = modifier
            .size(u * sizeU)
            // "pulseScale" is read INSIDE graphicsLayer: the button is only redrawn, not recomposed
            .graphicsLayer {
                val s = (if (active) pulseScale else 1f) * pressScale
                scaleX = s
                scaleY = s
                rotationZ = -8f                      // tilted, like the UNO logo
            }
            .hardShadow(if (active) Color(0xFF280009) else Color(0xFF4B0920), 0.dp, u * 0.45f, CircleShape)
            .background(face, CircleShape)
            .border(u * 0.45f, if (active || called) UnoColors.Ink else Color(0xFF401B24), CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = active,
                role = Role.Button,
                onClick = onClick
            )
            .semantics { contentDescription = if (called) "UNO called" else "Call UNO" },
        contentAlignment = Alignment.Center
    ) {
        // a thin inner ring, like a coin
        Box(
            Modifier
                .fillMaxSize()
                .padding(u * sizeU * 0.09f)
                .border(u * 0.15f, textColor.copy(alpha = 0.35f), CircleShape)
        )
        Text(
            text = "UNO!",
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.Center,
            style = unoTextStyle(ProtestStrike, unitSp(sizeU * 0.27f), textColor)
        )
    }
}

@Preview(showBackground = true, widthDp = 851, heightDp = 393)
@Composable
fun UnoRoundButtonPreview() {
    UNO_no_mercyTheme {
        UnoScreen(showCards = false) {
            Row(
                modifier = Modifier.align(Alignment.Center),
                horizontalArrangement = Arrangement.spacedBy(32.dp)
            ) {
                UnoRoundButton(enabled = true, called = false, onClick = {})
                UnoRoundButton(enabled = false, called = true, onClick = {})
                UnoRoundButton(enabled = false, called = false, onClick = {})
            }
        }
    }
}
