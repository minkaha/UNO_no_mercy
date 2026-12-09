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