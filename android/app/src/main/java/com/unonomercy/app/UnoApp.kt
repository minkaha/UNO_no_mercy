package com.unonomercy.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import kotlinx.coroutines.delay

@Composable
fun UnoApp(
    modifier: Modifier = Modifier,
    latestRoom: RoomState?,
    myPlayerId: String?,
    latestGameStart: GameStartState?,
    //the function createRoom takes a String as its first argument.
    //Takes another function as its second argument. That function accepts a String and returns Unit.
    //Returns Unit itself (similar to void in Java).
    createRoom: (String, (String?, String?) -> Unit) -> Unit,
    joinRoom: (String, String, (String?, String?) -> Unit) -> Unit,

    //the function takes a callback that could possibly receive an error message
    leaveRoom: ((String?)-> Unit) -> Unit,
    startGame: ((String?) -> Unit) -> Unit,
    setReady: (Boolean, (String?) -> Unit) -> Unit,

    playCard:(String, (String?) -> Unit, String?, String?) -> Unit,
    chooseRouletteColor: (String, (String?) -> Unit) -> Unit,
    drawCard: ((String?) -> Unit) -> Unit,
    callUno: ((String?) -> Unit) -> Unit,
    unoEvent: UnoEvent? = null,
    playAgain:((String?) -> Unit) -> Unit,

    resetConnection: (String) -> Unit,
    reconnecting: Boolean = false, // gameplay buttons disabled while true
    rejoinedCode: String? = null,
    startMessage: String? = null
) {
    var acceptedCode by remember {mutableStateOf(rejoinedCode)}

    //variable creating tells the application whether a player si waiting to create or join a room
    var creating by remember {mutableStateOf(rejoinedCode != null)}

    // Errors related to the Home Screen
    var createRoomError by remember { mutableStateOf<String?>(null) }
    var joinRoomError by remember { mutableStateOf(startMessage) }

    // Error related to the Lobby and Game Screen
    var error by remember {mutableStateOf<String?>(null)}

    var attempt by remember { mutableIntStateOf(0)}

    //variable leaving tells the application whether a player is currently waiting to leave the room
    var leaving by remember {mutableStateOf(false)}

    //variable leaving tells the application whether a player is currently waiting to start a match
    var starting by remember {mutableStateOf(false)}

    // variable tells the application wether a player us waiting for the server to respond to a gameplay action
    var acting by remember {mutableStateOf(false)}

    // true while we wait for the server to answer "Play again"
    var playingAgain by remember { mutableStateOf(false) }

    // the game-over screen appears a moment AFTER the winner is known (see the LaunchedEffect below)
    var showGameOver by remember { mutableStateOf(false) }

    // true while the "leave the room?" confirmation is on screen
    var confirmingLeave by remember { mutableStateOf(false) }

    // Use the latest room received from the server,
    // but only if its code corresponds to the room that I successfully created or joined.
    val room = latestRoom?.takeIf { it.code == acceptedCode }

    val game = latestGameStart?.takeIf {it.code == room?.code}

    // return to home screen
    fun goHome() {
        attempt++
        acceptedCode = null
        confirmingLeave = false
        creating = false
        error = null
        createRoomError = null
        joinRoomError = null
        starting = false
        acting = false
    }

    //goHome() simply changes the screen.
    //requestLeave() communicates with the server and changes the screen only when leaving succeeds.
    fun requestLeave() {
        if(leaving || starting || acting) return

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

    // a guest presses "I'M READY" (or takes it back): the server answers with a new room_updated
    fun requestReady(ready: Boolean) {
        if(leaving || starting) return

        error = null

        setReady(ready) { readyError ->
            if(readyError != null) {
                error = readyError
            }
        }
    }

    fun requestStart() {
        val currentRoom = room ?: return
        if(starting || leaving) return

        if(myPlayerId != currentRoom.hostId) return

        if(currentRoom.players.size < 2) return

        if(currentRoom.players.any { it.id != currentRoom.hostId && !it.ready }) return

        starting = true
        error = null

        startGame { startError ->
            if(starting && startError != null) {
                starting = false
                error = startError
            }
        }
    }

    fun requestGameAction(
        action: ((String?) -> Unit) -> Unit
    ) {
        val currentGame = game ?: return

        // do not send overlapping requests
        if(acting || leaving || starting) return

        // do not perform an action during another player's turn
        if(currentGame.currentTurnId != myPlayerId) return

        // do not continue playing after the game ends
        if(currentGame.winnerId != null) return

        acting = true
        error = null

        action{ actionError ->
            acting = false
            if(actionError != null) {
                error = actionError
            }
        }
    }

    // true while wait for the server to answer "UNO!"
    var callingUno by remember { mutableStateOf(false) }

    // not a normal game action --> you call UNO right after your turn,
    // when it's already the next player's turn, so requestGameAction would refuse it.
    fun requestCallUno() {
        if (callingUno || leaving || game == null || game.winnerId != null) return

        callingUno = true
        error = null

        callUno { unoError ->
            callingUno = false
            if (unoError != null) error = unoError
        }
    }


    // host only: ask the server to bring everybody back to the lobby
    fun requestPlayAgain() {
        if(playingAgain || leaving) return

        // the server accepts it only from the host
        if(myPlayerId != room?.hostId) return

        playingAgain = true
        error = null

        playAgain { playAgainError ->
            playingAgain = false
            if(playAgainError != null) {
                error = playAgainError
            }
        }
    }

    //give the user a way to retry if server never finishes responding
    LaunchedEffect(creating, room, attempt) {
        if(room != null){
            creating = false
        } else if(creating) {
            delay(8_000)
            resetConnection("No lobby received. Please reconnect.")
        }
    }

    LaunchedEffect(starting, game) {
        if(game != null) {
            //if game info arrives we stop waiting
            starting = false
        } else if (starting) {
            //if game info does not arrive within 8 sec, we display an error
            delay(8_000)
            resetConnection("No game information received. Please reconnect.")
        }
    }

    LaunchedEffect(game?.winnerId) {
        if(game?.winnerId != null) {
            delay(1_500)
            error = null          // forget old messages like "Not your turn"
            showGameOver = true
        } else {
            showGameOver = false
        }
    }

    // for now we prevent the host from leaving while their start request is being processed
    BackHandler(enabled = room != null || creating || leaving || starting){
        if(!starting && !leaving && !acting) {
            if (room != null) {
                confirmingLeave = true
            } else if (creating) {
                resetConnection("request cancelled. Please reconnect.")
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {

        if (room == null) {
            HomeScreen(
                modifier = modifier,
                creating = creating,
                createError = createRoomError,
                joinError = joinRoomError,

                // When the server confirms that the room was created,
                // we store its code in acceptedCode.
                // Once we receive the corresponding room information,
                // Compose automatically displays the LobbyScreen.

                onCreateRoom = { name ->
                    if (!creating) {
                        // Clear previous Home Screen errors
                        createRoomError = null
                        joinRoomError = null
                        creating = true
                        attempt++

                        val thisAttempt = attempt

                        createRoom(name) { codeFromServer, createError ->
                            if (attempt == thisAttempt) {
                                if (codeFromServer != null) {
                                    acceptedCode = codeFromServer
                                } else {
                                    goHome()
                                    createRoomError = createError ?: "Could not create room"
                                }
                            }
                        }
                    }
                },

                onJoinRoom = { name, code ->
                    if (!creating) {
                        // Clear previous Home Screen errors
                        createRoomError = null
                        joinRoomError = null

                        creating = true
                        attempt++

                        val thisAttempt = attempt

                        joinRoom(name, code) { joinedCode, joinError ->
                            if (attempt == thisAttempt) {
                                if (joinedCode != null) {
                                    acceptedCode = joinedCode
                                } else {
                                    goHome()
                                    joinRoomError = joinError ?: "Could not join room"
                                }
                            }
                        }
                    }
                }
            )
        } else if (game != null && game.winnerId != null && showGameOver) {
            GameOverScreen(
                modifier = modifier,
                game = game,
                myPlayerId = myPlayerId,
                isHost = myPlayerId == room.hostId,
                playingAgain = playingAgain,
                leaving = leaving,
                reconnecting = reconnecting,
                error = error,
                onPlayAgain = { requestPlayAgain() },
                onLeave = { requestLeave() }
            )
        } else if (game != null) {
            GameScreen(
                modifier = modifier,
                game = game,
                myPlayerId = myPlayerId,
                leaving = leaving,
                acting = acting,
                error = error,
                actionsConnected = !reconnecting,
                onBack = { confirmingLeave = true },
                onPlayCard = { cardId, chosenColor, targetId ->
                    requestGameAction { onResult ->
                        playCard(
                            cardId,
                            onResult,
                            chosenColor,
                            targetId
                        )
                    }
                },
                onChooseRouletteColor = { color ->
                    requestGameAction { onResult ->
                        chooseRouletteColor(color, onResult)
                    }
                },
                onDrawCard = {
                    requestGameAction { onResult ->
                        drawCard(onResult)
                    }
                },
                unoEvent = unoEvent,
                onCallUno = {requestCallUno()}
            )
        } else {

            LobbyScreen(
                modifier = modifier,
                roomCode = room.code,
                players = room.players,
                hostId = room.hostId,
                isHost = myPlayerId == room.hostId,
                myPlayerId = myPlayerId,
                connected = !reconnecting,

                leaving = leaving,
                starting = starting,
                error = error,

                onBack = { confirmingLeave = true },
                onStartGame = { requestStart() },
                onReady = { requestReady(true) }
            )
        }
    }
    // drawn last = drawn on top of whichever screen is showing
    if (confirmingLeave && room != null) {
        UnoConfirmDialog(
            title = "LEAVE ROOM?",
            message = "Do you really want to leave the room?",
            confirmEnabled = !leaving && !starting && !acting,
            onConfirm = {
                confirmingLeave = false
                requestLeave()
            },
            onDismiss = { confirmingLeave = false }
        )
    }
}