package com.unonomercy.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import com.unonomercy.app.ui.theme.ProtestStrike
import com.unonomercy.app.ui.theme.UNO_no_mercyTheme
import com.unonomercy.app.ui.theme.UnoColors

// one color per seat, in the order players joined (same list as the prototype)
private val AvatarColors = listOf(
    Color(0xFF0B679F), Color(0xFFC51D47), Color(0xFF288C43),
    Color(0xFF7143A3), Color(0xFFBC770E), Color(0xFF1C787B)
)

private const val MAX_PLAYERS = 6

@Composable
fun LobbyScreen(
    modifier: Modifier = Modifier,
    roomCode: String,
    players: List<LobbyPlayer>,
    hostId: String,
    isHost: Boolean,
    myPlayerId: String?,
    connected: Boolean = true,
    leaving: Boolean = false,
    starting: Boolean = false,
    error: String? = null,
    onStartGame: () -> Unit,
    onReady: () -> Unit,
    onBack: () -> Unit
) {
    // guests who have not pressed "I'M READY" yet (the server always sends ready = true for the host)
    val notReady = players.count { it.id != hostId && !it.ready }
    val iAmReady = players.firstOrNull { it.id == myPlayerId }?.ready == true

    val canStart = isHost && players.size >= 2 && notReady == 0 && !leaving && !starting

    UnoScreen(modifier = modifier, showCards = false) {
        val u = LocalUnit.current

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = u * 4f, end = u * 4f, top = u * 2f, bottom = u * 2.4f)
        ) {
            // 1) top bar: leave on the left, connection on the right, room code in the middle
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(u * 8.3f)
            ) {
                Text(
                    text = "← LEAVE ROOM",
                    maxLines = 1,
                    style = unoTextStyle(ProtestStrike, unitSp(1.8f), Color.White),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .clickable(enabled = !leaving && !starting, onClick = onBack)
                        .padding(vertical = u * 0.5f)
                )

                ConnectionPill(
                    connected = connected,
                    modifier = Modifier.align(Alignment.TopEnd)
                )

                RoomHeader(
                    code = roomCode,
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            }

            // 2) the two panels: players (wide) and actions (narrow)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(top = u * 0.7f),
                horizontalArrangement = Arrangement.spacedBy(u * 3.4f)
            ) {
                PlayersPanel(
                    players = players,
                    hostId = hostId,
                    myPlayerId = myPlayerId,
                    modifier = Modifier
                        .weight(2.05f)
                        .fillMaxHeight()
                )

                ActionPanel(
                    isHost = isHost,
                    playerCount = players.size,
                    notReady = notReady,
                    iAmReady = iAmReady,
                    canStart = canStart,
                    starting = starting,
                    readyEnabled = !leaving && connected,
                    error = error,
                    onStartGame = onStartGame,
                    onReady = onReady,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        }
    }
}

// "● CONNECTED" in a small cream pill (yellow dot while the connection is coming back)
@Composable
private fun ConnectionPill(connected: Boolean, modifier: Modifier = Modifier) {
    val u = LocalUnit.current
    val shape = RoundedCornerShape(50)

    Row(
        modifier = modifier
            .hardShadow(UnoColors.Ink, u * 0.3f, u * 0.4f, shape)
            .background(UnoColors.Cream, shape)
            .border(u * 0.3f, UnoColors.Ink, shape)
            .padding(horizontal = u * 1f, vertical = u * 0.5f),
        horizontalArrangement = Arrangement.spacedBy(u * 0.55f),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Dot(if (connected) UnoColors.Green else UnoColors.Yellow, u * 0.85f)
        SmallLabel(
            text = if (connected) "CONNECTED" else "RECONNECTING",
            sizeU = 1.15f,
            color = UnoColors.TextDark,
            letterSpacingU = 0.1f
        )
    }
}

// ROOM CODE / FURVX / SHARE WITH FRIENDS
@Composable
private fun RoomHeader(code: String, modifier: Modifier = Modifier) {
    val u = LocalUnit.current
    val strokePx = with(LocalDensity.current) { (u * 0.76f).toPx() }
    val size = unitSp(4.3f)
    val spacing = unitSp(0.42f)

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(u * 0.12f)
    ) {
        SmallLabel("ROOM CODE", 1.3f, Color.White, letterSpacingU = 0.25f)

        // three copies of the same text, one on top of the other:
        // a dark shadow moved down, a black outline, and the yellow letters
        Box(Modifier.padding(horizontal = u * 0.5f)) {
            Text(
                text = code,
                maxLines = 1,
                style = unoTextStyle(ProtestStrike, size, UnoColors.WineDark, spacing)
                    .copy(drawStyle = Stroke(width = strokePx)),
                modifier = Modifier.offset(x = u * 0.2f, y = u * 0.3f)
            )
            Text(
                text = code,
                maxLines = 1,
                style = unoTextStyle(ProtestStrike, size, Color(0xFF080808), spacing)
                    .copy(drawStyle = Stroke(width = strokePx))
            )
            Text(
                text = code,
                maxLines = 1,
                style = unoTextStyle(ProtestStrike, size, UnoColors.Yellow, spacing)
            )
        }

        SmallLabel("SHARE WITH FRIENDS", 1.3f, Color.White, letterSpacingU = 0.25f)
    }
}

@Composable
private fun PlayersPanel(
    players: List<LobbyPlayer>,
    hostId: String,
    myPlayerId: String?,
    modifier: Modifier = Modifier
) {
    val u = LocalUnit.current
    val shape = RoundedCornerShape(u * 2.55f)
    val openSlots = MAX_PLAYERS - players.size

    Column(
        modifier = modifier
            .hardShadow(UnoColors.Ink, u * 0.7f, u * 0.85f, shape)
            .background(UnoColors.Cream, shape)
            .border(u * 0.48f, UnoColors.Ink, shape)
            .padding(u * 0.48f)   // keep the children inside the outline
    ) {
        // yellow header: PLAYERS ............ 4/6
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(u * 4.5f)
                .background(
                    UnoColors.Yellow,
                    RoundedCornerShape(topStart = u * 2.1f, topEnd = u * 2.1f)
                )
                .bottomLine(u * 0.45f, UnoColors.Ink)
                .padding(horizontal = u * 1.7f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "PLAYERS",
                style = unoTextStyle(ProtestStrike, unitSp(2.9f), UnoColors.TextDark)
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "${players.size}/$MAX_PLAYERS",
                style = unoTextStyle(ProtestStrike, unitSp(2f), UnoColors.TextDark),
                modifier = Modifier
                    .background(UnoColors.Cream, RoundedCornerShape(50))
                    .border(u * 0.27f, UnoColors.Ink, RoundedCornerShape(50))
                    .padding(horizontal = u * 1.05f, vertical = u * 0.6f)
            )
        }

        // the list of players. Each row is 4.5 units tall,
        // but if 6 rows don't fit, they all shrink by the same amount
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = u * 1.5f, vertical = u * 0.35f)
        ) {
            val rowHeight = minOf(u * 4.5f, maxHeight / MAX_PLAYERS)

            Column {
                players.forEachIndexed { index, player ->
                    PlayerRow(
                        player = player,
                        color = AvatarColors[index % AvatarColors.size],
                        isHost = player.id == hostId,
                        isMe = player.id == myPlayerId,
                        height = rowHeight
                    )
                }
            }
        }

        // 2 OPEN SLOTS
        SmallLabel(
            text = when (openSlots) {
                0 -> "ROOM FULL"
                1 -> "1 OPEN SLOT"
                else -> "$openSlots OPEN SLOTS"
            },
            sizeU = 1.05f,
            color = Color(0xFF74695C),
            letterSpacingU = 0.19f,
            modifier = Modifier
                .fillMaxWidth()
                .height(u * 2.2f)
        )
    }
}

@Composable
private fun PlayerRow(
    player: LobbyPlayer,
    color: Color,
    isHost: Boolean,
    isMe: Boolean,
    height: Dp
) {
    val u = LocalUnit.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .dashedBottomLine(u * 0.14f, Color(0xFFA69B90)),
        horizontalArrangement = Arrangement.spacedBy(u * 1f),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // round avatar with the first letter
        Box(
            modifier = Modifier
                .size(u * 3f)
                .hardShadow(UnoColors.Ink, u * 0.15f, u * 0.2f, CircleShape)
                .background(color, CircleShape)
                .border(u * 0.24f, UnoColors.Ink, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = player.name.take(1).uppercase(),
                style = unoTextStyle(ProtestStrike, unitSp(1.7f), Color.White)
            )
        }

        // name + YOU take ALL the free space (weight(1f)), so the pill is pushed to the right edge
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(u * 1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // weight(1f, fill = false): the name takes only the space it needs,
            // and is cut with "..." only if it would push YOU out of the row
            Text(
                text = player.name.uppercase(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = unoTextStyle(ProtestStrike, unitSp(1.85f), UnoColors.TextDark),
                modifier = Modifier.weight(1f, fill = false)
            )

            if (isMe) {
                SmallLabel("YOU", 1.1f, UnoColors.Crimson, letterSpacingU = 0.07f, weight = FontWeight.Black)
            }
        }

        when {
            isHost -> StatusPill("HOST", UnoColors.Yellow, UnoColors.TextDark, dot = null)
            player.ready -> StatusPill("READY", UnoColors.Green, Color.White, dot = Color(0xFFB3F18F))
            else -> StatusPill("NOT READY", Color(0xFFE2D9D4), Color(0xFF4F4947), dot = Color(0xFF867C76))
        }
    }
}

@Composable
private fun StatusPill(text: String, background: Color, content: Color, dot: Color?) {
    val u = LocalUnit.current
    val shape = RoundedCornerShape(50)

    Row(
        modifier = Modifier
            .background(background, shape)
            .border(u * 0.17f, UnoColors.Ink, shape)
            .padding(horizontal = u * 0.75f, vertical = u * 0.45f),
        horizontalArrangement = Arrangement.spacedBy(u * 0.45f),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (dot != null) {
            Dot(dot, u * 0.65f)
        }
        SmallLabel(text, 1.05f, content)
    }
}

@Composable
private fun ActionPanel(
    isHost: Boolean,
    playerCount: Int,
    notReady: Int,
    iAmReady: Boolean,
    canStart: Boolean,
    starting: Boolean,
    readyEnabled: Boolean,
    error: String?,
    onStartGame: () -> Unit,
    onReady: () -> Unit,
    modifier: Modifier = Modifier
) {
    val u = LocalUnit.current
    val shape = RoundedCornerShape(u * 2.55f)

    val hint = when {
        error != null -> error
        !isHost && iAmReady -> "You are ready!"
        !isHost -> "Press READY when you are ready."
        playerCount < 2 -> "Waiting for another player…"
        notReady == 0 -> "Everyone is ready!"
        notReady == 1 -> "Waiting for 1 player…"
        else -> "Waiting for $notReady players…"
    }

    Box(modifier = modifier.padding(top = u * 7f, bottom = u * 0.7f)) {

        // the yellow panel
        Column(
            modifier = Modifier
                .fillMaxSize()
                .hardShadow(UnoColors.Ink, u * 0.7f, u * 0.85f, shape)
                .background(UnoColors.Yellow, shape)
                .border(u * 0.48f, UnoColors.Ink, shape)
                .padding(start = u * 1.35f, end = u * 1.35f, top = u * 5.8f, bottom = u * 1.1f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(u * 0.4f, Alignment.CenterVertically)
        ) {
            if (isHost) {
                SmallLabel("YOU'RE THE HOST", 1.12f, UnoColors.TextDark, letterSpacingU = 0.18f)
            }

            Text(
                text = if (isHost) "CALL THE SHOTS" else "LET'S PLAY",
                maxLines = 1,
                style = unoTextStyle(ProtestStrike, unitSp(2.48f), UnoColors.TextDark)
            )

            UnoText(
                text = if (isHost) "Start when everyone is ready." else "Get ready for the match.",
                sizeU = 1.57f,
                color = UnoColors.TextDark,
                weight = FontWeight.Bold
            )

            // the button (or the waiting text) always takes the same height,
            // so nothing jumps when it changes
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(u * 6.1f),
                contentAlignment = Alignment.Center
            ) {
                when {
                    isHost -> UnoButton(
                        text = if (starting) "STARTING…" else "START GAME",
                        onClick = onStartGame,
                        enabled = canStart,
                        style = UnoButtonStyles.Blue,
                        heightU = 5.6f,
                        fontSizeU = 2.25f,
                        darkShadow = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    !iAmReady -> UnoButton(
                        text = "I'M READY",
                        onClick = onReady,
                        enabled = readyEnabled,
                        style = UnoButtonStyles.Green,
                        heightU = 5.6f,
                        fontSizeU = 2.25f,
                        darkShadow = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    else -> Text(
                        text = "Waiting for the host to start game…",
                        textAlign = TextAlign.Center,
                        style = unoTextStyle(ProtestStrike, unitSp(2f), UnoColors.TextDark)
                            .copy(lineHeight = unitSp(2.24f))
                    )
                }
            }

            UnoText(
                text = hint,
                sizeU = 1.17f,
                // errors in crimson, so they stand out on the yellow
                color = if (error != null) UnoColors.Crimson else Color(0xFF513C14),
                weight = FontWeight.Bold,
                modifier = Modifier.height(u * 2.7f)
            )
        }

        // the three cards that stick out of the top of the panel
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = -(u * 3f))
                .size(u * 12f, u * 8f)
        ) {
            PanelCard(R.drawable.uno_yellow_6, -20f, u * 0.7f, u * 0.2f)
            PanelCard(R.drawable.uno_blue_draw4, -2f, u * 3.65f, -(u * 0.25f))
            PanelCard(R.drawable.uno_green_skip_everyone, 18f, u * 6.7f, u * 0.2f)
        }
    }
}

@Composable
private fun PanelCard(image: Int, rotation: Float, x: Dp, y: Dp) {
    val u = LocalUnit.current

    Image(
        painter = painterResource(image),
        contentDescription = null,
        contentScale = ContentScale.FillBounds,
        modifier = Modifier
            .offset(x = x, y = y)
            .size(u * 4.7f, u * 7.1f)
            .graphicsLayer { rotationZ = rotation }
            .hardShadow(UnoColors.Ink, u * 0.2f, u * 0.3f, RoundedCornerShape(u * 0.65f))
    )
}

// ---------- small helpers used only by the lobby ----------

@Composable
private fun Dot(color: Color, size: Dp) {
    Box(
        Modifier
            .size(size)
            .background(color, CircleShape)
    )
}

// small bold text in the default font (the prototype's "Cabin" labels)
@Composable
private fun SmallLabel(
    text: String,
    sizeU: Float,
    color: Color,
    modifier: Modifier = Modifier,
    letterSpacingU: Float = 0f,
    weight: FontWeight = FontWeight.ExtraBold
) {
    Text(
        text = text,
        maxLines = 1,
        textAlign = TextAlign.Center,
        style = unoTextStyle(FontFamily.Default, unitSp(sizeU), color, unitSp(letterSpacingU), weight),
        modifier = modifier
    )
}

// a solid line along the bottom edge (the CSS "border-bottom")
private fun Modifier.bottomLine(width: Dp, color: Color) = this.drawBehind {
    val y = size.height - width.toPx() / 2
    drawLine(color, Offset(0f, y), Offset(size.width, y), width.toPx())
}

// a dashed line along the bottom edge (the CSS "border-bottom: dashed")
private fun Modifier.dashedBottomLine(width: Dp, color: Color) = this.drawBehind {
    val w = width.toPx()
    val y = size.height - w / 2
    drawLine(
        color = color,
        start = Offset(0f, y),
        end = Offset(size.width, y),
        strokeWidth = w,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(w * 3, w * 3))
    )
}

// ---------- previews ----------

private val previewPlayers = listOf(
    LobbyPlayer("id1", "Elisa", ready = true),
    LobbyPlayer("id2", "Maya", ready = false),
    LobbyPlayer("id3", "Leo", ready = true),
    LobbyPlayer("id4", "Nova", ready = false)
)

@Preview(showBackground = true, widthDp = 851, heightDp = 393)
@Composable
fun LobbyHostPreview() {
    UNO_no_mercyTheme {
        LobbyScreen(
            roomCode = "FURVX",
            players = previewPlayers,
            hostId = "id1",
            isHost = true,
            myPlayerId = "id1",
            onStartGame = {},
            onReady = {},
            onBack = {}
        )
    }
}

@Preview(showBackground = true, widthDp = 851, heightDp = 393)
@Composable
fun LobbyGuestPreview() {
    UNO_no_mercyTheme {
        LobbyScreen(
            roomCode = "FURVX",
            players = previewPlayers,
            hostId = "id1",
            isHost = false,
            myPlayerId = "id2",
            onStartGame = {},
            onReady = {},
            onBack = {}
        )
    }
}
