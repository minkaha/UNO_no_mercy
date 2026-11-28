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
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        socketManager.connect()
        setContent {
            UNO_no_mercyTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    UnoApp( //the job to decide which screen to display is given to the UnoApp
                        modifier = Modifier.padding(innerPadding)
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        socketManager.disconnect()
        super.onDestroy()
    }
}

private val socketManager = SocketManager()

@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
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
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(12.dp))

        //create room button
        Button(
            onClick = {onCreateRoom(playerName.trim())},
            // without a name you can't create a room
            enabled = playerName.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Create room")
        }

        Spacer(modifier = Modifier.height(24.dp))

        //join an already created room with a code
        OutlinedTextField(
            value = roomCode,
            onValueChange = { roomCode = it.uppercase() },//automatically convert lowercase to uppercase
            label = { Text("Room code")},
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(12.dp))

        //button to join a room
        Button(
            onClick = {onJoinRoom(playerName.trim(), roomCode)},
            enabled = playerName.isNotBlank()
                    && roomCode.length == 5,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Join")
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