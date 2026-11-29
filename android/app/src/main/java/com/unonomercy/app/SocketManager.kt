package com.unonomercy.app

import android.os.Looper
import android.util.Log
import io.socket.client.IO
import io.socket.client.Socket
import java.net.URI
import io.socket.client.AckWithTimeout
import org.json.JSONObject
import android.os.Handler

//LobbyPlayer keeps one player’s ID and name together
// to distinguish players with same name
data class LobbyPlayer(
    val id: String,
    val name: String
)

data class RoomState(
    val code: String,
    val hostId: String,
    val players: List <LobbyPlayer>
)

// just a draft, it will have to contain cards, turn, penalties, etc.
data class GameStartState(
    val code: String,
    val currentTurnId: String
)

class SocketManager {
    //prepare the object that will communicate with the server
    // keyword private means that other parts of the application cannot directly access this variable.
    //They will need to use the functions provided by SocketManager. (encapsulation)
    private val socket: Socket = IO.socket(
        URI.create("http://10.0.2.2:3000")
    )
    private val mainThread = Handler(Looper.getMainLooper())
    private var closed = false

    private fun updateUi(action: () -> Unit) {
        mainThread.post {
            if(!closed) action()
        }
    }

    fun getPlayerId(): String? {
        return socket.id()
    }

    fun connect(){

        // this tells the application what to do when a connection is established successfully
        socket.on(Socket.EVENT_CONNECT) {
            Log.d("SocketManager", "Connected to server")
        }

        // if something goes wrong, the application records an error message
        socket.on(Socket.EVENT_CONNECT_ERROR) {
           args -> Log.e("SocketManager", "Connection error: ${args.firstOrNull()}")
        }

        socket.on(Socket.EVENT_DISCONNECT) {
            Log.d("SocketManager", "Disconnected from server")
        }

        socket.connect()
    }

    // removes events listeners and closes the connection
    fun disconnect() {
        socket.off()
        socket.disconnect()
    }

    fun isConnected(): Boolean {
        return socket.connected()
    }

    fun listenForRoomUpdates(
        onRoomUpdated: (String, String, List <LobbyPlayer>) -> Unit
    ) {
        // tells the socket what to do each time "room_updated" event arrives.
        socket.on("room_updated") { args ->
            // pick out the room message and the players array
            val room = args.firstOrNull() as? JSONObject ?: return@on
            val playerArray = room.optJSONArray("players") ?: return@on

            val players = mutableListOf<LobbyPlayer>()

            // The for loop goes through that array one player at a time.
            // For each entry, it copies the ID and name into a LobbyPlayer.
            for(index in 0 until playerArray.length()) {
                val player = playerArray.getJSONObject(index)
                players.add(
                    LobbyPlayer(
                        id = player.getString("id"),
                        name = player.getString("name")
                    )
                )
            }

            val code = room.getString("code")
            val hostId = room.getString("hostId")

            //hands all three values to whoever registered the listener
            // this callback can run repeatedly as players join or leave the room
            onRoomUpdated(code, hostId, players)
        }
    }

    // the second input onRoomCreated is a callback,
    // which means a function that createRoom can call later,
    // when the server replies
    fun createRoom(playerName: String, onRoomCreated: (String) -> Unit ){
        //checks that a connection exists
        if(!socket.connected()) {
            Log.e("SocketManager", "Server is not connected")
            return  //stop the function if we are not connected
        }

        //creates empty JSON object
        val data = JSONObject()
        //adds player's name to the JSON object
        data.put("name", playerName)

        //send request to the server
        socket.emit(
            "create_room",
            data,
            // wait up to 5sec for ack
            object: AckWithTimeout(5000) {

                //executes if no ack arrives in time
                override fun onTimeout() {
                    Log.e("SocketManager", "No server response")
                }

                //executes if ack arrives
                //when SocketManager receives a successful reply, it extracts the real room code.
                override fun onSuccess(vararg args: Any?) {
                    // take teh first item the server sent and read it as a JSON object
                    // if it is null then it doesn't crash, it just returns
                    val reply = args.firstOrNull() as? JSONObject ?: return

                    // check if server said creation succeeded
                    if(reply.optBoolean("ok")) {
                        // reads the code string
                        val code = reply.optString("code")
                        Log.d("SocketManager", "Created room with code $code")
                        onRoomCreated(code)
                    }
                }
            }
        )
    }

    fun joinRoom(
        playerName: String,
        roomCode: String,

        //callback function = a function that we provide now so that it can be executed later,
        // in this case when the server replies.
        // The two strings represent the room code and a possible error message.
        onResult: (String?, String?) -> Unit
    ){
        //Check that we are connected to the server
        if(!socket.connected()) {
            onResult(null, "Server is not connected")
            return
        }

        //prepare the info to send
        val data = JSONObject()
        data.put("name", playerName)
        data.put("code", roomCode)

        //send request to the server
        socket.emit(
            "join_room",
            data,
            object : AckWithTimeout(5000){

                override fun onTimeout() {
                    onResult(null, "No server response")
                }

                override fun onSuccess(vararg args: Any?) {
                    val reply = args.firstOrNull() as? JSONObject

                    if(reply == null) {
                        onResult(null, "Invalid server response")
                        return
                    }

                    if(reply.optBoolean("ok")){
                        val code = reply.optString("code")
                        onResult(code, null)
                    } else {
                        val error = reply.optString(
                            "error",
                            "Could not join room"
                        )

                        onResult(null, error)
                    }
                }
            }
        )
    }

    fun leaveRoom(onResult: (String?) -> Unit) {

        if(!socket.connected()) {
            onResult("Server is not connected")
            return
        }

        socket.emit(
            "leave_room",
            JSONObject(),
            object: AckWithTimeout(5000){
                override fun onTimeout() {
                    onResult("No server response")
                }

                override fun onSuccess(vararg args: Any?) {
                    val reply = args.firstOrNull() as? JSONObject

                    if(reply?.optBoolean("ok") == true) {
                        onResult(null)
                    } else {
                        onResult("Could not leave room")
                    }
                }
            }
        )
    }

    // the host sends a request to the server to start the game
    fun startGame(onResult: (String?) -> Unit) {
        if(!socket.connected()) {
            onResult("Server is not connected")
            return
        }

        socket.emit(
            "start_game",
            JSONObject(),

            object: AckWithTimeout(5000) {
                override fun onTimeout() {
                    onResult("No server response")
                }

                override fun onSuccess(vararg args: Any?) {
                    val reply = args.firstOrNull() as? JSONObject
                    if(reply?.optBoolean("ok") == true) {
                        onResult(null)
                    } else {
                        onResult(
                            reply?.optString("error", "Could not start the game"))
                            ?: "Invalid server response"
                    }
                }
            }
        )
    }

    // every player listens for a message coming from the server that the game can start
    fun listenForGameStart(onGameStarted: (GameStartState) -> Unit){
        socket.on("game_started"){ args ->
            val data = args.firstOrNull() as? JSONObject ?: return@on
            val code = data.optString("code")
            val currentTurnId = data.optString("currentTurnId")

            if(code.isBlank() || currentTurnId.isBlank()) { return@on}

            val gameStart = GameStartState(
                code = code,
                currentTurnId = currentTurnId
            )

            onGameStarted(gameStart)
        }
    }

}