import { createServer } from "http";
import { Server, Socket } from "socket.io";
import { Card, Color, dealGame, Player } from "./deck";
import {
  Room, activePlayers, advanceTurn, checkMercy, drawOne, giveCards, MERCY_LIMIT,
} from "./room";
import { PLAYABLE_COLORS, PlayOptions, canPlayCard, playableCards, validatePlay } from "./rules";
import { applyCardEffect } from "./effects";
import { randomUUID } from "crypto";

// the tests import advanceTurn from here
export { advanceTurn };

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
    eliminated: !!p.eliminated,
    connected: !p.disconnected,
  }));

  // roulette info is PUBLIC: while the victim draws, everybody sees the revealed cards
  const publicRoulette = room.roulette
    ? {
        playerId: room.roulette.playerId,
        victimId: room.roulette.victimId,
        phase: room.roulette.phase,
        color: room.roulette.color,
        revealed: room.roulette.revealed,
      }
    : null;

  // each player receives their own private hand
  for(const p of room.players){
    // which cards can this player play right now? (only meaningful on their turn)
    const canAct = p.id === room.currentTurnId && !room.winnerId && !room.roulette && !p.eliminated;
    io.to(p.id).emit(event, {
      code: room.code,
      yourHand: p.hand,
      playableCardIds: canAct ? playableCards(p.hand, room).map((c) => c.id) : [],
      topCard,
      currentTurnId: room.currentTurnId,
      players: publicPlayers,
      drawPileCount: room.drawPile.length,
      winnerId: room.winnerId,
      direction: room.direction,
      currentColor: room.currentColor,
      turnEndsAt: room.turnEndsAt,
      pendingDraw: room.pendingDraw,
      pendingType: room.pendingType,
      hasDrawn: room.hasDrawn,
      roulette: publicRoulette,
    });
  }
}

// The host left (or lost connection): a random player takes over.
// Players who are connected are preferred. With allowDisconnected = false
// nothing changes when nobody else is connected.
function pickNewHost(room: Room, oldHostId: string, allowDisconnected: boolean) {
  let pool = room.players.filter((p) => p.id !== oldHostId && !p.disconnected);
  if (pool.length === 0 && allowDisconnected) {
    pool = room.players.filter((p) => p.id !== oldHostId);
  }
  if (pool.length === 0) return;
  room.hostId = pool[0].id;
}

// when a player leaves a room, he has to be disconnected from the server
function removePlayerFromRoom(socket: Socket) {
  const roomCode = socket.data.roomCode;

  //the player is no longer associated with a room
  delete socket.data.roomCode;

  if(!roomCode) return;

  //remove the socket from the socket.ID room
  socket.leave(roomCode);

  removePlayerById(roomCode, socket.id);
}

// Removes a player from a room and fixes the game state.
// It only needs the room code and the player's id, so it also works
// when the player's socket is already gone.
function removePlayerById(roomCode: string, playerId: string) {
  const room = rooms.get(roomCode);
  if(!room) return;

  const hadTurn = room.started && room.currentTurnId === playerId
  const leaver = room.players.find((p) => p.id === playerId);

  // the player is being removed: their "grace period" timer must not fire later
  if(leaver?.dcTimer) clearTimeout(leaver.dcTimer);

  // a roulette cannot continue without its victim: put the revealed cards aside
  if (room.roulette && room.roulette.victimId === playerId) {
    room.setAside.push(...room.roulette.revealed);
    room.roulette = null;
    clearRouletteTimer(room);
  }

  if (hadTurn) {
    // the penalty belonged to the player who leaves: it does not pass to the next one
    room.pendingDraw = 0;
    room.pendingType = null;
    room.hasDrawn = false;
    advanceTurn(room);
  }

  // the cards of who leaves come back into the game when the draw pile is empty
  if (leaver && room.started) room.setAside.push(...leaver.hand);

  //remove player from the list --> filter out the player
  // whose ID is different from the ID of the player who is leaving.
  room.players = room.players.filter(
    (p) => p.id !== playerId
  );

  //delete the room if empty
  if(room.players.length === 0) {
    rooms.delete(roomCode);
    clearTurnTimer(room);
    clearRouletteTimer(room);
  } else {
    //if the host left, assign a new host
    if(room.hostId === playerId) {
      pickNewHost(room, playerId, true);
    }

    //send updated lobby to remaining players
    broadcastRoom(room);

    if(room.started && !room.winnerId){
      const stillIn = activePlayers(room);
      if(stillIn.length > 1){
        if(hadTurn) startTurnTimer(room); // only restart if the turn changed
        sendGameState(room, "game_updated");
      }
      else if(stillIn.length === 1) {
        clearTurnTimer(room);
        clearRouletteTimer(room);
        room.winnerId = stillIn[0].id;
        sendGameState(room, "game_updated");
      } else {
        //only eliminated players remain: stop timers
        clearTurnTimer(room);
        clearRouletteTimer(room);
        sendGameState(room, "game_updated");
      }
    }
  }
}

// both delays can be shortened from the environment (the tests use small values)
const TURN_MS = Number(process.env.TURN_MS) || 30000; // PUT 120000 ONCE TESTS PASS
const ROULETTE_MS = Number(process.env.ROULETTE_MS) || 1000; // pause between two revealed roulette cards
const RECONNECT_MS = Number(process.env.RECONNECT_MS) || 60000; // hog long a player who lost connection can come back

function clearTurnTimer(room: Room){
  if(room.turnTimer) clearTimeout(room.turnTimer);
  room.turnTimer = null;
  room.turnEndsAt = 0;
}

function clearRouletteTimer(room: Room){
  if(room.rouletteTimer) clearTimeout(room.rouletteTimer);
  room.rouletteTimer = null;
}

function startTurnTimer(room: Room){
  clearTurnTimer(room); // always cancel the old timer first

  room.turnEndsAt = Date.now() + TURN_MS;
  room.turnTimer = setTimeout(() => handleTimeout(room), TURN_MS);
}

// !!!
// after a valid play or draw, call endTurn(room); don't call advanceTurn.

export function endTurn(room: Room, steps = 1){
  advanceTurn(room, steps);
  room.hasDrawn = false;      // the new player has not drawn yet
  startTurnTimer(room); // clears old timer
  sendGameState(room, "game_updated");
}

// Called after every play/draw/roulette: applies the Mercy rule, looks for a winner,
// and if the game goes on passes the turn.
function finishAction(room: Room, steps: number){
  checkMercy(room);

  // winner = last player standing
  const stillIn = activePlayers(room);
  if (stillIn.length === 1) room.winnerId = stillIn[0].id;

  if (room.winnerId) {
    clearTurnTimer(room);
    clearRouletteTimer(room);
    sendGameState(room, "game_updated");
    return;
  }
  endTurn(room, steps);
}

// The current player runs out of time
function handleTimeout(room: Room){
  const player = room.players.find((p) => p.id === room.currentTurnId);
  if(!player || room.winnerId) return;

  // the victim of a roulette did not choose: the server chooses randomly for them
  if (room.roulette?.phase === "choosing") {
    const color = PLAYABLE_COLORS[Math.floor(Math.random() * PLAYABLE_COLORS.length)];
    return beginRouletteReveal(room, color);
  }

  if (room.pendingDraw > 0) {
    // they take the whole penalty
    giveCards(room, player, room.pendingDraw);
    room.pendingDraw = 0;
    room.pendingType = null;
  } else if (!room.hasDrawn) {
    giveCards(room, player, 1);   // no action in time: draw 1 card
  }
  finishAction(room, 1);
}

// ---------- WILD COLOR ROULETTE ----------
// 1) the next player is the victim and chooses a color        (phase "choosing")
// 2) the server reveals cards one at a time until that color   (phase "revealing")
//    appears; everybody sees them in the game state (roulette.revealed)
// 3) the victim keeps all the cards, the cards get hidden again and they lose the turn

function startRoulette(room: Room, player: { id: string }){
  advanceTurn(room, 1);                       // the next player becomes the victim
  room.roulette = {
    playerId: player.id,
    victimId: room.currentTurnId,
    phase: "choosing",
    color: null,
    revealed: [],
  };
  startTurnTimer(room);                       // the victim has TURN_MS to choose
  sendGameState(room, "game_updated");
}

function beginRouletteReveal(room: Room, color: Color){
  const r = room.roulette;
  if(!r) return;
  clearTurnTimer(room);                       // no timeout during the reveal
  r.phase = "revealing";
  r.color = color;
  room.currentColor = color;
  sendGameState(room, "game_updated");
  room.rouletteTimer = setTimeout(() => stepRoulette(room), ROULETTE_MS);
}

function stepRoulette(room: Room){
  const r = room.roulette;
  if(!r || room.winnerId) return;

  const card = drawOne(room);
  if(card) r.revealed.push(card);
  sendGameState(room, "game_updated");        // everybody sees the new card

  // Mercy: once the victim's hand plus the revealed cards reaches the limit, they are out anyway
  const victim = room.players.find((p) => p.id === r.victimId);
  const reachedMercy = !!victim && victim.hand.length + r.revealed.length >= MERCY_LIMIT;

  // stop when the color appears (wilds never match), the cards are over or the limit is reached
  const done = !card || card.color === r.color || reachedMercy;
  room.rouletteTimer = setTimeout(
    () => (done ? finishRoulette(room) : stepRoulette(room)),
    ROULETTE_MS
  );
}

function finishRoulette(room: Room){
  const r = room.roulette;
  if(!r) return;
  const victim = room.players.find((p) => p.id === r.victimId);
  if(victim) victim.hand.push(...r.revealed);  // now the cards are hidden in their hand
  room.roulette = null;
  clearRouletteTimer(room);
  finishAction(room, 1);                       // the victim loses the turn
}

// The connection was lost during a game: keep the seat and the cards for RECONNECT_MS.
// If the player does not come back in time, they are removed like a normal leave.
function markDisconnected(room: Room, player: Player) {
  player.disconnected = true;
  if(player.dcTimer) clearTimeout(player.dcTimer);
  const oldId = player.id;
  player.dcTimer = setTimeout(() => removePlayerById(room.code, oldId), RECONNECT_MS);

  if(room.hostId === oldId) pickNewHost(room, oldId, false);

  sendGameState(room, "game_updated"); // the others see connected: false
  broadcastRoom(room);
}

// Player keeps their seat but gets the id of the new socket
// Eery place that stores the old id must be updated.
function swapPlayerId(room: Room, player: Player, newId: string){
  const oldId = player.id;
  player.id = newId;
  if(room.hostId === oldId) room.hostId = newId;
  if(room.currentTurnId === oldId) room.currentTurnId = newId;
  if(room.winnerId === oldId) room.winnerId = newId;
  if(room.roulette){
    if(room.roulette.playerId === oldId) room.roulette.playerId = newId;
    if(room.roulette.victimId === oldId) room.roulette.victimId = newId;
  }
}

io.on("connection", (socket: Socket) => {
  console.log("connected:", socket.id);

  // client -> server: { name: "Lola" }   ack -> { ok, code?, error? }
  socket.on("create_room", (data: { name: string }, ack?: Function) => {
    
    //prevent a player from creating a room if they are already in one
    if(socket.data.roomCode) {
      return ack?.({
        ok:false,
        error: "You are already in a room. Leave it before creating a new one."
      });
    }
    
    const code = makeCode();
    const token = randomUUID();
    const room: Room = {
      code,
      hostId: socket.id,
      players: [{ id: socket.id, name: data?.name || "Player", hand: [], token }], 
      started: false,
      drawPile: [],
      discardPile: [],
      currentTurnId: "",
      winnerId: null,
      direction: 1,
      currentColor: "wild",
      turnTimer: null,
      turnEndsAt: 0,
      pendingDraw: 0,
      pendingType: null,
      hasDrawn: false,
      setAside: [],
      roulette: null,
      rouletteTimer: null,
    };
    rooms.set(code, room);
    socket.join(code);
    socket.data.roomCode = code;
    ack?.({ ok: true, code, token });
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

    const token = randomUUID();
    room.players.push({ id: socket.id, name: data.name || "Player", hand: [], token });    
    socket.join(room.code);
    socket.data.roomCode = room.code;
    ack?.({ ok: true, code: room.code, token });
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
    room.pendingDraw = 0;
    room.pendingType = null;
    room.hasDrawn = false;
    room.setAside = [];
    room.roulette = null;

    startTurnTimer(room);

    // each player receives ONLY their own hand
    sendGameState(room, "game_started");
  });

  // client -> server: (no data). Only the host, and only after the game is over.
  // Everybody goes back to the lobby of the SAME room (same code, same players).
  // Then the host can press start_game again for a new game.
  // ack -> { ok, error? }
  socket.on("play_again", (_data: unknown, ack?: Function) => {
    const room = rooms.get(socket.data.roomCode);
    if (!room) return ack?.({ ok: false, error: "Not in a room" });
    if (room.hostId !== socket.id) return ack?.({ ok: false, error: "Only the host can start a new game" });
    if (!room.started || !room.winnerId) return ack?.({ ok: false, error: "The game is not over yet" });

    clearTurnTimer(room);
    clearRouletteTimer(room);

    // reset everything that belongs to the finished game (start_game rebuilds the rest)
    room.started = false;
    room.winnerId = null;
    room.drawPile = [];
    room.discardPile = [];
    room.setAside = [];
    room.currentTurnId = "";
    room.direction = 1;
    room.currentColor = "wild";
    room.pendingDraw = 0;
    room.pendingType = null;
    room.hasDrawn = false;
    room.roulette = null;
    for (const p of room.players) {
      p.hand = [];
      p.eliminated = false;
    }

    ack?.({ ok: true });
    io.to(room.code).emit("back_to_lobby", { code: room.code }); // clients: leave the game screen
    broadcastRoom(room);                                         // and show the lobby
  });

  // client -> server: { cardId, chosenColor?, targetId? }
  //   chosenColor: required for wild_draw6, wild_draw10, wild_reverse_draw4
  //   targetId:    required for a 7 (who to swap hands with)
  socket.on("play_card", (data: { cardId: string } & PlayOptions, ack?: Function) => {
    const room = rooms.get(socket.data.roomCode);

    if(!room || !room.started){ // stops if there's no room or game hasn't begun
      return ack?.({ok: false, error: "No game running"});
    }
    if(room.winnerId){
      return ack?.({ok: false, error: "Game is over"});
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

    // is the card legal now? are color / target present when needed?
    const check = validatePlay(card, room, socket.id, data);
    if(!check.ok){
      return ack?.({ ok: false, error: check.error });
    }

    // 1) hand -> discard pile
    player.hand = player.hand.filter((c) => c.id !== card.id);
    room.discardPile.push(card);

    // 2) card effect
    const effect = applyCardEffect(room, player, card, data);
    ack?.({ ok: true });

    // 3) going out = victory
    if(player.hand.length === 0){
      room.winnerId = player.id;
    }

    // 4) roulette needs an extra step, the others just pass the turn
    if(effect.roulette && !room.winnerId){
      checkMercy(room);
      startRoulette(room, player);
    } else {
      finishAction(room, effect.steps);
    }
  });

  // client -> server: (no data)
  // - with a pending penalty: the player takes ALL the stacked cards and loses the turn
  // - otherwise "draw until you can play": allowed only if no card is playable;
  //   the server draws until a playable card shows up, the turn does NOT end.
  // ack -> { ok, drawn?: Card[], error? }  (drawn = the cards just received, only for the player)
  socket.on("draw_card", (_data: unknown, ack?: Function) => {
    const room = rooms.get(socket.data.roomCode);
    if(!room || !room.started) return ack?.({ ok: false, error: "No game running" });
    if(room.winnerId) return ack?.({ ok: false, error: "Game is over" });
    if(room.currentTurnId !== socket.id) return ack?.({ ok: false, error: "Not your turn" });
    if(room.roulette) return ack?.({ ok: false, error: "Wait for the roulette to finish" });

    const player = room.players.find((p) => p.id === socket.id);
    if(!player) return ack?.({ ok: false, error: "Player not found" });

    // a) penalty: take everything
    if(room.pendingDraw > 0){
      const drawn = giveCards(room, player, room.pendingDraw);
      room.pendingDraw = 0;
      room.pendingType = null;
      ack?.({ ok: true, drawn });
      return finishAction(room, 1);
    }

    // b) normal draw
    if(room.hasDrawn) return ack?.({ ok: false, error: "You already drew this turn" });
    if(playableCards(player.hand, room).length > 0){
      return ack?.({ ok: false, error: "You have a playable card" });
    }

    const drawn: Card[] = [];
    while(player.hand.length < MERCY_LIMIT){
      const card = drawOne(room);
      if(!card) break;                       // no cards left in the whole game
      player.hand.push(card);
      drawn.push(card);
      if(canPlayCard(card, room)) break;     // found a playable card: stop
    }
    room.hasDrawn = true;
    ack?.({ ok: true, drawn });

    checkMercy(room);
    const canContinue = !player.eliminated && playableCards(player.hand, room).length > 0;
    if(canContinue){
      sendGameState(room, "game_updated");   // same player, now holding a playable card
    } else {
      finishAction(room, 1);                 // knocked out, or nothing left to draw
    }
  });

  // client -> server: { color }  only the victim of a Wild Color Roulette
  socket.on("choose_roulette_color", (data: { color: Color }, ack?: Function) => {
    const room = rooms.get(socket.data.roomCode);
    if(!room || !room.started) return ack?.({ ok: false, error: "No game running" });
    if(room.winnerId) return ack?.({ ok: false, error: "Game is over" });

    const r = room.roulette;
    if(!r || r.phase !== "choosing") return ack?.({ ok: false, error: "No color to choose" });
    if(r.victimId !== socket.id) return ack?.({ ok: false, error: "Not your turn" });
    if(!PLAYABLE_COLORS.includes(data?.color)) return ack?.({ ok: false, error: "Invalid color" });

    ack?.({ ok: true });
    beginRouletteReveal(room, data.color);
  });

  // client -> server: { code, token } 
  // ack -> { ok, code?, started?, error? }
  socket.on("rejoin_room", (data: {code: string; token: string }, ack?: Function) => {
    if(socket.data.roomCode) {
      return ack?.({ ok: false, error: "You are already in a room."});
    }

    const room = rooms.get((data?.code || "").toUpperCase());
    const player = room?.players.find((p) => !!data?.token && p.token === data.token);
    if(!room || !player){
      return ack?.({ ok: false, error: "Cannot rejoin: room or player not found"});
    }

    // the old socket might not be recognized as dead yet: kick it out
    const oldSocket = io.sockets.sockets.get(player.id);
    if(oldSocket && oldSocket.id !== socket.id) {
      delete oldSocket.data.roomCode;
      oldSocket.leave(room.code);
      oldSocket.disconnect(true);
    }

    // cancel the "remove the player" timer
    if(player.dcTimer) clearTimeout(player.dcTimer);
    player.dcTimer = null;
    player.disconnected = false;

    swapPlayerId(room, player, socket.id);

    socket.join(room.code);
    socket.data.roomCode = room.code;
    ack?.({ ok: true, code: room.code, started: room.started});

    broadcastRoom(room);
    if(room.started) sendGameState(room, "game_updated");
  });

  socket.on("leave_room", (data: unknown, ack?: Function) => {
    removePlayerFromRoom(socket);
    ack?.({ ok: true });
  });

  socket.on("disconnect", (reason) => {
    console.log("disconnected:", socket.id, "reason:", reason);

    const room = rooms.get(socket.data.roomCode);
    const player = room?.players.find((p) => p.id === socket.id);

    // "on purpose" = the player or the server closed the connection deliberately
    const onPurpose = reason === "client namespace disconnect" || reason === "server shutting down";

    // connection LOST during a running game: keep the seat for a while
    if (room && player && room.started && !room.winnerId && !onPurpose) {
      markDisconnected(room, player);
      return;
    }

    removePlayerFromRoom(socket);
  });

});

export { httpServer, io, rooms };

// start listening only when run directly, not when imported by tests
if (require.main === module) {
  const PORT = Number(process.env.PORT) || 3000;
  const HOST = process.env.HOST || "0.0.0.0"; // accepts connections from any device on the netwrok 
  httpServer.listen(PORT, HOST, () => console.log(`Server running on ${HOST}:${PORT}`));
}