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

io.on("connection", (socket: Socket) => {
  console.log("connected:", socket.id);

  // client -> server: { name: "Amina" }   ack -> { ok, code?, error? }
  socket.on("create_room", (data: { name: string }, ack?: Function) => {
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

    room.started = true;
    ack?.({ ok: true });

    // TODO (Agnese's deck code goes here): build deck, shuffle, deal 7 each.
    // Each player must receive ONLY their own hand.
    for (const p of room.players) {
      io.to(p.id).emit("game_started", {
        yourHand: [],        // placeholder until the deck exists
        topCard: null,
        currentTurnId: room.players[0].id,
      });
    }
  });

  socket.on("disconnect", () => {
    const room = rooms.get(socket.data.roomCode);
    if (!room) return;
    room.players = room.players.filter((p) => p.id !== socket.id);
    if (room.players.length === 0) {
      rooms.delete(room.code);
    } else {
      if (room.hostId === socket.id) room.hostId = room.players[0].id;
      broadcastRoom(room);
    }
  });
});

httpServer.listen(3000, () => console.log("Server running on port 3000"));
