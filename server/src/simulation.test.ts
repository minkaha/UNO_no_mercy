import "./simEnv"; // MUST stay first
import { test, before, after } from "node:test";
import assert from "node:assert/strict";
import {
  Phone, startServer, stopServer, startGame, connect, request, loseConnection, waitUntil, rooms,
} from "./harness";
import { Room, MERCY_LIMIT } from "./room";

// ---------- FULL GAME SIMULATION ----------
// Bots play whole games through the real socket API, using only what a phone receives.
// After every move we check that nothing got lost or leaked.
//
// Games are random but repeatable: a failing game prints its seed.
// Run one seed with:  SIM_SEED=1234 npx tsx --test src/simulation.test.ts

before(startServer);
after(stopServer);

const COLORS = ["red", "yellow", "green", "blue"];
const MAX_MOVES = 3000;

function seedRandom(seed: number) {
  let a = seed >>> 0;
  Math.random = () => {                       // mulberry32
    a = (a + 0x6d2b79f5) | 0;
    let t = Math.imul(a ^ (a >>> 15), 1 | a);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}
const pick = <T>(items: T[]): T => items[Math.floor(Math.random() * items.length)];
const ids = (cards: any[]) => cards.map((c) => c.id).join(",");

// has this phone received the CURRENT state of the server?
function inSync(phone: Phone, room: Room): boolean {
  const s = phone.state;
  const me = room.players.find((p) => p.id === phone.socket.id);
  if (!s || !me) return false;
  return (
    ids(s.yourHand) === ids(me.hand) &&
    s.currentTurnId === room.currentTurnId &&
    s.topCard.id === room.discardPile[room.discardPile.length - 1].id &&
    s.drawPileCount === room.drawPile.length &&
    s.winnerId === room.winnerId &&
    !!s.roulette === !!room.roulette &&
    s.players.every(
      (p: any, i: number) => p.id === room.players[i].id && p.cardCount === room.players[i].hand.length
    )
  );
}

function checkInvariants(room: Room, phones: Phone[]) {
  const all = [
    ...room.drawPile,
    ...room.discardPile,
    ...room.setAside,
    ...room.players.flatMap((p) => p.hand),
    ...(room.roulette?.revealed ?? []),
  ];
  assert.equal(all.length, 168, "cards were lost or duplicated");
  assert.equal(new Set(all.map((c) => c.id)).size, 168, "the same card is in two places");

  for (const p of room.players) assert.ok(p.hand.length < MERCY_LIMIT, "Mercy rule not applied");

  if (!room.winnerId) {
    const current = room.players.find((p) => p.id === room.currentTurnId);
    assert.ok(current && !current.eliminated, "the turn belongs to nobody (or to an eliminated player)");
  }

  for (const phone of phones) {
    for (const p of phone.state.players) assert.equal(p.hand, undefined, "a hand leaked to other players");
    if (phone.state.currentTurnId !== phone.socket.id) {
      assert.deepEqual(phone.state.playableCardIds, []);
    }
  }
}

async function sync(phones: Phone[], room: Room) {
  await waitUntil(() => phones.every((p) => inSync(p, room)), "all phones to receive the new state");
}

// drop one phone and bring it back with a new socket, like a phone losing wifi
async function dropAndRejoin(phones: Phone[], i: number, room: Room) {
  const old = phones[i];
  const seat = room.players.find((p) => p.id === old.socket.id)!;
  loseConnection(old);
  await waitUntil(() => !!seat.disconnected, "server to notice the lost connection");

  const fresh = await connect(old.name);
  fresh.token = old.token;
  const reply = await request(fresh, "rejoin_room", { code: room.code, token: old.token });
  assert.equal(reply.ok, true, reply.error);
  phones[i] = fresh;
}

async function playOneMove(phones: Phone[], room: Room) {
  if (room.roulette) {
    const victim = phones.find((p) => p.socket.id === room.roulette!.victimId)!;
    const reply = await request(victim, "choose_roulette_color", { color: pick(COLORS) });
    assert.equal(reply.ok, true, reply.error);
    await waitUntil(() => !room.roulette, "the roulette to finish");
    return;
  }

  const phone = phones.find((p) => p.socket.id === room.currentTurnId)!;
  const state = phone.state;
  const playable: string[] = state.playableCardIds;

  if (playable.length === 0) {
    const reply = await request(phone, "draw_card");
    assert.equal(reply.ok, true, reply.error);
    return;
  }

  const cardId = pick(playable);
  const chosen = state.yourHand.find((c: any) => c.id === cardId);
  const targets = state.players.filter((p: any) => !p.eliminated && p.id !== phone.socket.id);
  const options = { chosenColor: pick(COLORS), targetId: pick<any>(targets).id };

  // sometimes throw several cards with the same value
  const twins = state.yourHand.filter(
    (c: any) => c.id !== chosen.id && c.value === chosen.value &&
      !["wild_color_roulette", "wild_reverse_draw4"].includes(c.value) &&
      (c.value !== "discard_all" || c.color === chosen.color)
  );
  const reply = twins.length > 0 && Math.random() < 0.5
    ? await request(phone, "play_cards", { cardIds: [chosen.id, ...twins.map((c: any) => c.id)], ...options })
    : await request(phone, "play_card", { cardId: chosen.id, ...options });
  assert.equal(reply.ok, true, `${chosen.color} ${chosen.value}: ${reply.error}`);

  const me = room.players.find((p) => p.id === phone.socket.id)!;
  if (!room.winnerId && me.hand.length === 1) await request(phone, "call_uno");
}

async function playToTheEnd(phones: Phone[], room: Room, dropEvery = 0) {
  let moves = 0;
  await sync(phones, room);

  while (!room.winnerId) {
    assert.ok(++moves <= MAX_MOVES, `the game did not finish in ${MAX_MOVES} moves`);

    // every now and then somebody who is NOT playing tries to: must be refused
    if (moves % 10 === 0 && !room.roulette) {
      const other = phones.find((p) => p.socket.id !== room.currentTurnId)!;
      assert.equal((await request(other, "draw_card")).ok, false);
    }
    if (dropEvery && moves % dropEvery === 0) {
      await dropAndRejoin(phones, Math.floor(Math.random() * phones.length), room);
      await sync(phones, room);
    }

    await playOneMove(phones, room);
    await sync(phones, room);
    checkInvariants(room, phones);
  }

  const winner = room.players.find((p) => p.id === room.winnerId)!;
  const standing = room.players.filter((p) => !p.eliminated);
  assert.ok(winner.hand.length === 0 || standing.length === 1, "winner without a reason to win");
  assert.equal(room.turnTimer, null, "turn timer still running after the game");
  return moves;
}

const fixedSeed = Number(process.env.SIM_SEED) || 0;
const seeds = fixedSeed ? [fixedSeed] : [11, 222, 3333];

for (const players of [2, 3, 4, 6]) {
  for (const seed of seeds) {
    test(`full game: ${players} players, seed ${seed}`, async (t) => {
      seedRandom(seed);
      const { phones, room } = await startGame(players);
      const moves = await playToTheEnd(phones, room);
      t.diagnostic(`finished in ${moves} moves`);
    });
  }
}

test("full game with players losing connection and rejoining all the time", async () => {
  seedRandom(fixedSeed || 4444);
  const { phones, room } = await startGame(4);
  await playToTheEnd(phones, room, 3);
});

test("two games in a row in the same room (play again)", async () => {
  seedRandom(fixedSeed || 5555);
  const { code, phones, room } = await startGame(3);
  await playToTheEnd(phones, room);

  assert.equal((await request(phones[0], "play_again")).ok, true);
  assert.equal((await request(phones[0], "start_game")).ok, false, "guests must be ready again");
  for (const p of phones.slice(1)) await request(p, "set_ready", { ready: true });
  phones.forEach((p) => (p.state = null));
  assert.equal((await request(phones[0], "start_game")).ok, true);
  await waitUntil(() => phones.every((p) => p.state), "the second game to start");

  assert.equal(rooms.get(code), room);
  await playToTheEnd(phones, room);
});
