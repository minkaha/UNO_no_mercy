import { Card, Color, Player, shuffle } from "./deck";

// Mercy rule: a player holding this many cards (or more) is knocked out.
export const MERCY_LIMIT = 25;

// UNO rule: if you're left with ONE card you must call UNO
export const UNO_PENALTY = 2;

// Why is there a pending draw penalty?
//   "normal" -> colored +2/+4, wild +6/+10 (they can be stacked with other draw cards)
//   "wrd4"   -> wild reverse draw 4 (can ONLY be answered with another wild reverse draw 4)
export type PendingType = "normal" | "wrd4";

// State of a Wild Color Roulette that is being resolved.
//   "choosing"  -> the victim (next player) has to pick a color
//   "revealing" -> the server flips cards from the draw pile, one at a time, visible to everybody
export type RouletteState = {
  playerId: string;            // who played the roulette
  victimId: string;            // who has to pick the color and draw
  phase: "choosing" | "revealing";
  color: Color | null;         // chosen color (null while "choosing")
  revealed: Card[];            // cards flipped so far (PUBLIC while the roulette is running)
};

export type Room = {
  code: string;
  hostId: string;
  players: Player[];
  started: boolean;
  drawPile: Card[];      // cards still to be drawn
  discardPile: Card[];   // cards already played; the LAST one is the top card
  currentTurnId: string; // socket id of whoever plays now
  winnerId: string | null;     // socket id of the winner, if any
  direction: 1 | -1;           // 1 = clockwise, -1 = after a reverse
  currentColor: Color;         // active color (a wild's own color is "wild")
  turnTimer: NodeJS.Timeout | null;
  turnEndsAt: number;     // timestamp in ms, 0 = no timer

  // ---- added for card validation + special effects ----
  pendingDraw: number;              // cards the current player must draw (stacked penalties), 0 = none
  pendingType: PendingType | null;  // null when pendingDraw is 0
  hasDrawn: boolean;                // true if the current player already used "draw until you can play"
  setAside: Card[];                 // cards of eliminated/left players: they come back when the draw pile is empty
  roulette: RouletteState | null;
  rouletteTimer: NodeJS.Timeout | null;
};

// Players still in the game (not knocked out by Mercy)
export function activePlayers(room: Pick<Room, "players">): Player[] {
  return room.players.filter((p) => !p.eliminated);
}

// Moves currentTurnId `steps` active players away in the current direction.
// Eliminated players are skipped and do not count as steps.
export function advanceTurn(
  room: Pick<Room, "players" | "currentTurnId" | "direction">,
  steps = 1
) {
  const n = room.players.length;
  let i = room.players.findIndex((p) => p.id === room.currentTurnId);
  for (let s = 0; s < steps; s++) {
    let guard = 0;
    do {
      i = (((i + room.direction) % n) + n) % n;
      guard++;
    } while (room.players[i].eliminated && guard <= n);
  }
  room.currentTurnId = room.players[i].id;
}

// Takes one card from the draw pile. If the pile is empty, the discard pile
// (except the top card) + the set-aside cards are shuffled into a new draw pile.
export function drawOne(
  room: Pick<Room, "drawPile" | "discardPile" | "setAside">
): Card | undefined {
  if (room.drawPile.length === 0) {
    const top = room.discardPile.pop();           // the top card must stay visible
    const recycled = [...room.discardPile, ...room.setAside];
    room.discardPile = top ? [top] : [];
    room.setAside = [];
    room.drawPile = shuffle(recycled);
  }
  return room.drawPile.pop();
}

// Gives `n` cards to a player. Returns the cards drawn (could be fewer than n if the game ran out of cards).
export function giveCards(room: Room, player: Player, n: number): Card[] {
  const drawn: Card[] = [];
  for (let i = 0; i < n; i++) {
    const card = drawOne(room);
    if (!card) break;
    player.hand.push(card);
    drawn.push(card);
  }
  return drawn;
}

// Mercy rule: knocks out everybody with MERCY_LIMIT+ cards. Their cards are set aside.
// Returns the players eliminated by this call.
export function checkMercy(room: Room): Player[] {
  const out: Player[] = [];
  for (const p of room.players) {
    if (!p.eliminated && p.hand.length >= MERCY_LIMIT) {
      p.eliminated = true;
      room.setAside.push(...p.hand);
      p.hand = [];
      out.push(p);
    }
  }
  return out;
}

// Can this player call UNO right now?
//   - with exactly 1 card (the normal case: they just played their second-to-last card)
//   - with exactly 2 cards on their own turn (calling "in advance", right before playing)
export function canCallUno(
  room: Pick<Room, "currentTurnId" | "roulette" | "winnerId">,
  player: Player
): boolean {
  if (player.eliminated || room.winnerId) return false;
  if (player.hand.length === 1) return true;
  return player.hand.length === 2 && room.currentTurnId === player.id && !room.roulette;
}

// The UNO flag only makes sense for hands of 1-2 cards: when a player grows
// back to 3+ cards (penalty, draw...) they will have to call UNO again next time.
export function resetUnoFlags(room: Pick<Room, "players">) {
  for (const p of room.players) {
    if (p.hand.length >= 3) p.unoCalled = false;
  }
}