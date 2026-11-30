import { test } from "node:test";
import assert from "node:assert/strict";
import { buildDeck, shuffle, dealGame, HAND_SIZE, Player } from "./deck";

function makePlayers(n: number): Player[] {
  return Array.from({ length: n }, (_, i) => ({ id: `p${i}`, name: `P${i}`, hand: [] }));
}

// ---------- CARD COUNT ----------

test("the deck has 168 cards", () => {
  assert.equal(buildDeck().length, 168);
});

test("every card has a unique id", () => {
  const ids = buildDeck().map((c) => c.id);
  assert.equal(new Set(ids).size, 168);
});

test("deck composition: 80 numbers, 64 colored actions, 24 wilds", () => {
  const deck = buildDeck();
  const isNumber = (v: string) => /^[0-9]$/.test(v);
  const numbers = deck.filter((c) => isNumber(c.value)).length;
  const wilds = deck.filter((c) => c.color === "wild").length;
  assert.equal(numbers, 80);
  assert.equal(wilds, 24);
  assert.equal(deck.length - numbers - wilds, 64);
});

test("each color has 36 cards and two copies of every number", () => {
  const deck = buildDeck();
  for (const color of ["red", "yellow", "green", "blue"]) {
    assert.equal(deck.filter((c) => c.color === color).length, 36);
    for (let n = 0; n <= 9; n++) {
      const copies = deck.filter((c) => c.color === color && c.value === String(n)).length;
      assert.equal(copies, 2, `${color} ${n}`);
    }
  }
});

test("special cards: right amount of each", () => {
  const deck = buildDeck();
  const count = (value: string) => deck.filter((c) => c.value === value).length;
  assert.equal(count("skip"), 12);
  assert.equal(count("reverse"), 12);
  assert.equal(count("draw2"), 12);
  assert.equal(count("discard_all"), 12);
  assert.equal(count("skip_everyone"), 8);
  assert.equal(count("draw4"), 8);
  assert.equal(count("wild_reverse_draw4"), 8);
  assert.equal(count("wild_color_roulette"), 8);
  assert.equal(count("wild_draw6"), 4);
  assert.equal(count("wild_draw10"), 4);
});

// ---------- SHUFFLE ----------

test("shuffle keeps exactly the same cards", () => {
  const deck = buildDeck();
  const shuffled = shuffle(deck);
  assert.equal(shuffled.length, deck.length);
  const sortedIds = (cards: typeof deck) => cards.map((c) => c.id).sort();
  assert.deepEqual(sortedIds(shuffled), sortedIds(deck));
});

test("shuffle does not modify the original array", () => {
  const original = [1, 2, 3, 4, 5, 6, 7, 8, 9, 10];
  const copy = [...original];
  const result = shuffle(original);
  assert.deepEqual(original, copy);
  assert.notEqual(result, original); // a new array, not the same one
});

test("shuffle actually changes the order", () => {
  const deck = buildDeck();
  const shuffled = shuffle(deck);
  // the chance of identical order with 168 cards is practically zero
  assert.notDeepEqual(shuffled.map((c) => c.id), deck.map((c) => c.id));
});

test("two shuffles give different results", () => {
  const deck = buildDeck();
  const a = shuffle(deck).map((c) => c.id);
  const b = shuffle(deck).map((c) => c.id);
  assert.notDeepEqual(a, b);
});

test("shuffle is fair: all 6 orders of 3 items appear about equally", () => {
  const counts = new Map<string, number>();
  const runs = 6000;
  for (let i = 0; i < runs; i++) {
    const key = shuffle([1, 2, 3]).join("");
    counts.set(key, (counts.get(key) ?? 0) + 1);
  }
  assert.equal(counts.size, 6);
  for (const [order, n] of counts) {
    // expected ~1000 each; the margin is very wide to avoid random failures
    assert.ok(n > 700 && n < 1300, `order ${order} appeared ${n} times`);
  }
});

// ---------- DEALING ----------

test("dealGame gives 7 cards to each player", () => {
  const players = makePlayers(4);
  dealGame(players);
  for (const p of players) assert.equal(p.hand.length, HAND_SIZE);
});

test("dealGame works with the minimum and maximum number of players", () => {
  for (const n of [2, 6]) {
    const players = makePlayers(n);
    const { drawPile } = dealGame(players);
    for (const p of players) assert.equal(p.hand.length, 7);
    assert.equal(drawPile.length, 168 - n * 7 - 1);
  }
});

test("dealGame: no duplicate cards anywhere, and no card is lost", () => {
  const players = makePlayers(6);
  const { drawPile, discardPile } = dealGame(players);
  const all = [...players.flatMap((p) => p.hand), ...drawPile, ...discardPile];
  assert.equal(all.length, 168);
  assert.equal(new Set(all.map((c) => c.id)).size, 168);
});

test("dealGame: the first discarded card is a plain number (not 0, not 7)", () => {
  for (let i = 0; i < 200; i++) {   // repeated because the deck is random
    const { discardPile } = dealGame(makePlayers(2));
    assert.equal(discardPile.length, 1);
    assert.match(discardPile[0].value, /^[1-689]$/);
    assert.notEqual(discardPile[0].color, "wild");
  }
});

test("dealGame: two games deal different hands", () => {
  const a = makePlayers(2);
  const b = makePlayers(2);
  dealGame(a);
  dealGame(b);
  assert.notDeepEqual(a[0].hand.map((c) => c.id), b[0].hand.map((c) => c.id));
});