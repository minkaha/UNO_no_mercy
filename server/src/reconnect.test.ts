import "./testEnv"; // MUST stay first: shorter timers for the tests
import { test, before, after} from "node:test";
import assert from "node:assert/strict";
import { AddressInfo } from "net";
import { io as Client, Socket } from "socket.io-client";
import { httpServer, io, rooms } from "./index";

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

// waits for a game_updated that satisfies a condition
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

const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms));
const c = (id: string, color: any, value: any) => ({ id, color, value });

// Simulates a REAL connection loss (the server sees "transport close").
// socket.disconnect() would NOT work: the server treats it as leaving on purpose.
const loseConnection = (s: Socket) => (s.io as any).engine.close();

// starts a game with n players and remembers everybody's token
async function startGame(n: number) {
  const sockets: Socket[] = [];
  const tokens: string[] = [];
  for (let i = 0; i < n; i++) sockets.push(await connect());
  const created = await request(sockets[0], "create_room", { name: "P0" });
  tokens.push(created.token);
  for (let i = 1; i < n; i++) {
    const joined = await request(sockets[i], "join_room", { code: created.code, name: `P${i}` });
    tokens.push(joined.token);
  }
  await request(sockets[0], "start_game");
  const room = rooms.get(created.code)!;
  // lets the test decide the top card and everybody's hand
  const setTable = (top: any, hands: any[][]) => {
    room.discardPile = [top];
    room.currentColor = top.color;
    hands.forEach((h, i) => (room.players[i].hand = h));
  };
  return { code: created.code as string, sockets, tokens, room, setTable };
}

test("lost connection during a game: the player keeps their seat and cards", async () => {
  const { sockets, room, setTable } = await startGame(3);
  setTable(c("top", "red", "5"), [[c("a", "red", "1")], [c("x", "blue", "2"), c("y", "blue", "3")], [c("z", "blue", "4")]]);

  const state = waitForState(sockets[0], (st) => st.players.some((p: any) => p.connected === false));
  loseConnection(sockets[1]);
  const st = await state;

  assert.equal(st.players.length, 3);              // nobody was removed
  assert.equal(st.players[1].connected, false);    // the others see who dropped
  assert.equal(st.players[1].cardCount, 2);        // the cards are still there
  assert.equal(room.players.length, 3);
});

test("rejoin_room: same seat, same hand, new socket id", async () => {
  const { code, sockets, tokens, setTable } = await startGame(3);
  setTable(c("top", "red", "5"), [[c("a", "red", "1")], [c("x", "blue", "2"), c("y", "blue", "3")], [c("z", "blue", "4")]]);
  const oldId = sockets[1].id;

  const gone = waitForState(sockets[0], (st) => st.players[1].connected === false);
  loseConnection(sockets[1]);
  await gone;

  const fresh = await connect();                                   // a new connection = a new socket id
  const back = waitForState(fresh, () => true);                    // register BEFORE rejoining
  const reply = await request(fresh, "rejoin_room", { code, token: tokens[1] });
  assert.equal(reply.ok, true);

  const st = await back;
  assert.deepEqual(st.yourHand.map((x: any) => x.id), ["x", "y"]); // the private hand is back
  assert.equal(st.players[1].id, fresh.id);
  assert.notEqual(fresh.id, oldId);
  assert.equal(st.players[1].connected, true);
});

// TEST 1: if a player drops and never returns, they are removed after the grace period.
test("grace period over: a player who never comes back is removed", async () => {
  // 3 fake players in a running game
  const { sockets, room, setTable } = await startGame(3);
  // rig the game so the state is predictable (hands don't matter much here)
  setTable(c("top", "red", "5"), [[c("a", "red", "1")], [c("x", "blue", "2")], [c("z", "blue", "4")]]);

  // player 0 listens until the server reports only 2 players left.
  // This must happen AFTER the grace period (RECONNECT_MS is 700 ms in tests, 60 s for real).
  const gone = waitForState(sockets[0], (st) => st.players.length === 2);

  // player 1's connection dies (like losing wifi)
  loseConnection(sockets[1]);

  // wait until the server removes them
  const st = await gone;

  assert.equal(st.players.length, 2);    // what the other players are told
  assert.equal(room.players.length, 2);  // what the server actually stores
});

// TEST 2: only the real owner of the seat can come back (the token is the secret).
test("rejoin_room: a wrong token is rejected and the seat stays reserved", async () => {
  // tokens[i] is the secret that player i received when they joined
  const { code, sockets, tokens, room, setTable } = await startGame(3);
  setTable(c("top", "red", "5"), [[c("a", "red", "1")], [c("x", "blue", "2")], [c("z", "blue", "4")]]);

  // wait until the server marks player 1 as "connected: false"
  const gone = waitForState(sockets[0], (st) => st.players[1].connected === false);
  loseConnection(sockets[1]);
  await gone;

  // someone else tries to take the seat with a made-up token -> must be refused
  const intruder = await connect();
  const bad = await request(intruder, "rejoin_room", { code, token: "not-the-token" });
  assert.equal(bad.ok, false);
  // the seat is still waiting for the real player
  assert.equal(room.players[1].disconnected, true);

  // the real player comes back with their real token -> accepted
  const real = await connect();
  const good = await request(real, "rejoin_room", { code, token: tokens[1] });
  assert.equal(good.ok, true);
});

// TEST 3: pressing Leave is different from losing connection: no waiting, removed immediately.
test("leave_room during a game removes the player at once (no grace period)", async () => {
  const { sockets, room, setTable } = await startGame(3);
  setTable(c("top", "red", "5"), [[c("a", "red", "1")], [c("x", "blue", "2")], [c("z", "blue", "4")]]);

  // player 1 deliberately leaves
  await request(sockets[1], "leave_room");

  assert.equal(room.players.length, 2);                    // gone immediately
  assert.ok(room.players.every((p) => !p.disconnected));   // nobody is left "waiting to reconnect"
});

test("host loses connection: another player becomes host at once, the old host returns as a normal player", async () => {
  const { code, sockets, tokens, room, setTable } = await startGame(3);
  setTable(c("top", "red", "5"), [[c("a", "red", "1")], [c("x", "blue", "2")], [c("z", "blue", "4")]]);

  const gone = waitForState(sockets[1], (st) => st.players[0].connected === false);
  loseConnection(sockets[0]);                 // sockets[0] is the host
  await gone;

  const oldHostSeat = room.players[0];
  assert.ok(room.hostId === sockets[1].id || room.hostId === sockets[2].id);   // not stuck on the offline host
  const newHostId = room.hostId;

  const back = await connect();
  const reply = await request(back, "rejoin_room", { code, token: tokens[0] });
  assert.equal(reply.ok, true);
  assert.equal(room.hostId, newHostId);       // the old host does not take it back
  assert.equal(oldHostSeat.id, back.id);      // but has their seat again
});