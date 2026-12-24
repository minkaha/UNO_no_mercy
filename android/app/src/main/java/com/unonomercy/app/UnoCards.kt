package com.unonomercy.app

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.unonomercy.app.ui.theme.LuckiestGuy
import com.unonomercy.app.ui.theme.ProtestStrike
import com.unonomercy.app.ui.theme.UNO_no_mercyTheme
import com.unonomercy.app.ui.theme.UnoColors

// A card is 1.55 times taller than it is wide (the shape of card pictures)
const val CARD_RATIO = 1.55f

private val CardImages: Map<String, Int> = mapOf(
    // red
    "red_0" to R.drawable.uno_red_0,
    "red_1" to R.drawable.uno_red_1,
    "red_2" to R.drawable.uno_red_2,
    "red_3" to R.drawable.uno_red_3,
    "red_4" to R.drawable.uno_red_4,
    "red_5" to R.drawable.uno_red_5,
    "red_6" to R.drawable.uno_red_6,
    "red_7" to R.drawable.uno_red_7,
    "red_8" to R.drawable.uno_red_8,
    "red_9" to R.drawable.uno_red_9,
    "red_skip" to R.drawable.uno_red_skip,
    "red_reverse" to R.drawable.uno_red_reverse,
    "red_draw2" to R.drawable.uno_red_draw2,
    "red_draw4" to R.drawable.uno_red_draw4,
    "red_skip_everyone" to R.drawable.uno_red_skip_everyone,
    "red_discard_all" to R.drawable.uno_red_discard_all,
    // yellow
    "yellow_0" to R.drawable.uno_yellow_0,
    "yellow_1" to R.drawable.uno_yellow_1,
    "yellow_2" to R.drawable.uno_yellow_2,
    "yellow_3" to R.drawable.uno_yellow_3,
    "yellow_4" to R.drawable.uno_yellow_4,
    "yellow_5" to R.drawable.uno_yellow_5,
    "yellow_6" to R.drawable.uno_yellow_6,
    "yellow_7" to R.drawable.uno_yellow_7,
    "yellow_8" to R.drawable.uno_yellow_8,
    "yellow_9" to R.drawable.uno_yellow_9,
    "yellow_skip" to R.drawable.uno_yellow_skip,
    "yellow_reverse" to R.drawable.uno_yellow_reverse,
    "yellow_draw2" to R.drawable.uno_yellow_draw2,
    "yellow_draw4" to R.drawable.uno_yellow_draw4,
    "yellow_skip_everyone" to R.drawable.uno_yellow_skip_everyone,
    "yellow_discard_all" to R.drawable.uno_yellow_discard_all,
    // green
    "green_0" to R.drawable.uno_green_0,
    "green_1" to R.drawable.uno_green_1,
    "green_2" to R.drawable.uno_green_2,
    "green_3" to R.drawable.uno_green_3,
    "green_4" to R.drawable.uno_green_4,
    "green_5" to R.drawable.uno_green_5,
    "green_6" to R.drawable.uno_green_6,
    "green_7" to R.drawable.uno_green_7,
    "green_8" to R.drawable.uno_green_8,
    "green_9" to R.drawable.uno_green_9,
    "green_skip" to R.drawable.uno_green_skip,
    "green_reverse" to R.drawable.uno_green_reverse,
    "green_draw2" to R.drawable.uno_green_draw2,
    "green_draw4" to R.drawable.uno_green_draw4,
    "green_skip_everyone" to R.drawable.uno_green_skip_everyone,
    "green_discard_all" to R.drawable.uno_green_discard_all,
    // blue
    "blue_0" to R.drawable.uno_blue_0,
    "blue_1" to R.drawable.uno_blue_1,
    "blue_2" to R.drawable.uno_blue_2,
    "blue_3" to R.drawable.uno_blue_3,
    "blue_4" to R.drawable.uno_blue_4,
    "blue_5" to R.drawable.uno_blue_5,
    "blue_6" to R.drawable.uno_blue_6,
    "blue_7" to R.drawable.uno_blue_7,
    "blue_8" to R.drawable.uno_blue_8,
    "blue_9" to R.drawable.uno_blue_9,
    "blue_skip" to R.drawable.uno_blue_skip,
    "blue_reverse" to R.drawable.uno_blue_reverse,
    "blue_draw2" to R.drawable.uno_blue_draw2,
    "blue_draw4" to R.drawable.uno_blue_draw4,
    "blue_skip_everyone" to R.drawable.uno_blue_skip_everyone,
    "blue_discard_all" to R.drawable.uno_blue_discard_all,
    // wild (black) cards: the key is just the value
    "wild_draw6" to R.drawable.uno_wild_draw6,
    "wild_draw10" to R.drawable.uno_wild_draw10,
    "wild_reverse_draw4" to R.drawable.uno_wild_reverse_draw4,
    "wild_color_roulette" to R.drawable.uno_wild_color_roulette
)

// the key of a card in the map above
private fun cardKey(card: GameCard): String =
    if (card.color == "wild") card.value else "${card.color}_${card.value}"

// the picture of a card, or null if we don't have one
@DrawableRes
fun cardImageRes(card: GameCard): Int? = CardImages[cardKey(card)]

// The FRONT of a card. Give it a width (or a size) with the modifier: the height follows.
@Composable
fun UnoCardFace(
    card: GameCard,
    modifier: Modifier = Modifier
) {
    val image = cardImageRes(card)

    if (image != null) {
        Image(
            painter = painterResource(image),
            contentDescription = cardDescription(card),
            contentScale = ContentScale.FillBounds,
            modifier = modifier.aspectRatio(1f / CARD_RATIO)
        )
    } else {
        // safety net: a card without a picture is drawn by code, so the game never crashes
        FallbackCardFace(card, modifier)
    }
}

// The BACK of a card (draw pile): dark red, thick outline, tilted "UNO / SHOW 'EM / NO MERCY"
@Composable
fun UnoCardBack(modifier: Modifier = Modifier) {
    // BoxWithConstraints tells us how wide THIS card is,
    // so every size inside is a fraction of the card's width (like the prototype)
    BoxWithConstraints(
        modifier = modifier.aspectRatio(1f / CARD_RATIO),
        contentAlignment = Alignment.Center
    ) {
        val w = maxWidth
        val shape = RoundedCornerShape(w * 0.08f)

        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0xFF870820), shape)
                .border(w * 0.052f, UnoColors.Ink, shape)
        )

        Column(
            modifier = Modifier.graphicsLayer { rotationZ = -4f },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(w * 0.012f)
        ) {
            OutlinedWord("UNO", dpToSp(w * 0.35f), UnoColors.Yellow, w * 0.052f)
            BackLabel("SHOW 'EM", dpToSp(w * 0.1f), w)
            BackLabel("NO MERCY", dpToSp(w * 0.1f), w)
        }
    }
}

// ---------- small pieces used above ----------

// turns a Dp into the same size in sp (text sizes need sp)
@Composable
private fun dpToSp(size: Dp): TextUnit = with(LocalDensity.current) { size.toSp() }

// a word with a black outline: the same trick as the room code (outline first, then the letters)
@Composable
private fun OutlinedWord(text: String, size: TextUnit, color: Color, outline: Dp) {
    val outlinePx = with(LocalDensity.current) { outline.toPx() }

    Box {
        Text(
            text = text,
            maxLines = 1,
            softWrap = false,
            style = unoTextStyle(LuckiestGuy, size, UnoColors.Ink)
                .copy(drawStyle = Stroke(width = outlinePx))
        )
        Text(
            text = text,
            maxLines = 1,
            softWrap = false,
            style = unoTextStyle(LuckiestGuy, size, color)
        )
    }
}

// "SHOW 'EM" and "NO MERCY": tiny white text on a black strip
@Composable
private fun BackLabel(text: String, size: TextUnit, cardWidth: Dp) {
    Text(
        text = text,
        maxLines = 1,
        softWrap = false,
        style = unoTextStyle(FontFamily.Default, size, Color.White, weight = FontWeight.Black),
        modifier = Modifier
            .background(UnoColors.Ink)
            .padding(horizontal = cardWidth * 0.03f, vertical = cardWidth * 0.019f)
    )
}

// A card drawn by code: colored, black outline, its value in the middle
@Composable
private fun FallbackCardFace(card: GameCard, modifier: Modifier) {
    BoxWithConstraints(
        modifier = modifier.aspectRatio(1f / CARD_RATIO),
        contentAlignment = Alignment.Center
    ) {
        val w = maxWidth
        val shape = RoundedCornerShape(w * 0.09f)
        val label = cardLabel(card)

        Box(
            Modifier
                .fillMaxSize()
                .background(cardColor(card.color), shape)
                .border(w * 0.06f, UnoColors.Ink, shape)
        )
        Text(
            text = label,
            textAlign = TextAlign.Center,
            style = unoTextStyle(
                ProtestStrike,
                dpToSp(w * if (label.length > 2) 0.22f else 0.45f),
                if (card.color == "yellow") UnoColors.TextDark else Color.White
            ),
            modifier = Modifier.padding(w * 0.08f)
        )
    }
}

// the color of a card (also useful for the "active colour" later)
fun cardColor(color: String): Color = when (color) {
    "red" -> Color(0xFFD70D3E)
    "yellow" -> UnoColors.Yellow
    "green" -> UnoColors.Green
    "blue" -> UnoColors.Blue
    else -> Color(0xFF111111)
}

// short text for a card (values come from deck.ts)
fun cardLabel(card: GameCard): String = when (card.value) {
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

// what a screen reader says, for example "red 7" or "wild +6"
private fun cardDescription(card: GameCard): String = "${card.color} ${cardLabel(card)}"

// preview: every card

@Preview(showBackground = true, widthDp = 851, heightDp = 393)
@Composable
fun UnoCardsPreview() {
    val values = listOf(
        "0", "1", "2", "3", "4", "5", "6", "7", "8", "9",
        "skip", "reverse", "draw2", "draw4", "skip_everyone", "discard_all"
    )
    val wilds = listOf("wild_draw6", "wild_draw10", "wild_reverse_draw4", "wild_color_roulette")

    UNO_no_mercyTheme {
        UnoScreen(showCards = false) {
            Column(
                modifier = Modifier.padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for (color in listOf("red", "yellow", "green", "blue")) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (value in values) {
                            UnoCardFace(GameCard("$color-$value", color, value), Modifier.width(40.dp))
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (value in wilds) {
                        UnoCardFace(GameCard(value, "wild", value), Modifier.width(40.dp))
                    }
                    UnoCardBack(Modifier.width(40.dp))
                    UnoCardBack(Modifier.width(70.dp))
                }
            }
        }
    }
}
