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

// ---------- UNO together with the other rules ----------

const calledUno = (state: any, id?: string) => state.players.find((p: any) => p.id === id).calledUno;
const nextState = (s: Socket, check: (state: any) => boolean): Promise<any> =>
  new Promise((resolve) => {
    const handler = (state: any) => {
      if (check(state)) { s.off("game_updated", handler); resolve(state); }
    };
    s.on("game_updated", handler);
  });

test("the UNO penalty is announced to everybody and the new card count is sent", async () => {
  const { sockets, setTable } = await startGame(3);
  setTable(c("top", "red", "5"), [[c("a", "red", "9"), c("b", "blue", "1")], [c("x", "red", "2")], [c("y", "red", "3")]]);

  const heard = sockets.map((s) => waitFor(s, "uno_penalty"));
  // still p1's turn: this is the update of the penalty itself, not a later one
  const updated = nextState(sockets[2], (s) =>
    s.players[0].cardCount === 1 + UNO_PENALTY && s.currentTurnId === sockets[1].id && s.winnerId === null);
  await request(sockets[0], "play_card", { cardId: "a" });

  for (const evt of await Promise.all(heard)) {
    assert.deepEqual(evt, { playerId: sockets[0].id, name: "P0", cards: UNO_PENALTY });
  }
  const late = sleep(200).then(() => assert.fail("the penalty was not sent to the phones"));
  await Promise.race([updated, late]);                      // the phones see 3 cards, not 1
  late.catch(() => {});
});

test("the UNO penalty comes only once, and only after the grace time", async () => {
  const { sockets, room, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [[c("a", "red", "9"), c("b", "blue", "1")], [c("x", "red", "2"), c("y", "red", "3")]]);
  let penalties = 0;
  sockets[0].on("uno_penalty", () => penalties++);

  await request(sockets[0], "play_card", { cardId: "a" });
  assert.equal(penalties, 0);
  await sleep(GRACE * 2 + 100);
  assert.equal(penalties, 1);
  assert.equal(room.players[0].hand.length, 1 + UNO_PENALTY);
});

test("play_cards: throwing several cards down to 1 and forgetting UNO gives the penalty", async () => {
  const { sockets, room, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [
    [c("a", "red", "3"), c("b", "blue", "3"), c("d", "green", "3"), c("k", "yellow", "9")],
    [c("x", "green", "1"), c("y", "green", "2")],
  ]);
  const penalty = waitFor(sockets[1], "uno_penalty");
  assert.equal((await request(sockets[0], "play_cards", { cardIds: ["a", "b", "d"] })).ok, true);
  assert.equal(room.players[0].hand.length, 1);
  assert.equal((await penalty).playerId, sockets[0].id);
  assert.equal(room.players[0].hand.length, 1 + UNO_PENALTY);
});

test("play_cards: with 3 cards UNO can only be called AFTER throwing two of them", async () => {
  const { sockets, room, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [
    [c("a", "red", "3"), c("b", "blue", "3"), c("k", "yellow", "9")],
    [c("x", "green", "1"), c("y", "green", "2")],
  ]);
  assert.equal((await request(sockets[0], "call_uno")).ok, false);   // 3 cards: too early
  await request(sockets[0], "play_cards", { cardIds: ["a", "b"] });
  assert.equal((await request(sockets[0], "call_uno")).ok, true);    // 1 card: now it counts
  await sleep(GRACE + 100);
  assert.equal(room.players[0].hand.length, 1);
});

test("discard_all that leaves 1 card also needs UNO", async () => {
  const { sockets, room, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [
    [c("all", "red", "discard_all"), c("a", "red", "1"), c("b", "red", "2"), c("k", "blue", "9")],
    [c("x", "green", "1"), c("y", "green", "2")],
  ]);
  const penalty = waitFor(sockets[0], "uno_penalty");
  await request(sockets[0], "play_card", { cardId: "all" });
  assert.equal(room.players[0].hand.length, 1);
  assert.equal((await penalty).playerId, sockets[0].id);
});

test("a 7 swaps the hands during the grace time: the penalty is for whoever has 1 card NOW", async () => {
  const { sockets, room, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [
    [c("a", "red", "9"), c("b", "blue", "1")],
    [c("s", "red", "7"), c("x", "green", "1"), c("y", "green", "2"), c("z", "green", "3")],
  ]);
  const punished: string[] = [];
  sockets[0].on("uno_penalty", (e: any) => punished.push(e.playerId));
  await request(sockets[0], "play_card", { cardId: "a" });                             // p0: 1 card, no UNO
  await request(sockets[1], "play_card", { cardId: "s", targetId: sockets[0].id });     // p1 swaps the hands
  assert.equal(room.players[0].hand.length, 3);
  await sleep(GRACE + 100);
  assert.deepEqual(punished, [sockets[1].id]);              // p1 took the 1-card hand and did not call
  assert.equal(room.players[0].hand.length, 3);             // p0 is safe
});

test("no penalty after the game is over, and nobody can call UNO anymore", async () => {
  const { sockets, room, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [[c("a", "red", "9"), c("b", "blue", "1")], [c("x", "red", "2")]]);
  let penalties = 0;
  sockets[0].on("uno_penalty", () => penalties++);
  await request(sockets[0], "play_card", { cardId: "a" });     // p0 is exposed...
  await request(sockets[1], "play_card", { cardId: "x" });     // ...but p1 wins first
  assert.equal(room.winnerId, sockets[1].id);
  assert.equal((await request(sockets[0], "call_uno")).ok, false);
  await sleep(GRACE + 100);
  assert.equal(penalties, 0);
  assert.equal(room.players[0].hand.length, 1);
});

test("a player who leaves with 1 card does not get the penalty later", async () => {
  const { sockets, setTable } = await startGame(3);
  setTable(c("top", "red", "5"), [[c("a", "red", "9"), c("b", "blue", "1")], [c("x", "red", "2")], [c("y", "red", "3")]]);
  let penalties = 0;
  sockets[1].on("uno_penalty", () => penalties++);
  await request(sockets[0], "play_card", { cardId: "a" });
  await request(sockets[0], "leave_room");
  await sleep(GRACE + 100);
  assert.equal(penalties, 0);
});

test("an eliminated player cannot call UNO", async () => {
  const { sockets, room, setTable } = await startGame(3);
  setTable(c("top", "red", "5"), [[c("a", "red", "9")], [], [c("y", "red", "3")]]);
  room.players[1].eliminated = true;
  assert.equal((await request(sockets[1], "call_uno")).ok, false);
});

test("playing down to 2 cards does not start the UNO check", async () => {
  const { sockets, room, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [[c("a", "red", "9"), c("b", "blue", "1"), c("d", "blue", "2")], [c("x", "red", "2"), c("y", "red", "3")]]);
  await request(sockets[0], "play_card", { cardId: "a" });
  await sleep(GRACE + 100);
  assert.equal(room.players[0].hand.length, 2);
});

test("after the penalty UNO has to be called again: the public flag is off", async () => {
  const { sockets, room, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [[c("a", "red", "9"), c("p", "blue", "1")], [c("d2", "red", "draw2"), c("y", "red", "3"), c("z", "red", "4")]]);
  assert.equal((await request(sockets[0], "call_uno")).ok, true);
  await request(sockets[0], "play_card", { cardId: "a" });          // 1 card, UNO called
  await request(sockets[1], "play_card", { cardId: "d2" });
  const grown = nextState(sockets[1], (s) => s.players[0].cardCount === 3);
  await request(sockets[0], "draw_card");                           // takes the +2: 3 cards
  assert.equal(calledUno(await grown, sockets[0].id), false);
  assert.equal(room.players[0].unoCalled, false);
});

test("the UNO penalty on your own turn (after a skip_everyone) does not take the turn away", async () => {
  const { sockets, room, setTable } = await startGame(3);
  setTable(c("top", "red", "5"), [[c("e", "red", "skip_everyone"), c("b", "blue", "1")], [c("x", "red", "2")], [c("y", "red", "3")]]);
  const penalty = waitFor(sockets[0], "uno_penalty");
  await request(sockets[0], "play_card", { cardId: "e" });
  await penalty;
  assert.equal(room.currentTurnId, sockets[0].id);
  assert.equal(room.winnerId, null);
});

// ---------- a 7 or a 0 gives somebody a hand with 1 card ----------

// collects who gets the penalty
const listenPenalties = (s: Socket) => {
  const names: string[] = [];
  s.on("uno_penalty", (e: any) => names.push(e.name));
  return names;
};

test("7: the player who receives a 1-card hand must call UNO, or draws the penalty", async () => {
  const { sockets, room, setTable } = await startGame(3);
  setTable(c("top", "red", "5"), [
    [c("s", "red", "7"), c("k", "blue", "1")],
    [c("x", "green", "1"), c("y", "green", "2"), c("z", "green", "3")],
    [c("w", "green", "4"), c("w2", "green", "6")],
  ]);
  const punished = listenPenalties(sockets[2]);
  await request(sockets[0], "play_card", { cardId: "s", targetId: sockets[1].id });
  assert.deepEqual(room.players[1].hand.map((k) => k.id), ["k"]);
  await sleep(GRACE + 100);
  assert.deepEqual(punished, ["P1"]);                       // not P0, who gave the card away
  assert.equal(room.players[1].hand.length, 1 + UNO_PENALTY);
  assert.equal(room.players[0].hand.length, 3);
});

test("7: the player who receives a 1-card hand and calls UNO is safe", async () => {
  const { sockets, room, setTable } = await startGame(3);
  setTable(c("top", "red", "5"), [
    [c("s", "red", "7"), c("k", "blue", "1")],
    [c("w", "green", "4"), c("w2", "green", "6")],
    [c("x", "green", "1"), c("y", "green", "2"), c("z", "green", "3")],
  ]);
  const punished = listenPenalties(sockets[0]);
  await request(sockets[0], "play_card", { cardId: "s", targetId: sockets[2].id });
  assert.equal((await request(sockets[2], "call_uno")).ok, true);   // not their turn: allowed with 1 card
  await sleep(GRACE + 100);
  assert.deepEqual(punished, []);
  assert.equal(room.players[2].hand.length, 1);
});

test("7: an UNO called for the old hand does not count for the new one", async () => {
  const { sockets, room, setTable } = await startGame(2);
  setTable(c("top", "red", "5"), [[c("s", "red", "7"), c("k", "blue", "1")], [c("x", "green", "1")]]);
  assert.equal((await request(sockets[0], "call_uno")).ok, true);
  assert.equal((await request(sockets[1], "call_uno")).ok, true);
  const punished = listenPenalties(sockets[0]);
  await request(sockets[0], "play_card", { cardId: "s", targetId: sockets[1].id });
  assert.deepEqual(room.players.map((p) => !!p.unoCalled), [false, false]);
  assert.equal((await request(sockets[0], "call_uno")).ok, true);   // p0 calls again, p1 forgets
  await sleep(GRACE + 100);
  assert.deepEqual(punished, ["P1"]);
});

for (const count of [1, 2]) {
  test(`${count} x 0: whoever ends up with 1 card must call UNO`, async () => {
    const { sockets, room, setTable } = await startGame(3);
    const zeros = [c("z1", "red", "0"), c("z2", "blue", "0")].slice(0, count);
    setTable(c("top", "red", "5"), [
      [...zeros, c("k", "blue", "1")],
      [c("x", "green", "1"), c("x2", "green", "2")],
      [c("y", "green", "3"), c("y2", "green", "4")],
    ]);
    const punished = listenPenalties(sockets[0]);
    await request(sockets[0], "play_cards", { cardIds: zeros.map((z) => z.id) });
    assert.deepEqual(room.players[count].hand.map((k) => k.id), ["k"]);
    await sleep(GRACE + 100);
    assert.deepEqual(punished, [`P${count}`]);
  });
}

test("7: a player who is not part of the swap keeps their UNO call", async () => {
  const { sockets, room, setTable } = await startGame(3);
  setTable(c("top", "red", "5"), [
    [c("s", "red", "7"), c("k", "blue", "1"), c("k2", "blue", "2")],
    [c("x", "green", "1"), c("y", "green", "2")],
    [c("w", "green", "4")],
  ]);
  await request(sockets[2], "call_uno");
  const punished = listenPenalties(sockets[0]);
  await request(sockets[0], "play_card", { cardId: "s", targetId: sockets[1].id });
  assert.equal(room.players[2].unoCalled, true);
  await sleep(GRACE + 100);
  assert.deepEqual(punished, []);
});
