import "./simEnv"; // MUST stay first: long turn timer, so a slow computer never causes a timeout here
import { test, before, after } from "node:test";
import assert from "node:assert/strict";
import { startServer, stopServer, startGame, request, waitUntil, card } from "./harness";

// Several cards in one play ("play_cards"), through the network like the real phones.

before(startServer);
after(stopServer);

const top = () => card("top", "red", "5");
const keep = (p: string) => [card(`${p}1`, "yellow", "1"), card(`${p}2`, "yellow", "2")];

// who plays after p0 throws `count` skips with `players` players
for (const [players, count, next] of [[2, 3, 0], [3, 2, 0], [3, 3, 2], [3, 4, 0], [3, 5, 2], [4, 4, 2], [4, 5, 3], [4, 6, 0], [4, 7, 2]]) {
  test(`${count} skips with ${players} players: p${next} plays`, async () => {
    const { phones, room, setTable } = await startGame(players);
    const skips = Array.from({ length: count }, (_, i) => card(`s${i}`, "red", "skip"));
    setTable(top(), [[...skips, ...keep("a")], ...phones.slice(1).map((_, i) => keep(`h${i}`))]);

    assert.equal((await request(phones[0], "play_cards", { cardIds: skips.map((s) => s.id) })).ok, true);
    assert.equal(room.currentTurnId, phones[next].socket.id);
    await waitUntil(() => phones.every((p) => p.state.currentTurnId === phones[next].socket.id), "every phone to show the right turn");
  });
}

test("two reverses cancel out: same direction, the next player plays", async () => {
  const { phones, room, setTable } = await startGame(3);
  setTable(top(), [[card("r1", "red", "reverse"), card("r2", "blue", "reverse"), ...keep("a")], keep("b"), keep("c")]);
  await request(phones[0], "play_cards", { cardIds: ["r1", "r2"] });
  assert.equal(room.direction, 1);
  assert.equal(room.currentTurnId, phones[1].socket.id);
});

test("two reverses with 2 players: the thrower plays again", async () => {
  const { phones, room, setTable } = await startGame(2);
  setTable(top(), [[card("r1", "red", "reverse"), card("r2", "blue", "reverse"), ...keep("a")], keep("b")]);
  await request(phones[0], "play_cards", { cardIds: ["r1", "r2"] });
  assert.equal(room.currentTurnId, phones[0].socket.id);
});

test("two wild +6 need ONE color and add up to 12", async () => {
  const { phones, room, setTable } = await startGame(3);
  setTable(top(), [[card("w1", "wild", "wild_draw6"), card("w2", "wild", "wild_draw6"), ...keep("a")], keep("b"), keep("c")]);
  assert.equal((await request(phones[0], "play_cards", { cardIds: ["w1", "w2"] })).ok, false);
  assert.equal(room.players[0].hand.length, 4);              // refused: nothing moved

  assert.equal((await request(phones[0], "play_cards", { cardIds: ["w1", "w2"], chosenColor: "green" })).ok, true);
  assert.equal(room.pendingDraw, 12);
  assert.equal(room.currentColor, "green");
  const reply = await request(phones[1], "draw_card");
  assert.equal(reply.drawn.length, 12);
  assert.equal(room.currentTurnId, phones[2].socket.id);     // the victim loses the turn
});

test("two +2 can be stacked together on a pending +2", async () => {
  const { phones, room, setTable } = await startGame(3);
  setTable(top(), [
    [card("p", "red", "draw2"), ...keep("a")],
    [card("d1", "blue", "draw2"), card("d2", "green", "draw2"), ...keep("b")],
    keep("c"),
  ]);
  await request(phones[0], "play_card", { cardId: "p" });
  assert.equal((await request(phones[1], "play_cards", { cardIds: ["d1", "d2"] })).ok, true);
  assert.equal(room.pendingDraw, 6);
  assert.equal(room.currentTurnId, phones[2].socket.id);
});

test("two 0s rotate the hands twice and the turn moves once", async () => {
  const { phones, room, setTable } = await startGame(3);
  setTable(top(), [[card("z1", "red", "0"), card("z2", "blue", "0"), ...keep("a")], keep("b"), keep("c")]);
  await request(phones[0], "play_cards", { cardIds: ["z1", "z2"] });
  assert.deepEqual(room.players.map((p) => p.hand[0].id), ["b1", "c1", "a1"]);
  assert.equal(room.currentTurnId, phones[1].socket.id);
  await waitUntil(() => phones[0].state.yourHand[0].id === "b1", "p0 to see the new hand");
});

test("two discard_all of the same color empty that color and the turn moves once", async () => {
  const { phones, room, setTable } = await startGame(3);
  setTable(top(), [
    [card("all1", "red", "discard_all"), card("all2", "red", "discard_all"), card("r", "red", "1"), ...keep("a")],
    keep("b"), keep("c"),
  ]);
  await request(phones[0], "play_cards", { cardIds: ["all1", "all2"] });
  assert.equal(room.players[0].hand.length, 2);
  assert.ok(room.discardPile.some((c) => c.id === "r"));
  assert.equal(room.currentTurnId, phones[1].socket.id);
});

test("two skip_everyone: the thrower plays again", async () => {
  const { phones, room, setTable } = await startGame(4);
  setTable(top(), [[card("e1", "red", "skip_everyone"), card("e2", "blue", "skip_everyone"), ...keep("a")], keep("b"), keep("c"), keep("d")]);
  await request(phones[0], "play_cards", { cardIds: ["e1", "e2"] });
  assert.equal(room.currentTurnId, phones[0].socket.id);
});

test("cards that cannot be thrown together are refused and stay in the hand", async () => {
  const { phones, room, setTable } = await startGame(3);
  const hand = [
    card("r3", "red", "3"), card("r4", "red", "4"),
    card("da", "red", "discard_all"), card("db", "blue", "discard_all"),
    card("w1", "wild", "wild_color_roulette"), card("w2", "wild", "wild_color_roulette"),
    card("v1", "wild", "wild_reverse_draw4"), card("v2", "wild", "wild_reverse_draw4"),
  ];
  setTable(top(), [hand, keep("b"), keep("c")]);
  for (const cardIds of [["r3", "r4"], ["da", "db"], ["w1", "w2"], ["v1", "v2"], ["r3", "r3"], ["r3", "b1"], [], "r3", undefined]) {
    const reply = await request(phones[0], "play_cards", { cardIds, chosenColor: "red" });
    assert.equal(reply.ok, false, JSON.stringify(cardIds));
  }
  assert.equal(room.players[0].hand.length, hand.length);
  assert.equal(room.currentTurnId, phones[0].socket.id);
});

test("only the player whose turn it is can throw several cards, and not after the game is over", async () => {
  const { phones, room, setTable } = await startGame(2);
  setTable(top(), [[card("a", "red", "3")], [card("x", "red", "4"), card("y", "blue", "4"), card("z", "blue", "8")]]);
  assert.equal((await request(phones[1], "play_cards", { cardIds: ["x", "y"] })).ok, false);
  await request(phones[0], "play_card", { cardId: "a" });           // p0 wins
  room.currentTurnId = phones[1].socket.id!;
  assert.equal((await request(phones[1], "play_cards", { cardIds: ["x", "y"] })).ok, false);
  assert.equal(room.players[1].hand.length, 3);
});
