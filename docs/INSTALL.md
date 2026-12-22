# Installation manual

## 1. Requirements

| For | You need |
|---|---|
| Server | Node.js 20 or newer, with npm |
| App | Android Studio recent enough for Android Gradle Plugin 9.5.1, Android SDK 37.1 |
| Phone | Android 8.0 (API 26) or newer |

The Gradle build uses JDK 21 (see `android/gradle/gradle-daemon-jvm.properties`).

## 2. Server

```bash
cd server
npm ci
npm run dev
```

Expected output: `Server running on 0.0.0.0:3000`. Stop it with `Ctrl+C`.

### Settings (environment variables)

| Variable | Default | Meaning |
|---|---|---|
| `PORT` | `3000` | listening port |
| `HOST` | `0.0.0.0` | listening address |
| `TURN_MS` | `120000` | length of a turn |
| `ROULETTE_MS` | `1000` | pause between two roulette cards |
| `RECONNECT_MS` | `60000` | time to come back after a lost connection |
| `UNO_GRACE_MS` | `3000` | time to call UNO |
| `REQUIRE_READY` | on | `0` lets the host start without the guests pressing I'M READY |

If you change `RECONNECT_MS`, change `RECONNECT_WINDOW_MS` in `SocketManager.kt` too.

**Temporary workaround** while the app has no UNO button: give players much more time to
call UNO (here 10 minutes), otherwise they draw 2 cards 3 seconds after going down to one card.

```bash
# macOS / Linux
UNO_GRACE_MS=600000 npm run dev
```

```powershell
# Windows PowerShell
$env:UNO_GRACE_MS="600000"; npm run dev
```

## 3. Android app

### Build and run

1. In Android Studio choose **Open** and select the `android/` folder (not the repository root).
2. Wait for the Gradle sync to finish and install the SDK packages it asks for.
3. Select an emulator or a phone and press **Run**.

To install on a phone, enable *Developer options* and *USB debugging*, then connect it by USB.

To build an APK to share:

```bash
cd android
chmod +x gradlew        # macOS / Linux, first time only
./gradlew assembleDebug # Windows: .\gradlew.bat assembleDebug
```

The file is `android/app/build/outputs/apk/debug/app-debug.apk`. Installing it requires
allowing apps from unknown sources.

## 4. Connecting the app to the server

The address field appears on the start screen while the app is **not** connected.
Type the address and press **USE THIS ADDRESS**. It is remembered.

| Situation | Address |
|---|---|
| Emulator, server on the same PC | `10.0.2.2:3000` (default) |
| Real phones, same Wi-Fi as the PC | `<IP of the PC>:3000`, e.g. `192.168.1.20:3000` |
| Hosted server | the full URL, e.g. `https://my-uno-server.example.com` |

Find the IP of the PC with `ipconfig` (Windows), `ipconfig getifaddr en0` (macOS)
or `hostname -I` (Linux).

### Hosting the server

Any host that runs Node.js and supports WebSockets works. Use `server/` as root folder,
`npm ci --include=dev` as install command (`tsx` is a development dependency) and
`npm run dev` as start command. Run a **single instance**, because rooms are kept in memory.
Prefer HTTPS.

## 5. Check the installation

1. Start the server.
2. Open the app on two devices and enter a name on both.
3. Device A: **Create room**. Device B: **Join room** with the code.
4. Device B: **I'M READY**. The host is always ready.
5. Device A: **Start game** (enabled when every guest is ready).
6. Each device plays one turn.

## 6. Troubleshooting

| Problem | Solution |
|---|---|
| "Could not connect to server" | Is the server running? Same Wi-Fi? Right IP? |
| Still not reachable | Allow Node.js / port 3000 in the PC firewall. Open `http://<IP>:3000/socket.io/?EIO=4&transport=polling` in the phone browser: a line starting with `0{` means the server is reachable. |
| Works at home, not at university | Many public networks block device-to-device traffic. Use a phone hotspot or a hosted server. |
| The host cannot press Start game | Every guest must press **I'M READY**. |
| Build fails with "not a valid file-based resource name" | See section 3. |
| "Connection lost: you are no longer in that room." | The 60 seconds expired, or the server was restarted. |
