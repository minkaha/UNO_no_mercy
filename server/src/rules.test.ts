import { test } from "node:test";
import assert from "node:assert/strict";
import { canPlayCard, validatePlay, validatePlayMany, playableCards } from "./rules";
import { card, makeRoom } from "./testUtils";

// ---------- no penalty pending ----------

test("canPlayCard: same color or same value", () => {
  const room = makeRoom([[], []], card("red", "5"));
  assert.equal(canPlayCard(card("red", "9"), room), true);     // same color
  assert.equal(canPlayCard(card("blue", "5"), room), true);    // same value
  assert.equal(canPlayCard(card("blue", "9"), room), false);   // nothing in common
});

test("canPlayCard: action cards match by value too", () => {
  const room = makeRoom([[], []], card("red", "skip"));
  assert.equal(canPlayCard(card("green", "skip"), room), true);
  assert.equal(canPlayCard(card("green", "reverse"), room), false);
});

test("canPlayCard: wild cards can be played on anything", () => {
  const room = makeRoom([[], []], card("red", "5"));
  for (const v of ["wild_draw6", "wild_draw10", "wild_reverse_draw4", "wild_color_roulette"] as const) {
    assert.equal(canPlayCard(card("wild", v), room), true, v);
  }
});

test("canPlayCard: uses currentColor (chosen after a wild), not the color of the wild", () => {
  const room = makeRoom([[], []], card("wild", "wild_draw6"), { currentColor: "green" });
  assert.equal(canPlayCard(card("green", "2"), room), true);
  assert.equal(canPlayCard(card("red", "2"), room), false);
});

// ---------- stacking ----------

test("stacking: draw cards of equal or higher value can be stacked", () => {
  const room = makeRoom([[], []], card("red", "draw4"), { pendingDraw: 4, pendingType: "normal" });
  assert.equal(canPlayCard(card("blue", "draw4"), room), true);       // equal, other color
  assert.equal(canPlayCard(card("wild", "wild_draw6"), room), true);  // higher
  assert.equal(canPlayCard(card("wild", "wild_draw10"), room), true);
  assert.equal(canPlayCard(card("red", "draw2"), room), false);       // lower, even if same color
});

test("stacking: a non-draw card cannot answer a penalty", () => {
  const room = makeRoom([[], []], card("red", "draw2"), { pendingDraw: 2, pendingType: "normal" });
  assert.equal(canPlayCard(card("red", "7"), room), false);
  assert.equal(canPlayCard(card("red", "skip"), room), false);
  assert.equal(canPlayCard(card("wild", "wild_color_roulette"), room), false);
});

test("wild_reverse_draw4 cannot be stacked on +2 / +4 / +6 / +10", () => {
  for (const [v, n] of [["draw2", 2], ["draw4", 4]] as const) {
    const room = makeRoom([[], []], card("red", v), { pendingDraw: n, pendingType: "normal" });
    assert.equal(canPlayCard(card("wild", "wild_reverse_draw4"), room), false, v);
  }
  const wild = makeRoom([[], []], card("wild", "wild_draw6"), { pendingDraw: 6, pendingType: "normal" });
  assert.equal(canPlayCard(card("wild", "wild_reverse_draw4"), wild), false);
});

test("after a wild_reverse_draw4 ONLY another wild_reverse_draw4 is allowed", () => {
  const room = makeRoom([[], []], card("wild", "wild_reverse_draw4"), { pendingDraw: 4, pendingType: "wrd4" });
  assert.equal(canPlayCard(card("wild", "wild_reverse_draw4"), room), true);
  assert.equal(canPlayCard(card("wild", "wild_draw10"), room), false);
  assert.equal(canPlayCard(card("red", "draw4"), room), false);
  assert.equal(canPlayCard(card("red", "5"), room), false);
});

test("playableCards filters the hand", () => {
  const hand = [card("red", "1"), card("blue", "2"), card("wild", "wild_draw6")];
  const room = makeRoom([hand, []], card("red", "9"));
  assert.equal(playableCards(hand, room).length, 2);
});

// ---------- validatePlay ----------

test("validatePlay: wild draw cards need a valid chosenColor", () => {
  const room = makeRoom([[], []]);
  const w = card("wild", "wild_draw6");
  assert.equal(validatePlay(w, room, "p0", {}).ok, false);
  assert.equal(validatePlay(w, room, "p0", { chosenColor: "wild" }).ok, false);
  assert.equal(validatePlay(w, room, "p0", { chosenColor: "blue" }).ok, true);
});

test("validatePlay: the roulette does NOT need a color from the player", () => {
  const room = makeRoom([[], []]);
  assert.equal(validatePlay(card("wild", "wild_color_roulette"), room, "p0", {}).ok, true);
});

test("validatePlay: a 7 needs another active player as target", () => {
  const room = makeRoom([[], [], []]);
  room.players[2].eliminated = true;
  const seven = card("red", "7");
  assert.equal(validatePlay(seven, room, "p0", {}).ok, false);
  assert.equal(validatePlay(seven, room, "p0", { targetId: "p0" }).ok, false);   // yourself
  assert.equal(validatePlay(seven, room, "p0", { targetId: "zzz" }).ok, false);  // unknown
  assert.equal(validatePlay(seven, room, "p0", { targetId: "p2" }).ok, false);   // eliminated
  assert.equal(validatePlay(seven, room, "p0", { targetId: "p1" }).ok, true);
});

test("validatePlay: nothing can be played while a roulette is running", () => {
  const room = makeRoom([[], []], card("red", "5"), {
    roulette: { playerId: "p1", victimId: "p0", phase: "choosing", color: null, revealed: [] },
  });
  assert.equal(validatePlay(card("red", "1"), room, "p0", {}).ok, false);
});

test("stacking: a higher colored draw card needs the same color as the top card", () => {
  const room = makeRoom([[], []], card("blue", "draw2"), { pendingDraw: 2, pendingType: "normal" });
  assert.equal(canPlayCard(card("red", "draw4"), room), false);
  assert.equal(canPlayCard(card("blue", "draw4"), room), true);
  assert.equal(canPlayCard(card("red", "draw2"), room), true);
  assert.equal(canPlayCard(card("wild", "wild_draw6"), room), true);
});

// ---------- playing several cards ----------

test("validatePlayMany: one card behaves exactly like validatePlay", () => {
  const room = makeRoom([[], []], card("red", "5"));
  assert.equal(validatePlayMany([card("red", "9")], room, "p0").ok, true);
  assert.equal(validatePlayMany([card("blue", "9")], room, "p0").ok, false);
  assert.equal(validatePlayMany([], room, "p0").ok, false);
});

test("validatePlayMany: same value is required, the first card must be legal, the rest only match it", () => {
  const room = makeRoom([[], []], card("red", "5"));
  // different colors, same value: fine as long as the FIRST is legal on the top card
  assert.equal(validatePlayMany([card("red", "3"), card("blue", "3"), card("green", "3")], room, "p0").ok, true);
  assert.equal(validatePlayMany([card("blue", "3"), card("red", "3")], room, "p0").ok, false);   // first not legal
  assert.equal(validatePlayMany([card("red", "3"), card("red", "4")], room, "p0").ok, false);    // different value
});

test("validatePlayMany: the same card id twice is rejected", () => {
  const room = makeRoom([[], []], card("red", "5"));
  const a = card("red", "3");
  assert.equal(validatePlayMany([a, a], room, "p0").ok, false);
});

test("validatePlayMany: roulette and wild reverse draw 4 only one at a time", () => {
  const room = makeRoom([[], []], card("red", "5"));
  const rou = [card("wild", "wild_color_roulette"), card("wild", "wild_color_roulette")];
  const wrd = [card("wild", "wild_reverse_draw4"), card("wild", "wild_reverse_draw4")];
  assert.equal(validatePlayMany(rou, room, "p0").ok, false);
  assert.equal(validatePlayMany(wrd, room, "p0", { chosenColor: "blue" }).ok, false);
  assert.equal(validatePlayMany([rou[0]], room, "p0").ok, true);   // a single one is fine
});

test("validatePlayMany: discard_all needs the same color, wild +6 needs a chosen color", () => {
  const room = makeRoom([[], []], card("red", "5"));
  assert.equal(validatePlayMany([card("red", "discard_all"), card("red", "discard_all")], room, "p0").ok, true);
  // the 2nd one is a different color: same value alone is not enough
  assert.equal(validatePlayMany([card("red", "discard_all"), card("blue", "discard_all")], room, "p0").ok, false);

  const w = [card("wild", "wild_draw6"), card("wild", "wild_draw6")];
  assert.equal(validatePlayMany(w, room, "p0").ok, false);                          // no color
  assert.equal(validatePlayMany(w, room, "p0", { chosenColor: "green" }).ok, true);
});

test("validatePlayMany: several 7s need ONE valid target", () => {
  const room = makeRoom([[], []], card("red", "5"));
  const sevens = [card("red", "7"), card("blue", "7")];
  assert.equal(validatePlayMany(sevens, room, "p0").ok, false);                     // no target
  assert.equal(validatePlayMany(sevens, room, "p0", { targetId: "p1" }).ok, true);
});

test("validatePlayMany: with a pending penalty the stack must be valid and made of the same draw card", () => {
  const room = makeRoom([[], []], card("red", "draw2"), { pendingDraw: 2, pendingType: "normal" });
  assert.equal(validatePlayMany([card("blue", "draw2"), card("green", "draw2")], room, "p0").ok, true);
  assert.equal(validatePlayMany([card("red", "5"), card("blue", "5")], room, "p0").ok, false);   // not a draw card
});

test("last cards: no color and no target needed, because the player has already won", () => {
  const seven = card("red", "7"), seven2 = card("blue", "7");
  const six = card("wild", "wild_draw6"), six2 = card("wild", "wild_draw6");
  const top = card("red", "5");

  assert.equal(validatePlay(six, makeRoom([[six], []], top), "p0").ok, true);
  assert.equal(validatePlay(seven, makeRoom([[seven], []], top), "p0").ok, true);
  assert.equal(validatePlayMany([six, six2], makeRoom([[six, six2], []], top), "p0").ok, true);
  assert.equal(validatePlayMany([seven, seven2], makeRoom([[seven, seven2], []], top), "p0").ok, true);

  // one more card in the hand: the choice is still required
  const extra = card("green", "1");
  assert.equal(validatePlay(six, makeRoom([[six, extra], []], top), "p0").ok, false);
  assert.equal(validatePlayMany([seven, seven2], makeRoom([[seven, seven2, extra], []], top), "p0").ok, false);

  // the last card must still be legal
  assert.equal(validatePlay(card("blue", "7"), makeRoom([[seven2], []], top), "p0").ok, false);
});

test("validatePlay: every wild draw card needs a color", () => {
  for (const value of ["wild_draw6", "wild_draw10", "wild_reverse_draw4"] as const) {
    const w = card("wild", value);
    const room = makeRoom([[w, card("red", "1")], []], card("red", "5"));
    assert.equal(validatePlay(w, room, "p0").ok, false, value);
    assert.equal(validatePlay(w, room, "p0", { chosenColor: "blue" }).ok, true, value);
  }
});
