import { Card, Color } from "./deck";
import { Room, activePlayers } from "./room";

export const PLAYABLE_COLORS: Color[] = ["red", "yellow", "green", "blue"];

// How many cards each draw card makes the next player draw
const DRAW_AMOUNT: Record<string, number> = {
  draw2: 2,
  draw4: 4,
  wild_reverse_draw4: 4,
  wild_draw6: 6,
  wild_draw10: 10,
};

export const drawAmount = (card: Card): number => DRAW_AMOUNT[card.value] ?? 0;
export const isDrawCard = (card: Card): boolean => drawAmount(card) > 0;

// Wild cards where the player who plays them chooses the new color.
// (wild_color_roulette is NOT here: its color is chosen by the NEXT player)
export const needsColorChoice = (card: Card): boolean =>
  card.value === "wild_draw6" ||
  card.value === "wild_draw10" ||
  card.value === "wild_reverse_draw4";

// Which part of the room the rules need to look at
type RuleState = Pick<Room, "discardPile" | "currentColor" | "pendingDraw" | "pendingType">;

// Can this card be played RIGHT NOW (ignoring whose turn it is)?
export function canPlayCard(card: Card, room: RuleState): boolean {
  const top = room.discardPile[room.discardPile.length - 1];
  if (!top) return false;

  // A draw penalty is pending: the only way out is to stack or to draw the penalty.
  if (room.pendingDraw > 0) {
    // After a wild reverse draw 4 ONLY another wild reverse draw 4 is allowed
    if (room.pendingType === "wrd4") return card.value === "wild_reverse_draw4";

    // A wild reverse draw 4 can never be stacked on +2/+4/+6/+10
    if (card.value === "wild_reverse_draw4") return false;

    if (!isDrawCard(card) || drawAmount(card) < drawAmount(top)) return false;

    // Wild +6/+10 have no color: they only need an equal or higher value
    if (card.color === "wild") return true;

    // Colored +2/+4: same value -> any color; higher value -> only the same color as the top card
    return drawAmount(card) === drawAmount(top) || card.color === top.color;
  }

  // No penalty: wilds go on anything, other cards must match color or value
  if (card.color === "wild") return true;
  return card.color === room.currentColor || card.value === top.value;
}

export function playableCards(hand: Card[], room: RuleState): Card[] {
  return hand.filter((c) => canPlayCard(c, room));
}

export type PlayOptions = { chosenColor?: Color; targetId?: string };

export type PlayCheck = { ok: true } | { ok: false; error: string };

// Full validation of a play (call it BEFORE touching the room state).
// It does not check the turn or that the card is in the hand: index.ts does that first.
export function validatePlay(
  card: Card,
  room: Room,
  playerId: string,
  opts: PlayOptions = {},
  cardCount = 1 // how many cards are thrown together (validatePlayMany passes it)
): PlayCheck {
  if (room.roulette) return { ok: false, error: "Wait for the roulette to finish" };

  if (!canPlayCard(card, room)) {
    return { ok: false, error: room.pendingDraw > 0 ? "You must stack a valid draw card or draw" : "You can't play that card" };
  }

  // These are the player's last cards: they win right away, so no color or target is needed
  const hand = room.players.find((p) => p.id === playerId)?.hand ?? [];
  const goingOut = hand.length > 0 && hand.length === cardCount;
  if (goingOut) return { ok: true };

  if (needsColorChoice(card) && !PLAYABLE_COLORS.includes(opts.chosenColor as Color)) {
    return { ok: false, error: "You must choose a color" };
  }

  // 7: the player must choose who to swap hands with
  if (card.value === "7") {
    const target = activePlayers(room).find((p) => p.id === opts.targetId);
    if (!target || target.id === playerId) {
      return { ok: false, error: "You must choose another player to swap hands with" };
    }
  }

  return { ok: true };
}

// Cards that can only be thrown ONE at a time
const SINGLE_ONLY = ["wild_color_roulette", "wild_reverse_draw4"];

// Full validation of a play with SEVERAL cards (same idea as validatePlay, same order of checks).
// The cards must be listed in the order they are thrown: the FIRST one has to be legal on the
// current top card, the others only need the same value; the LAST one will be the new top card.
export function validatePlayMany(
  cards: Card[],
  room: Room,
  playerId: string,
  opts: PlayOptions = {}
): PlayCheck {
  if (cards.length === 0) return { ok: false, error: "You must choose at least one card" };

  // the same card cannot be sent twice in the same play
  if (new Set(cards.map((c) => c.id)).size !== cards.length) {
    return { ok: false, error: "You can't play the same card twice" };
  }

  // the first card gets the normal checks (roulette running? legal on the top card? color? target?)
  const first = validatePlay(cards[0], room, playerId, opts, cards.length);
  if (!first.ok || cards.length === 1) return first;

  // multi-play
  if (cards.some((c) => c.value !== cards[0].value)) {
    return { ok: false, error: "All the cards must have the same value" };
  }
  if (SINGLE_ONLY.includes(cards[0].value)) {
    return { ok: false, error: "That card can only be played one at a time" };
  }
  if (cards[0].value === "discard_all" && cards.some((c) => c.color !== cards[0].color)) {
    return { ok: false, error: "Discard All cards must all have the same color" };
  }

  return { ok: true };
}