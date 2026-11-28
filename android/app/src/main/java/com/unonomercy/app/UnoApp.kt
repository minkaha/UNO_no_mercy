package com.unonomercy.app

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

@Composable
fun UnoApp(modifier: Modifier = Modifier) {
    //shared application states
    var currentScreen by remember{mutableStateOf("home")}
    var roomCode by remember { mutableStateOf("") }
    var players by remember { mutableStateOf(emptyList<String>()) }
    var hostName by remember { mutableStateOf("") }
    var isHost by remember { mutableStateOf(false) }

    if(currentScreen == "home"){
        HomeScreen(
            modifier = modifier,
            onCreateRoom = {name ->

                //Simulate creating a room
                roomCode = "ABCDK"
                players = listOf(name, "Amina")
                hostName = name
                isHost = true

                //Open the lobby
                currentScreen = "lobby"
            },

            onJoinRoom = { name, code ->

                // Simulate joining an existing room
                roomCode = code
                players = listOf("Amina", name)
                hostName = "Amina"
                isHost = false

                // Open the Lobby
                currentScreen = "lobby"
            }
        )
    } else {
        LobbyScreen(
            modifier = modifier,
            roomCode = roomCode,
            players = players,
            hostName = hostName,
            isHost = isHost,
            onBack = {currentScreen = "home"}
        )
    }
}