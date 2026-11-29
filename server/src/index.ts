import { createServer } from "http";
import { Server, Socket } from "socket.io";

type Player = { id: string; name: string };
type Room = { code: string; hostId: string; players: Player[]; started: boolean };

const MAX_PLAYERS = 6;
const MIN_PLAYERS = 2;
const rooms = new Map<string, Room>();

function makeCode(): string {
  const letters = "ABCDEFGHJKLMNPQRSTUVWXYZ"; // no I/O to avoid confusion
  let code = "";
  do {
    code = Array.from({ length: 5 }, () =>
      letters[Math.floor(Math.random() * letters.length)]
    ).join("");
  } while (rooms.has(code));
  return code;
}

const httpServer = createServer();
const io = new Server(httpServer, { cors: { origin: "*" } });

// Send the same lobby info to everyone in the room
function broadcastRoom(room: Room) {
  io.to(room.code).emit("room_updated", {
    code: room.code,
    hostId: room.hostId,
    players: room.players,
  });
}

// when a player leaves a room, he has to be disconnected from the server
function removePlayerFromRoom(socket: Socket) {
  const roomCode = socket.data.roomCode;

  //the player is no longer associated with a room
  delete socket.data.roomCode;

  if(!roomCode) return;

  const room = rooms.get(roomCode);

  //remove the socket from the socket.ID room
  socket.leave(roomCode);

  if(!room) return;

  //remove player from the list --> filter out the player 
  // whose ID is different from the ID of the player who is leaving.
  room.players = room.players.filter(
    (p) => p.id !== socket.id
  );

  //delete the room if empty
  if(room.players.length === 0) {
    rooms.delete(roomCode);
  } else {
    //if the host left, assign a new host
    if(room.hostId === socket.id) {
      room.hostId = room.players[0].id;
    }

    //send updated lobby to remaining players
    broadcastRoom(room);
  }
}

io.on("connection", (socket: Socket) => {
  console.log("connected:", socket.id);

  // client -> server: { name: "Amina" }   ack -> { ok, code?, error? }
  socket.on("create_room", (data: { name: string }, ack?: Function) => {
    
    //prevent a player from creating a room if they are already in one
    if(socket.data.roomCode) {
      return ack?.apply({
        ok:false,
        error: "You are already in a room. Leave it before creating a new one."
      });
    }
    
    const code = makeCode();
    const room: Room = {
      code,
      hostId: socket.id,
      players: [{ id: socket.id, name: data?.name || "Player" }],
      started: false,
    };
    rooms.set(code, room);
    socket.join(code);
    socket.data.roomCode = code;
    ack?.({ ok: true, code });
    broadcastRoom(room);
  });

  // client -> server: { code: "ABCDE", name: "Elisa" }
  socket.on("join_room", (data: { code: string; name: string }, ack?: Function) => {

    //prevent a player from creating a room if they are already in one
    if(socket.data.roomCode) {
      return ack?.apply({
        ok:false,
        error: "You are already in a room. Leave it before creating a new one."
      });
    }
    
    const room = rooms.get((data?.code || "").toUpperCase());
    if (!room) return ack?.({ ok: false, error: "Room not found" });
    if (room.started) return ack?.({ ok: false, error: "Game already started" });
    if (room.players.length >= MAX_PLAYERS) return ack?.({ ok: false, error: "Room is full" });

    room.players.push({ id: socket.id, name: data.name || "Player" });
    socket.join(room.code);
    socket.data.roomCode = room.code;
    ack?.({ ok: true, code: room.code });
    broadcastRoom(room);
  });

  // client -> server: (no data). Only the host can start.
  socket.on("start_game", (_data: unknown, ack?: Function) => {
    const room = rooms.get(socket.data.roomCode);
    if (!room) return ack?.({ ok: false, error: "Not in a room" });
    if (room.hostId !== socket.id) return ack?.({ ok: false, error: "Only the host can start" });
    if (room.players.length < MIN_PLAYERS) return ack?.({ ok: false, error: "Need at least 2 players" });

    // prevent the game from starting twice 
    if(room.started) return ack?.({ ok: false, error: "Game already started" });

    room.started = true;
    ack?.({ ok: true });

    // TODO (Agnese's deck code goes here): build deck, shuffle, deal 7 each.
    // Each player must receive ONLY their own hand.
    for (const p of room.players) {
      io.to(p.id).emit("game_started", {
        code: room.code,
        yourHand: [],        // placeholder until the deck exists
        topCard: null,
        currentTurnId: room.players[0].id,
      });
    }
  });

  socket.on("leave_room", (data: unknown, ack?: Function) => {
    removePlayerFromRoom(socket);
    ack?.({ ok: true });
  });

  socket.on("disconnect", () => {
    removePlayerFromRoom(socket);
  });

});

httpServer.listen(3000, () => console.log("Server running on port 3000"));
