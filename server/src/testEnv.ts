// import this FIRST in test files that load index.ts: shorter delays keep the tests fast
process.env.TURN_MS = "400";
process.env.ROULETTE_MS = "30";
process.env.RECONNECT_MS = "700"; // grace period of 0.7 s instead of 60 s
process.env.UNO_GRACE_MS = process.env.UNO_GRACE_MS || "5000"; // old tests must not get surprise UNO penalties
process.env.REQUIRE_READY = "0"; // old tests start games without pressing READY