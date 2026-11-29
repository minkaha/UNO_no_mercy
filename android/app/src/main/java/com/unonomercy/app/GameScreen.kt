package com.unonomercy.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.tooling.preview.Preview
import com.unonomercy.app.ui.theme.UNO_no_mercyTheme

@Composable
fun GameScreen (
    modifier: Modifier = Modifier,
    roomCode: String,
    currentTurnName: String,
    isMyTurn: Boolean,
    leaving: Boolean = false,
    error: String? = null,
    onBack: () -> Unit
) {
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Game started!",
            style = MaterialTheme.typography.headlineLarge
        )

        Spacer(modifier = Modifier.height(16.dp))

        Text("Room code: $roomCode")

        Spacer(modifier = Modifier.height(24.dp))

        if(isMyTurn) {
            Text(
                text = "It's your turn!",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.primary
            )
        } else {
            Text(
                text = "Current turn: $currentTurnName",
                style = MaterialTheme.typography.headlineSmall
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        // add here game mechanics

        OutlinedButton(
            onClick = onBack,
            enabled = !leaving,
            modifier = Modifier.fillMaxWidth()
        ){
            Text( if(leaving) "Leaving room..." else "Leave game")
        }

        if (error != null) {
            Text(
                text = error,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
fun GameScreenPlay() {
    UNO_no_mercyTheme{
        GameScreen(
            roomCode = "ABCDK",
            currentTurnName = "Elisa",
            isMyTurn = true,
            onBack = {}
        )
    }
}