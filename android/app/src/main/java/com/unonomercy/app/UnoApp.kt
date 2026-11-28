package com.unonomercy.app

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import kotlinx.coroutines.delay

@Composable
fun UnoApp(
    modifier: Modifier = Modifier,
    latestRoom: RoomState?,
    //the function createRoom takes a String as its first argument.
    //Takes another function as its second argument. That function accepts a String and returns Unit.
    //Returns Unit itself (similar to void in Java).
    createRoom: (String, (String) -> Unit) -> Unit
) {
    var acceptedCode by remember {mutableStateOf<String?>(null)}
    var demoRoom by remember {mutableStateOf<RoomState?>(null)}
    var creating by remember {mutableStateOf(false)}
    var error by remember {mutableStateOf<String?>(null)}
    var attempt by remember { mutableIntStateOf(0)}

    // Create uses the room sent by the server. Join still uses sample data.
    val serverRoom = latestRoom?.takeIf {it.code == acceptedCode}
    val room = demoRoom ?: serverRoom

    fun goHome() {
      attempt++
      acceptedCode = null
      demoRoom = null
      creating = false
      error = null
    }

    //give the user a way to retry if server never finishes responding
    LaunchedEffect(creating, room, attempt) {
        if(room != null){
            creating = false
        } else if(creating) {
            delay(8_000)
            goHome()
            error = "No lobby received. Check that the server is running and try again."
        }
    }

    BackHandler(enabled = room != null || creating){
        goHome()
    }

    if(room == null){
        HomeScreen(
            modifier = modifier,
            creating = creating,
            error = error,

            //When you tap the button, name is "Elisa" and the app calls createRoom(name).
            // The lines inside { codeFromServer -> ... } run later, when the server replies.
            // If it replies with KMPQR, the app stores KMPQR and then opens the Lobby.
            // That’s why currentScreen = "lobby" goes inside those braces.
            onCreateRoom = { name ->
                if(!creating) {
                    error = null
                    creating = true
                    attempt++
                    val thisAttempt = attempt

                    createRoom(name) { codeFromServer ->
                        if(attempt == thisAttempt) {
                            acceptedCode = codeFromServer
                        }
                    }
                }
            },

            onJoinRoom = {name, code ->
                error = null
                demoRoom = RoomState(
                    code = code,
                    hostId = "host",
                    players = listOf(
                        LobbyPlayer("host", "Amina"),
                        LobbyPlayer("guest", name)
                    )
                )
            }
        )
    } else {

        LobbyScreen(
            modifier = modifier,
            roomCode = room.code,
            players = room.players.map {it.name},
            hostName = room.players.firstOrNull{ it.id == room.hostId}?.name.orEmpty(),
            isHost = demoRoom == null,
            onBack = {goHome()}
        )
    }
}