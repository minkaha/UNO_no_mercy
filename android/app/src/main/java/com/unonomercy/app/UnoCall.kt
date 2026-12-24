package com.unonomercy.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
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
        "$who FORGOT UNO!\n+$cards"
    } else {
        "$who SAID UNO!"
    }
}

// The yellow UNO! button. It pulses while you can (and should) press it.
@Composable
fun UnoCallButton(
    enabled: Boolean,
    called: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    heightU: Float = 6.5f,
    fontSizeU: Float = 2.7f
) {
    val active = enabled && !called

    // an animation that never stops: 1 -> 1.08 -> 1 -> 1.08 ...
    val pulse = rememberInfiniteTransition(label = "uno-pulse")
    val scale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(tween(350), RepeatMode.Reverse),
        label = "uno-scale"
    )

    UnoButton(
        text = if (called) "UNO CALLED" else "UNO!",
        onClick = onClick,
        style = UnoButtonStyles.Yellow,
        enabled = active,
        heightU = heightU,
        fontSizeU = fontSizeU,
        // "scale" is read INSIDE graphicsLayer: the button is only redrawn, not recomposed
        modifier = modifier.graphicsLayer {
            if (active) {
                scaleX = scale
                scaleY = scale
            }
        }
    )
}

// "MAYA SAID UNO!" / "YOU FORGOT UNO! +2 CARDS", shown for a moment, then it fades away
@Composable
fun UnoNotice(
    event: UnoEvent?,
    myPlayerId: String?,
    modifier: Modifier = Modifier
) {
    val u = LocalUnit.current
    val density = LocalDensity.current

    // the text is kept separately from "visible": while the message fades OUT,
    // it must still show the old text, not an empty one
    var text by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }

    // runs again every time a NEW event arrives (and cancels the previous wait)
    LaunchedEffect(event) {
        if (event == null) return@LaunchedEffect

        // an old event (for example from before this screen opened) is not shown again
        if (System.currentTimeMillis() - event.time > NOTICE_MS) return@LaunchedEffect

        text = unoEventText(event, myPlayerId)
        visible = true
        delay(NOTICE_MS)
        visible = false
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + scaleIn(initialScale = 0.6f),
        exit = fadeOut() + scaleOut(targetScale = 0.6f),
        modifier = modifier
    ) {
        Text(
            text = text,
            textAlign = TextAlign.Center,
            // the prototype's .notice: yellow letters with a hard black shadow
            style = unoTextStyle(ProtestStrike, unitSp(2.45f), UnoColors.Yellow).copy(
                lineHeight = unitSp(2.6f),
                shadow = Shadow(
                    color = UnoColors.Ink,
                    offset = with(density) { Offset((u * 0.18f).toPx(), (u * 0.23f).toPx()) },
                    blurRadius = 0f
                )
            )
        )
    }
}

@Preview(showBackground = true, widthDp = 851, heightDp = 393)
@Composable
fun UnoCallPreview() {
    UNO_no_mercyTheme {
        UnoScreen(showCards = false) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // in a preview time does not pass, so we show the texts directly
                Text(
                    text = unoEventText(UnoEvent("id2", "Maya", penaltyCards = 2), "id1"),
                    textAlign = TextAlign.Center,
                    style = unoTextStyle(ProtestStrike, unitSp(2.45f), UnoColors.Yellow)
                )
                UnoCallButton(enabled = true, called = false, onClick = {}, modifier = Modifier.width(200.dp))
                UnoCallButton(enabled = false, called = true, onClick = {}, modifier = Modifier.width(200.dp))
                UnoCallButton(enabled = false, called = false, onClick = {}, modifier = Modifier.width(200.dp))
            }
        }
    }
}
