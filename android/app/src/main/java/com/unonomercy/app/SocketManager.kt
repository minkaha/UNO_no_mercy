package com.unonomercy.app

import android.os.Looper
import android.util.Log
import io.socket.client.IO
import io.socket.client.Socket
import java.net.URI
import io.socket.client.AckWithTimeout
import org.json.JSONObject
import android.os.Handler

const val DEFAULT_SERVER_URL = "http://10.0.2.2:3000" // emulator -> your PC

// How long we keep trying before giving up. Keep equal to RECONNECT_MS in server/src/index.ts.
const val RECONNECT_WINDOW_MS = 60_000L

// Turns what the user typed ("192.168.1.20", "192.168.1.20:3000", "http://...")
// into a full URL. Returns null if it can't be a valid address.
fun normalizeServerUrl(input: String): String? {
    var url = input.trim().trimEnd('/')
    if (url.isEmpty()) return null
    if (!url.startsWith("http://") && !url.startsWith("https://")) url = "http://$url"
    // plain http without a port: add the server's default port
    if (url.startsWith("http://") && !url.substringAfter("://").contains(":")) url += ":3000"
    return try {
        if (URI.create(url).host.isNullOrBlank()) null else url
    } catch (e: IllegalArgumentException) {
        null
    }
}

//LobbyPlayer keeps one player’s ID and name together
// to distinguish players with same name
data class LobbyPlayer(
    val id: String,
    val name: String,
    val ready: Boolean = false
)

data class RoomState(
    val code: String,
    val hostId: String,
    val players: List <LobbyPlayer>
)

sealed class ConnectionEvent {
    object Connected: ConnectionEvent() // connected -> no room to restore
    object Reconnecting: ConnectionEvent() // link dropped, library is retrying
    data class Rejoined(val code: String): ConnectionEvent() // server gave our seat back
    data class RejoinFailed(val message: String): ConnectionEvent() // seat is gone
    data class Failed(val message: String): ConnectionEvent() // we gave up
}

class SocketManager(
    serverUrl: String = DEFAULT_SERVER_URL,
    private val sessionStore: SessionStore
) {
    //prepare the object that will communicate with the server
    // keyword private means that other parts of the application cannot directly access this variable.
    //They will need to use the functions provided by SocketManager. (encapsulation)
    private val socket: Socket = IO.socket(
        URI.create(serverUrl),                 // was "http://10.0.2.2:3000"
        IO.Options().apply{
            reconnection = true // library retries by itself
            reconnectionDelay = 1000 // first retryafter 1s
            reconnectionDelayMax = 3000 // ...then about every 3s
            forceNew = true
            timeout = 5000                     // NEW: fail after 5 s instead of waiting ~20 s
        }
    )
    private val mainThread = Handler(Looper.getMainLooper())
    private var closed = false

    private fun updateUi(action: () -> Unit) {
        mainThread.post {
            if(!closed) action()
        }
    }

    private var connectionListener: ((ConnectionEvent) -> Unit)? = null

    // true after the first successful connection. Before that, failures are reported at once.
    @Volatile
    private var everConnected = false

    // runs if we can't get abck within RECONNECT_WINDOW_MS
    private val giveUp = Runnable {
        if(!closed && !socket.connected()) {
            connectionFailed("Could not reconnect to the server.")
        }
    }

    private fun notifyConnection(event: ConnectionEvent) {
        updateUi{ connectionListener?.invoke(event)}
    }

    private fun connectionFailed(message: String) {
        notifyConnection(ConnectionEvent.Failed(message))
    }

    //reusable request function
    private fun sendRequest(
        event: String,
        data: JSONObject,
        onReply: (JSONObject) -> Unit
    ){
        //Check that we are connected to the server
        if(!socket.connected()) {
            updateUi {
                onReply(
                    JSONObject()
                        .put("ok", false)
                        .put("error", "Connection lost. Reconnecting...")
                )
            }
            return
        }

        socket.emit(
            event,
            data,

            object : AckWithTimeout(5000) {

                private var finished = false // onTimeout() can be called twice

                override fun onTimeout() {
                    if(finished) return
                    finished = true

                    // called for every pending request when the link drops:
                    // the automatic reconnection handles it, so do nothing
                    if(!socket.connected()) return

                    connectionFailed(
                        "No server response. Please reconnect."
                    )
                }

                override fun onSuccess(vararg args: Any?) {
                    finished = true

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
                val token = reply.optString("token")
                if(code.isBlank()) {
                    connectionFailed("Invalid room code received")
                } else {
                    // the room and our secret token are the key to rejoin later
                    if(token.isNotBlank()) {
                        sessionStore.save(RoomSession(code, token))
                    }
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
        onEvent: (ConnectionEvent) -> Unit
    ){
        connectionListener = onEvent

        // this tells the application what to do when a connection is established successfully
        socket.on(Socket.EVENT_CONNECT) {
            Log.d("SocketManager", "Connected to server")
            everConnected = true
            mainThread.removeCallbacks { giveUp } // we are back, cancel the give-up timer

            val session = sessionStore.load()
            if(session == null) {
                notifyConnection(ConnectionEvent.Connected)
            } else {
                rejoin(session) // take your seat back
            }
        }

        // if something goes wrong, the application records an error message
        socket.on(Socket.EVENT_CONNECT_ERROR) {
           args -> Log.e("SocketManager", "Connection error", args.firstOrNull() as? Throwable)
            // never connected yet: fail fast.
            // connected before: the library keeps retrying and giveUp decides when to stop.

            if(!everConnected) {connectionFailed("Could not connect to server")}
        }

        socket.on(Socket.EVENT_DISCONNECT) { args ->
            val reason = args.firstOrNull()?.toString()
            Log.d("SocketManager", "Disconnected, reason: $reason}")
            when(reason) {
                // we called disconnect ourselves
                "io client disconnected" -> Unit

                // teh server kicked us out. Library won't retry in this case
                "io server disconnect" -> connectionFailed("The server closed the connection")

                // the link was lost, the library retries
                else -> {
                    notifyConnection(ConnectionEvent.Reconnecting)
                    mainThread.removeCallbacks(giveUp)
                    mainThread.postDelayed(giveUp, RECONNECT_WINDOW_MS)
                }
            }
        }
        socket.connect()
    }

    // asks the server to put teh player back in the room, with same seat and cards
    private fun rejoin(session: RoomSession) {
        val data = JSONObject()
        data.put("code", session.code)
        data.put("token", session.token)

        sendRequest("rejoin_room", data) { reply ->
            if(reply.optBoolean("ok")) {
                notifyConnection(ConnectionEvent.Rejoined(reply.optString("code", session.code)))
            } else {
                sessionStore.clear() // the seat is gone so the saved session is useless
                notifyConnection(ConnectionEvent.RejoinFailed(reply.optString("error", "Could not rejoin the room")))
            }
        }
    }

    // removes events listeners and closes the connection
    fun disconnect() {
        //closed variable prevents callbacks belonging to an old connection
        // from updating the application after that connection has been discarded.
        if(closed) return

        closed = true

        mainThread.removeCallbacks(giveUp)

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
                        name = player.getString("name"),
                        ready = player.optBoolean("ready", false)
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
                sessionStore.clear() // leaving on purpose means that there's no seat to come back to
                onResult(null)
            } else {
                onResult(reply.optString("error", "Could not leave room"))
            }
        }
    }

    // a guest says "I'm ready" (true) or changes their mind (false)
    fun setReady(
        ready: Boolean,
        onResult: (String?) -> Unit
    ) {
        requestGameAction(
            "set_ready",
            JSONObject().put("ready", ready),
            onResult
        )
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

    // convert JSON obj received from the server into kotlin GameCard
    private fun readCard(data: JSONObject): GameCard {
        return GameCard(
            id = data.getString("id"),
            color = data.getString("color"),
            value = data.getString("value")
        )
    }

    // convert the complete JSON message into a GameStartState
    private fun readGameState(data: JSONObject): GameStartState {
        val handArray = data.getJSONArray("yourHand")
        val hand = mutableListOf<GameCard>()

        //read every card in the player's private hand
        for(index in 0 until handArray.length()){
            val card = handArray.getJSONObject(index)
            hand.add(readCard(card))
        }


        val playerArray = data.getJSONArray("players")
        val players = mutableListOf<GamePlayer>()

        // read public info about each player
        for(index in 0 until playerArray.length()) {
            val player = playerArray.getJSONObject(index)

            players.add(
                GamePlayer(
                    id = player.getString("id"),
                    name = player.getString("name"),
                    cardCount = player.getInt("cardCount"),
                    eliminated = player.optBoolean("eliminated", false),
                    connected = player.optBoolean("connected", true),
                    calledUno = player.optBoolean("calledUno", false)
                )
            )
        }

        // Read ids of cards that can be legally played
        val playableArray = data.optJSONArray("playableCardIds")
        val playableCardIds = mutableListOf<String>()

        if(playableArray != null) {
            for(index in 0 until playableArray.length()) {
                playableCardIds.add(playableArray.getString(index))
            }
        }

        // read wild color roulette info if one is active
        val rouletteData = data.optJSONObject("roulette")
        val roulette = rouletteData?.let{ rouletteJson ->
            val revealedArray = rouletteJson.optJSONArray("revealed")
            val revealedCards = mutableListOf<GameCard>()

            if(revealedArray != null) {
                for(index in 0 until revealedArray.length()) {
                    revealedCards.add(
                        readCard(revealedArray.getJSONObject(index))
                    )
                }
            }

            RouletteState(
                playerId = rouletteJson.getString("playerId"),
                victimId = rouletteJson.getString("victimId"),
                phase = rouletteJson.getString("phase"),
                color = if(rouletteJson.isNull("color")) {
                    null
                } else {
                    rouletteJson.getString("color")
                },
                revealed = revealedCards
            )
        }

        // read the complete game state

        return GameStartState(
            code = data.getString("code"),
            currentTurnId = data.getString("currentTurnId"),
            yourHand = hand,
            topCard = readCard(data.getJSONObject("topCard")),
            players = players,
            drawPileCount = data.getInt("drawPileCount"),
            winnerId = if(data.isNull("winnerId")) {
                null
            } else {
                data.getString("winnerId")
            },

            currentColor = data.optString("currentColor", "wild"),
            turnEndsAt = data.optLong("turnEndsAt", 0),
            direction = data.optInt("direction", 1),

            playableCardIds = playableCardIds,
            pendingDraw = data.optInt("pendingDraw", 0),

            pendingType = if(data.isNull("pendingType")) {
                null
            } else {
                data.optString("pendingType")
            },

            hasDrawn = data.optBoolean("hasDrawn", false),
            roulette = roulette
        )
    }

    // reusable listener for game-state messages
    private fun listenForGameState(
        event: String,
        onGameStateReceived: (GameStartState) -> Unit
    ){
        socket.on(event) { args ->
            val data = args.firstOrNull() as? JSONObject ?: return@on

            try {
                val gameState = readGameState(data)

                updateUi{ onGameStateReceived(gameState)}
            } catch (e: org.json.JSONException){
                Log.e("SocketManager", "Invalid game state", e)
                connectionFailed("Invalid game information received.")
            }
        }
    }

    // Listen for the beginning of the match .
    fun listenForGameStart(onGameStarted: (GameStartState) -> Unit) {
        listenForGameState("game_started", onGameStarted)
    }

    fun listenForGameUpdates(
        onGameUpdated: (GameStartState) -> Unit
    ) {
        listenForGameState(
            "game_updated",
            onGameUpdated
        )
    }

    // reusable function for Gameplay requests
    private fun requestGameAction(
        event: String,
        data: JSONObject,
        onResult: (String?) -> Unit
    ){
        sendRequest(event, data) { reply ->
            if(reply.optBoolean("ok")) {
                onResult(null)
            } else {
                onResult(
                    reply.optString(
                        "error",
                        "Game action failed"
                    )
                )
            }
        }
    }

    // request to play a specific card
    fun playCard(
        cardId: String,
        onResult: (String?) -> Unit,
        chosenColor: String? = null,
        targetId: String? = null
    ) {
        val data = JSONObject()

        //every card needs its id
        data.put("cardId", cardId)

        // add the chosen color when required
        if(chosenColor != null) {
            data.put("chosenColor", chosenColor)
        }

        // add the target player when swapping hands
        if(targetId != null) {
            data.put("targetId", targetId)
        }

        requestGameAction(
            "play_card",
            data,
            onResult
        )
    }

    fun chooseRouletteColor(
        color: String,
        onResult: (String?) -> Unit
    ) {
        val data = JSONObject()
        data.put("color", color)

        requestGameAction(
            "choose_roulette_color",
            data,
            onResult
        )
    }

    // host only, after the game is over: everybody goes back to the lobby of the same room
    fun playAgain(
        onResult: (String?) -> Unit
    ) {
        requestGameAction(
            "play_again",
            JSONObject(),
            onResult
        )
    }

    // the server sends "back_to_lobby" to everybody in the room when the host presses "play again"
    fun listenForBackToLobby(
        onBackToLobby: (String) -> Unit
    ) {
        socket.on("back_to_lobby") { args ->
            val data = args.firstOrNull() as? JSONObject ?: return@on
            val code = data.optString("code")

            updateUi{onBackToLobby(code)}
        }
    }

    // Request to draw a card
    fun drawCard(
        onResult: (String?) -> Unit
    ) {
        requestGameAction(
            "draw_card",
            JSONObject(),
            onResult
        )
    }

    // say uno
    fun callUno(
        onResult: (String?) -> Unit
    ) {
        requestGameAction("call_uno", JSONObject(), onResult)
    }

    //uno called and uno penalty
    fun listenForUnoEvents(onUnoEvent: (UnoEvent) -> Unit) {
        socket.on("uno_called") { args ->
            val data = args.firstOrNull() as? JSONObject ?: return@on
            val event = UnoEvent(
                playerId = data.optString("playerId"),
                name = data.optString("name")
            )
            updateUi { onUnoEvent(event) }
        }

        socket.on("uno_penalty") { args ->
            val data = args.firstOrNull() as? JSONObject ?: return@on
            val event = UnoEvent(
                playerId = data.optString("playerId"),
                name = data.optString("name"),
                penaltyCards = data.optInt("cards", 2)
            )
            updateUi { onUnoEvent(event) }
        }
    }
}