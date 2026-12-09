import { createServer } from "http";
import { Server, Socket } from "socket.io";
import { Card, Color, Player, dealGame } from "./deck";

type Room = {
  code: string;
  hostId: string;
  players: Player[];
  started: boolean;
  drawPile: Card[];      // cards still to be drawn
  discardPile: Card[];   // cards already played; the LAST one is the top card
  currentTurnId: string; // socket id of whoever plays now
  winnerId: string | null;     // socket id of the winner, if any
  direction: 1 | -1;           // 1 = clockwise, -1 = after a reverse
  currentColor: Color;         // active color (a wild's own color is "wild")
  turnTimer: NodeJS.Timeout | null; // used in the next step
  turnEndsAt: number;     // timestamp in ms, 0 = no timer
};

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
    // only id and name: NEVER send the hands to everyone!
    players: room.players.map((p) => ({ id: p.id, name: p.name })),
  });
}

// send a complete game state to a player (only their own hand, not others')
function sendGameState(
  room: Room,
  event: "game_started" | "game_updated"
) {

  const topCard = room.discardPile[room.discardPile.length - 1];
  if(!topCard) return;

  //info visible to everyone
  const publicPlayers = room.players.map((p) => ({
    id: p.id,
    name: p.name,
    cardCount: p.hand.length,
  }));

  // each player receives their own private hand
  for(const p of room.players){
    io.to(p.id).emit(event, {
      code: room.code,
      yourHand: p.hand,
      topCard,
      currentTurnId: room.currentTurnId,
      players: publicPlayers,
      drawPileCount: room.drawPile.length,
      winnerId: room.winnerId,
      direction: room.direction,
      currentColor: room.currentColor,
      turnEndsAt: room.turnEndsAt,
    });
  }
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

  const hadTurn = room.started && room.currentTurnId === socket.id
  if (hadTurn) 
    advanceTurn(room);

  //remove player from the list --> filter out the player 
  // whose ID is different from the ID of the player who is leaving.
  room.players = room.players.filter(
    (p) => p.id !== socket.id
  );

  //delete the room if empty
  if(room.players.length === 0) {
    rooms.delete(roomCode);
    clearTurnTimer(room);
  } else {
    //if the host left, assign a new host
    if(room.hostId === socket.id) {
      room.hostId = room.players[0].id;
    }

    //send updated lobby to remaining players
    broadcastRoom(room);

    if(room.started){
      if(room.players.length > 1){
        if(hadTurn) startTurnTimer(room); // only restart if the turn changed
        sendGameState(room, "game_updated");
      }
      else if(room.players.length === 1) {
        clearTurnTimer(room);
        room.winnerId = room.players[0].id;
        sendGameState(room, "game_updated");
      }
    }
  }
}

export function advanceTurn(room: Room, steps = 1) {
  const n = room.players.length;
  const i = room.players.findIndex((p) => p.id === room.currentTurnId);
  room.currentTurnId = room.players[(((i + room.direction * steps) % n) + n) % n].id;
}

const TURN_MS = 30000; // PUT 120000 ONCE TESTS PASS --- FOR NOW KEEP FOR TEST PERFORMANCE REASONS

function clearTurnTimer(room: Room){
  if(room.turnTimer) clearTimeout(room.turnTimer);
  room.turnTimer = null;
  room.turnEndsAt = 0;
}

function startTurnTimer(room: Room){
  clearTurnTimer(room); // always cancel the old timer first

  room.turnEndsAt = Date.now() + TURN_MS;
  room.turnTimer = setTimeout(() => {
    const player = room.players.find((p) => p.id === room.currentTurnId);
    const card = room.drawPile.pop();
    if(player && card) player.hand.push(card);

    endTurn(room);
  }, TURN_MS);
}

// !!!
// after a valid play or draw, call endTurn(room); don't call advanceTurn.

export function endTurn(room: Room, steps = 1){
  advanceTurn(room, steps);
  startTurnTimer(room); // clears old timer
  sendGameState(room, "game_updated");
}

io.on("connection", (socket: Socket) => {
  console.log("connected:", socket.id);

  // client -> server: { name: "Amina" }   ack -> { ok, code?, error? }
  socket.on("create_room", (data: { name: string }, ack?: Function) => {
    
    //prevent a player from creating a room if they are already in one
    if(socket.data.roomCode) {
      return ack?.({
        ok:false,
        error: "You are already in a room. Leave it before creating a new one."
      });
    }
    
    const code = makeCode();
    const room: Room = {
      code,
      hostId: socket.id,
      players: [{ id: socket.id, name: data?.name || "Player", hand: [] }],
      started: false,
      drawPile: [],
      discardPile: [],
      currentTurnId: "",
      winnerId: null,
      direction: 1,
      currentColor: "wild",
      turnTimer: null,
      turnEndsAt: 0,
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
      return ack?.({
        ok:false,
        error: "You are already in a room. Leave it before joining another one."
      });
    }
    
    const room = rooms.get((data?.code || "").toUpperCase());
    if (!room) return ack?.({ ok: false, error: "Room not found" });
    if (room.started) return ack?.({ ok: false, error: "Game already started" });
    if (room.players.length >= MAX_PLAYERS) return ack?.({ ok: false, error: "Room is full" });

    room.players.push({ id: socket.id, name: data.name || "Player", hand: [] });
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

    // build the deck, shuffle it, deal 7 cards each and flip the first card
    const { drawPile, discardPile } = dealGame(room.players);
    room.drawPile = drawPile;
    room.discardPile = discardPile;
    room.currentTurnId = room.players[0].id;

    room.direction = 1;
    room.currentColor = discardPile[0].color;

    startTurnTimer(room);

    // each player receives ONLY their own hand
    sendGameState(room, "game_started");
  });

  socket.on("play_card", (data: {cardId: string}, ack?: Function) => {
    const room = rooms.get(socket.data.roomCode);

    if(!room || !room.started){ // stops if there's no room or game hasn't begun
      return ack?.({ok: false, error: "No game running"});
    }

    if(room.currentTurnId !== socket.id){ // compares "whose turn it is" with "who sent this message"
      return ack?.({ok: false, error: "Not your turn"});
    }

    // checks it doesn't use a card in someone else's hand or the draw pile
    const player = room.players.find((p) => p.id === socket.id); 
    if(!player){
      return ack?.({ ok: false, error: "Player not found"});
    }

    const card = player.hand.find((c) => c.id === data?.cardId);
    if(!card){
      return ack?.({ ok: false, error: "You don't have that card"});
    }

    ack?.({ ok: true }); // TEMPORARY: we don't move the card yet

  });

  socket.on("leave_room", (data: unknown, ack?: Function) => {
    removePlayerFromRoom(socket);
    ack?.({ ok: true });
  });

  socket.on("disconnect", (reason) => {
    console.log("disconnected:", socket.id, "reason:", reason);
    removePlayerFromRoom(socket);
  });

});

export { httpServer, io, rooms };

// start listening only when run directly, not when imported by tests
if (require.main === module) {
  httpServer.listen(3000, () => console.log("Server running on port 3000"));
}

