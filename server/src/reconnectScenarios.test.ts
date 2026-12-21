import "./testEnv"; // MUST stay first: TURN_MS 400, RECONNECT_MS 700
import { test, before, after } from "node:test";
import assert from "node:assert/strict";
import {
  startServer, stopServer, startGame, connect, request, loseConnection, waitUntil, sleep, card, rooms,
} from "./harness";

// Scenarios that reconnect.test.ts does not cover.

before(startServer);
after(stopServer);

const rejoin = async (code: string, token: string) => {
  const phone = await connect();
  phone.token = token;
  const reply = await request(phone, "rejoin_room", { code, token });
  return { phone, reply };
};

const top = () => card("top", "red", "5");
const hand = (prefix: string) => [card(`${prefix}1`, "red", "1"), card(`${prefix}2`, "blue", "2"), card(`${prefix}3`, "blue", "3")];

test("rejoin on your own turn: it is still your turn and you can play", async () => {
  const { code, phones, room, setTable } = await startGame(3);
  setTable(top(), [hand("a"), hand("b"), hand("c")]);

  loseConnection(phones[0]);
  await waitUntil(() => !!room.players[0].disconnected, "disconnect");
  const { phone, reply } = await rejoin(code, phones[0].token);
  assert.equal(reply.started, true);

  await waitUntil(() => !!phone.state, "state after rejoin");
  assert.equal(phone.state.currentTurnId, phone.socket.id);
  assert.deepEqual(phone.state.playableCardIds, ["a1"]);
  assert.equal((await request(phone, "play_card", { cardId: "a1" })).ok, true);
});

test("turn timeout while offline: draws 1 card, the turn passes, the seat is kept", async () => {
  const { phones, room, setTable } = await startGame(3);
  setTable(top(), [hand("a"), hand("b"), hand("c")]);

  loseConnection(phones[0]);
  await waitUntil(() => room.currentTurnId === room.players[1].id, "turn timeout", 1500);

  assert.equal(room.players.length, 3);
  assert.equal(room.players[0].hand.length, 4);
  assert.equal(room.players[0].disconnected, true);
});

test("after the grace period the old token is refused and the cards go back to the game", async () => {
  const { code, phones, room, setTable } = await startGame(3);
  setTable(top(), [hand("a"), hand("b"), hand("c")]);

  loseConnection(phones[1]);
  await waitUntil(() => room.players.length === 2, "removal", 2000);

  assert.ok(room.setAside.some((c) => c.id === "b1"));
  const { reply } = await rejoin(code, phones[1].token);
  assert.equal(reply.ok, false);
});

test("2 players: if one never comes back, the other wins", async () => {
  const { phones } = await startGame(2);
  loseConnection(phones[1]);
  await waitUntil(() => phones[0].state.winnerId === phones[0].socket.id, "winner", 2000);
});

test("a pending draw penalty survives a reconnection", async () => {
  const { code, phones, room, setTable } = await startGame(3);
  setTable(top(), [[card("p", "red", "draw2"), ...hand("a")], hand("b"), hand("c")]);
  await request(phones[0], "play_card", { cardId: "p" });

  loseConnection(phones[1]);
  await waitUntil(() => !!room.players[1].disconnected, "disconnect");
  const { phone } = await rejoin(code, phones[1].token);
  await waitUntil(() => !!phone.state, "state after rejoin");

  assert.equal(phone.state.pendingDraw, 2);
  const drawn = await request(phone, "draw_card");
  assert.equal(drawn.drawn.length, 2);
});

test("roulette victim drops while choosing, rejoins and can still choose", async () => {
  const { code, phones, room, setTable } = await startGame(3);
  setTable(top(), [[card("r", "wild", "wild_color_roulette"), ...hand("a")], hand("b"), hand("c")]);
  await request(phones[0], "play_card", { cardId: "r" });

  loseConnection(phones[1]);
  await waitUntil(() => !!room.players[1].disconnected, "disconnect");
  const { phone } = await rejoin(code, phones[1].token);

  assert.equal(room.roulette?.victimId, phone.socket.id);
  assert.equal((await request(phone, "choose_roulette_color", { color: "red" })).ok, true);
});

test("rejoin while the old socket still looks alive (phone switched network)", async () => {
  const { code, phones, room } = await startGame(3);
  const { phone, reply } = await rejoin(code, phones[1].token);

  assert.equal(reply.ok, true);
  await waitUntil(() => !phones[1].socket.connected, "old socket to be closed");
  assert.equal(room.players.length, 3);
  assert.equal(room.players[1].id, phone.socket.id);
  assert.ok(!room.players[1].disconnected);
});

test("rejoining cancels the removal timer, even after several drops", async () => {
  const { code, phones, room } = await startGame(3);
  let current = phones[1];
  for (let i = 0; i < 2; i++) {
    loseConnection(current);
    await waitUntil(() => !!room.players[1].disconnected, "disconnect");
    current = (await rejoin(code, phones[1].token)).phone;
  }
  await sleep(900); // longer than the grace period
  assert.equal(room.players.length, 3);
});

test("everybody loses connection and never comes back: the room is deleted", async () => {
  const { code, phones } = await startGame(3);
  phones.forEach(loseConnection);
  await waitUntil(() => !rooms.has(code), "room cleanup", 2500);
});

test("in the lobby there is no grace period", async () => {
  const host = await connect();
  const guest = await connect();
  const { code } = await request(host, "create_room", { name: "H" });
  const { token } = await request(guest, "join_room", { code, name: "G" });

  loseConnection(guest);
  await waitUntil(() => rooms.get(code)!.players.length === 1, "removal");
  assert.equal((await rejoin(code, token)).reply.ok, false);
});
