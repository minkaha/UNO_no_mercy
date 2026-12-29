import "./testEnv"; // MUST stay first: TURN_MS 400
import { test, before, after } from "node:test";
import assert from "node:assert/strict";
import { startServer, stopServer, startGame, connect, request, loseConnection, waitUntil, sleep, card, rooms } from "./harness";

// Rules that no other file checks: leaving in the middle of something, timeouts, limits.

before(startServer);
after(stopServer);

const top = () => card("top", "red", "5");
const hand = (p: string) => [card(`${p}1`, "blue", "1"), card(`${p}2`, "blue", "2"), card(`${p}3`, "blue", "3")];
const roulette = () => card("rl", "wild", "wild_color_roulette");

// ---------- the turn moves by exactly one ----------

for (const [color, value, extra] of [
  ["red", "9", {}], ["red", "0", {}], ["red", "7", { target: 2 }], ["red", "discard_all", {}],
  ["red", "draw2", {}], ["wild", "wild_draw10", { chosenColor: "blue" }],
] as [string, string, any][]) {
  test(`after a ${value} the NEXT player plays`, async () => {
    const { phones, room, setTable } = await startGame(4);
    setTable(top(), [[card("c", color, value), ...hand("a")], hand("b"), hand("c"), hand("d")]);
    const targetId = extra.target && phones[extra.target].socket.id;
    assert.equal((await request(phones[0], "play_card", { cardId: "c", ...extra, targetId })).ok, true);
    assert.equal(room.currentTurnId, phones[1].socket.id);
  });
}

// ---------- leaving in the middle of something ----------

test("the roulette victim leaves while choosing: the roulette stops and the game goes on", async () => {
  const { phones, room, setTable } = await startGame(4);
  setTable(top(), [[roulette(), ...hand("a")], hand("b"), hand("c"), hand("d")]);
  await request(phones[0], "play_card", { cardId: "rl" });
  await request(phones[1], "leave_room");

  assert.equal(room.roulette, null);
  assert.equal(room.currentTurnId, phones[2].socket.id);
  assert.equal((await request(phones[2], "draw_card")).ok, true);    // the next player is not blocked
});

test("the roulette victim leaves during the reveal: the revealed cards are not lost", async () => {
  const { phones, room, setTable } = await startGame(3);
  setTable(top(), [[roulette(), ...hand("a")], hand("b"), hand("c")]);
  room.drawPile = Array.from({ length: 20 }, (_, i) => card(`y${i}`, "yellow", "1"));
  await request(phones[0], "play_card", { cardId: "rl" });
  await request(phones[1], "choose_roulette_color", { color: "green" });
  await waitUntil(() => (room.roulette?.revealed.length ?? 0) >= 2, "two revealed cards");
  const shown = room.roulette!.revealed.map((c) => c.id);

  await request(phones[1], "leave_room");
  assert.equal(room.roulette, null);
  assert.ok(shown.every((id) => room.setAside.some((c) => c.id === id)));
  const left = room.drawPile.length;
  await sleep(100);                                                  // ROULETTE_MS is 30
  assert.equal(room.drawPile.length, left);                          // no more cards are flipped
});

test("somebody else leaves during a roulette: the victim can still choose", async () => {
  const { phones, room, setTable } = await startGame(4);
  setTable(top(), [[roulette(), ...hand("a")], hand("b"), hand("c"), hand("d")]);
  await request(phones[0], "play_card", { cardId: "rl" });
  await request(phones[3], "leave_room");
  assert.equal(room.roulette?.victimId, phones[1].socket.id);
  assert.equal((await request(phones[1], "choose_roulette_color", { color: "red" })).ok, true);
});

test("a player leaves with a penalty on them: the next player does not pay it", async () => {
  const { phones, room, setTable } = await startGame(3);
  setTable(top(), [[card("d4", "red", "draw4"), ...hand("a")], hand("b"), hand("c")]);
  await request(phones[0], "play_card", { cardId: "d4" });
  assert.equal(room.pendingDraw, 4);
  await request(phones[1], "leave_room");

  assert.equal(room.pendingDraw, 0);
  assert.equal(room.pendingType, null);
  assert.equal(room.currentTurnId, phones[2].socket.id);
  assert.equal((await request(phones[2], "draw_card")).drawn.length, 1);
});

test("a player leaves when it is NOT their turn: the turn does not move", async () => {
  const { phones, room, setTable } = await startGame(3);
  setTable(top(), [hand("a"), hand("b"), hand("c")]);
  await request(phones[2], "leave_room");
  assert.equal(room.currentTurnId, phones[0].socket.id);
  await waitUntil(() => phones[0].state.players.length === 2, "the new player list");
});

// ---------- time is up ----------

test("timeout with a penalty: the player takes all of it and loses the turn", async () => {
  const { phones, room, setTable } = await startGame(3);
  setTable(top(), [[card("d2", "red", "draw2"), ...hand("a")], hand("b"), hand("c")]);
  await request(phones[0], "play_card", { cardId: "d2" });
  await waitUntil(() => room.currentTurnId === phones[2].socket.id, "timeout of p1", 1500);
  assert.equal(room.players[1].hand.length, 3 + 2);
  assert.equal(room.pendingDraw, 0);
  assert.equal(room.pendingType, null);
});

test("timeout after drawing: no extra card, the turn just passes", async () => {
  const { phones, room, setTable } = await startGame(3);
  setTable(top(), [hand("a"), hand("b"), hand("c")]);
  await request(phones[0], "draw_card");
  await waitUntil(() => room.currentTurnId === phones[1].socket.id, "timeout of p0", 1500);
  assert.equal(room.players[0].hand.length, 3 + 1);
  assert.equal(room.hasDrawn, false);              // p1 starts from zero
});

test("every new turn gets its own full time", async () => {
  const { phones, room, setTable } = await startGame(3);
  setTable(top(), [[card("r", "red", "1"), ...hand("a")], hand("b"), hand("c")]);
  await sleep(250);
  await request(phones[0], "play_card", { cardId: "r" });
  await sleep(250);                                // 500 ms from the start, only 250 of p1's turn
  assert.equal(room.currentTurnId, phones[1].socket.id);
});

// ---------- the 25 card rule ----------

test("drawing the 25th card knocks the player out and the turn passes", async () => {
  const { phones, room, setTable } = await startGame(3);
  const big = Array.from({ length: 24 }, (_, i) => card(`big${i}`, "green", "1"));
  setTable(top(), [big, hand("b"), hand("c")]);
  await request(phones[0], "draw_card");

  assert.equal(room.players[0].eliminated, true);
  assert.equal(room.setAside.length, 25);
  assert.equal(room.winnerId, null);               // two players are still in
  assert.equal(room.currentTurnId, phones[1].socket.id);
  assert.equal((await request(phones[0], "draw_card")).ok, false);
  await waitUntil(() => phones[2].state.players[0].eliminated === true, "everybody to see who is out");
});

// ---------- rooms ----------

test("a room holds 6 players: the 7th is refused", async () => {
  const phones = [];
  for (let i = 0; i < 7; i++) phones.push(await connect());
  const { code } = await request(phones[0], "create_room", { name: "H" });
  for (let i = 1; i < 6; i++) assert.equal((await request(phones[i], "join_room", { code, name: "G" })).ok, true);
  assert.equal((await request(phones[6], "join_room", { code, name: "G" })).ok, false);
  assert.equal(rooms.get(code)!.players.length, 6);
});

test("the room code also works in lower case", async () => {
  const host = await connect(), guest = await connect();
  const { code } = await request(host, "create_room", { name: "H" });
  assert.equal((await request(guest, "join_room", { code: code.toLowerCase(), name: "G" })).ok, true);
});

test("nobody can join or start again once the game is running", async () => {
  const { code, phones, room } = await startGame(2);
  const late = await connect();
  assert.equal((await request(late, "join_room", { code, name: "L" })).ok, false);
  const before = room.players[0].hand;
  assert.equal((await request(phones[0], "start_game")).ok, false);
  assert.equal(room.players[0].hand, before);      // the cards were not dealt again
});

test("every game action is refused outside a room", async () => {
  const lonely = await connect();
  for (const event of ["set_ready", "start_game", "play_card", "play_cards", "draw_card", "choose_roulette_color", "call_uno", "play_again"]) {
    assert.equal((await request(lonely, event)).ok, false, event);
  }
});

test("the secret token and the other hands are never sent to the phones", async () => {
  const { phones } = await startGame(3);
  const other = phones[1];
  const text = JSON.stringify(phones[0].state);
  assert.ok(!text.includes(other.token));
  for (const c of other.state.yourHand) {
    if (c.id !== phones[0].state.topCard.id) assert.ok(!text.includes(`"${c.id}"`));
  }
});

test("play_again cleans up everything from the old game", async () => {
  const { phones, room, setTable } = await startGame(3);
  setTable(top(), [[card("a", "red", "1")], hand("b"), []]);
  room.players[2].eliminated = true;
  room.direction = -1;
  await request(phones[0], "call_uno");
  await request(phones[0], "play_card", { cardId: "a" });
  assert.equal((await request(phones[0], "play_again")).ok, true);

  assert.equal(room.winnerId, null);
  assert.equal(room.direction, 1);
  assert.equal(room.pendingDraw, 0);
  for (const p of room.players) {
    assert.equal(p.hand.length, 0);
    assert.ok(!p.eliminated && !p.unoCalled && !p.ready);
  }
});

// ---------- roulette and time ----------

test("the roulette victim gets a full turn to choose the color", async () => {
  const { phones, room, setTable } = await startGame(3);
  setTable(top(), [[roulette(), ...hand("a")], hand("b"), hand("c")]);
  await sleep(250);
  await request(phones[0], "play_card", { cardId: "rl" });
  await sleep(250);
  assert.equal(room.roulette?.phase, "choosing");       // the time of p0 does not count for p1
});

test("a long roulette is not interrupted by the turn timer", async () => {
  const { phones, room, setTable } = await startGame(3);
  setTable(top(), [[roulette(), ...hand("a")], hand("b"), hand("c")]);
  // 17 yellow cards, then a green one: the reveal lasts longer than TURN_MS
  room.drawPile = [card("g", "green", "1"), ...Array.from({ length: 17 }, (_, i) => card(`y${i}`, "yellow", "1"))];
  await request(phones[0], "play_card", { cardId: "rl" });
  await request(phones[1], "choose_roulette_color", { color: "green" });
  await waitUntil(() => !room.roulette, "the end of the roulette");
  assert.equal(room.players[1].hand.length, 3 + 18);
  assert.equal(room.currentTurnId, phones[2].socket.id);
});

// ---------- the host and lost connections ----------

test("the host drops: an offline player is never chosen as the new host", async () => {
  const { phones, room } = await startGame(3);
  loseConnection(phones[1]);
  await waitUntil(() => !!room.players[1].disconnected, "p1 offline");
  loseConnection(phones[0]);
  await waitUntil(() => !!room.players[0].disconnected, "p0 offline");
  assert.equal(room.hostId, phones[2].socket.id);
});

test("the host leaves and the only other player is offline: they are the host when they come back", async () => {
  const { code, phones, room } = await startGame(2);
  loseConnection(phones[1]);
  await waitUntil(() => !!room.players[1].disconnected, "p1 offline");
  await request(phones[0], "leave_room");
  assert.equal(room.players.length, 1);
  assert.equal(room.hostId, room.players[0].id);

  const back = await connect();
  assert.equal((await request(back, "rejoin_room", { code, token: phones[1].token })).ok, true);
  assert.equal(room.hostId, back.socket.id);
});

test("whoever creates a room immediately receives the lobby", async () => {
  const host = await connect();
  let lobby: any = null;
  host.socket.on("room_updated", (r) => (lobby = r));
  const { code } = await request(host, "create_room", { name: "Elisa" });
  await waitUntil(() => lobby !== null, "room_updated");
  assert.equal(lobby.code, code);
  assert.deepEqual(lobby.players, [{ id: host.socket.id, name: "Elisa", ready: true }]);
});
