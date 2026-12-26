package com.unonomercy.app

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unonomercy.app.ui.theme.LuckiestGuy
import com.unonomercy.app.ui.theme.ProtestStrike
import com.unonomercy.app.ui.theme.UNO_no_mercyTheme
import com.unonomercy.app.ui.theme.UnoColors
import kotlin.math.hypot

// 1 "unit" = 1% of the design width. A size is written as  u * 2.7f
val LocalUnit = compositionLocalOf { 8.dp }

class UnoButtonStyle(
    val container: Color,
    val content: Color,
    val disabledContainer: Color,
    val disabledContent: Color
)

object UnoButtonStyles {
    val Blue = UnoButtonStyle(UnoColors.Blue, Color.White, Color(0xFF8C91A0), Color(0xFFE5DFE2))
    val Green = UnoButtonStyle(UnoColors.Green, Color.White, Color(0xFF899A88), Color(0xFFE0E5DC))
    val Yellow = UnoButtonStyle(UnoColors.Yellow, Color(0xFF17120A), Color(0xFFB8A867), Color(0xFF5E5530))
}

// the same idea for text sizes (text wants "sp", not "dp")
@Composable
fun unitSp(units: Float): TextUnit =
    with(LocalDensity.current) { (LocalUnit.current * units).toSp() }

// the size of 1 unit for a given space (used by UnoScreen and by the dialogs)
fun unoUnit(maxWidth: Dp, maxHeight: Dp): Dp =
    minOf(maxWidth, maxHeight * (19.5f / 9f)) / 100f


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

        CompositionLocalProvider(LocalUnit provides unoUnit(maxWidth, maxHeight)) {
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
        R.drawable.uno_blue_draw4, -35f,
        Modifier.align(Alignment.TopStart).offset(x = maxWidth * 0.005f, y = maxHeight * 0.08f)
    )
    CornerCard(
        R.drawable.uno_wild_color_roulette, -18f,
        Modifier.align(Alignment.TopStart).offset(x = maxWidth * 0.05f, y = maxHeight * 0.03f)
    )
    CornerCard(
        R.drawable.uno_green_skip, 35f,
        Modifier.align(Alignment.TopEnd).offset(x = -(maxWidth * 0.005f), y = maxHeight * 0.13f)
    )
    CornerCard(
        R.drawable.uno_wild_draw6, 16f,
        Modifier.align(Alignment.TopEnd).offset(x = -(maxWidth * 0.05f), y = maxHeight * 0.02f)
    )
}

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
public fun unoTextStyle(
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

@Composable
fun UnoButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: UnoButtonStyle = UnoButtonStyles.Yellow,
    enabled: Boolean = true,
    heightU: Float = 6.5f,
    fontSizeU: Float = 2.7f,
    @DrawableRes icon: Int? = null,
    darkShadow: Boolean = false, // true on light panel -> black shadow, black outline
    borderU: Float = 0.65f
) {
    val u = LocalUnit.current
    val shape = RoundedCornerShape(percent = 50)
    val contentColor = if (enabled) style.content else style.disabledContent

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 1.035f else 1f,
        label = "uno-button-press"
    )

    Row(
        modifier = modifier
            .height(u * heightU)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .hardShadow(
                color = when {
                    darkShadow && enabled -> Color(0xFF111111)
                    darkShadow -> Color(0xFF554716)
                    enabled -> Color(0xFF320008)
                    else -> Color(0xFF4B0920)
                },
                offsetX = if (!darkShadow) 0.dp else if (enabled) u * 0.4f else u * 0.3f,
                offsetY = if (darkShadow && enabled) u * 0.5f
                    else if (enabled) u * 0.6f
                    else u * 0.4f,
                shape = shape
            )
            .background(if (enabled) style.container else style.disabledContainer, shape)
            .border(u * borderU, if (enabled) Color(0xFF101010) else Color(0xFF401B24), shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = u * 1f),
        horizontalArrangement = Arrangement.spacedBy(u * 1f, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(u * 2.7f)
            )
        }
        Text(
            text = text,
            maxLines = 1,
            softWrap = false,
            style = unoTextStyle(ProtestStrike, unitSp(fontSizeU), contentColor)
        )
    }
}

@Composable
fun UnoTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    fontSizeU: Float = 2.65f,
    letterSpacingU: Float = 0f,
    cornerU: Float = 4f,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default
) {
    val u = LocalUnit.current
    val shape = RoundedCornerShape(u * cornerU)
    var focused by remember { mutableStateOf(false) }

    val textStyle = unoTextStyle(
        family = FontFamily.Default,
        size = unitSp(fontSizeU),
        color = UnoColors.TextDark,
        letterSpacing = unitSp(letterSpacingU),
        weight = FontWeight.Bold
    ).copy(textAlign = TextAlign.Center)

    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        singleLine = true,
        textStyle = textStyle,
        cursorBrush = SolidColor(UnoColors.TextDark),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        modifier = modifier
            .hardShadow(UnoColors.WineDark, 0.dp, u * 0.45f, shape)
            .background(if (enabled) UnoColors.Cream else UnoColors.Cream.copy(alpha = 0.6f), shape)
            // while typing, the outline turns yellow (the wireframe draws a yellow ring)
            .border(u * 0.65f, if (focused) UnoColors.Yellow else UnoColors.Ink, shape)
            .onFocusChanged { focused = it.isFocused },
        decorationBox = { innerTextField ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = u * 2f),
                contentAlignment = Alignment.Center
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        maxLines = 1,
                        style = textStyle.copy(color = UnoColors.Placeholder)
                    )
                }
                innerTextField()
            }
        }
    )
}

// normal body text (helper lines, status messages...) sized in units
@Composable
fun UnoText(
    text: String,
    sizeU: Float,
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    weight: FontWeight = FontWeight.SemiBold,
    textAlign: TextAlign = TextAlign.Center,
    letterSpacingU: Float = 0f,
    maxLines: Int = Int.MAX_VALUE
) {
    Text(
        text = text,
        modifier = modifier,
        color = color,
        fontSize = unitSp(sizeU),
        fontWeight = weight,
        textAlign = textAlign,
        letterSpacing = unitSp(letterSpacingU),
        lineHeight = unitSp(sizeU * 1.15f),
        maxLines = maxLines
    )
}

@Composable
fun UnoHeading(
    text: String,
    sizeU: Float,
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    outlineU: Float = 1.3f
) {
    val u = LocalUnit.current
    val outlinePx = with(LocalDensity.current) { (u * outlineU).toPx() }
    val size = unitSp(sizeU)
    val spacing = unitSp(0.28f)

    Box(modifier) {
        // 1) black text painted as an OUTLINE (Stroke)
        Text(
            text = text,
            maxLines = 1,
            softWrap = false,
            style = unoTextStyle(ProtestStrike, size, Color(0xFF080808), spacing).copy(
                drawStyle = Stroke(width = outlinePx, join = StrokeJoin.Round)
            )
        )
        // 2) white text on top
        Text(
            text = text,
            maxLines = 1,
            softWrap = false,
            style = unoTextStyle(ProtestStrike, size, color, spacing)
        )
    }
}

// The crimson box with a thick outline (same look as the Join dialog).
@Composable
fun UnoPanel(
    modifier: Modifier = Modifier,
    cornerU: Float = 2f,
    content: @Composable ColumnScope.() -> Unit
) {
    val u = LocalUnit.current
    val shape = RoundedCornerShape(u * cornerU)

    Column(
        modifier = modifier
            .hardShadow(Color(0xAA170007), u * 1f, u * 1.2f, shape)
            .background(UnoColors.CrimsonLight, shape)
            .border(u * 0.65f, Color(0xFF100106), shape)
            .padding(horizontal = u * 2.4f, vertical = u * 1.8f),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(u * 1f),
        content = content
    )
}

// The room code: big yellow letters on a dark box (like "FURVX" in the wireframe)
@Composable
fun UnoCodeBox(
    code: String,
    modifier: Modifier = Modifier
) {
    val u = LocalUnit.current
    val shape = RoundedCornerShape(u * 1.5f)

    Text(
        text = code,
        maxLines = 1,
        softWrap = false,
        style = unoTextStyle(ProtestStrike, unitSp(6.7f), UnoColors.Yellow, unitSp(1f)),
        modifier = modifier
            .background(UnoColors.Wine, shape)
            .border(u * 0.5f, Color(0xFF160004), shape)
            .padding(horizontal = u * 3f, vertical = u * 1f)
    )
}

// A small yellow label, for example "HOST"
@Composable
fun UnoTag(
    text: String,
    modifier: Modifier = Modifier
) {
    val u = LocalUnit.current

    Text(
        text = text,
        maxLines = 1,
        softWrap = false,
        style = unoTextStyle(ProtestStrike, unitSp(1.5f), Color(0xFF17120A)),
        modifier = modifier
            .background(UnoColors.Yellow, RoundedCornerShape(50))
            .padding(horizontal = u * 1.1f, vertical = u * 0.45f)
    )
}

// A yes/no question on a dark layer, drawn ON TOP of any screen (prototype: .overlay .dialog)
@Composable
fun UnoConfirmDialog(
    title: String,
    message: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmText: String = "YES",
    dismissText: String = "NO",
    confirmEnabled: Boolean = true
) {
    // the system Back button answers "NO" (the prototype does the same with Escape)
    BackHandler(onBack = onDismiss)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xB8100006))
            // eats the taps, so nothing behind the dialog can be pressed
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            ),
        contentAlignment = Alignment.Center
    ) {
        // we are not inside UnoScreen, so we work out the unit ourselves
        CompositionLocalProvider(LocalUnit provides unoUnit(maxWidth, maxHeight)) {
            val u = LocalUnit.current
            val shape = RoundedCornerShape(u * 2f)

            Column(
                modifier = Modifier
                    .width(u * 44f)
                    .heightIn(min = u * 29f)
                    .hardShadow(Color(0xAA170007), u * 1f, u * 1.2f, shape)
                    .background(UnoColors.CrimsonLight, shape)
                    .border(u * 0.65f, Color(0xFF100106), shape)
                    .padding(u * 3f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(u * 2f, Alignment.CenterVertically)
            ) {
                UnoHeading(text = title, sizeU = 3.7f)

                UnoText(text = message, sizeU = 1.9f, weight = FontWeight.Normal)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(u * 1.5f)
                ) {
                    UnoButton(
                        text = confirmText,
                        onClick = onConfirm,
                        modifier = Modifier.weight(1f),
                        style = UnoButtonStyles.Green,
                        enabled = confirmEnabled,
                        heightU = 5.8f,
                        fontSizeU = 2.4f
                    )
                    UnoButton(
                        text = dismissText,
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        style = UnoButtonStyles.Blue,
                        heightU = 5.8f,
                        fontSizeU = 2.4f
                    )
                }
            }
        }
    }
}

// preview to reuse for every check
@Preview(showBackground = true, widthDp = 851, heightDp = 393)
@Composable
fun UnoDesignPreview() {
    UNO_no_mercyTheme {
        UnoScreen(showCards = false) {
            Column(
                Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
            ) {
                UnoCodeBox("FURVX")
                UnoPanel(Modifier.width(300.dp)) {
                    UnoText("PLAYERS  2/6", 2.4f)
                    UnoTag("HOST")
                }
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 851, heightDp = 393)
@Composable
fun UnoConfirmDialogPreview() {
    UNO_no_mercyTheme {
        Box(Modifier.fillMaxSize()) {
            UnoScreen { }
            UnoConfirmDialog("LEAVE ROOM?", "Do you really want to leave the room?", {}, {})
        }
    }
}