package com.unonomercy.app

import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.unonomercy.app.ui.theme.UNO_no_mercyTheme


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

    // last said uno or forgot uno event of the running game
    private var unoEvent by mutableStateOf<UnoEvent?>(null)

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
        unoEvent = null
        myPlayerId = null

        connectionError = message
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        // full-screen game: hide the status and navigation bars (a swipe from the edge shows them for a moment)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }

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

        // somebody said UNO, or forgot it and got the penalty
        socketManager.listenForUnoEvents { event ->
            if (connected && latestGameStart != null) {
                unoEvent = event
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
                                    unoEvent = unoEvent,
                                    callUno = {onResult -> socketManager.callUno(onResult)},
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

                                    setReady = { ready, onResult ->
                                        socketManager.setReady(ready, onResult)
                                    },

                                    playCards = { cardIds, onResult, chosenColor, targetId ->
                                        socketManager.playCards(
                                            cardIds = cardIds,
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