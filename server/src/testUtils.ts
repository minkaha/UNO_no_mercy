import { Card, Color, Value } from "./deck";
import { Room } from "./room";

let n = 0;
export const card = (color: Color, value: Value): Card => ({ id: `t${n++}`, color, value });

// Builds a started room with the given hands (player ids: p0, p1, p2...)
export function makeRoom(
  hands: Card[][],
  top: Card = card("red", "5"),
  overrides: Partial<Room> = {}
): Room {
  return {
    code: "TEST",
    hostId: "p0",
    players: hands.map((hand, i) => ({ id: `p${i}`, name: `P${i}`, hand })),
    started: true,
    drawPile: Array.from({ length: 60 }, () => card("blue", "1")),
    discardPile: [top],
    currentTurnId: "p0",
    winnerId: null,
    direction: 1,
    currentColor: top.color,
    turnTimer: null,
    turnEndsAt: 0,
    pendingDraw: 0,
    pendingType: null,
    hasDrawn: false,
    setAside: [],
    roulette: null,
    rouletteTimer: null,
    ...overrides,
  };
}