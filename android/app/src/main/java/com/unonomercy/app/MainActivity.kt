package com.unonomercy.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.tooling.preview.Preview
import com.unonomercy.app.ui.theme.UNO_no_mercyTheme

//For now, we are making the connection belong to MainActivity.
// //This is a simple approach appropriate for our first prototype.
//Later, we may need to improve this because Android can destroy
// and recreate an Activity when, for example, the phone is rotated.

class MainActivity : ComponentActivity() {

    //creates the object that will talk to your server.
    // Both the listener and the Create button use this same object
    private val socketManager = SocketManager()
    private var latestRoom by mutableStateOf<RoomState?>(null)

    //This will store the ID of the player using this particular Android application.
    private var myPlayerId by mutableStateOf<String?>(null)

   // Once the server sends the game_started event, this variable will contain the information about the match.
    private var latestGameStart by mutableStateOf<GameStartState?>(null)

    private var connected by mutableStateOf(false)
    private var connectionError by mutableStateOf<String?>(null)

    //function for invalidating the connection
    private fun invalidateConnection(message: String) {

        socketManager.disconnect()

        connected = false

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

        socketManager.listenForGameStart { gameStart ->
            if(connected){ latestGameStart = gameStart }
        }

        //socketManager.connect() starts the connection.
        // By this point the listener is already registered,
        //so it can receive the first room update.
        socketManager.connect { isConnected, message ->
            if(isConnected){
                //get the player ID immediately when the connection is established
                myPlayerId = socketManager.getPlayerId()

                if(myPlayerId != null) {
                    connectionError = null
                    connected = true
                } else {
                    invalidateConnection("Invalid player ID")
                }
            } else {
                invalidateConnection(message ?: "Connection lost")
            }
        }

        setContent {
            UNO_no_mercyTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    if(connected) {
                        UnoApp( //the job to decide which screen to display is given to the UnoApp
                            modifier = Modifier.padding(innerPadding),
                            latestRoom = latestRoom,
                            myPlayerId = myPlayerId,
                            latestGameStart = latestGameStart,
                            resetConnection = {message ->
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

                                latestRoom= null
                                latestGameStart = null

                                socketManager.joinRoom(name, code) { joinedCode, joinError ->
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
                            }
                        )
                    } else {
                        HomeScreen(
                            modifier = Modifier.padding(innerPadding),
                            connected = false,
                            error = connectionError,

                            onReconnect = if(connectionError != null) {
                                {recreate()}
                            } else {null},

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
    error: String? = null,
    connected: Boolean = true,
    onReconnect: (()-> Unit)? = null,
    //when creating a room we need only the player's name
    onCreateRoom: (String) -> Unit,
    //when joining we need also the room code
    onJoinRoom: (String, String) -> Unit
) {
    // creating the state variables
    var playerName by remember{ mutableStateOf("") }
    var roomCode by remember{ mutableStateOf("")}

    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "UNO Show 'em No Mercy",
            style = MaterialTheme.typography.headlineMedium
        )

        Spacer(modifier = Modifier.height(24.dp))

        // space where the player enters its username
        OutlinedTextField(
            value = playerName,
            onValueChange = {playerName = it }, //it represents the new text entered by the user
            label = { Text("Player name") },
            singleLine = true,
            enabled = connected && !creating,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(12.dp))

        //create room button
        Button(
            onClick = {onCreateRoom(playerName.trim())},
            // without a name you can't create a room
            enabled = connected && playerName.isNotBlank() && !creating,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if(creating) "Please wait..." else "Create room")
        }

        if (error != null) {
            Text(text = error, color = MaterialTheme.colorScheme.error)
        }

        Spacer(modifier = Modifier.height(24.dp))

        //join an already created room with a code
        OutlinedTextField(
            value = roomCode,
            onValueChange = { roomCode = it.uppercase() },//automatically convert lowercase to uppercase
            label = { Text("Room code")},
            singleLine = true,
            enabled = connected && !creating,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(12.dp))

        //button to join a room
        Button(
            onClick = {onJoinRoom(playerName.trim(), roomCode)},
            enabled = connected && !creating && playerName.isNotBlank()
                    && roomCode.length == 5,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Join")
        }

        if(!connected) {
            Spacer(modifier = Modifier.height(24.dp))

            Text(if(error == null) "Connecting to server..." else "Server unavailable")

            if(onReconnect != null) {
                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = onReconnect,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Reconnect")
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun HomeScreenPreview() {
    UNO_no_mercyTheme {
        HomeScreen(
            onCreateRoom = {},
            onJoinRoom = { _, _ -> }
        )
    }
}