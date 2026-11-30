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
        URI.create("http://10.0.2.2:3000"),
        IO.Options().apply{
            //teh socket will not automatically reconnect after losing the connection
            reconnection = false

            // when we create a new connection, we don't reuse an old connection manager
            forceNew = true
        }
    )
    private val mainThread = Handler(Looper.getMainLooper())
    private var closed = false

    private fun updateUi(action: () -> Unit) {
        mainThread.post {
            if(!closed) action()
        }
    }

    private var connectionListener: ((Boolean, String?) -> Unit)? = null

    private fun connectionFailed(message: String) {
        //invoke() executes a function stored inside a variable
        // ?. prevents us from executing it if no listener has been registered yet
        updateUi{connectionListener?.invoke(false, message)}
    }

    //reusable request function
    private fun sendRequest(
        event: String,
        data: JSONObject,
        onReply: (JSONObject) -> Unit
    ){
        //Check that we are connected to the server
        if(!socket.connected()) {
            connectionFailed("Server is not connected")
            return
        }

        socket.emit(
            event,
            data,

            object : AckWithTimeout(5000) {

                override fun onTimeout() {

                    connectionFailed(
                        "No server response. Please reconnect."
                    )
                }

                override fun onSuccess(vararg args: Any?) {

                    val reply = args.firstOrNull() as? JSONObject

                    if (reply == null || reply.opt("ok") !is Boolean) {

                        connectionFailed(
                            "Invalid server response. Please reconnect."
                        )

                        return
                    }

                    updateUi {
                        onReply(reply)
                    }
                }
            }
        )
    }

    //helper function to create and join rooms
    private fun requestRoom(
        event: String,
        data: JSONObject,
        onResult: (String?, String?) -> Unit
    ){
        sendRequest(event, data) { reply ->
            if(reply.optBoolean("ok")) {
                val code = reply.optString("code")
                if(code.isBlank()) {
                    connectionFailed("Invalid room code received")
                } else {
                    onResult(code, null)
                }
            } else {
                onResult(null, reply.optString("error", "Room request failed"))
            }
        }
    }

    fun getPlayerId(): String? {
        return socket.id()
    }

    fun connect(
        onConnectionChanged: (Boolean, String?) -> Unit
    ){
        connectionListener = onConnectionChanged

        // this tells the application what to do when a connection is established successfully
        socket.on(Socket.EVENT_CONNECT) {
            Log.d("SocketManager", "Connected to server")
            updateUi{ onConnectionChanged(true, null)}
        }

        // if something goes wrong, the application records an error message
        socket.on(Socket.EVENT_CONNECT_ERROR) {
           args -> Log.e("SocketManager", "Connection error", args.firstOrNull() as? Throwable)
            connectionFailed("Could not connect to server")
        }

        socket.on(Socket.EVENT_DISCONNECT) { args ->
            Log.d("SocketManager", "Disconnected, reason: ${args.firstOrNull()}")
            connectionFailed("Connection to server lost")
        }

        socket.connect()
    }

    // removes events listeners and closes the connection
    fun disconnect() {
        //closed variable prevents callbacks belonging to an old connection
        // from updating the application after that connection has been discarded.
        if(closed) return

        closed = true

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
            updateUi{
                onRoomUpdated(code, hostId, players)
            }
        }
    }

    // the second input onRoomCreated is a callback,
    // which means a function that createRoom can call later,
    // when the server replies
    fun createRoom(
        playerName: String,
        onResult: (String?, String?) -> Unit
    ){

        //creates empty JSON object
        val data = JSONObject()
        //adds player's name to the JSON object
        data.put("name", playerName)

        requestRoom("create_room", data, onResult)
    }

    fun joinRoom(
        playerName: String,
        roomCode: String,

        //callback function = a function that we provide now so that it can be executed later,
        // in this case when the server replies.
        // The two strings represent the room code and a possible error message.
        onResult: (String?, String?) -> Unit
    ){

        //prepare the info to send
        val data = JSONObject()
        data.put("name", playerName)
        data.put("code", roomCode)

        requestRoom("join_room", data, onResult)
    }

    fun leaveRoom(onResult: (String?) -> Unit) {

        sendRequest(
            "leave_room",
            JSONObject()
        ) { reply ->
            if(reply.optBoolean("ok")){
                onResult(null)
            } else {
                onResult(reply.optString("error", "Could not leave room"))
            }
        }
    }

    // the host sends a request to the server to start the game
    fun startGame(onResult: (String?) -> Unit) {
        sendRequest(
            "start_game",
            JSONObject()
        ) { reply ->
            if(reply.optBoolean("ok")){
                onResult(null)
            } else {
                onResult(reply.optString("error", "Could not start game"))
            }
        }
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

            updateUi {
                onGameStarted(gameStart)
            }
        }
    }

}