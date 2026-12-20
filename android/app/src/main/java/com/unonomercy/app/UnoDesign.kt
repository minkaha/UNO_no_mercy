package com.unonomercy.app

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.style.ExperimentalFoundationStyleApi
import androidx.compose.foundation.style.graphicsLayer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unonomercy.app.ui.theme.LuckiestGuy
import com.unonomercy.app.ui.theme.UNO_no_mercyTheme
import com.unonomercy.app.ui.theme.UnoColors
import kotlin.math.hypot

// 1 "unit" = 1% of the design width. A size is written as  u * 2.7f
val LocalUnit = compositionLocalOf { 8.dp }

// the same idea for text sizes (text wants "sp", not "dp")
@Composable
fun unitSp(units: Float): TextUnit =
    with(LocalDensity.current) { (LocalUnit.current * units).toSp() }

//A CompositionLocal is a value that any composable below can read without it being passed as a parameter.
// UnoScreen will set the unit once, and every button, label and field underneath asks for it with LocalUnit.current

@Composable
fun UnoScreen(
    modifier: Modifier = Modifier,
    showCards: Boolean = true,
    content: @Composable BoxScope.() -> Unit //means the caller's content runs inside a Box, and can use Modifier.align(...)
) {
    //BoxWithConstraints gives us maxWidth and maxHeight,
    // so we can decide the unit from the available space.
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(UnoColors.Crimson)
    ) {
        // The wireframe is a 19.5 : 9 rectangle. On a screen that is WIDER than that,
        // we size everything from the height instead, so nothing is ever cut off.
        val designWidth = minOf(maxWidth, maxHeight * (19.5f / 9f))

        CompositionLocalProvider(LocalUnit provides designWidth / 100f) {
            Backdrop()
            if(showCards) {
                CornerCards()
            }
            content()
        }
    }
}


// Soft vignette + dots + rays, all drawn by hand in a single pass.
// drawWithCache prepares the list of dots once and reuses it on every redraw.
@Composable
private fun Backdrop() {
    Box(
        Modifier
            .fillMaxSize()
            .drawWithCache {
                val spacing = 7.dp.toPx()
                val dots = ArrayList<Offset>()
                var y = spacing / 2
                while (y < size.height) {
                    var x = spacing / 2
                    while (x < size.width) {
                        dots.add(Offset(x, y))
                        x += spacing
                    }
                    y += spacing
                }

                onDrawBehind {
                    val reach = hypot(size.width, size.height)

                    // 1) darker edges
                    drawRect(
                        brush = Brush.radialGradient(
                            0.2f to Color(0x00380009),
                            1f to Color(0x66380009),
                            center = center,
                            radius = reach / 2
                        )
                    )

                    // 2) tiny dots
                    drawPoints(
                        points = dots,
                        pointMode = PointMode.Points,
                        color = Color(0x19FFB9B3),
                        strokeWidth = 1.8.dp.toPx(),
                        cap = StrokeCap.Round
                    )

                    // 3) yellow rays: a thin wedge every 30 degrees, around a point slightly below the center.
                    // The brush makes them invisible near the center and visible towards the edges.
                    val rayBrush = Brush.radialGradient(
                        0f to Color(0x00FFD33B),
                        0.27f to Color(0x00FFD33B),
                        0.70f to Color(0x24FFD33B),
                        1f to Color(0x24FFD33B),
                        center = center,
                        radius = reach / 2
                    )
                    val rayOrigin = Offset(size.width / 2, size.height * 0.57f)
                    for (i in 0 until 12) {
                        drawArc(
                            brush = rayBrush,
                            // CSS counts angles from 12 o'clock, Compose from 3 o'clock: hence -90
                            startAngle = 6f + 14f + 30f * i - 90f,
                            sweepAngle = 3f,
                            useCenter = true,
                            topLeft = Offset(rayOrigin.x - reach, rayOrigin.y - reach),
                            size = Size(reach * 2, reach * 2)
                        )
                    }
                }
            }
    )
}

// The four tilted cards in the top corners.
// "BoxWithConstraintsScope" gives us maxWidth/maxHeight to place them in percentages, like the wireframe.
@Composable
private fun BoxWithConstraintsScope.CornerCards() {
    CornerCard(
        R.drawable.uno_card_1, -35f,
        Modifier.align(Alignment.TopStart).offset(x = maxWidth * 0.005f, y = maxHeight * 0.08f)
    )
    CornerCard(
        R.drawable.uno_card_2, -18f,
        Modifier.align(Alignment.TopStart).offset(x = maxWidth * 0.05f, y = maxHeight * 0.03f)
    )
    CornerCard(
        R.drawable.uno_card_3, 35f,
        Modifier.align(Alignment.TopEnd).offset(x = -(maxWidth * 0.005f), y = maxHeight * 0.13f)
    )
    CornerCard(
        R.drawable.uno_card_4, 16f,
        Modifier.align(Alignment.TopEnd).offset(x = -(maxWidth * 0.05f), y = maxHeight * 0.02f)
    )
}

@OptIn(ExperimentalFoundationStyleApi::class)
@Composable
private fun CornerCard(
    @DrawableRes image: Int,
    rotation: Float,
    modifier: Modifier
) {
    val u = LocalUnit.current

    // the card and its shadow are rotated together, so the shadow turns with the card
    Box(
        modifier = modifier
            .size(u * 9.5f, u * 14.2f)
            .graphicsLayer { rotationZ = rotation }
    ) {
        // shadow: the same picture painted with ONE color (tint keeps the shape of the card)
        Image(
            painter = painterResource(image),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            colorFilter = ColorFilter.tint(Color(0xA0200008)),
            modifier = Modifier
                .fillMaxSize()
                .offset(x = u * 0.6f, y = u * 0.8f)
        )
        Image(
            painter = painterResource(image),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize()
        )
    }
}

//shadows are not blurred.
// They are a flat dark copy of the shape, moved down
fun Modifier.hardShadow(
    color: Color,
    offsetX: Dp,
    offsetY: Dp,
    shape: Shape = RectangleShape
): Modifier = this.drawBehind {
    val outline = shape.createOutline(size, layoutDirection, this)
    translate(left = offsetX.toPx(), top = offsetY.toPx()) {
        drawOutline(outline, color)
    }
}

// The display fonts have a lot of empty space above and below the letters.
// LineHeightStyle(trim = Both) removes it, so boxes hug the text like in the wireframe.
private fun unoTextStyle(
    family: androidx.compose.ui.text.font.FontFamily,
    size: TextUnit,
    color: Color,
    letterSpacing: TextUnit = 0.sp,
    weight: FontWeight? = null
) = TextStyle(
    fontFamily = family,
    fontSize = size,
    color = color,
    fontWeight = weight,
    letterSpacing = letterSpacing,
    lineHeight = size * 1.05f,
    lineHeightStyle = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.Both
    ),
    platformStyle = PlatformTextStyle(includeFontPadding = false)
)

@OptIn(ExperimentalFoundationStyleApi::class)
@Composable
fun UnoBrand(modifier: Modifier = Modifier) {
    val u = LocalUnit.current

    Column(
        modifier = modifier.graphicsLayer { rotationZ = -4f },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = painterResource(R.drawable.uno_logo),
            contentDescription = "UNO Show 'em No Mercy",
            modifier = Modifier.width(u * 32.9f)
        )
        BlackLabel(
            text = "SHOW 'EM",
            sizeU = 2.9f,
            letterSpacingU = 0.1f,
            modifier = Modifier.padding(top = u * 0.4f),
            padStartEndU = 1.5f,
            padTopU = 0.45f
        )
        BlackLabel(
            text = "NO MERCY",
            sizeU = 5.7f,
            letterSpacingU = 0.12f,
            modifier = Modifier.padding(top = u * 0.3f),
            padStartEndU = 1.25f,
            padTopU = 0.55f
        )
    }
}

@Composable
private fun BlackLabel(
    text: String,
    sizeU: Float,
    letterSpacingU: Float,
    padStartEndU: Float,
    padTopU: Float,
    modifier: Modifier = Modifier
) {
    val u = LocalUnit.current

    Text(
        text = text,
        maxLines = 1,
        softWrap = false,
        style = unoTextStyle(LuckiestGuy, unitSp(sizeU), Color.White, unitSp(letterSpacingU)),
        modifier = modifier
            .hardShadow(Color(0xFF42000D), u * 0.2f, u * 0.35f)
            .background(Color(0xFF090909))
            .padding(
                start = u * padStartEndU,
                end = u * padStartEndU,
                top = u * padTopU,
                bottom = u * 0.2f
            )
    )
}

// preview to reuse for every check
@Preview(showBackground = true, widthDp = 851, heightDp = 393)
@Composable
fun UnoDesignPreview() {
    UNO_no_mercyTheme {
        UnoScreen {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                UnoBrand()
            }
        }
    }
}