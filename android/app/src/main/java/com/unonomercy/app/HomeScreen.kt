package com.unonomercy.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import com.unonomercy.app.ui.theme.UNO_no_mercyTheme
import com.unonomercy.app.ui.theme.UnoColors

// Long names would break the layout (the server does not limit them)
private const val NAME_MAX_LENGTH = 12

@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    creating: Boolean = false,
    createError: String? = null,
    joinError: String? = null,
    connectionError: String? = null,
    connected: Boolean = true,
    onReconnect: (() -> Unit)? = null,
    onCreateRoom: (String) -> Unit,
    onJoinRoom: (String, String) -> Unit,
    serverUrl: String = DEFAULT_SERVER_URL,
    onServerUrlSave: ((String) -> Unit)? = null,
) {
    var playerName by remember { mutableStateOf("") }
    var roomCode by remember { mutableStateOf("") }
    var showJoin by remember { mutableStateOf(false) }

    // A join error belongs to the LAST attempt: we hide it as soon as the player edits the code
    // (remember(joinError) starts again from "false" every time a new error arrives)
    var errorDismissed by remember(joinError) { mutableStateOf(false) }

    val canEnterRoom = connected && !creating && playerName.isNotBlank()

    // while the Join dialog is open, the "back" button closes it
    BackHandler(enabled = showJoin) { showJoin = false }

    UnoScreen(modifier = modifier) {
        val u = LocalUnit.current

        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = u * 13f, vertical = u * 1.2f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(u * 1.45f, Alignment.CenterVertically)
        ) {
            UnoBrand()

            if (!connected) {
                //not connected: show only the logo and the connection status
                UnoText(
                    text = if (connectionError == null) "Connecting to server..." else "Server unavailable",
                    sizeU = 2.6f
                )
                if (connectionError != null) {
                    UnoText(text = connectionError, sizeU = 1.9f, color = UnoColors.Yellow, weight = FontWeight.Bold)
                }
                if (onReconnect != null) {
                    UnoButton(
                        text = "RECONNECT",
                        onClick = onReconnect,
                        modifier = Modifier.width(u * 30f),
                        style = UnoButtonStyles.Yellow
                    )
                }

                if (onServerUrlSave != null) {
                    ServerAddressEditor(serverUrl = serverUrl, onSave = onServerUrlSave)
                }

            } else {
                // connected: the layout of the wireframe
                UnoTextField(
                    value = playerName,
                    onValueChange = { playerName = it.uppercase().take(NAME_MAX_LENGTH) },
                    placeholder = "ENTER YOUR NAME",
                    enabled = !creating,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        imeAction = ImeAction.Done
                    ),
                    modifier = Modifier
                        .width(u * 51f)
                        .height(u * 6.1f)
                )

                // one line under the name field: it shows the most important message
                when {
                    creating -> UnoText("Waiting for server...", 1.95f)
                    createError != null -> UnoText(createError, 1.95f, color = UnoColors.Yellow, weight = FontWeight.Bold)
                    joinError != null && !showJoin -> UnoText(joinError, 1.95f, color = UnoColors.Yellow, weight = FontWeight.Bold)
                    else -> UnoText("Enter a name to start playing", 1.95f)
                }

                Row(
                    modifier = Modifier.width(u * 59f),
                    horizontalArrangement = Arrangement.spacedBy(u * 2.2f)
                ) {
                    UnoButton(
                        text = "CREATE ROOM",
                        onClick = { onCreateRoom(playerName.trim()) },
                        modifier = Modifier.weight(1f),
                        style = UnoButtonStyles.Blue,
                        enabled = canEnterRoom,
                        icon = R.drawable.ic_plus
                    )
                    UnoButton(
                        text = "JOIN ROOM",
                        onClick = {
                            roomCode = ""
                            errorDismissed = true
                            showJoin = true
                        },
                        modifier = Modifier.weight(1f),
                        style = UnoButtonStyles.Green,
                        enabled = canEnterRoom,
                        icon = R.drawable.ic_enter
                    )
                }
            }
        }

        // the dialog is drawn ON TOP of the Column (later in the Box = in front)
        if (showJoin && connected) {
            JoinRoomDialog(
                code = roomCode,
                onCodeChange = {
                    roomCode = it.uppercase().filter { ch -> ch in 'A'..'Z' }.take(5)
                    errorDismissed = true
                },
                error = if (errorDismissed) null else joinError,
                joining = creating,
                onJoin = { onJoinRoom(playerName.trim(), roomCode) },
                onClose = { showJoin = false }
            )
        }
    }
}

// The JOIN ROOM dialog of the wireframe: dark layer + crimson box.
@Composable
private fun JoinRoomDialog(
    code: String,
    onCodeChange: (String) -> Unit,
    error: String?,
    joining: Boolean,
    onJoin: () -> Unit,
    onClose: () -> Unit
) {
    val u = LocalUnit.current
    val shape = RoundedCornerShape(u * 2f)
    val canJoin = code.length == 5 && !joining

    // dark layer over the Home screen. It also "eats" the taps, so nothing behind it is pressed.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xB8100006))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
    ) {
        // imePadding + scroll: when the keyboard opens, the dialog can still be scrolled into view
        Box(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .width(u * 39f)
                    .hardShadow(Color(0xAA170007), u * 1f, u * 1.2f, shape)
                    .background(UnoColors.CrimsonLight, shape)
                    .border(u * 0.65f, Color(0xFF100106), shape)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = u * 2.9f, vertical = u * 2.1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(u * 1.3f)
                ) {
                    UnoText(
                        text = "PLAY WITH FRIENDS",
                        sizeU = 1.35f,
                        color = UnoColors.Yellow,
                        weight = FontWeight.Bold,
                        letterSpacingU = 0.26f
                    )
                    UnoHeading(text = "JOIN ROOM", sizeU = 4.55f)
                    UnoText(
                        text = "5-LETTER ROOM CODE",
                        sizeU = 1.8f,
                        color = UnoColors.Yellow,
                        weight = FontWeight.Bold
                    )

                    UnoTextField(
                        value = code,
                        onValueChange = onCodeChange,
                        placeholder = "ABCDE",
                        fontSizeU = 3.1f,
                        letterSpacingU = 1.05f,
                        cornerU = 2.6f,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { if (canJoin) onJoin() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(u * 6.5f)
                    )

                    // letters typed so far, on the right
                    UnoText(
                        text = "${code.length}/5",
                        sizeU = 1.6f,
                        color = UnoColors.SoftWhite,
                        textAlign = TextAlign.End,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // the space for the error is always reserved: the dialog does not jump when it appears
                    UnoText(
                        text = error ?: "",
                        sizeU = 1.7f,
                        color = UnoColors.Yellow,
                        weight = FontWeight.Bold,
                        modifier = Modifier.heightIn(min = u * 1.9f)
                    )

                    UnoButton(
                        text = if (joining) "JOINING..." else "JOIN",
                        onClick = onJoin,
                        modifier = Modifier.fillMaxWidth(),
                        style = UnoButtonStyles.Green,
                        enabled = canJoin,
                        heightU = 6f
                    )
                }

                // close button (the "x" in the corner)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = u * 0.7f, end = u * 1f)
                        .size(u * 4.5f)
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "×",
                        color = Color.White,
                        fontSize = unitSp(3.6f),
                        fontWeight = FontWeight.Black
                    )
                }
            }
        }
    }
}

// Only shown while we cannot reach the server
@Composable
private fun ServerAddressEditor(
    serverUrl: String,
    onSave: (String) -> Unit
) {
    val u = LocalUnit.current
    var urlText by remember { mutableStateOf(serverUrl) }
    var urlError by remember { mutableStateOf<String?>(null) }

    UnoTextField(
        value = urlText,
        onValueChange = {
            urlText = it
            urlError = null
        },
        placeholder = "SERVER ADDRESS",
        fontSizeU = 2f,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            keyboardType = KeyboardType.Uri,
            imeAction = ImeAction.Done
        ),
        modifier = Modifier
            .width(u * 40f)
            .height(u * 5f)
    )
    UnoText(
        text = urlError ?: "e.g. 192.168.1.20:3000   (emulator: 10.0.2.2:3000)",
        sizeU = 1.6f,
        color = if (urlError != null) UnoColors.Yellow else UnoColors.SoftWhite
    )
    UnoButton(
        text = "USE THIS ADDRESS",
        onClick = {
            val url = normalizeServerUrl(urlText)
            if (url == null) urlError = "Not a valid address" else onSave(url)
        },
        modifier = Modifier.width(u * 30f),
        style = UnoButtonStyles.Blue,
        heightU = 5.2f,
        fontSizeU = 2.2f
    )
}


@Preview(name = "Home", showBackground = true, widthDp = 851, heightDp = 393)
@Composable
fun HomeScreenPreview() {
    UNO_no_mercyTheme {
        HomeScreen(
            onCreateRoom = {},
            onJoinRoom = { _, _ -> }
        )
    }
}

@Preview(name = "Home - connecting", showBackground = true, widthDp = 851, heightDp = 393)
@Composable
fun HomeScreenConnectingPreview() {
    UNO_no_mercyTheme {
        HomeScreen(
            connected = false,
            connectionError = "Could not connect to server",
            onReconnect = {},
            onCreateRoom = {},
            onJoinRoom = { _, _ -> }
        )
    }
}

@Preview(name = "Join dialog", showBackground = true, widthDp = 851, heightDp = 393)
@Composable
fun JoinRoomDialogPreview() {
    UNO_no_mercyTheme {
        UnoScreen {
            JoinRoomDialog(
                code = "FUR",
                onCodeChange = {},
                error = "Room not found. Check the code.",
                joining = false,
                onJoin = {},
                onClose = {}
            )
        }
    }
}