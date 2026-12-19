package com.unonomercy.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedCard
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.tooling.preview.Preview
import com.unonomercy.app.ui.theme.UNO_no_mercyTheme
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.key


//For now, we are making the connection belong to MainActivity.
// //This is a simple approach appropriate for our first prototype.
//Later, we may need to improve this because Android can destroy
// and recreate an Activity when, for example, the phone is rotated.

class MainActivity : ComponentActivity() {

    //creates the object that will talk to your server.
    // Both the listener and the Create button use this same object
    private val prefs by lazy { getSharedPreferences("uno_settings", MODE_PRIVATE) }
    private val serverUrl: String
        get() = prefs.getString("server_url", null) ?: DEFAULT_SERVER_URL

    // saves the new address and restarts the screen, which creates a new SocketManager
    private fun saveServerUrlAndReconnect(url: String) {
        prefs.edit().putString("server_url", url).apply()
        recreate()
    }
    private var latestRoom by mutableStateOf<RoomState?>(null)

    //This will store the ID of the player using this particular Android application.
    private var myPlayerId by mutableStateOf<String?>(null)

   // Once the server sends the game_started event, this variable will contain the information about the match.
    private var latestGameStart by mutableStateOf<GameStartState?>(null)

    private var connected by mutableStateOf(false)
    private var connectionError by mutableStateOf<String?>(null)

    private var reconnecting by mutableStateOf(false) // link is down, library is retrying
    private var rejoinedCode by mutableStateOf<String?>(null) // room the server gives back to us
    private var homeNotice by mutableStateOf<String?>(null) // message for hHome when the seat is gone
    private var sessionEpoch by mutableIntStateOf(0) //changing it rebuilds Uno app from scratch

    private val sessionStore by lazy { SessionStore(prefs) }
    private val socketManager by lazy { SocketManager(serverUrl, sessionStore) }

    //function for invalidating the connection
    private fun invalidateConnection(message: String) {

        socketManager.disconnect()

        connected = false
        reconnecting = false
        rejoinedCode = null

        latestRoom = null
        latestGameStart = null
        myPlayerId = null

        connectionError = message
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // listenForRoomUpdates{} tells that object what to do when a room_updated message arrives.
        socketManager.listenForRoomUpdates { code, hostId, players ->
            //any returns true if at least one element in the list satisfies the condition
            //we only accept room information if our player is actually inside that room.
            if(connected && players.any { it.id == myPlayerId}) {
                latestRoom = RoomState(
                    code = code,
                    hostId = hostId,
                    players = players
                )
            }
        }

        //receive the initial game state
        socketManager.listenForGameStart { gameStart ->
            if(connected && latestRoom?.code == gameStart.code){
                latestGameStart = gameStart
            }
        }

        // receive updated info during game
        socketManager.listenForGameUpdates { gameUpdate ->
            if(connected && latestRoom?.code == gameUpdate.code){
                latestGameStart = gameUpdate
            }
        }

        // the host pressed play agian: forget the finished game, show the lobby
        socketManager.listenForBackToLobby { code ->
            if(connected && latestRoom?.code == code) {
                latestGameStart = null
            }
        }

        //socketManager.connect() starts the connection.
        // By this point the listener is already registered,
        //so it can receive the first room update.
        socketManager.connect { event ->
            when(event) {
                ConnectionEvent.Connected -> {
                    myPlayerId = socketManager.getPlayerId()
                    if(myPlayerId != null) {
                        connectionError = null
                        reconnecting = false
                        connected = true
                    } else {
                        invalidateConnection("Invalid player ID")
                    }
                }

                // keep everything on screen and show the banner
                ConnectionEvent.Reconnecting -> {reconnecting = true}

                is ConnectionEvent.Rejoined -> {
                    // after reconnection the socket has a new id, the server already swapped it
                    myPlayerId = socketManager.getPlayerId()
                    connectionError = null
                    homeNotice = null
                    rejoinedCode = event.code
                    reconnecting = false
                    connected = true
                    sessionEpoch++
                }

                is ConnectionEvent.RejoinFailed -> {
                    myPlayerId = socketManager.getPlayerId()
                    latestRoom = null
                    latestGameStart = null
                    rejoinedCode = null
                    homeNotice = "Connection lost: you are no longer in that room."
                    connectionError = null
                    reconnecting = false
                    connected = true
                    sessionEpoch++
                }

                is ConnectionEvent.Failed -> invalidateConnection(event.message)
            }
        }

        setContent {
            UNO_no_mercyTheme {
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
                ) { innerPadding ->
                    if(connected) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            key(sessionEpoch) { // new epoch = Uno App starts again with clean state
                                UnoApp( //the job to decide which screen to display is given to the UnoApp
                                    modifier = Modifier.padding(innerPadding),
                                    latestRoom = latestRoom,
                                    myPlayerId = myPlayerId,
                                    latestGameStart = latestGameStart,
                                    reconnecting = reconnecting,
                                    rejoinedCode = rejoinedCode,
                                    startMessage = homeNotice,
                                    resetConnection = { message ->
                                        invalidateConnection(message)
                                    },

                                    createRoom = { name, onResult ->
                                        //we clean the previous room info before attempting to enter a new one
                                        latestRoom = null
                                        latestGameStart = null
                                        // socketManager.createRoom(name) sends the request
                                        socketManager.createRoom(name) { code, createError ->
                                            onResult(code, createError)
                                        }
                                    },

                                    joinRoom = { name, code, onResult ->

                                        latestRoom = null
                                        latestGameStart = null

                                        socketManager.joinRoom(
                                            name,
                                            code
                                        ) { joinedCode, joinError ->
                                            onResult(joinedCode, joinError)
                                        }
                                    },

                                    leaveRoom = { onResult ->
                                        socketManager.leaveRoom { leaveError ->
                                            //once the server confirms that we have left,
                                            // we no longer need to store info about the old room
                                            if (leaveError == null) {
                                                latestRoom = null
                                                latestGameStart = null
                                            }
                                            onResult(leaveError)
                                        }
                                    },

                                    startGame = { onResult ->
                                        socketManager.startGame { startError ->
                                            onResult(startError)
                                        }
                                    },

                                    playCard = { cardId, onResult, chosenColor, targetId ->
                                        socketManager.playCard(
                                            cardId = cardId,
                                            onResult = onResult,
                                            chosenColor = chosenColor,
                                            targetId = targetId
                                        )
                                    },

                                    chooseRouletteColor = { color, onResult ->
                                        socketManager.chooseRouletteColor(
                                            color = color,
                                            onResult = onResult
                                        )
                                    },

                                    drawCard = { onResult ->
                                        socketManager.drawCard(onResult)
                                    },

                                    playAgain = { onResult ->
                                        socketManager.playAgain(onResult)
                                    }
                                )
                            }

                            if(reconnecting) {
                                ReconnectingBanner(
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(innerPadding)
                                )
                            }
                        }
                    } else {
                        HomeScreen(
                            modifier = Modifier.padding(innerPadding),
                            connected = false,
                            connectionError = connectionError,
                            serverUrl = serverUrl,                                        // NEW
                            onServerUrlSave = { saveServerUrlAndReconnect(it) },          // NEW
                            onReconnect = if(connectionError != null) { {recreate()} } else {null},
                            onCreateRoom = {},
                            onJoinRoom = {_, _ -> }
                        )
                    }
                }
            }
        }
    }

    //When you tap Create room, your existing createRoom block sends the name
    // and passes the server’s reply back to UnoApp.
    // When Android destroys the activity, onDestroy() closes the connection.
    override fun onDestroy() {
        socketManager.disconnect()
        super.onDestroy()
    }
}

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
    serverUrl: String = DEFAULT_SERVER_URL ,
    onServerUrlSave: ((String) -> Unit)? = null,
) {
    var playerName by remember { mutableStateOf("") }
    var roomCode by remember { mutableStateOf("") }

    // Conditions that must be satisfied for both actions
    val canEnterRoom = connected && !creating
            && playerName.isNotBlank()

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy( 16.dp, Alignment.CenterVertically)
    ) {

        // TITLE
        Text(
            text = "UNO Show 'em No Mercy",
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center
        )

        // CONNECTION STATUS
        if (!connected) {
            Text(
                if (connectionError == null)
                    "Connecting to server..."
                else
                    "Server unavailable"
            )

            if (connectionError != null) {
                Text(
                    text = connectionError,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (onReconnect != null) {
                Button(
                    onClick = onReconnect,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Reconnect")
                }
            }

            if (onServerUrlSave != null) {
                var urlText by remember { mutableStateOf(serverUrl) }
                var urlError by remember { mutableStateOf<String?>(null) }

                OutlinedTextField(
                    value = urlText,
                    onValueChange = { urlText = it; urlError = null },
                    label = { Text("Server address") },
                    supportingText = { Text(urlError ?: "e.g. 192.168.1.20:3000 (emulator: 10.0.2.2:3000)") },
                    isError = urlError != null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        val url = normalizeServerUrl(urlText)
                        if (url == null) urlError = "Not a valid address" else onServerUrlSave(url)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Use this address")
                }
            }
        }

        // USERNAME (shared by both options)

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "Your username",
                style = MaterialTheme.typography.titleMedium
            )

            Text(
                text = "Required to create or join a room.",
                style = MaterialTheme.typography.bodyMedium
            )

            OutlinedTextField(
                value = playerName,
                onValueChange = { playerName = it },
                label = { Text("Player name") },
                singleLine = true,
                enabled = connected && !creating,
                modifier = Modifier.fillMaxWidth()
            )
        }

        HorizontalDivider()

        if (creating) {
            Text("Waiting for server...")
        }

        // OPTION 1: CREATE A ROOM
        OutlinedCard(
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Create a room",
                    style = MaterialTheme.typography.titleLarge
                )

                Text(
                    text = "Host a new game and share the room code with your friends.",
                    style = MaterialTheme.typography.bodyMedium
                )

                Button(
                    onClick = {
                        onCreateRoom(playerName.trim())
                    },
                    enabled = canEnterRoom,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Create room")
                }

                // Errors related to creating a room
                if (createError != null) {
                    Text(
                        text = createError,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        // SEPARATOR BETWEEN THE TWO OPTIONS
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HorizontalDivider(
                modifier = Modifier.weight(1f)
            )

            Text(
                text = "OR",
                style = MaterialTheme.typography.labelMedium
            )

            HorizontalDivider(
                modifier = Modifier.weight(1f)
            )
        }

        // OPTION 2: JOIN A ROOM
        OutlinedCard(
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Join a room",
                    style = MaterialTheme.typography.titleLarge
                )

                Text(
                    text = "Enter the room code shared by your friend.",
                    style = MaterialTheme.typography.bodyMedium
                )

                OutlinedTextField(
                    value = roomCode,
                    onValueChange = {
                        roomCode = it.uppercase()
                    },
                    label = { Text("Room code") },
                    singleLine = true,
                    enabled = connected && !creating,
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = {
                        onJoinRoom(
                            playerName.trim(),
                            roomCode.trim()
                        )
                    },
                    enabled = canEnterRoom
                            && roomCode.trim().length == 5,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Join room")
                }

                // Errors related to joining a room
                if (joinError != null) {
                    Text(
                        text = joinError,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Preview(
    showBackground = true,
    widthDp = 851,
    heightDp = 393
    )
@Composable
fun HomeScreenPreview() {
    UNO_no_mercyTheme {
        HomeScreen(
            onCreateRoom = {},
            onJoinRoom = { _, _ -> }
        )
    }
}