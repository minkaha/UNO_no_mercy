import { test } from "node:test";
import assert from "node:assert/strict";
import { canPlayCard, validatePlay, playableCards } from "./rules";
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