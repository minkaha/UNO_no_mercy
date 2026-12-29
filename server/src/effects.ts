import { Card } from "./deck";
import { Player } from "./deck";
import { Room, activePlayers, giveCards } from "./room";
import { PlayOptions, drawAmount } from "./rules";

export type EffectResult = {
  steps: number;        // how many active players the turn moves (2 = skips one player, 1 = normal)
  roulette?: boolean;   // true -> index.ts must start the color roulette
};

// Applies the effect of a card that has ALREADY been moved from the hand to the discard pile.
// It only changes the room state: timers and socket messages are handled by index.ts.
// The play was already validated, so chosenColor / targetId are valid when needed.
export function applyCardEffect(
  room: Room,
  player: Player,
  card: Card,
  opts: PlayOptions = {}
): EffectResult {
  const active = activePlayers(room);
  const twoPlayers = active.length === 2;

  // 1) the new active color (wild_color_roulette keeps the old one until the victim chooses)
  if (card.color !== "wild") room.currentColor = card.color;
  else if (opts.chosenColor) room.currentColor = opts.chosenColor;

  // Going out wins right away: a 7 or a 0 played as the last card must not move any hand
  if (player.hand.length === 0 && (card.value === "7" || card.value === "0")) return { steps: 1 };

  switch (card.value) {
    case "skip":
      return { steps: 2 };                                // skip the next player

    case "reverse":
      room.direction = room.direction === 1 ? -1 : 1;
      return { steps: twoPlayers ? 2 : 1 };               // with 2 players it works like a skip

    case "skip_everyone":
      return { steps: active.length };                    // full circle: the same player plays again

    case "draw2":
    case "draw4":
    case "wild_draw6":
    case "wild_draw10":
      room.pendingDraw += drawAmount(card);
      room.pendingType = "normal";
      return { steps: 1 };

    case "wild_reverse_draw4":
      room.direction = room.direction === 1 ? -1 : 1;
      room.pendingDraw += 4;
      room.pendingType = "wrd4";
      // 2 players: the penalty would come back to whoever played the card, so they draw it
      // right now (no chance to stack another one) and the turn goes to the opponent.
      // If it was their last card they have already won: nothing to draw.
      if (twoPlayers && player.hand.length > 0) {
        giveCards(room, player, room.pendingDraw);
        room.pendingDraw = 0;
        room.pendingType = null;
        return { steps: 1 };
      }
      // 3+ players: the next player in the NEW direction gets the penalty.
      return { steps: 1 };

    case "discard_all": {
      // discard every card of the same color from the hand; they go UNDER the played card
      const same = player.hand.filter((c) => c.color === card.color);
      player.hand = player.hand.filter((c) => c.color !== card.color);
      const top = room.discardPile.pop()!;
      room.discardPile.push(...same, top);
      return { steps: 1 };
    }

    case "7": {
      const target = room.players.find((p) => p.id === opts.targetId)!;
      [player.hand, target.hand] = [target.hand, player.hand];
      return { steps: 1 };
    }

    case "0": {
      // every active player passes the whole hand to the next one in the current direction
      const start = room.players.findIndex((p) => p.id === player.id);
      const order: Player[] = [];
      for (let k = 0, i = start; k < active.length; k++) {
        order.push(room.players[i]);
        do {
          i = (i + room.direction + room.players.length) % room.players.length;
        } while (room.players[i].eliminated);
      }
      const hands = order.map((p) => p.hand);
      order.forEach((p, k) => (p.hand = hands[(k - 1 + order.length) % order.length]));
      return { steps: 1 };
    }

    case "wild_color_roulette":
      return { steps: 1, roulette: true };

    default:
      return { steps: 1 };                                // plain number cards
  }
}

// Applies the effect of SEVERAL cards played together (same value, already moved from the hand
// to the discard pile, in the order they were thrown: the LAST one is the top card).
// Like applyCardEffect, it only changes the room state and returns how far the turn moves.
//   - skip / reverse / draw cards / 0 / wild +6 and +10: the effect is repeated once per card
//   - 7: the hands are swapped only ONCE, no matter how many 7s were thrown
//   - skip_everyone: the player plays again, no matter how many were thrown
//   - discard_all: works once (the first card already removes every card of that color)
export function applyCardsEffect(
  room: Room,
  player: Player,
  cards: Card[],
  opts: PlayOptions = {}
): EffectResult {
  const last = cards[cards.length - 1];
  if (cards.length === 1) return applyCardEffect(room, player, last, opts);

  const activeCount = activePlayers(room).length;

  // 7: one single swap. Using the LAST card also makes the active color follow the top card.
  if (last.value === "7") return applyCardEffect(room, player, last, opts);

  // skip_everyone: always a full circle
  if (last.value === "skip_everyone") {
    for (const c of cards) applyCardEffect(room, player, c, opts);
    return { steps: activeCount };
  }

  // skip: the skips go around the table over the OTHER players only (the thrower is never skipped).
  // The turn goes to the player right after the last one skipped (it can be the thrower).
  if (last.value === "skip") {
    for (const c of cards) applyCardEffect(room, player, c, opts);   // sets the active color
    const others = activeCount - 1;
    return { steps: ((cards.length - 1) % others) + 2 };
  }

  // everything else: apply each card, one after the other
  let extraSteps = 0;                                   // steps beyond the normal 1
  for (const c of cards) {
    const result = applyCardEffect(room, player, c, opts);
    extraSteps += result.steps - 1;
  }

  // you can skip at most everybody else: more than a full circle would punish the player
  // who threw the cards (with 2 players, two skips would hand the turn to the opponent)
  return { steps: Math.min(1 + extraSteps, activeCount) };
}