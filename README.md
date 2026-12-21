# UNO No Mercy

Online multiplayer version of **UNO Show 'Em No Mercy** for Android (2–6 players).
One player creates a room, the others join with a 5-letter code.

Only the No Mercy rules are implemented.

## Architecture

```
Android app (Kotlin, Jetpack Compose)  <-- Socket.IO -->  Server (Node.js, TypeScript)
```

The **server is authoritative**: it owns the deck, the hands, the turns and the rules.
The app only shows the state it receives and sends requests. A player receives only
their own hand; of the others they see name and number of cards.

Rooms live in memory: restarting the server deletes all games.

| Path | Content |
|---|---|
| `server/src/index.ts` | socket events, timers, reconnection |
| `server/src/room.ts` | room state, turn order, drawing, Mercy rule |
| `server/src/deck.ts` | the 168-card deck and the dealing |
| `server/src/rules.ts` | which plays are legal |
| `server/src/effects.ts` | special card effects |
| `server/src/*.test.ts` | automated tests |
| `android/app/src/main/java/com/unonomercy/app/` | the Android app |
| `docs/` | installation manual and UML diagrams |

`server/main.py` and `server/requirements.txt` are not used by the game.

## Quick start

```bash
cd server
npm ci
npm run dev          # listens on 0.0.0.0:3000
```

Then open the `android/` folder in Android Studio and run the app. The emulator
connects to `http://10.0.2.2:3000` by default. For real phones see the
[installation manual](docs/INSTALL.md).

## Game rules as implemented

- Each player starts with 7 cards. The first card on the table is a number from 1 to 9, never a 7.
- Play a card with the same color or the same value. Wild cards go on anything.
- If you cannot play, you draw until you find a playable card.
- **Stacking:** answer a draw card with a draw card of equal or higher value. A higher
  colored card (+4 on +2) must match the color of the top card. Whoever cannot or will not
  stack takes the whole penalty and loses the turn.
- **Wild Reverse Draw 4** reverses the direction and can only be answered with another one.
  With 2 players, whoever plays it draws the 4 cards immediately.
- **7:** swap your hand with a player you choose. **0:** every hand moves to the next player.
- **Skip Everyone:** you play again. **Discard All:** discard every card of that color.
- **Color Roulette:** the next player chooses a color, draws until it appears and loses the turn.
- **Mercy:** with 25 cards or more you are out.
- **UNO:** when you go down to 1 card you have 3 seconds to call UNO, otherwise you draw 2.
- A turn lasts 120 seconds. On timeout you take the pending penalty or draw 1 card.
- You win by playing your last card, or by being the last player in the game.

## Protocol

Requests from the app; each one is answered with `{ ok, error? }`.

| Event | Data | Notes |
|---|---|---|
| `create_room` | `name` | returns `code`, `token` |
| `join_room` | `code`, `name` | returns `code`, `token` |
| `set_ready` | `ready` | guests only; all must be ready to start |
| `start_game` | | host only |
| `play_card` | `cardId`, `chosenColor?`, `targetId?` | |
| `play_cards` | `cardIds`, `chosenColor?`, `targetId?` | several cards of the same value |
| `draw_card` | | returns `drawn` |
| `choose_roulette_color` | `color` | roulette victim only |
| `call_uno` | | |
| `play_again` | | host only, after game over |
| `rejoin_room` | `code`, `token` | after a lost connection |
| `leave_room` | | |

Events from the server: `room_updated`, `game_started`, `game_updated`, `back_to_lobby`,
`uno_called`, `uno_penalty`.

## Reconnection

If the connection drops during a game, the seat and the cards are kept for 60 seconds and
the app rejoins by itself. Leaving the room on purpose (or closing the connection from the
app) removes the player at once. In the lobby and after game over there is no grace period.

## Tests

```bash
cd server
npm test
```

Covers deck, rules, effects, socket events, reconnection, and complete games played by bots
(`simulation.test.ts`). If a simulated game fails, repeat it with its seed:

```bash
SIM_SEED=1234 npx tsx --test src/simulation.test.ts
```

The Android app has no meaningful automated tests yet.

## Known issues of the Android app

- The lobby has no **Ready** button, so with the default server settings a game cannot start.
- There is no **UNO** button: app players always get the penalty.
- Playing several cards at once is not available in the app.
- Some file names in `res/drawable-nodpi` are not valid Android resource names.

See the installation manual for temporary workarounds.
