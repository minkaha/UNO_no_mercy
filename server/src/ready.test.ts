import "./testEnv"; // MUST stay first
process.env.REQUIRE_READY = "1"; // in THIS file the rule is ON
import { test, before, after } from "node:test";
import assert from "node:assert/strict";
import { AddressInfo } from "net";
import { io as Client, Socket } from "socket.io-client";
import { httpServer, io, rooms } from "./index";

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
    s.on("room_updated", (room: any) => { (s as any).lastRoom = room; });
    s.on("connect", () => resolve(s));
    s.on("connect_error", reject);
  });
}

const request = (s: Socket, event: string, data: unknown = {}): Promise<any> =>
  s.timeout(2000).emitWithAck(event, data);

// waits for a room_updated that satisfies a condition.
// It looks at the LAST one already received first: the event may have arrived before we started waiting.
const waitForRoom = (s: Socket, check: (room: any) => boolean): Promise<any> =>
  new Promise((resolve, reject) => {
    const last = (s as any).lastRoom;
    if (last && check(last)) return resolve(last);
    const timer = setTimeout(() => reject(new Error("timeout waiting for room_updated")), 3000);
    const handler = (room: any) => {
      if (check(room)) {
        clearTimeout(timer);
        s.off("room_updated", handler);
        resolve(room);
      }
    };
    s.on("room_updated", handler);
  });

async function lobbyWith(guestCount: number) {
  const host = await connect();
  const created = await request(host, "create_room", { name: "Host" });
  const guests: Socket[] = [];
  for (let i = 0; i < guestCount; i++) {
    const g = await connect();
    assert.equal((await request(g, "join_room", { code: created.code, name: "G" + i })).ok, true);
    guests.push(g);
  }
  return { host, guests, code: created.code as string };
}

test("ready: the host is always ready, guests start as not ready", async () => {
  const { host, guests } = await lobbyWith(1);
  const room = await waitForRoom(host, (r) => r.players.length === 2);
  assert.equal(room.players[0].ready, true);
  assert.equal(room.players[1].ready, false);
  void guests;
});

test("start_game: refused until every guest is ready", async () => {
  const { host, guests } = await lobbyWith(2);
  const refused = await request(host, "start_game");
  assert.equal(refused.ok, false);
  assert.match(refused.error, /2 players/);

  assert.equal((await request(guests[0], "set_ready", { ready: true })).ok, true);
  const half = await request(host, "start_game");
  assert.equal(half.ok, false);
  assert.match(half.error, /1 player to be ready/);

  assert.equal((await request(guests[1], "set_ready", { ready: true })).ok, true);
  assert.equal((await request(host, "start_game")).ok, true);
});

test("set_ready: a guest can change their mind, and everybody sees it", async () => {
  const { host, guests } = await lobbyWith(1);
  await request(guests[0], "set_ready", { ready: true });
  const ready = await waitForRoom(host, (r) => r.players[1]?.ready === true);
  assert.equal(ready.players[1].ready, true);

  await request(guests[0], "set_ready", { ready: false });
  const notReady = await waitForRoom(host, (r) => r.players[1]?.ready === false);
  assert.equal(notReady.players[1].ready, false);
});

test("set_ready: not allowed once the game started", async () => {
  const { host, guests } = await lobbyWith(1);
  await request(guests[0], "set_ready", { ready: true });
  assert.equal((await request(host, "start_game")).ok, true);
  const late = await request(guests[0], "set_ready", { ready: false });
  assert.equal(late.ok, false);
});

test("play_again: guests have to be ready again", async () => {
  const { host, guests, code } = await lobbyWith(1);
  await request(guests[0], "set_ready", { ready: true });
  assert.equal((await request(host, "start_game")).ok, true);

  rooms.get(code)!.winnerId = host.id as string;   // pretend the game is over
  assert.equal((await request(host, "play_again")).ok, true);

  const room = await waitForRoom(host, (r) => r.players.length === 2);
  assert.equal(room.players[0].ready, true);    // host: always
  assert.equal(room.players[1].ready, false);   // guest: has to press again
  assert.equal((await request(host, "start_game")).ok, false);
});

test("a new host is ready automatically", async () => {
  const { host, guests } = await lobbyWith(2);
  const watcher = guests[1];
  host.disconnect();                              // lobby: the host leaves, the earliest guest takes over
  const room = await waitForRoom(watcher, (r) => r.players.length === 2);
  assert.equal(room.hostId, guests[0].id);
  assert.equal(room.players.find((p: any) => p.id === room.hostId).ready, true);
});