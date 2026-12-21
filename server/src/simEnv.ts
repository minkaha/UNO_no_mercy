// Import this FIRST in the simulation tests: real READY rule, long turn timer
// (bots must never be interrupted by a timeout), very short roulette pauses.
import "./testEnv";
process.env.TURN_MS = "30000";
process.env.ROULETTE_MS = "2";
process.env.REQUIRE_READY = "1";
