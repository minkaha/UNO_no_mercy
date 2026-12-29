import "./testEnv";   // MUST stay first: shorter timers for the tests
import { test, before, after } from "node:test";
import assert from "node:assert/strict";
import { AddressInfo } from "net";
import { io as Client, Socket } from "socket.io-client";
import { httpServer, io, rooms, advanceTurn } from "./index";

test("advanceTurn: clockwise, skip, wrap-around and reverse", () => {
  const room: any = {
    players: [{id: "a"}, {id: "b"}, {id: "c"}],
    currentTurnId : "a",
    direction: 1,
  };
  advanceTurn(room);
  assert.equal(room.currentTurnId, "b");
  advanceTurn(room, 2); // skip : b -> c -> a (wraps)
  assert.equal(room.currentTurnId, "a");
  room.direction = -1;
  advanceTurn(room); // reversed : a -> c
  assert.equal(room.currentTurnId, "c");
});

let url = "";
const clients: Socket[] = [];

before(async () => {
  await new Promise<void>((res) => httpServer.listen(0, res)); // random free port
  url = `http://localhost:${(httpServer.address() as AddressInfo).port}`;
});

after(() => {
  clients.forEach((c) => c.disconnect());
  io.close();
});

function connect(): Promise<Socket> {
  return new Promise((resolve, reject) => {
    const s = Client(url, { forceNew: true, reconnection: false });
    clients.push(s);
    s.on("connect", () => resolve(s));
    s.on("connect_error", reject);
  });
}

// emit + wait for the ack (fails after 2s)
const request = (s: Socket, event: string, data: unknown = {}): Promise<any> =>
  s.timeout(2000).emitWithAck(event, data);

// call BEFORE the action that triggers the event
const waitFor = (s: Socket, event: string): Promise<any> =>
  new Promise((res) => s.once(event, res));

// waits for a room_updated event that satisfies a condition (ignores the others)
const waitForRoom = (s: Socket, check: (room: any) => boolean): Promise<any> =>
  new Promise((resolve) => {
    const handler = (room: any) => {
      if (check(room)) {
        s.off("room_updated", handler);
        resolve(room);
      }
    };
    s.on("room_updated", handler);
  });

const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms));

test("two clients connected at the same time stay connected", async () => {
  const a = await connect();
  const b = await connect();
  assert.notEqual(a.id, b.id);
  await sleep(500);
  assert.equal(a.connected, true);
  assert.equal(b.connected, true);
});

test("create + join: both receive room_updated", async () => {
  const host = await connect();
  const guest = await connect();

  const created = await request(host, "create_room", { name: "Amina" });
  assert.equal(created.ok, true);
  assert.match(created.code, /^[A-Z]{5}$/);

  const updateForHost = waitForRoom(host, (r) => r.players.length === 2);
  const joined = await request(guest, "join_room", { code: created.code, name: "Elisa" });
  assert.equal(joined.ok, true);

  const room = await updateForHost;
  assert.deepEqual(room.players.map((p: any) => p.name), ["Amina", "Elisa"]);
  assert.equal(room.hostId, host.id);
  assert.equal(room.players[0].hand, undefined); // hands must never be public
});

test("errors: unknown room, already in a room", async () => {
  const a = await connect();
  assert.equal((await request(a, "join_room", { code: "ZZZZZ", name: "X" })).ok, false);

  await request(a, "create_room", { name: "A" });
  const again = await request(a, "create_room", { name: "A" });
  assert.equal(again.ok, false);
});

test("start_game: only host, min 2 players", async () => {
  const host = await connect();
  const guest = await connect();
  const { code } = await request(host, "create_room", { name: "H" });

  assert.equal((await request(host, "start_game")).ok, false); // alone

  await request(guest, "join_room", { code, name: "G" });
  assert.equal((await request(guest, "start_game")).ok, false); // not host
});

test("start_game: each player gets only their own 7 cards", async () => {
  const host = await connect();
  const guest = await connect();
  const { code } = await request(host, "create_room", { name: "H" });
  await request(guest, "join_room", { code, name: "G" });

  const hostStart = waitFor(host, "game_started");
  const guestStart = waitFor(guest, "game_started");
  assert.equal((await request(host, "start_game")).ok, true);
  const [h, g] = await Promise.all([hostStart, guestStart]);

  assert.equal(h.yourHand.length, 7);
  assert.equal(g.yourHand.length, 7);
  const ids = new Set([...h.yourHand, ...g.yourHand].map((c: any) => c.id));
  assert.equal(ids.size, 14); // no card shared between the two hands
  assert.equal(h.topCard.id, g.topCard.id);
  assert.equal(h.currentTurnId, host.id);

  // second start and late joiners are rejected
  assert.equal((await request(host, "start_game")).ok, false);
  const late = await connect();
  assert.equal((await request(late, "join_room", { code, name: "L" })).ok, false);
});

test("leave: host is reassigned, empty room is deleted", async () => {
  const host = await connect();
  const guest = await connect();
  const { code } = await request(host, "create_room", { name: "H" });
  await request(guest, "join_room", { code, name: "G" });

  const update = waitForRoom(guest, (r) => r.players.length === 1);
  await request(host, "leave_room");
  const room = await update;
  assert.equal(room.hostId, guest.id);
  assert.equal(room.players.length, 1);

  await request(guest, "leave_room");
  assert.equal(rooms.has(code), false);
});

test("disconnect behaves like leaving", async () => {
  const host = await connect();
  const guest = await connect();
  const { code } = await request(host, "create_room", { name: "H" });
  await request(guest, "join_room", { code, name: "G" });

  const update = waitForRoom(host, (r) => r.players.length === 1);
  guest.disconnect();
  const room = await update;
  assert.equal(room.players.length, 1);
});

test("play_card: rejected when it is not your turn", async () => {
  const host = await connect();
  const guest = await connect();
  const { code } = await request(host, "create_room", { name: "H" });
  await request(guest, "join_room", { code, name: "G" });
  await request(host, "start_game");

  const reply = await request(guest, "play_card", { cardId: "x" });
  assert.equal(reply.ok, false);
  assert.equal(reply.error, "Not your turn");
});

test("play_card: rejected when the card is not in your hand", async () => {
  const host = await connect();
  const guest = await connect();
  const { code } = await request(host, "create_room", { name: "H" });
  await request(guest, "join_room", { code, name: "G" });
  await request(host, "start_game");

  const room = rooms.get(code)!;
  room.players[0].hand = [{ id: "mine", color: "red", value: "9" }];
  room.discardPile = [{ id: "top", color: "red", value: "1" }];   // red 9 is legal on red 1
  room.currentColor = "red";

  const fake = await request(host, "play_card", { cardId: "nope" });
  assert.equal(fake.ok, false);
  assert.equal(fake.error, "You don't have that card");

  const real = await request(host, "play_card", { cardId: "mine" });
  assert.equal(real.ok, true);
});

test("start_game: turnEndsAt is sent in the future", async () => {
  const host = await connect();
  const guest = await connect();
  const { code } = await request(host, "create_room", { name: "H" });
  await request(guest, "join_room", { code, name: "G" });

  const started = waitFor(host, "game_started");
  await request(host, "start_game");
  const state = await started;

  assert.ok(state.turnEndsAt > Date.now() - 50); // not 0, not in the past
});

test("timeout: current player draws 1 card and the turn passes", async () => {
  const host = await connect();
  const guest = await connect();
  const { code } = await request(host, "create_room", { name: "H" });
  await request(guest, "join_room", { code, name: "G" });

  const updated = waitFor(guest, "game_updated");
  await request(host, "start_game");
  const state = await updated; // arrives after ~300 ms

  assert.equal(state.currentTurnId, guest.id);                  // turn moved to guest
  const hostPublic = state.players.find((p: any) => p.id === host.id);
  assert.equal(hostPublic.cardCount, 8);                        // host drew 1 card
  assert.equal(state.yourHand.length, 7);                       // guest unchanged
});

test("leaving on your turn passes the turn to the other player", async () => {
  const a = await connect();
  const b = await connect();
  const c = await connect();
  const { code } = await request(a, "create_room", { name: "A" });
  await request(b, "join_room", { code, name: "B" });
  await request(c, "join_room", { code, name: "C" });
  await request(a, "start_game");              // it's A's turn

  const updated = waitFor(b, "game_updated");
  a.disconnect();
  const state = await updated;

  assert.equal(state.currentTurnId, b.id);
  assert.equal(state.players.length, 2);
});

// =====================================================================
// Card validation, drawing and special effects
// =====================================================================

const waitForState = (s: Socket, check: (state: any) => boolean): Promise<any> =>
  new Promise((resolve) => {
    const handler = (state: any) => {
      if (check(state)) {
        s.off("game_updated", handler);
        resolve(state);
      }
    };
    s.on("game_updated", handler);
  });

// starts a game with n players. Returns the sockets, the server-side room and a helper to set the table.
async function startGame(n: number) {
  const sockets: Socket[] = [];
  for (let i = 0; i < n; i++) sockets.push(await connect());
  const { code } = await request(sockets[0], "create_room", { name: "P0" });
  for (let i = 1; i < n; i++) await request(sockets[i], "join_room", { code, name: `P${i}` });
  await request(sockets[0], "start_game");
  const room = rooms.get(code)!;
  const setTable = (top: any, hands: any[][]) => {
    room.discardPile = [top];
    room.currentColor = top.color;
    hands.forEach((h, i) => (room.players[i].hand = h));
  };
  return { sockets, room, setTable };
}

const c = (id: string, color: any, value: any) => ({ id, color, value });

test("play_card: an illegal card is rejected and stays in the hand", async () => {
  const { sockets, room, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [[c("a", "blue", "9"), c("b", "red", "1")], [c("x", "red", "2")]]);

  const bad = await request(sockets[0], "play_card", { cardId: "a" });
  assert.equal(bad.ok, false);
  assert.equal(room.players[0].hand.length, 2);
  assert.equal(room.currentTurnId, sockets[0].id);
});

test("play_card: a legal card moves to the discard pile and the turn passes", async () => {
  const { sockets, room, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [[c("a", "red", "9"), c("b", "blue", "1")], [c("x", "red", "2")]]);

  const ok = await request(sockets[0], "play_card", { cardId: "a" });
  assert.equal(ok.ok, true);
  assert.equal(room.discardPile[room.discardPile.length - 1].id, "a");
  assert.equal(room.currentTurnId, sockets[1].id);
});

test("play_card: wild_draw6 without a color is rejected, with a color it works", async () => {
  const { sockets, room, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [[c("w", "wild", "wild_draw6"), c("b", "blue", "1")], [c("x", "red", "2")]]);

  assert.equal((await request(sockets[0], "play_card", { cardId: "w" })).ok, false);
  assert.equal((await request(sockets[0], "play_card", { cardId: "w", chosenColor: "green" })).ok, true);
  assert.equal(room.currentColor, "green");
  assert.equal(room.pendingDraw, 6);
  assert.equal(room.currentTurnId, sockets[1].id);
});

test("stacking over the network: +2, +4, then the victim draws everything and loses the turn", async () => {
  const { sockets, room, setTable } = await startGame(3);
  setTable(c("top", "red", "5"), [
    [c("a", "red", "draw2"), c("a2", "red", "1")],
    [c("b", "red", "draw4"), c("b2", "blue", "1")],
    [c("x", "green", "1")],
  ]);

  await request(sockets[0], "play_card", { cardId: "a" });
  // p1 cannot play a normal card on a pending penalty
  assert.equal((await request(sockets[1], "play_card", { cardId: "b2" })).ok, false);
  assert.equal((await request(sockets[1], "play_card", { cardId: "b" })).ok, true);   // stack +4
  assert.equal(room.pendingDraw, 6);

  const reply = await request(sockets[2], "draw_card");
  assert.equal(reply.ok, true);
  assert.equal(reply.drawn.length, 6);
  assert.equal(room.players[2].hand.length, 7);
  assert.equal(room.pendingDraw, 0);
  assert.equal(room.currentTurnId, sockets[0].id);   // p2 lost the turn -> back to p0
});

test("wild_reverse_draw4 with 2 players: draws 4 at once, even with a second one in hand, and the turn passes", async () => {
  const { sockets, room, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [
    [c("w", "wild", "wild_reverse_draw4"), c("w2", "wild", "wild_reverse_draw4"), c("a", "red", "1")],
    [c("x", "red", "2")],
  ]);

  await request(sockets[0], "play_card", { cardId: "w", chosenColor: "blue" });
  assert.equal(room.players[0].hand.length, 2 + 4);
  assert.equal(room.pendingDraw, 0);
  assert.equal(room.currentTurnId, sockets[1].id);          // the opponent plays, not the same player
  assert.equal(room.currentColor, "blue");
});

test("draw_card: allowed with a playable card, one card per press, and you still have to play", async () => {
  const { sockets, room, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [[c("a", "red", "9")], [c("x", "red", "2")]]);
  // pop() takes from the END: green 1 first, then green 2
  room.drawPile = [c("g2", "green", "2"), c("g1", "green", "1")];

  const first = await request(sockets[0], "draw_card");
  assert.equal(first.ok, true);
  assert.deepEqual(first.drawn.map((x: any) => x.id), ["g1"]);   // just 1 card
  assert.equal(room.currentTurnId, sockets[0].id);               // still their turn

  const second = await request(sockets[0], "draw_card");         // they can draw again
  assert.deepEqual(second.drawn.map((x: any) => x.id), ["g2"]);
  assert.equal(room.players[0].hand.length, 3);
  assert.equal(room.currentTurnId, sockets[0].id);

  // the turn ends only when they put a card down (here the one they already had)
  assert.equal((await request(sockets[0], "play_card", { cardId: "a" })).ok, true);
  assert.equal(room.currentTurnId, sockets[1].id);
});

test("draw_card with nothing to play: one card at a time until a playable one shows up", async () => {
  const { sockets, room, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [[c("a", "blue", "9")], [c("x", "red", "2")]]);
  room.drawPile = [c("r3", "red", "3"), c("g2", "green", "2"), c("g1", "green", "1")];

  for (const id of ["g1", "g2", "r3"]) {
    const reply = await request(sockets[0], "draw_card");
    assert.equal(reply.ok, true);
    assert.deepEqual(reply.drawn.map((x: any) => x.id), [id]);
    assert.equal(room.currentTurnId, sockets[0].id);             // the turn does not end
  }
  assert.equal((await request(sockets[0], "play_card", { cardId: "r3" })).ok, true);
  assert.equal(room.currentTurnId, sockets[1].id);
});

test("draw_card with no cards left: nothing to play -> next player, a playable card -> play it", async () => {
  const { sockets, room, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [[c("a", "blue", "9")], [c("x", "red", "2")]]);
  room.drawPile = [];
  room.discardPile = [c("top", "red", "5")];
  room.setAside = [];

  const reply = await request(sockets[0], "draw_card");
  assert.equal(reply.ok, true);
  assert.equal(reply.drawn.length, 0);
  assert.equal(room.currentTurnId, sockets[1].id);               // p0 could do nothing: next player

  // p1 has a playable card, so drawing is refused and they must play it
  const refused = await request(sockets[1], "draw_card");
  assert.equal(refused.ok, false);
  assert.equal(room.currentTurnId, sockets[1].id);
});


test("game state includes playableCardIds only for the player whose turn it is", async () => {
  const { sockets, room, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [[c("a", "red", "9"), c("b", "blue", "1")], [c("x", "red", "2")]]);

  const mine = waitFor(sockets[0], "game_updated");
  const theirs = waitFor(sockets[1], "game_updated");
  room.players[0].hand.push(c("z", "red", "3"));   // any change, then force a refresh through a draw
  room.players[0].hand = [c("b", "blue", "1")];     // nothing playable -> can draw
  await request(sockets[0], "draw_card");
  const [m, t] = await Promise.all([mine, theirs]);
  assert.ok(Array.isArray(m.playableCardIds));
  assert.deepEqual(t.playableCardIds, []);
});

test("winning: playing the last card ends the game", async () => {
  const { sockets, room, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [[c("a", "red", "9")], [c("x", "red", "2")]]);
  const state = waitFor(sockets[1], "game_updated");
  await request(sockets[0], "play_card", { cardId: "a" });
  assert.equal((await state).winnerId, sockets[0].id);
  assert.equal((await request(sockets[1], "play_card", { cardId: "x" })).ok, false);   // game over
});

test("7 over the network: hands are swapped with the chosen player", async () => {
  const { sockets, room, setTable } = await startGame(3);
  setTable(c("top", "red", "5"), [
    [c("s", "red", "7"), c("a", "blue", "1")],
    [c("x", "green", "1")],
    [c("y", "green", "2"), c("y2", "green", "3"), c("y3", "green", "4")],
  ]);
  assert.equal((await request(sockets[0], "play_card", { cardId: "s" })).ok, false);   // no target
  assert.equal((await request(sockets[0], "play_card", { cardId: "s", targetId: sockets[2].id })).ok, true);
  assert.equal(room.players[0].hand.length, 3);
  assert.equal(room.players[2].hand.length, 1);
});

test("mercy: a player who reaches 25 cards is eliminated; the last one standing wins", async () => {
  const { sockets, room, setTable } = await startGame(2);
  const big = Array.from({ length: 22 }, (_, i) => c(`big${i}`, "green", "1"));
  setTable(c("top", "red", "5"), [[c("d4", "red", "draw4"), c("a", "red", "1")], big]);

  await request(sockets[0], "play_card", { cardId: "d4" });
  const final = waitForState(sockets[0], (st) => st.winnerId !== null);
  await request(sockets[1], "draw_card");               // 22 + 4 = 26 -> knocked out
  const state = await final;

  assert.equal(state.winnerId, sockets[0].id);
  assert.equal(state.players.find((p: any) => p.id === sockets[1].id).eliminated, true);
  assert.equal(room.setAside.length, 26);               // their cards wait for the next reshuffle
});

test("roulette: the NEXT player chooses the color, everybody sees the cards, then they are hidden", async () => {
  const { sockets, room, setTable } = await startGame(3);
  setTable(c("top", "red", "5"), [
    [c("rl", "wild", "wild_color_roulette"), c("a", "red", "1")],
    [c("v", "green", "1")],
    [c("z", "green", "2")],
  ]);
  // pop() takes from the END: yellow 1, wild draw6 (wilds never match), yellow 2, blue 3 <- stops here
  room.drawPile = [c("b3", "blue", "3"), c("y2", "yellow", "2"), c("w6", "wild", "wild_draw6"), c("y1", "yellow", "1")];

  assert.equal((await request(sockets[0], "play_card", { cardId: "rl" })).ok, true);   // no color needed from the player
  assert.equal(room.roulette?.victimId, sockets[1].id);
  assert.equal(room.currentTurnId, sockets[1].id);

  // only the victim can choose, and only a real color
  assert.equal((await request(sockets[0], "choose_roulette_color", { color: "blue" })).ok, false);
  assert.equal((await request(sockets[2], "choose_roulette_color", { color: "blue" })).ok, false);
  assert.equal((await request(sockets[1], "choose_roulette_color", { color: "wild" })).ok, false);

  // a spectator (p2) sees the cards while they are being revealed
  const midway = waitForState(sockets[2], (st) => st.roulette?.revealed.length === 3);
  const finished = waitForState(sockets[2], (st) => st.roulette === null);
  assert.equal((await request(sockets[1], "choose_roulette_color", { color: "blue" })).ok, true);

  const during = await midway;
  assert.deepEqual(during.roulette.revealed.map((x: any) => x.id), ["y1", "w6", "y2"]);
  assert.equal(during.roulette.phase, "revealing");
  assert.equal(during.roulette.color, "blue");
  assert.equal(during.players.find((p: any) => p.id === sockets[1].id).cardCount, 1);   // not in the hand yet

  // when the blue card appears the cards go in the victim's hand (hidden) and the victim loses the turn
  const after = await finished;
  assert.equal(after.players.find((p: any) => p.id === sockets[1].id).cardCount, 1 + 4);
  assert.equal(room.players[1].hand.length, 5);
  assert.equal(after.currentColor, "blue");
  assert.equal(after.currentTurnId, sockets[2].id);
});

test("roulette: if the victim does not choose in time the server chooses for them", async () => {
  const { sockets, room, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [[c("rl", "wild", "wild_color_roulette"), c("a", "red", "1")], [c("v", "green", "1")]]);
  const finished = waitForState(sockets[0], (st) => st.roulette === null && st.players[1].cardCount > 1);
  await request(sockets[0], "play_card", { cardId: "rl" });
  const state = await finished;                           // TURN_MS (400ms) + the reveals
  assert.ok(state.players[1].cardCount > 1);
  assert.equal(state.currentTurnId, sockets[0].id);       // the victim lost the turn
});

test("leaving: if the player who leaves had already drawn, the next player can still draw", async () => {
  const { sockets, room, setTable } = await startGame(3);
  setTable(c("top", "red", "5"), [[c("a", "blue", "9")], [c("x", "blue", "2")], [c("y", "blue", "3")]]);
  room.drawPile = [c("r3", "red", "3"), c("g1", "green", "1")];
  assert.equal((await request(sockets[0], "draw_card")).ok, true);     // p0 drew: hasDrawn = true
  assert.equal(room.hasDrawn, true);

  const next = waitForState(sockets[1], (st) => st.currentTurnId === sockets[1].id);
  sockets[0].disconnect();
  await next;
  assert.equal(room.hasDrawn, false);                                  // reset for p1
  assert.equal((await request(sockets[1], "draw_card")).ok, true);
});

test("going out with a wild_color_roulette wins the game immediately (no roulette starts)", async () => {
  const { sockets, room, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [[c("rl", "wild", "wild_color_roulette")], [c("x", "red", "2")]]);
  const reply = await request(sockets[0], "play_card", { cardId: "rl" });
  assert.equal(reply.ok, true);
  assert.equal(room.winnerId, sockets[0].id);     // already set when the ack arrives
  assert.equal(room.roulette, null);
  assert.equal(room.players[0].hand.length, 0);
});

test("nobody can choose a roulette color after the game is over", async () => {
  const { sockets, room, setTable } = await startGame(3);
  setTable(c("top", "red", "5"), [[c("rl", "wild", "wild_color_roulette"), c("a", "red", "1")], [c("x", "red", "2")], [c("y", "red", "3")]]);
  await request(sockets[0], "play_card", { cardId: "rl" });             // victim: p1
  const over = waitForState(sockets[1], (st) => st.winnerId !== null);
  sockets[2].disconnect();                                              // p2 leaves
  sockets[0].disconnect();                                              // p0 leaves -> p1 wins
  await over;
  assert.equal((await request(sockets[1], "choose_roulette_color", { color: "red" })).ok, false);
});

test("roulette: stops revealing as soon as the victim reaches the Mercy limit", async () => {
  const { sockets, room, setTable } = await startGame(3);
  setTable(c("top", "red", "5"), [
    [c("rl", "wild", "wild_color_roulette"), c("a", "red", "1")],
    Array.from({ length: 23 }, (_, i) => c(`v${i}`, "green", "1")),
    [c("z", "green", "2")],
  ]);
  room.drawPile = [c("b3", "blue", "3"), c("y3", "yellow", "3"), c("y2", "yellow", "2"), c("y1", "yellow", "1")];

  await request(sockets[0], "play_card", { cardId: "rl" });
  const finished = waitForState(sockets[2], (st) => st.roulette === null);
  await request(sockets[1], "choose_roulette_color", { color: "blue" });
  const after = await finished;

  assert.equal(after.players.find((p: any) => p.id === sockets[1].id).eliminated, true);
  assert.equal(room.drawPile.length, 2);          // only 2 cards drawn: 23 + 2 = 25
  assert.equal(after.currentTurnId, sockets[2].id);
});


for (const value of ["0", "7", "discard_all", "wild_reverse_draw4"] as const) {
  test(`winning: a ${value} played as the last card wins`, async () => {
    const { sockets, room, setTable } = await startGame(2);
    const wild = value === "wild_reverse_draw4";
    setTable(c("top", "red", "5"), [
      [c("last", wild ? "wild" : "red", value)],
      [c("x", "green", "1"), c("y", "green", "2")],
    ]);

    await request(sockets[0], "play_card", { cardId: "last", targetId: sockets[1].id, chosenColor: "blue" });
    assert.equal(room.winnerId, sockets[0].id);
    assert.deepEqual(room.players.map((p: any) => p.hand.length), [0, 2]);
  });
}

test("play_again: after game over the host sends everybody back to the lobby and can start a new game", async () => {
  const { sockets, room, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [[c("a", "red", "9")], [c("x", "red", "2")]]);
  const over = waitFor(sockets[1], "game_updated");
  await request(sockets[0], "play_card", { cardId: "a" });
  assert.equal((await over).winnerId, sockets[0].id);

  const lobby0 = waitFor(sockets[0], "back_to_lobby");
  const lobby1 = waitFor(sockets[1], "back_to_lobby");
  const reply = await request(sockets[0], "play_again");
  assert.equal(reply.ok, true);
  assert.equal((await lobby0).code, room.code);
  await lobby1;

  assert.equal(room.started, false);
  assert.equal(room.winnerId, null);
  assert.equal(room.players.length, 2);                  // same players, same room
  assert.ok(room.players.every((p) => p.hand.length === 0 && !p.eliminated));

  const again = await request(sockets[0], "start_game");
  assert.equal(again.ok, true);
  assert.ok(room.players.every((p) => p.hand.length === 7));   // a fresh deal
  assert.equal(room.winnerId, null);
});

test("play_again: only the host can do it", async () => {
  const { sockets, room, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [[c("a", "red", "9")], [c("x", "red", "2")]]);
  await request(sockets[0], "play_card", { cardId: "a" });   // p0 wins

  const bad = await request(sockets[1], "play_again");
  assert.equal(bad.ok, false);
  assert.equal(room.started, true);                          // nothing changed
  assert.equal(room.winnerId, sockets[0].id);
});

test("play_again: refused while the game is still running", async () => {
  const { sockets, room } = await startGame(2);
  const bad = await request(sockets[0], "play_again");
  assert.equal(bad.ok, false);
  assert.equal(room.started, true);
});

test("host leaves at game over: a random remaining player becomes host and can play again", async () => {
  const { sockets, room, setTable } = await startGame(3);
  setTable(c("top", "red", "5"), [[c("a", "red", "9")], [c("x", "red", "2")], [c("y", "red", "3")]]);
  const over = waitFor(sockets[1], "game_updated");
  await request(sockets[0], "play_card", { cardId: "a" });   // p0 (the host) wins
  await over;

  const hostId = sockets[0].id;
  await request(sockets[0], "leave_room");                   // the host leaves
  assert.equal(room.players.length, 2);
  assert.notEqual(room.hostId, hostId);
  const newHost = sockets.find((s) => s.id === room.hostId)!;
  assert.ok(newHost === sockets[1] || newHost === sockets[2]);

  const reply = await request(newHost, "play_again");        // the new host can restart
  assert.equal(reply.ok, true);
  assert.equal(room.started, false);
});

// =====================================================================
// play_cards: several cards in one play
// =====================================================================

test("play_cards: same-value cards go to the discard pile in order and the turn moves once", async () => {
  const { sockets, room, setTable } = await startGame(3);
  setTable(c("top", "red", "5"), [
    [c("a", "red", "3"), c("b", "blue", "3"), c("d", "green", "3"), c("keep", "yellow", "9")],
    [c("x", "red", "1")], [c("y", "red", "2")],
  ]);

  const reply = await request(sockets[0], "play_cards", { cardIds: ["a", "b", "d"] });
  assert.equal(reply.ok, true);
  assert.deepEqual(room.players[0].hand.map((k) => k.id), ["keep"]);
  assert.deepEqual(room.discardPile.slice(-3).map((k) => k.id), ["a", "b", "d"]);
  assert.equal(room.currentColor, "green");                 // the last card sets the color
  assert.equal(room.currentTurnId, sockets[1].id);          // one turn, not three
});

test("play_cards: invalid requests are rejected and nothing changes", async () => {
  const { sockets, room, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [
    [c("a", "red", "3"), c("b", "blue", "3"), c("e", "red", "4")],
    [c("x", "red", "1"), c("x2", "red", "2")],
  ]);

  const bad = async (who: number, data: any) => {
    const reply = await request(sockets[who], "play_cards", data);
    assert.equal(reply.ok, false, JSON.stringify(data));
  };
  await bad(0, { cardIds: [] });                       // nothing selected
  await bad(0, { cardIds: "a" });                      // not a list
  await bad(0, { cardIds: ["a", "e"] });               // different values
  await bad(0, { cardIds: ["b", "a"] });               // the FIRST card is not legal on the top card
  await bad(0, { cardIds: ["a", "a"] });               // same card twice
  await bad(0, { cardIds: ["a", "x"] });               // x is in someone else's hand
  await bad(1, { cardIds: ["x", "x2"] });              // not your turn

  assert.equal(room.players[0].hand.length, 3);
  assert.equal(room.players[1].hand.length, 2);
  assert.equal(room.currentTurnId, sockets[0].id);
});

test("play_cards: two +2 add up and the victim takes all 4", async () => {
  const { sockets, room, setTable } = await startGame(3);
  setTable(c("top", "red", "5"), [
    [c("a", "red", "draw2"), c("b", "blue", "draw2"), c("k", "yellow", "9")],
    [c("x", "green", "1")], [c("y", "red", "2")],
  ]);

  await request(sockets[0], "play_cards", { cardIds: ["a", "b"] });
  assert.equal(room.pendingDraw, 4);
  assert.equal(room.currentTurnId, sockets[1].id);

  const reply = await request(sockets[1], "draw_card");
  assert.equal(reply.drawn.length, 4);
  assert.equal(room.players[1].hand.length, 5);
  assert.equal(room.currentTurnId, sockets[2].id);
});

test("play_cards: two skips skip two players", async () => {
  const { sockets, room, setTable } = await startGame(4);
  setTable(c("top", "red", "5"), [
    [c("a", "red", "skip"), c("b", "blue", "skip"), c("k", "yellow", "9")],
    [c("x", "red", "1")], [c("y", "red", "2")], [c("z", "red", "3")],
  ]);
  await request(sockets[0], "play_cards", { cardIds: ["a", "b"] });
  assert.equal(room.currentTurnId, sockets[3].id);
});

test("play_cards: two 7s swap the hands only once, with the cards you have left", async () => {
  const { sockets, room, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [
    [c("a", "red", "7"), c("b", "blue", "7"), c("k", "yellow", "9")],
    [c("x", "green", "1"), c("y", "green", "2")],
  ]);
  const noTarget = await request(sockets[0], "play_cards", { cardIds: ["a", "b"] });
  assert.equal(noTarget.ok, false);                    // the 7 needs a target

  await request(sockets[0], "play_cards", { cardIds: ["a", "b"], targetId: sockets[1].id });
  assert.deepEqual(room.players[0].hand.map((k) => k.id), ["x", "y"]);
  assert.deepEqual(room.players[1].hand.map((k) => k.id), ["k"]);
});

test("play_cards: throwing the whole hand wins the game", async () => {
  const { sockets, room, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [[c("a", "red", "3"), c("b", "blue", "3")], [c("x", "red", "1"), c("y", "red", "2")]]);
  await request(sockets[0], "play_cards", { cardIds: ["a", "b"] });
  assert.equal(room.winnerId, sockets[0].id);
});

test("play_cards: ending with 1 card starts the UNO check, call_uno stops it", async () => {
  const { sockets, room, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [
    [c("a", "red", "3"), c("b", "blue", "3"), c("k", "yellow", "9")],
    [c("x", "red", "1"), c("y", "red", "2")],
  ]);
  await request(sockets[0], "play_cards", { cardIds: ["a", "b"] });
  assert.equal(room.players[0].hand.length, 1);
  assert.ok(room.players[0].unoTimer);                 // the grace timer is running

  await request(sockets[0], "call_uno");
  assert.equal(room.players[0].unoTimer, null);
});

for (const [color, value] of [["red", "7"], ["wild", "wild_draw6"], ["wild", "wild_draw10"], ["wild", "wild_reverse_draw4"]] as const) {
  test(`play_cards: a ${value} as the last card wins without any color or target`, async () => {
    const { sockets, room, setTable } = await startGame(3);
    setTable(c("top", "red", "5"), [[c("last", color, value)], [c("x", "red", "1")], [c("y", "red", "2")]]);
    const reply = await request(sockets[0], "play_cards", { cardIds: ["last"] });
    assert.equal(reply.ok, true);
    assert.equal(room.winnerId, sockets[0].id);
  });
}
