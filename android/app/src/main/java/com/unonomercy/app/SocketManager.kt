package com.unonomercy.app

import android.util.Log
import io.socket.client.IO
import io.socket.client.Socket
import java.net.URI
import io.socket.client.AckWithTimeout
import org.json.JSONObject
class SocketManager {
    //prepare the object that will communicate with the server
    // keyword private means that other parts of the application cannot directly access this variable.
    //They will need to use the functions provided by SocketManager. (encapsulation)
    private val socket: Socket = IO.socket(
        URI.create("http://10.0.2.2:3000")
    )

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

    fun createRoom(playerName: String){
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
                override fun onSuccess(vararg args: Any?) {
                    val response = args.firstOrNull()

                    Log.d("SocketManager", "Server response: $response")
                }
            }
        )
    }
}