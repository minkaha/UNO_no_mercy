package com.unonomercy.app

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import kotlinx.coroutines.delay

@Composable
fun UnoApp(
    modifier: Modifier = Modifier,
    latestRoom: RoomState?,
    myPlayerId: String?,
    //the function createRoom takes a String as its first argument.
    //Takes another function as its second argument. That function accepts a String and returns Unit.
    //Returns Unit itself (similar to void in Java).
    createRoom: (String, (String) -> Unit) -> Unit,
    joinRoom: (String, String, (String?, String?) -> Unit) -> Unit,

    //the function takes a callback that could possibly receive an error message
    leaveRoom: ((String?)-> Unit) -> Unit
) {
    var acceptedCode by remember {mutableStateOf<String?>(null)}

    //variable creating tells the application whether a player si waiting to create or join a room
    var creating by remember {mutableStateOf(false)}

    var error by remember {mutableStateOf<String?>(null)}
    var attempt by remember { mutableIntStateOf(0)}

    //variable leaving tells the application whether a player is currently waiting to leave the room
    var leaving by remember {mutableStateOf(false)}

    // Use the latest room received from the server,
    // but only if its code corresponds to the room that I successfully created or joined.
    val room = latestRoom?.takeIf { it.code == acceptedCode }

    // return to home screen
    fun goHome() {
      attempt++
      acceptedCode = null
      creating = false
      error = null
    }

    //goHome() simply changes the screen.
    //requestLeave() communicates with the server and changes the screen only when leaving succeeds.
    fun requestLeave() {
        if(leaving) return

        leaving = true
        error = null

        leaveRoom{ leaveError ->
            leaving = false

            if(leaveError == null) {
                goHome()
            } else {
                error = leaveError
            }
        }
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

    BackHandler(enabled = room != null || creating || leaving){
        if(room != null) {
            requestLeave()
        } else if (!leaving) {
            goHome()
        }
    }

    if(room == null){
        HomeScreen(
            modifier = modifier,
            creating = creating,
            error = error,

            // When the server confirms that the room was created,
            // we store its code in acceptedCode.
            // Once we receive the corresponding room information,
            // Compose automatically displays the LobbyScreen.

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
                if(!creating) {
                    error = null
                    creating = true
                    attempt++

                    val thisAttempt = attempt

                    joinRoom(name, code) {joinedCode, joinError ->
                        if(attempt == thisAttempt) {
                            if(joinedCode != null){
                                acceptedCode = joinedCode
                            } else {
                                goHome()
                                error = joinError ?: "Could not join room"
                            }
                        }
                    }
                }
            }
        )
    } else {

        LobbyScreen(
            modifier = modifier,
            roomCode = room.code,
            players = room.players,
            hostId = room.hostId,
            isHost = myPlayerId == room.hostId,

            leaving = leaving,
            error = error,

            onBack = {requestLeave()}
        )
    }
}