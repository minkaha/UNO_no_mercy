import "./unoEnv";   // MUST stay first: fast timers + 150 ms UNO grace time
import { test, before, after } from "node:test";
import assert from "node:assert/strict";
import { AddressInfo } from "net";
import { io as Client, Socket } from "socket.io-client";
import { httpServer, io, rooms } from "./index";
import { UNO_PENALTY, canCallUno, resetUnoFlags } from "./room";
import { card, makeRoom } from "./testUtils";

let url = "";
const clients: Socket[] = [];

before(async () => {
  await new Promise<void>((res) => httpServer.listen(0, res));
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

const request = (s: Socket, event: string, data: unknown = {}): Promise<any> =>
  s.timeout(2000).emitWithAck(event, data);
const waitFor = (s: Socket, event: string): Promise<any> =>
  new Promise((res) => s.once(event, res));
const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms));
const GRACE = 150;   // keep in sync with unoEnv.ts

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

// ---------- pure helpers ----------

test("canCallUno: 1 card always, 2 cards only on your own turn, never otherwise", () => {
  const room = makeRoom([[card("red", "1")], [card("red", "2"), card("red", "3")], [card("red", "4"), card("red", "5"), card("red", "6")]]);
  const [p0, p1, p2] = room.players;
  assert.equal(canCallUno(room, p0), true);    // 1 card (even if it is not their turn)
  assert.equal(canCallUno(room, p1), false);   // 2 cards, not their turn
  room.currentTurnId = "p1";
  assert.equal(canCallUno(room, p1), true);    // 2 cards, their turn
  assert.equal(canCallUno(room, p2), false);   // 3 cards
  room.roulette = { playerId: "p0", victimId: "p1", phase: "choosing", color: null, revealed: [] };
  assert.equal(canCallUno(room, p1), false);   // no "advance" call in the middle of a roulette
  room.roulette = null;
  p0.eliminated = true;
  assert.equal(canCallUno(room, p0), false);
});

test("resetUnoFlags: the flag is cleared at 3+ cards and kept at 1-2", () => {
  const room = makeRoom([[card("red", "1")], [card("red", "2"), card("red", "3")], [card("red", "4"), card("red", "5"), card("red", "6")]]);
  room.players.forEach((p) => (p.unoCalled = true));
  resetUnoFlags(room);
  assert.deepEqual(room.players.map((p) => !!p.unoCalled), [true, true, false]);
});

// ---------- over the network ----------

test("call_uno: rejected with too many cards, and nothing changes", async () => {
  const { sockets, room, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [[c("a", "red", "1"), c("b", "red", "2"), c("d", "red", "3")], [c("x", "red", "4")]]);
  const reply = await request(sockets[0], "call_uno");
  assert.equal(reply.ok, false);
  assert.equal(!!room.players[0].unoCalled, false);
});

test("call_uno: rejected with 2 cards when it is not your turn", async () => {
  const { sockets, room, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [[c("a", "red", "1")], [c("x", "red", "4"), c("y", "red", "6")]]);
  const reply = await request(sockets[1], "call_uno");   // p1 has 2 cards, but p0 plays now
  assert.equal(reply.ok, false);
  assert.equal(!!room.players[1].unoCalled, false);
});

test("forgetting UNO: after the grace time the player draws the penalty and the turn is unchanged", async () => {
  const { sockets, room, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [[c("a", "red", "9"), c("b", "blue", "1")], [c("x", "red", "2"), c("y", "red", "3")]]);

  const penalty = waitFor(sockets[1], "uno_penalty");     // everybody hears about it
  assert.equal((await request(sockets[0], "play_card", { cardId: "a" })).ok, true);
  assert.equal(room.players[0].hand.length, 1);            // exposed, but not punished yet

  const evt = await penalty;
  assert.equal(evt.playerId, sockets[0].id);
  assert.equal(evt.cards, UNO_PENALTY);
  assert.equal(room.players[0].hand.length, 1 + UNO_PENALTY);
  assert.equal(room.currentTurnId, sockets[1].id);          // the penalty does not touch the turn
});

test("call_uno right after the play (out of turn) cancels the penalty", async () => {
  const { sockets, room, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [[c("a", "red", "9"), c("b", "blue", "1")], [c("x", "red", "2"), c("y", "red", "3")]]);

  await request(sockets[0], "play_card", { cardId: "a" });
  const called = waitFor(sockets[1], "uno_called");
  const reply = await request(sockets[0], "call_uno");      // it is p1's turn now: still allowed with 1 card
  assert.equal(reply.ok, true);
  assert.deepEqual(await called, { playerId: sockets[0].id, name: "P0" });
  assert.equal(room.players[0].unoCalled, true);

  await sleep(GRACE + 100);
  assert.equal(room.players[0].hand.length, 1);             // no penalty
});

test("calling UNO in advance (2 cards, own turn) protects the following play", async () => {
  const { sockets, room, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [[c("a", "red", "9"), c("b", "blue", "1")], [c("x", "red", "2"), c("y", "red", "3")]]);

  assert.equal((await request(sockets[0], "call_uno")).ok, true);
  await request(sockets[0], "play_card", { cardId: "a" });

  await sleep(GRACE + 100);
  assert.equal(room.players[0].hand.length, 1);
});

test("calling UNO twice is harmless", async () => {
  const { sockets, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [[c("a", "red", "9")], [c("x", "red", "2"), c("y", "red", "3")]]);
  assert.equal((await request(sockets[0], "call_uno")).ok, true);
  const again = await request(sockets[0], "call_uno");
  assert.equal(again.ok, true);
  assert.equal(again.alreadyCalled, true);
});

test("going out with the last card is a win, not a penalty", async () => {
  const { sockets, room, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [[c("a", "red", "9")], [c("x", "red", "2"), c("y", "red", "3")]]);

  await request(sockets[0], "play_card", { cardId: "a" });
  assert.equal(room.winnerId, sockets[0].id);
  await sleep(GRACE + 100);
  assert.equal(room.players[0].hand.length, 0);
});

test("the flag is public: players see who called UNO in the game state", async () => {
  const { sockets, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [[c("a", "red", "9")], [c("x", "red", "2"), c("y", "red", "3")]]);

  const updated = new Promise<any>((resolve) => {
    sockets[1].on("game_updated", (s: any) => {
      if (s.players.find((p: any) => p.id === sockets[0].id)?.calledUno) resolve(s);
    });
  });
  await request(sockets[0], "call_uno");
  const state = await updated;
  assert.equal(state.players.find((p: any) => p.id === sockets[1].id).calledUno, false);
});

test("the UNO flag is cleared when the hand grows back to 3+ cards", async () => {
  const { sockets, room, setTable } = await startGame(2);
  // p0 has 2 unplayable cards: they call UNO in advance, then have to draw -> 3 cards
  setTable(c("top", "red", "5"), [[c("a", "blue", "1"), c("b", "blue", "2")], [c("x", "red", "2"), c("y", "red", "3")]]);
  room.drawPile = [c("r3", "red", "3")];

  assert.equal((await request(sockets[0], "call_uno")).ok, true);
  assert.equal(room.players[0].unoCalled, true);

  const reply = await request(sockets[0], "draw_card");
  assert.equal(reply.ok, true);
  assert.equal(room.players[0].hand.length, 3);
  assert.equal(room.players[0].unoCalled, false);   // must call again next time
});