// ---------- TYPES ----------

// "wild" is the "color" of black cards (the ones that can be played on anything)
export type Color = "red" | "yellow" | "green" | "blue" | "wild";

// Every possible value of a card in UNO Show 'Em No Mercy
export type Value =
  | "0" | "1" | "2" | "3" | "4" | "5" | "6" | "7" | "8" | "9"
  | "skip"
  | "reverse"
  | "draw2"
  | "draw4"                  // colored draw 4 (not wild)
  | "skip_everyone"          // everyone else is skipped, you play again
  | "discard_all"            // you discard all your cards of that color
  | "wild_reverse_draw4"     // wild + reverse direction + next player draws 4
  | "wild_draw6"
  | "wild_draw10"
  | "wild_color_roulette";   // next player picks a color and draws until they find it

export type Card = {
  id: string;     // unique per card, so later we can say "the player played card X"
  color: Color;
  value: Value;
};

export type Player = {
  id: string;     // socket id
  name: string;
  hand: Card[];   // the cards in the player's hand (PRIVATE: never send to others)
  eliminated?: boolean;   // true once the player is knocked out by the Mercy rule (25+ cards)
  token?: string; // lets player come back after a disconnect
  disconnected?: boolean; // true while the player's connection is lost
  dcTimer?: NodeJS.Timeout | null; // timer that removes player is they never come back
  unoCalled?: boolean;    // true once the player has said UNO (stays true while they hold 1-2 cards)
  unoTimer?: NodeJS.Timeout | null; // grace timer: if it fires and UNO was not called -> penalty
  ready?: boolean; // true once the player has clicked "ready" to start the game
};


// ---------- BUILDING THE DECK ----------

const COLORS: Color[] = ["red", "yellow", "green", "blue"];
const NUMBERS: Value[] = ["0", "1", "2", "3", "4", "5", "6", "7", "8", "9"];

// Colored action cards: [value, how many per color]
const COLORED_ACTIONS: [Value, number][] = [
  ["skip", 3],            // 12 total
  ["reverse", 3],         // 12 total
  ["draw2", 3],           // 12 total
  ["discard_all", 3],     // 12 total
  ["skip_everyone", 2],   //  8 total
  ["draw4", 2],           //  8 total
];

// Wild cards: [value, how many in total]
const WILDS: [Value, number][] = [
  ["wild_reverse_draw4", 8],
  ["wild_color_roulette", 8],
  ["wild_draw6", 4],
  ["wild_draw10", 4],
];

// Builds the 168 cards of UNO Show 'Em No Mercy, each with a unique id.
//   numbers: 2 of each (0-9) per color ........ 80
//   colored actions (see list above) .......... 64
//   wild cards ................................ 24
export function buildDeck(): Card[] {
  const cards: Omit<Card, "id">[] = [];

  for (const color of COLORS) {
    for (const value of NUMBERS) {
      cards.push({ color, value }, { color, value });   // 2 copies
    }
    for (const [value, perColor] of COLORED_ACTIONS) {
      for (let i = 0; i < perColor; i++) cards.push({ color, value });
    }
  }

  for (const [value, total] of WILDS) {
    for (let i = 0; i < total; i++) cards.push({ color: "wild", value });
  }

  // give each card its unique id: c0, c1, c2, ...
  return cards.map((card, i) => ({ ...card, id: `c${i}` }));
}

// Fisher-Yates shuffle: the correct way to shuffle randomly.
// It returns a new array and does not modify the original one.
export function shuffle<T>(items: T[]): T[] {
  const a = [...items];
  for (let i = a.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [a[i], a[j]] = [a[j], a[i]];
  }
  return a;
}

// ---------- DEALING ----------

export const HAND_SIZE = 7;

// Number cards that can start the game: 1-9 except 7 (and 0 is excluded too)
const PLAIN_NUMBERS: Value[] = ["1", "2", "3", "4", "5", "6", "8", "9"];

// Deals cards to every player, flips the first card and returns the piles.
export function dealGame(players: Player[]): { drawPile: Card[]; discardPile: Card[] } {
  const drawPile = shuffle(buildDeck());

  // 7 cards to each player
  for (const player of players) {
    player.hand = drawPile.splice(0, HAND_SIZE);   // removes 7 cards from the pile and returns them
  }

  // First card of the discard pile: it must be a "plain" number card,
  // so no action/wild cards and no 0 or 7 (they have special effects in No Mercy)
  const firstIndex = drawPile.findIndex((c) => PLAIN_NUMBERS.includes(c.value));
  const [firstCard] = drawPile.splice(firstIndex, 1);

  return { drawPile, discardPile: [firstCard] };
}