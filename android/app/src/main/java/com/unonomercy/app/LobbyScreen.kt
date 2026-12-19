package com.unonomercy.app

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.tooling.preview.Preview
import com.unonomercy.app.ui.theme.UNO_no_mercyTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll

@Composable
fun LobbyScreen(
    modifier: Modifier = Modifier,
    roomCode: String,
    players: List<LobbyPlayer>,
    hostId:String,
    isHost:Boolean,
    leaving: Boolean = false,
    starting: Boolean = false,
    error: String? = null,
    onStartGame: () -> Unit,
    onBack: () -> Unit
){

    // Now i hardcode some data in order to have a preview
    // when we connect it to the server, the displayed info will be able to change
    // val roomCode = "ABCDK"
    //val players = listOf("Amina", "Elisa", "Agnese")
    //val hostName = "Amina"
    //val isHost = true

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ){
        //Screen title
        Text(
            text ="Lobby",
            style = MaterialTheme.typography.headlineLarge
        )

        //Room code
        Text(
            text = "Room code: $roomCode",
            style = MaterialTheme.typography.headlineSmall
        )

        HorizontalDivider()

        //we don't know before how many players there are
        //so we display every element in our list automatically
        Text(
            text = "Players (${players.size}/6)",
            style = MaterialTheme.typography.titleMedium
        )
        //forEach executes a block of code once for every element in a collection
        players.forEach{player ->
            // Display each player's name and identify
            // the host by comparing unique IDs
            if(player.id == hostId){
                Text("${player.name} (Host)")
            } else {
                Text(player.name)
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        //start game button
        Button(
            onClick = onStartGame,
            enabled = isHost && players.size >= 2 && !leaving && !starting,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if(starting) "Starting game..." else "Start game")
        }

        //Waiting message for guests
        if(!isHost) {
            Text("Waiting for the host to start the game...")
        } else if (players.size < 2) {
            Text("Waiting for more players...")
        }

        OutlinedButton(
            onClick = onBack,
            enabled = !leaving && !starting,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if(leaving) "Leaving room..." else "Back")
        }

        if(error != null) {
            Text(
                text = error,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
// simply testing the graphical interface
fun LobbyScreenPreview() {
    UNO_no_mercyTheme {
        LobbyScreen(
            roomCode = "ABCDK",
            players = listOf(
                LobbyPlayer("id1","Amina"),
                LobbyPlayer("id2","Elisa")
            ),
            hostId = "id1",
            isHost = true,
            onStartGame = {},
            onBack = {}
        )
    }
}