# PharmaRoute

An Android app for pharmacy delivery drivers, plus a companion Discord bot.

**[⬇ Download the latest APK](https://github.com/amishpatel0423/pharmaroute/releases/latest)** (Android 8.0 or newer). On the phone, open the APK and allow **Install unknown apps** when asked.

The driver enters the day's addresses. The app works out the best stop order from the phone's current location, respecting **Emergency**, **First** and **Last** stops. It hands each stop to Google Maps for turn-by-turn navigation and records each delivery as delivered, failed or undone. Pharmacy staff can queue stops from Discord and see delivery updates in a channel. Those updates use labels only, never names or addresses.

```
pharmaroute/
  android/                 Android app (Kotlin, Jetpack Compose)
    app/                   UI, Room storage, Maps hand-off, Discord sync
    route/                 Pure Kotlin route optimizer (no Android deps, fully unit tested)
  bot/                     Discord bot + HTTP API (Python, discord.py, aiohttp, SQLite)
  .github/workflows/       CI: tests, debug + release APKs, bot tests
```

---

## 1. Install the app (sideload the APK)

1. Get an APK. Either download `pharmaroute-release-apk` from the latest run on the repo's **Actions** tab, or build it yourself (see [Development](#7-development)).
2. Copy the APK to the phone, or open the download link on the phone.
3. Open the file. Android asks you to allow installing from that source (Files, Chrome, …): turn on **Allow from this source** (Settings → Apps → Special app access → **Install unknown apps**).
4. Install, open PharmaRoute, and allow **Location** (needed to start the route from where you are) and **Notifications** (for new emergency stops).

The debug build installs as a separate app (`com.pharmaroute.debug`), so you can keep both.

## 2. Google Maps API key (optional, recommended)

Without a key the app still works: it orders stops with an offline straight-line heuristic and shows a **Straight-line estimate (offline)** chip. With a key it uses the **Google Routes API**, which knows real roads and drive times.

1. In the [Google Cloud console](https://console.cloud.google.com/), create a project and enable billing.
2. **APIs & Services → Library**: enable **Routes API**.
3. **APIs & Services → Credentials → Create credentials → API key**. Then edit the key:
   - **API restrictions → Restrict key →** select **Routes API** only.
   - **Application restrictions → Android apps →** add the package name and the SHA-1 of your signing certificate:
     - `com.pharmaroute` with your **release** SHA-1
     - `com.pharmaroute.debug` with your **debug** SHA-1, if you use debug builds
   - The app sends `X-Android-Package` and `X-Android-Cert` headers, reading the certificate from the installed APK at runtime, so the restriction works.
4. **Cap the cost** (do this before using it):
   - **Billing → Budgets & alerts → Create budget**, e.g. $10/month, with email alerts at 50 / 90 / 100 %.
   - **APIs & Services → Routes API → Quotas**: lower **Compute routes requests per day** (e.g. 300). One Optimize is usually 1–3 requests; more than 25 stops in a segment adds one request per 25.
5. Builds that include `MAPS_API_KEY` (see **Map key** below) use that key for routing too, so a fresh install routes on real roads with no setup; **Settings → Google Maps API key** shows **Built in**. To use a different key, paste it there and **Save settings**; it is stored with Android's EncryptedSharedPreferences and takes priority over the built-in one.

Cost notes: the app requests only the fields it uses (the `X-Goog-FieldMask` header) and uses `TRAFFIC_UNAWARE` routing by default. Waypoint optimization and live traffic (the opt-in **Use live traffic** setting) are billed at higher tiers. Check the current [Routes API pricing](https://developers.google.com/maps/documentation/routes/usage-and-billing) for your expected volume. Navigation itself goes through the Google Maps app and costs nothing.

### Map key (built into the app)

The route screen shows the route on a built-in Google map. Map tiles need a **Maps SDK for Android** key. You set it when you **build** the app, not in Settings, because the Maps SDK reads it from the app manifest. Without it the app works the same, but the route tab shows **Map unavailable** above the stop list.

1. In the same project, enable **Maps SDK for Android**. Either add it to the key above (restricted to **Routes API** and **Maps SDK for Android**) or create a second key.
2. Restrict it to **Android apps**: `com.pharmaroute` with your release SHA-1, and `com.pharmaroute.debug` with your debug SHA-1.
3. **Local builds:** add this line to `android/local.properties`. That file is git-ignored; never commit a key.
   ```
   MAPS_API_KEY=AIza…
   ```
4. **GitHub Actions:** add the repository secret `MAPS_API_KEY`. The workflow writes it into `local.properties` before building.

`android/local.defaults.properties` holds the placeholder `DEFAULT_API_KEY`, which the app treats as "no key".

Map cost: **showing the map in the Android app is free**, because Maps SDK for Android dynamic maps have no per-load charge. The road lines come from the same Routes API call that Optimize already makes: its field mask also asks for `routes.polyline` and `routes.legs.polyline`. So there are no new paid API calls. Don't add Street View or Places to the app; those are billed.

### Getting the SHA-1

- **Debug key:** `keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android -keypass android`
- **Release key:** `keytool -list -v -keystore release.jks -alias pharmaroute`

Copy the `SHA1:` line.

## 3. Discord bot

The bot does two things in one process:
- slash commands for pharmacy staff: `/add`, `/bulkadd`, `/list`, `/remove`, `/clear`, `/status`, `/summary`
- a small HTTP API the phone talks to: it pulls queued stops and pushes delivered / failed / undo events

### 3.1 Create the Discord application

1. <https://discord.com/developers/applications> → **New Application** → **Bot** → **Reset Token**. Copy the token.
2. **OAuth2 → URL Generator**: scopes `bot` and `applications.commands`; bot permissions **Send Messages** and **View Channels**. Open the URL and add the bot to your server.
3. In Discord, create a role (e.g. **Pharmacy Staff**) and give it to the people allowed to queue stops.
4. Turn on **Developer Mode** (User Settings → Advanced), then right-click your server → **Copy Server ID**, and the updates channel → **Copy Channel ID**.

### 3.2 Configure

```bash
cd bot
cp .env.example .env
python -c "import secrets; print(secrets.token_urlsafe(32))"   # paste as API_TOKEN
```

Fill in `DISCORD_TOKEN`, `GUILD_ID`, `CHANNEL_ID`, `STAFF_ROLE` and `API_TOKEN`. Never commit `.env` (it is git-ignored).

### 3.3 Run it

**Docker (recommended):**

```bash
cd bot
docker compose up -d --build
docker compose logs -f
```

The SQLite database is kept in `bot/data/`. The port is bound to `127.0.0.1:8080`. Expose it to phones over HTTPS as described in the next section.

**Without Docker:** Python 3.11+:

```bash
cd bot
python -m venv .venv && . .venv/bin/activate     # Windows: .venv\Scripts\activate
pip install -r requirements.txt
python -m pharmaroute_bot
```

### 3.4 Make it reachable from the phone (HTTPS)

The phone must reach the bot over **HTTPS**. Android blocks plain HTTP, and the API token must not travel in clear text. Pick one:

| Option | Notes |
|---|---|
| **Cloudflare Tunnel** (home PC or any machine) | `cloudflared tunnel --url http://localhost:8080` for a quick test URL; a named tunnel with your own domain for real use. No open ports. |
| **Tailscale Funnel** (home PC) | `tailscale funnel 8080` gives `https://<machine>.<tailnet>.ts.net`. No open ports. |
| **Small VPS / free-tier VM** (Oracle, GCP e2-micro, …) | Run with Docker and put **Caddy** in front (`caddy reverse-proxy --from bot.example.com --to localhost:8080` gets a certificate automatically). |
| **Railway / Fly.io** | Deploy the `bot/` folder with its Dockerfile, set the `.env` values as secrets, mount a volume at `/app/data`. They provide the HTTPS URL. |

To serve TLS directly instead, set `TLS_CERT` and `TLS_KEY` in `.env`.

### 3.5 Connect the app

App → **Settings → Discord bot**: enter the HTTPS URL and the `API_TOKEN`, tap **Test connection**, then **Save settings**.

- The app pulls new Discord stops when it opens, on pull-to-refresh, and **every 2 minutes while the route screen is open**. In the background (while the driver is in Google Maps) it checks every **15 minutes**, the minimum Android allows for background work.
- A new **emergency** stop raises a high-priority notification and a **Re-optimize** banner.
- Delivered / failed / undo events are queued in the phone's database and sent when there's signal, so nothing is lost in dead zones.

### 3.6 Commands

| Command | What it does |
|---|---|
| `/add address label notes emergency first last` | Queue one stop. `label` must be a bag number, stop number or initials. |
| `/bulkadd` | A form for many stops, one per line: `address` or `address \| label`. |
| `/list` | Queued and in-progress Discord stops with status (⏳ waiting for phone, 📱 on route, ✅, ⚠️). Only you see the reply. |
| `/remove id` | Remove a stop the phone hasn't picked up yet. |
| `/clear` | Wipe queued stops, events and progress (asks to confirm). |
| `/status` | Delivered / remaining / failed, last update time, remaining drive time. |
| `/summary` | Posts the day summary in the channel. |

All commands require the `STAFF_ROLE` role.

## 4. Using the app

- **Add stop**: start typing an address and pick it from the suggestions that appear below, as in Google Maps. (Offline, or if nothing matches, tap the search icon and confirm the address the map found.) The pharmacy address in Settings has the same suggestions. You can also set: a label, phone, notes, Emergency, First/Last, Signature, Fridge, and a payment to collect.
- **Bulk add**: paste one address per line. Lines that can't be found are shown so you can fix them.
- **Optimize**: orders the pending stops from where you are now. **Start / Next stop** opens Google Maps turn-by-turn to the next stop.
- **Route map**: the route tab is a full-screen map with a sheet you drag between three heights: peek, half and full.
  - The line follows the roads. An offline route is drawn as dashed straight lines, with a **Straight-line estimate** pill.
  - Finished legs turn grey. The next stop has a larger, pulsing marker.
  - Tap a marker to open that stop in the sheet. Tap a row to move the map to it.
  - **Fit route** and **My location** are on the right edge.
  - **Long-press the map** to add a stop at that spot.
  - After an Undo or a manual reorder, the old line fades and a **Route changed · Re-optimize** pill appears.
- On a card: **Go**, **Done**, **Fail**; the **⋮** menu has Call, Text "on my way", Edit, Pin/priority and Delete. **Long-press** a card to set First / Last / Emergency. Drag the **≡** handle to reorder by hand; a **Manually ordered** chip shows until the next Optimize.
- When you come back from Google Maps the app asks **"Arrived at #3? Delivered / Failed / Not yet"**.
- **Done** shows **Delivered #3 · UNDO** for 8 seconds. Every delivered or failed stop also has **Undo** in the **Completed** section, which puts the stop back in the same position. Failed stops have **Retry**, which moves them to the end.
- Stops that need a signature open a signature pad first. Stops with a payment ask you to confirm you collected it.
- **Day summary** (chart icon): delivered, failed, distance, payments, start/end time, and **Export CSV**.
- **Settings → Clear day** wipes the day's stops, signatures and event log. Delivered and failed stops are kept under **Summary → Past days**.
- **Sign in with Google** (Settings → Account, optional): backs up your delivery history and settings to a hidden app folder in your own Google Drive, automatically a couple of minutes after each change. Sign in on a new phone to get your history back. The backup never contains keys, phone numbers, notes or signatures.

Everything is stored in a local database, so closing the app or a phone restart loses nothing.

### Android Auto

Plug the phone into the car (or connect wirelessly) and open **PharmaRoute** on the car screen. It shows the remaining stops in route order with numbered pins on a map. Tap a stop for its address and notes, then:

- **Navigate**: opens turn-by-turn in Google Maps (or Waze) on the car screen.
- **Delivered**: marks it done. Stops with a payment say **Delivered, got $12.00** so you confirm you collected it.
- **Couldn't deliver**: pick No answer, Wrong address, Refused or Needs ID.
- **Call**: if the stop has a phone number.

Stops that need a signature can't be finished on the car screen; mark them delivered on the phone. Adding, editing and optimizing stay on the phone too.

Because the app isn't installed from the Play Store, Android Auto hides it until you allow it once: on the phone open **Settings → Connected devices → Connection preferences → Android Auto**, scroll down and tap **Version** ten times to turn on developer mode, then in the **⋮** menu open **Developer settings** and turn on **Unknown sources**. Reconnect to the car.

## 5. How the route is ordered

1. **Emergency** stops first, optimized among themselves from your current location.
2. The **First** pinned stop.
3. **Normal** stops, optimized.
4. The **Last** pinned stop, then the pharmacy if **Return to pharmacy** is on.

Only one stop can be First and one Last: pinning a new one clears the old one. An emergency stop can't be pinned Last. A stop that is both Emergency and First is delivered first of all.

Each segment is optimized separately and chained: one segment's end is the next one's start. With a key, each segment is one Routes API `computeRoutes` call with `optimizeWaypointOrder: true`.

- **No fixed end** (no Last pin, no return to pharmacy): the stop farthest from the start (straight line) becomes the destination and the rest are optimized as waypoints. A route that ends far away sweeps outward without doubling back.
- **More than 25 stops in a segment** (the API's waypoint limit): stops are split into groups of up to 25 by their angle around the start point. The sweep starts at the widest empty gap, so a group never straddles both sides. Each group is optimized in turn, ending at the stop nearest the next group.
- **Offline fallback** (no key, no network, or an API error): nearest-neighbour then 2-opt on straight-line distances, with the same segment rules. Drive times assume a 1.3 road factor at 40 km/h.
- Delivered stops are never reordered. Stops whose address couldn't be found on the map stay in their group but go to its end.

## 6. Privacy and security

Deliveries involve patient health information (Alberta *Health Information Act*). The rules below are built in:

- **Discord sees labels only.** The bot validates every label: a bag number, stop number or initials pass, while anything that looks like a name or an address is refused. Events from the app with any field besides `stopId, type, at, label, reason, progress` are rejected. A label that fails the check is posted as "a stop". Failure reasons go to Discord as a fixed code (e.g. "no answer"); the free text for "Other" stays on the phone.
- **The bot forgets addresses.** Once the phone imports a stop, the bot erases its address and notes from its database. Slash-command replies that could show stop details are visible only to the person who ran the command.
- **Data stays on the phone** unless you sign in with Google, which backs up delivery history (addresses, labels, statuses, times) and settings to your own Drive's hidden app folder (`drive.appdata` only; see [PRIVACY.md](PRIVACY.md)). There is no PharmaRoute server. Android backup and device-to-device transfer are disabled for app data. **Clear day** deletes stops, signatures and events.
- **Secrets** (Maps key, bot token) are kept in EncryptedSharedPreferences and are never in source code. The bot's `.env` is git-ignored.
- **Restrict the Maps key** to the Routes API, Maps SDK for Android and Places API (New), and to the app's package + SHA-1, and set a budget alert and a daily quota (section 2).
- **Be aware:** an address typed into `/add` passes through Discord's servers as command data, even though it is not posted in the channel. If your privacy officer doesn't accept that, have staff enter addresses in the app and use Discord only for status.
- The CSV export contains addresses. Share it only through approved channels.

## 7. Development

Requirements: JDK 17+, Android SDK with platform 37.1 (Android Studio installs it), Python 3.11+ for the bot.

```bash
cd android
./gradlew :route:test testDebugUnitTest     # unit tests (optimizer, pin rules, API parsing, summary)
./gradlew assembleDebug                      # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease                    # app/build/outputs/apk/release/app-release.apk

cd ../bot
pip install -r requirements-dev.txt
python -m pytest -q                          # privacy rules, storage, HTTP API
```

The route tests use recorded JSON fixtures (`android/route/src/test/resources/fixtures`) and a fake Routes client; they never call the live API.

### Release signing

Without a release keystore, the release APK is signed with the debug key. It installs fine, but its SHA-1 changes from machine to machine, so create a real keystore once and keep it safe. Losing it means users must uninstall to update.

```bash
keytool -genkeypair -v -keystore release.jks -alias pharmaroute -keyalg RSA -keysize 4096 -validity 10000
```

**Locally:** create `android/keystore.properties` (git-ignored):

```properties
storeFile=../release.jks
storePassword=…
keyAlias=pharmaroute
keyPassword=…
```

**In GitHub Actions:** add the repository secrets `KEYSTORE_BASE64` (from `base64 -w0 release.jks`; on Windows, `[Convert]::ToBase64String([IO.File]::ReadAllBytes("release.jks"))`), `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`. The workflow decodes the keystore and signs the release APK. Both APKs are uploaded as workflow artifacts.

## 8. Known limitations

- Background pulls from Discord run every 15 minutes (Android's minimum for background work). While the route screen is open, they run every 2 minutes. A foreground service would close this gap.
- Google Maps links hold 10 stops, so **Preview route** opens longer routes in chunks ("Stops 1 to 10", "11 to 20", …).
- Android's Geocoder usually needs a network connection to look up an address. Stops already added keep working offline.
- Distances in the day summary come from the route estimate, not GPS tracking.
