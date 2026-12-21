// Shared helpers for the socket tests. It reads TURN_MS & co. through index.ts,
// so every test file must import testEnv / simEnv BEFORE this file.
import assert from "node:assert/strict";
import { AddressInfo } from "net";
import { io as Client, Socket } from "socket.io-client";
import { httpServer, io, rooms } from "./index";

export { rooms };

let url = "";
const clients: Socket[] = [];

export async function startServer() {
  await new Promise<void>((res) => httpServer.listen(0, res)); // random free port
  url = `http://localhost:${(httpServer.address() as AddressInfo).port}`;
}

export function stopServer() {
  clients.forEach((c) => c.disconnect());
  io.close();
}

export const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms));
export const card = (id: string, color: any, value: any) => ({ id, color, value });

export async function waitUntil(check: () => boolean, what: string, ms = 3000) {
  const end = Date.now() + ms;
  while (!check()) {
    if (Date.now() > end) assert.fail(`timed out waiting for: ${what}`);
    await sleep(2);
  }
}

// One fake phone: its socket, its secret token and the last game state it received.
export type Phone = { socket: Socket; name: string; token: string; state: any };

export function connect(name = "P"): Promise<Phone> {
  return new Promise((resolve, reject) => {
    const socket = Client(url, { forceNew: true, reconnection: false });
    clients.push(socket);
    const phone: Phone = { socket, name, token: "", state: null };
    socket.on("game_started", (s) => (phone.state = s));
    socket.on("game_updated", (s) => (phone.state = s));
    socket.on("connect", () => resolve(phone));
    socket.on("connect_error", reject);
  });
}

export const request = (p: Phone, event: string, data: unknown = {}): Promise<any> =>
  p.socket.timeout(2000).emitWithAck(event, data);

// A REAL connection loss (socket.disconnect() counts as leaving on purpose).
export const loseConnection = (p: Phone) => (p.socket.io as any).engine.close();

// create + join + (ready) + start, exactly like real clients do
export async function startGame(n: number) {
  const phones: Phone[] = [];
  for (let i = 0; i < n; i++) phones.push(await connect(`P${i}`));

  const created = await request(phones[0], "create_room", { name: "P0" });
  assert.equal(created.ok, true);
  phones[0].token = created.token;

  for (let i = 1; i < n; i++) {
    const joined = await request(phones[i], "join_room", { code: created.code, name: `P${i}` });
    assert.equal(joined.ok, true);
    phones[i].token = joined.token;
    assert.equal((await request(phones[i], "set_ready", { ready: true })).ok, true);
  }

  assert.equal((await request(phones[0], "start_game")).ok, true);
  await waitUntil(() => phones.every((p) => p.state), "game_started on every phone");

  const code = created.code as string;
  const room = rooms.get(code)!;

  // lets a test decide the top card and everybody's hand
  const setTable = (top: any, hands: any[][]) => {
    room.discardPile = [top];
    room.currentColor = top.color;
    hands.forEach((h, i) => (room.players[i].hand = h));
  };

  return { code, phones, room, setTable };
}
