// When you create or join a room, the server's reply contains a secret token
// If the connection drops mid-game, the server keeps your seat and cards for 60 s (markDisconnected), then removes you
// To come back, a new connection must send rejoin_room { code, token }. A new connection means a new socket id, and the server swaps the old id for the new one

package com.unonomercy.app

import android.content.SharedPreferences

data class RoomSession(val code: String, val token: String)

class SessionStore(private val prefs: SharedPreferences) {

    fun save(session: RoomSession) {
        prefs.edit()
            .putString("room_code", session.code)
            .putString("room_token", session.token )
            .apply()
    }

    fun load(): RoomSession? {
        val code = prefs.getString("room_code", null)
        val token = prefs.getString("room_token", null)
        return if(code.isNullOrBlank() || token.isNullOrBlank()) null else RoomSession(code, token)
    }

    fun clear() {
        prefs.edit().remove("room_code").remove("room_token").apply()
    }
}