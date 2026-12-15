import { test } from "node:test";
import assert from "node:assert/strict";
import { applyCardEffect } from "./effects";
import { advanceTurn, checkMercy, drawOne, giveCards } from "./room";
import { card, makeRoom } from "./testUtils";

// helper: plays `c` from p0 on a fresh room (the card is already on the discard pile, like in index.ts)
function play(room: ReturnType<typeof makeRoom>, c: ReturnType<typeof card>, opts = {}) {
  room.discardPile.push(c);
  return applyCardEffect(room, room.players[0], c, opts);
}

// ---------- skip / reverse / skip everyone ----------

test("skip: moves the turn by 2", () => {
  const room = makeRoom([[], [], []]);
  const { steps } = play(room, card("red", "skip"));
  advanceTurn(room, steps);
  assert.equal(room.currentTurnId, "p2");
});

test("skip with 2 players: the same player plays again", () => {
  const room = makeRoom([[], []]);
  advanceTurn(room, play(room, card("red", "skip")).steps);
  assert.equal(room.currentTurnId, "p0");
});

test("reverse: flips the direction (3 players)", () => {
  const room = makeRoom([[], [], []]);
  advanceTurn(room, play(room, card("red", "reverse")).steps);
  assert.equal(room.direction, -1);
  assert.equal(room.currentTurnId, "p2");
});

test("reverse with 2 players works like a skip", () => {
  const room = makeRoom([[], []]);
  advanceTurn(room, play(room, card("red", "reverse")).steps);
  assert.equal(room.currentTurnId, "p0");
});

test("skip_everyone: the player plays again", () => {
  const room = makeRoom([[], [], [], []]);
  advanceTurn(room, play(room, card("red", "skip_everyone")).steps);
  assert.equal(room.currentTurnId, "p0");
});

test("skip_everyone does not count eliminated players", () => {
  const room = makeRoom([[], [], []]);
  room.players[1].eliminated = true;
  advanceTurn(room, play(room, card("red", "skip_everyone")).steps);
  assert.equal(room.currentTurnId, "p0");
});

// ---------- draw cards ----------

test("draw2 / draw4 / draw6 / draw10 add up the penalty", () => {
  const room = makeRoom([[], [], []]);
  play(room, card("red", "draw2"));
  play(room, card("blue", "draw4"));
  play(room, card("wild", "wild_draw6"), { chosenColor: "green" });
  play(room, card("wild", "wild_draw10"), { chosenColor: "yellow" });
  assert.equal(room.pendingDraw, 22);
  assert.equal(room.pendingType, "normal");
  assert.equal(room.currentColor, "yellow");
});

test("wild_reverse_draw4 (3 players): reverses, penalty goes to the next in the new direction", () => {
  const room = makeRoom([[], [], []]);
  advanceTurn(room, play(room, card("wild", "wild_reverse_draw4"), { chosenColor: "blue" }).steps);
  assert.equal(room.direction, -1);
  assert.equal(room.currentTurnId, "p2");
  assert.equal(room.pendingDraw, 4);
  assert.equal(room.pendingType, "wrd4");
  assert.equal(room.currentColor, "blue");
});

test("wild_reverse_draw4 (2 players): the player draws 4 at once and the turn goes to the opponent", () => {
  const room = makeRoom([[card("red", "1")], [card("red", "2")]]);
  room.drawPile = Array.from({ length: 10 }, () => card("green", "3"));
  advanceTurn(room, play(room, card("wild", "wild_reverse_draw4"), { chosenColor: "blue" }).steps);
  assert.equal(room.players[0].hand.length, 5);
  assert.equal(room.pendingDraw, 0);
  assert.equal(room.pendingType, null);
  assert.equal(room.currentTurnId, "p1");
  assert.equal(room.currentColor, "blue");
});

test("stacked wild_reverse_draw4: the LAST player's color wins", () => {
  const room = makeRoom([[], [], []]);
  play(room, card("wild", "wild_reverse_draw4"), { chosenColor: "blue" });
  play(room, card("wild", "wild_reverse_draw4"), { chosenColor: "green" });
  assert.equal(room.pendingDraw, 8);
  assert.equal(room.currentColor, "green");
});

// ---------- discard all ----------

test("discard_all: discards every card of that color, under the played card", () => {
  const hand = [card("red", "1"), card("red", "9"), card("blue", "2"), card("wild", "wild_draw6")];
  const room = makeRoom([hand, []]);
  const da = card("red", "discard_all");
  play(room, da);
  assert.deepEqual(room.players[0].hand.map((c) => c.color), ["blue", "wild"]);
  assert.equal(room.discardPile[room.discardPile.length - 1].id, da.id);   // still on top
  assert.equal(room.discardPile.length, 1 + 2 + 1);                        // start + 2 reds + itself
  assert.equal(room.currentColor, "red");
});

// ---------- 7 and 0 ----------

test("7: swaps hands with the chosen player", () => {
  const mine = [card("red", "1")];
  const theirs = [card("blue", "2"), card("blue", "3")];
  const room = makeRoom([mine, [], theirs]);
  play(room, card("red", "7"), { targetId: "p2" });
  assert.deepEqual(room.players[0].hand, theirs);
  assert.deepEqual(room.players[2].hand, mine);
});

test("0: every hand moves to the next player (clockwise)", () => {
  const h = [[card("red", "1")], [card("red", "2")], [card("red", "3")]];
  const room = makeRoom([...h]);
  play(room, card("red", "0"));
  assert.deepEqual(room.players[1].hand, h[0]);
  assert.deepEqual(room.players[2].hand, h[1]);
  assert.deepEqual(room.players[0].hand, h[2]);
});

test("0: after a reverse the hands move the other way", () => {
  const h = [[card("red", "1")], [card("red", "2")], [card("red", "3")]];
  const room = makeRoom([...h], card("red", "5"), { direction: -1 });
  play(room, card("red", "0"));
  assert.deepEqual(room.players[2].hand, h[0]);
  assert.deepEqual(room.players[1].hand, h[2]);
  assert.deepEqual(room.players[0].hand, h[1]);
});

test("0: eliminated players are left out", () => {
  const h = [[card("red", "1")], [], [card("red", "3")]];
  const room = makeRoom([...h]);
  room.players[1].eliminated = true;
  play(room, card("red", "0"));
  assert.deepEqual(room.players[2].hand, h[0]);
  assert.deepEqual(room.players[0].hand, h[2]);
  assert.deepEqual(room.players[1].hand, []);
});

// ---------- roulette ----------

test("wild_color_roulette: asks the server to start the roulette and keeps the old color", () => {
  const room = makeRoom([[], []], card("red", "5"));
  const result = play(room, card("wild", "wild_color_roulette"));
  assert.equal(result.roulette, true);
  assert.equal(room.currentColor, "red");
});

// ---------- plain numbers ----------

test("a plain number only changes the color", () => {
  const room = makeRoom([[], []], card("red", "5"));
  const result = play(room, card("blue", "5"));
  assert.equal(result.steps, 1);
  assert.equal(result.roulette, undefined);
  assert.equal(room.currentColor, "blue");
});

// ---------- mercy + draw pile ----------

test("mercy: 25 cards = eliminated, cards set aside; 24 is still fine", () => {
  const big = Array.from({ length: 25 }, () => card("red", "1"));
  const ok = Array.from({ length: 24 }, () => card("red", "1"));
  const room = makeRoom([big, ok, []]);
  const out = checkMercy(room);
  assert.deepEqual(out.map((p) => p.id), ["p0"]);
  assert.equal(room.players[0].eliminated, true);
  assert.equal(room.players[0].hand.length, 0);
  assert.equal(room.setAside.length, 25);
  assert.equal(room.players[1].eliminated, undefined);
});

test("advanceTurn skips eliminated players", () => {
  const room = makeRoom([[], [], []]);
  room.players[1].eliminated = true;
  advanceTurn(room);
  assert.equal(room.currentTurnId, "p2");
});

test("drawOne: an empty draw pile is rebuilt from the discard pile + set-aside cards, keeping the top card", () => {
  const top = card("red", "5");
  const room = makeRoom([[], []], top, { drawPile: [] });
  room.discardPile = [card("blue", "1"), card("blue", "2"), top];
  room.setAside = [card("green", "3")];
  const c = drawOne(room);
  assert.ok(c);
  assert.equal(room.discardPile.length, 1);
  assert.equal(room.discardPile[0].id, top.id);
  assert.equal(room.drawPile.length, 2);     // 3 recycled - 1 just drawn
  assert.equal(room.setAside.length, 0);
});

test("giveCards: gives fewer cards if the whole game ran out", () => {
  const room = makeRoom([[], []], card("red", "5"), { drawPile: [card("blue", "1")] });
  const got = giveCards(room, room.players[0], 5);
  assert.equal(got.length, 1);
});