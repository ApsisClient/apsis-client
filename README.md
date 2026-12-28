<div align="center">

<img src="assets/brand/out/logo-256.png" width="110" alt="Apsis Client logo">

# Apsis Client

[Downloads](https://github.com/ApsisClient/apsis-client-releases/releases/latest) · [Java mods](#in-game-client-built-in-mods) · [Bedrock](#bedrock-edition) · [Friends](#friends) · [Publishing](#publishing-updates)

<img src="docs/images/play.png" width="800" alt="The Play page with three Minecraft profiles">

</div>

A standalone PvP/performance Minecraft client for macOS (Apple Silicon) and Windows 10/11 (x64). It has its own launcher (any Mojang version, Fabric/Forge, Microsoft sign-in), a custom in-game main menu, built-in HUD and PvP mods, a Spotify player, and an always-on-top Mini-HUD. It doesn't need Lunar Client: it downloads and launches the game itself.

*Apsis*: the point of an orbit nearest to or farthest from the body it circles. Not affiliated with Mojang, Microsoft, Spotify or Lunar Client.

Apsis is open source under the [MIT licence](LICENSE). See [what it does with your data](PRIVACY.md) and [how to check it's safe](SECURITY.md).

This repository has the source code. To just play, use the [downloads](https://github.com/ApsisClient/apsis-client-releases/releases/latest).

## Where things are

| Folder | What's in it |
|---|---|
| `src/` | The launcher: accounts, versions, mods, Bedrock, Friends, updates |
| `renderer/` | The launcher's pages and the windows over the game |
| `client-mods/` | The in-game Java mods, for Fabric and Forge |
| `admin/` | The publish panel (only works with the token and signing key on the owner's Mac) |
| `supabase/` | The database rules for Friends |
| `scripts/`, `test/` | Building, releasing and testing |
| `assets/`, `docs/` | Logo and artwork, README pictures |

First time: install [Node.js](https://nodejs.org), then run `npm install` and `npm start`.

## Run, build and install

| Command | What it does |
|---|---|
| `npm start` | Run from source |
| `npm run build:mods` | Compile the in-game mods with Gradle into `client-mods/dist/` |
| `npm run package` | Build `Apsis Client.app` (arm64) and install it into `/Applications` |
| `npm run package -- --no-install` | Build only, into `dist-app/mac-arm64/` |
| `npm run release` | Shareable downloads in `dist-release/`: macOS `.dmg` + `.zip` (arm64), Windows 11 `Setup.exe` + portable `.zip` (x64), `SHA256SUMS.txt`. Ends with a privacy scan that fails the build if any home path, user name, e-mail address or token got in. `-- --mac` / `-- --win` builds one. |
| `npm run release:setup -- you/repo` | One time: connects updates to your GitHub repository (see *Publishing updates*) |
| `npm run release:publish -- patch` | Builds a new version and publishes it to your friends (`minor`, `major` or `1.2.3`; `--notes "…"`, `--mods` to rebuild the mods, `--dry-run` to only build) |
| `npm run render-art` | Re-render the logo, icon and menu background from `assets/brand/*.svg` |

Building the mods needs Temurin JDK 25 (Fabric Loom) and JDK 21 (Forge 1.8.9 tooling); Gradle comes from each project's wrapper. If `~/.gradle` is a link to a drive that isn't plugged in, the build uses `~/Library/Caches/apsis-gradle`. The app is signed ad hoc (no Apple Developer ID), so the first launch from Finder may need right-click → Open.

Saved data: macOS `~/Library/Application Support/lunar-companion` (the old folder name, kept so profiles, worlds and logins survive); Windows `%APPDATA%\apsis-client` (logins encrypted with Windows DPAPI through `safeStorage`). Builds contain no accounts, tokens, profiles or IDs: everything personal is created on first run.

**Sharing:** the macOS build isn't notarized, so a friend opens it the first time with right-click → Open (or System Settings → Privacy & Security → Open Anyway). The Windows installer isn't code-signed, so SmartScreen shows "Windows protected your PC" → *More info* → *Run anyway*. The installer is per-user (no admin); the portable zip runs from any folder. On first run, Apsis moves the encrypted logins from the old "Lunar Companion Safe Storage" Keychain key to "Apsis Client Safe Storage" and keeps `*.lunar-companion-backup` copies.

## In-game client (built-in mods)

| Minecraft | Loader | Source |
|---|---|---|
| 1.20 – 1.21.11 (all 19 releases) | Fabric | `client-mods/fabric` |
| 26.1 – 26.4.1 (all 7 releases) | Fabric | `client-mods/fabric-26` (SDL3 input, extract-based GUI) |
| 1.8.9 | Forge | `client-mods/forge` (with a small ASM coremod for Hit Color, the sidebar, item physics and chat background) |
| 1.7.10 | Forge | `client-mods/forge-1.7.10` (the same sources as 1.8.9 through a preprocessor) |

Each version is compiled against its own Minecraft (`//#if MC>=…` blocks, `client-mods/versions.gradle`). Versions whose compiled mod is identical share a jar; `client-mods/dist/index.json` tells the launcher which jar belongs to which version. **Not covered:** 1.14 – 1.19.x, other old versions, and Forge on 1.20+. Those profiles still launch, and the launcher says that the built-in mods don't exist for them.

All of them share `client-mods/core` (Java 8): the modules, HUD layout, Right-Shift menu and main menu, drawn through a small `Render`/`Game` interface that each loader implements.

- **Auto-install:** on every launch, before Java starts, the launcher copies the matching jar to `mods/apsis-client.jar` and verifies its checksum. A **Vanilla** profile with the built-in mods on is switched to Fabric or Forge automatically (with a message), since vanilla Minecraft can't load mods. The **Apsis built-in client mods** checkbox in the profile editor installs or removes it right away.
- **Main menu:** logo, Singleplayer / Multiplayer / Options / Mods / Quit, Quick Connect with "Reconnect to last server", a Spotify now-playing pill and a "Classic menu" link.
- **Right Shift** opens the mod menu: toggle modules, change settings (sliders, colors with chroma, keys), and **Edit HUD Layout** to drag (snaps to center), scroll to resize, right-click to reset. Saved to `<instance>/config/apsis-client.json`.
- **HUD:** FPS, CPS (left | right), Keystrokes, Armor Status, Potion Effects, Coordinates and facing, Ping (with optional server TPS), Reach, Combo, Crosshair, Spotify, ToggleSprint status, Server Address, Pack Display, Memory, Scoreboard, Boss Bar.
- **Gameplay:** ToggleSprint / ToggleSneak, Fullbright, Freelook (hold Left Alt), Hit Color, Time Changer, Weather Changer, Clear Glass, Low Fire, Zoom (C, smooth, scroll to adjust), Hitboxes, Waypoints, Block Outline, TNT Timer, Item Physics, Tooltips, Chat Tweaks, AutoText.
- **Server Address:** the server's own favicon and address (top right; optional in singleplayer). **Pack Display:** the top resource pack's `pack.png` and name (hidden with the default pack unless you turn that off). **Memory:** RAM in use as a percent, used / max, or both.
- **Ping + TPS:** "Show server TPS" adds the server's tick rate, measured from how fast the server clock advances between its once-a-second time packets (works on any server, averaged over ~6 s, reset when you switch worlds).
- **ToggleSprint status:** `[Sprinting (Toggled)]`, `[Sprinting (Key Held)]`, `[Sneaking (Toggled)]`, `[Flying]`…; "Show vanilla sprinting" also labels sprinting you started yourself.
- **Clear Glass:** *Clean* removes the white streaks from glass (and stained glass, optional), keeping the frame; *Connected* also drops the frame from stained glass so coloured walls read as one pane (plain glass keeps its frame, or it would vanish). Changing it reloads textures automatically. Works with resource packs (it edits whatever glass texture is loaded).
- **Low Fire:** the burning overlay sits lower (0–0.6 screen) and is see-through (10–100 %).
- **Weather Changer:** Clear / Rain / Thunder for you only (the server's weather is unchanged). "Hide rain and snow" in the Particle Limiter takes priority.
- **Tooltips:** hover a **shulker box** (1.20+) for a glass 9×3 grid of its items with stack counts, tinted with the box color. "Shulker preview shows" picks *Hold Shift* (default) or *Always*. Hover a **filled map** (every version) for a live preview of its pixels; *Map preview size* scales it 0.5–2×.
- **Waypoints:** press **B** (change it on the card) to drop a waypoint where you stand; they're saved per world or server and per dimension. The module page lists them: rename (click the name), recolor (click the swatch), hide or delete. Each shows a name and distance label, plus an optional light beam, visible through walls or not, hidden beyond a distance you choose. Only positions you saved yourself: no radar or minimap, so it's fine on servers.
- **Block Outline:** color (or chroma), opacity, thickness 1–8 and an optional fill for the block you're looking at.
- **Info HUDs (all off by default):** Compass, Speed, Session Stats, Clock, Day Counter, Stopwatch (K starts and pauses, L resets), Item Counter (arrows, pearls, golden apples, splash potions, totems), Experience Info, Block Info, Durability Warning, Mouse Strokes, Low Health Warning and a Bouncing Logo. **Snap Look** (hold V) shows a third-person view until you let go. They only show what the game already tells you: no player radar or opponent stats. Code: `Gadgets.java`, written for Apsis; the idea for the set came from Flarial's public feature list (no Flarial code is used, its licence is AGPL).
- **TNT Timer:** a countdown above primed TNT (4.00 s → 0.00 s, green → red; hundredths optional).
- **Item Physics:** dropped items lie flat on the ground with a random turn and tumble while in the air (blocks stand upright). Purely visual.
- **Chat Tweaks:** repeated messages stack as `[x2]`, `[x3]`; optional `[HH:MM]` timestamps (12/24 h, seconds); transparent background with a strength slider; **right-click a chat line** (with chat open) to copy it without colors, timestamp or counter.
- **Scoreboard / Boss Bar:** HUD elements you can drag and resize in Edit HUD Layout. Scoreboard hides the red numbers, has a background opacity slider and an optional text shadow; Boss Bar can be hidden. Both stay in the vanilla spot until you move them.
- **AutoText:** six quick-chat slots, each with its own key and text (commands like `/play solo_insane` work). Click a box to edit: typing, spaces, `/`, backspace, ⌘/Ctrl+V paste and arrow keys go to the box (not to keybinds), Enter saves, Esc cancels. At most one message a second.
- **Hitboxes:** entity boxes without F3+B, in your own color and opacity (chroma too), line width, an eye-level line and a look-direction arrow. Separate switches for players (and yourself in third person), mobs, items and projectiles, XP orbs and other entities. While it's on it replaces the vanilla F3+B boxes (on 1.8.9 it turns on the game's own hitbox switch and draws in its place).
- **Keybinds:** every module card has a key box. Click it, then press a key or mouse button 3–5 (ESC clears, a click cancels). Right Shift is reserved for the menu. A key used by another module shows a warning but is allowed. Keys are saved in `apsis-client.json` as `"code:<key>"` (Fabric: `key.keyboard.c`, Forge: `kb:46`, mice: `mouse:3`). Zoom and Freelook keep their hold key; **HUD Layout Editor** and **Spotify panel** are action cards with an "Open" button and a key.
- **Server rules:** Freelook is off in multiplayer unless you enable "Allow in multiplayer"; servers like Hypixel don't allow it. The other modules are visual or client-side only. On 1.8.9, Fullbright works by raising the gamma setting while it's on and restoring it afterwards.
- **Spotify in game:** the launcher writes the current track to `<data>/apsis/nowplaying.json` (only while a game is running) and passes its path with `-Dapsis.nowplaying`. The game never holds Spotify tokens: it drops small command files in `<data>/apsis/control/` (next, previous, toggle, shuffle, repeat, or JSON for play/search), which the launcher picks up every 300 ms, checks and runs. Liked Songs (up to 200, refreshed every 10 minutes) and search results come back as `spotify-liked.json` / `spotify-search.json`.
  - The Right-Shift menu's **Spotify** tab shows the current song, Shuffle / Previous / Play-Pause / Next / Repeat, your Liked Songs and a search bar (click a row to play it).
  - The custom Pause Menu has Previous / Play-Pause / Next next to the track info.
- **Not included:** motion blur (it needs a post-processing shader that doesn't port across the three render pipelines).

## Bedrock Edition

**Play → Bedrock** (the Java | Bedrock switch at the top right) installs and runs Minecraft Bedrock (the Windows version) on an Apple Silicon Mac with macOS 15+ and Rosetta. No other launcher is needed.

1. **Set up** downloads the engine (814 MB, from the Blockintosh release) and `xodus-cli` (7 MB), both checked against fixed SHA-256 sums, and prepares a private Windows folder.
2. **Microsoft Store** sign-in (in xodus-cli's own window) is for downloading and unlocking the game with your licence. **Xbox** sign-in (a code on Microsoft's page) is for servers, Realms and friends.
3. Choose a version, **Download**, **Play**. Every start checks the licence online.

Everything is in `~/Library/Application Support/lunar-companion/bedrock`: `engine`, `store`, `games/<version>`, `windows` (worlds are inside), `logs`. The Xbox sign-in is encrypted with the Keychain and given to the game only while it runs. The Store sign-in is a private file that xodus-cli keeps in `store-account`; it isn't encrypted. Unlocked game files exist only in a RAM disk while you play.

**Mods → Bedrock** has a graphics preset (Smooth by default: no Vibrant Visuals, up to 10 chunks) and modules. They're applied right before the game starts (`custom.js`):
- settings in the game's `options.txt` (the first original is kept as `options.before-apsis.txt`; turning a module off puts the old value back, and changes made in the game are respected);
- one resource pack per mod (`pack.js`), made on the Mac from the player's own game files and switched on for all worlds in `global_resource_packs.json`. All of them are installed, also the ones that are off, with their colours and shapes as the pack's own options;
- the FPS counter, which is macOS's own Metal HUD.

**While playing**, ⌘⇧B opens the same modules over the game (`src/bedrock-overlay.js`). The overlay modules (clock, play time) change at once; the rest needs a restart, and *Reopen when I quit* does that part. In the game's main menu the packs can also be switched under **Settings → Global Resources** (Bedrock doesn't allow it inside a world). What was changed in the game is read back when it closes.

Nothing is injected into the game, so in-game mods that need code (keystrokes, CPS, zoom) are Java Edition only. Settings are first applied on the second start, because the game creates its files on the first. On Windows the tab opens Minecraft for Windows. Code: `src/launcher/bedrock/` (credits in its `NOTICE.md`). Tests with stand-ins: `ELECTRON_RUN_AS_NODE=1 ./node_modules/.bin/electron test/t_bedrock.js [--net]`.

## Friends

The **Friends** page in the launcher and the **Friends** tab in the Right-Shift menu show who's online and which version or server they're on, and hold direct messages. Add people by username or friend code; both sides have to agree. *Hide which server I'm on* shows "Multiplayer" instead. Without the setup below it runs as an offline demo with made-up friends.

**Setup (once, about 5 minutes, free):**

1. Create a project at [supabase.com](https://supabase.com).
2. **SQL Editor** → paste all of `supabase/schema.sql` → **Run**.
3. **Authentication → Sign In / Providers** → turn on **Allow anonymous sign-ins**.
4. **Project Settings → API**: copy the project URL and the public **anon** (or **publishable**) key into `friends` in `src/config.js`. Never use the `service_role` / secret key; the release build refuses to ship one.
5. Build again (`npm run package`, and `npm run release` for your friends). Everyone needs a build with the same settings.

How it works: the public key only identifies the project. Row-Level Security in the database lets people change only their own profile and status, see only friends' status, and read or write messages only between two accepted friends. Accounts are anonymous (no e-mail or password) and stored encrypted on each computer, so losing the app's data means starting with a new account. Messages aren't end-to-end encrypted: as the project's owner, you can read them in the Supabase dashboard. Free projects are paused after about a week without use; one click in the dashboard wakes them up. The game itself never connects to the service or holds the sign-in (`<data>/apsis/friends.json` plus command files, like Spotify). Code: `src/friends.js`.

## Publishing updates

Copies check GitHub Releases when they open and every 6 hours, then offer **Update now** (launcher and in-game mods together). Every release is signed: a copy only installs what your key signed, even if someone got into the GitHub account.

1. Create a **public** GitHub repository for the downloads (it can be empty apart from a README; your source doesn't have to be in it).
2. `npm run release:setup -- you/repo` creates your signing key in the macOS Keychain and fills in `updates` in `src/config.js`.
3. Create a [fine-grained token](https://github.com/settings/personal-access-tokens) for only that repository with **Contents: Read and write**, then store it with this command (it asks for the token):
   `security add-generic-password -U -s "Apsis Release Publisher" -a github-token -w`
   or put `APSIS_GITHUB_TOKEN=…` in `.env` in this folder.
4. Build and share a copy once more. Copies made before step 2 can't update themselves.

After that, use `npm run release:publish -- patch --notes "What's new"`, or **Settings → Admin Release Publisher** in your own app (it only appears while a token is on this Mac). Both raise the version, build macOS and Windows, and upload the files with a signed `latest.json`.

- `admin/`, `.env` and the token are never part of shared builds; `scripts/release.js` fails if they are.
- **Back up the signing key** (Keychain item *Apsis Release Publisher*, account `signing-key`). Without it, friends have to download the next version by hand.
- The macOS and Windows-installer copies update in place; the Windows portable zip downloads the new zip for you to unzip.

## Launcher

- **Any version:** the Versions tab lists Mojang's official manifest (`piston-meta.mojang.com/.../version_manifest_v2.json`): releases, snapshots, betas and alphas. Search it, then press **Play** (creates or reuses a vanilla profile) or **Profile**.
- **Profiles:** each profile has a Minecraft version, a loader (Vanilla / Fabric / Forge), a memory amount and its own game folder (`minecraft/instances/<id>`: worlds, mods, options, logs).
- **Java is picked automatically:** the app reads `javaVersion` from each version's official JSON (8, 16, 17, 21 or 25).
  - On Apple Silicon, versions that ship arm64 native libraries (1.19+) run on arm64 Java.
  - Older versions (1.18.2 and below, including 1.8.9 and 1.7.10) run on Mojang's x64 runtime under Rosetta, the same as the official launcher.
  - A matching Java already in `~/.lunarclient/jre/` (same major version and architecture) is reused instead of downloaded.
- **Loaders:** Fabric through the Fabric meta API (1.14+), and Forge through the Forge maven: legacy installers (1.7.10, 1.8.9, … universal jar) and modern processor installers (1.13+, tested on 1.20.1, 1.21.1 and 1.21.11). The installer and its libraries download automatically, and processors run on the right Java. The profile editor only enables loaders that exist for the chosen version and has a **Loader build** picker ("Recommended" or any Fabric/Forge build).
- **Mods tab** (sidebar): pick a profile, then
  - **Apsis modules:** every built-in module with an on/off switch, grouped like the Right-Shift menu (edits `config/apsis-client.json`; locked while that profile's game runs).
  - **Browse Modrinth:** search mods for the profile's loader and version, one-click install with required dependencies.
  - **Installed:** every `.jar` in the profile's `mods` folder with an enable switch (renames to `.jar.disabled`) and Remove (moves it to the Trash / Recycle Bin).
- **Import Mods from Lunar Client** (Mods tab or Settings): reads `~/.lunarclient` (`%USERPROFILE%\.lunarclient` on Windows) without changing anything there.
  1. *Mod files:* lists the third-party jars Lunar downloaded (Fabric `fabric.mod.json`, Forge `mods.toml` / `mcmod.info`), skips Lunar's own `lunar-*`, `ichor-*`, `genesis-*` files, matches each to the profile's version and loader, and shows which are already installed or need a dependency. Essential and OptiFabric start unticked (they hang or break startup on these versions). Ticked jars are copied into the profile.
  2. *Lunar settings:* reads which Lunar mods you had on in your active Lunar profile (`settings/game/`) and turns on the matching Apsis modules (FPS, Keystrokes, Weather Changer, Server Address…). Lunar mods Apsis doesn't have get a Modrinth suggestion (Replay Mod, AppleSkin, Xaero's Minimap *Fair-Play*, Jade, Iris for shaders, Continuity for connected textures…). Your Apsis config is backed up first.
- **Mods (Modrinth):**
  - One-click presets, with required dependencies installed automatically:
    - Fabric "Performance & QoL": Fabric API, Sodium, Lithium, Zoomify, Mod Menu.
    - Forge "PvP essentials": EntityCulling, 3D Skin Layers, Wavey Capes, ReplayMod.
  - You can also search Modrinth and add or remove single mods.
  - Mods without a build for your version are skipped, and the app tells you which.
- **OptiFine:** its license doesn't allow launchers to download it automatically. The profile editor links to the official download page and opens the mods folder for you.
- **Repair & launch** re-verifies every file (checksums) and reinstalls anything broken.

## Microsoft account

- Settings → Microsoft account → **Add account** opens Microsoft's own sign-in page. It then goes Microsoft → Xbox Live → Minecraft services (via `msmc`).
- Accounts without Minecraft: Java Edition are rejected.
- Refresh tokens are encrypted with Electron `safeStorage` (macOS Keychain / Windows DPAPI) in `accounts.bin`. Plain-text storage is refused.
- **Stays signed in:** on startup (and every 30 minutes) Apsis silently refreshes the Minecraft token when it's near expiry. A network problem keeps you signed in and retries later. Only a refresh token Microsoft has revoked (password change, signing out everywhere, 90 days unused) asks you to sign in again, with a banner that says why.
- If the encryption key can't be read (for example the Keychain prompt was dismissed), the account shows as **Locked** with an Unlock button instead of looking signed out; Apsis never overwrites a file it couldn't read (a new sign-in keeps an `accounts.bin.locked-*` copy).
- Uses msmc's default public client ID. If you have your own Azure app that Mojang approved for Minecraft, you can set it under Advanced.

## Spotify (Premium)

1. On https://developer.spotify.com/dashboard, add the redirect URI `http://127.0.0.1:8888/callback` to your app.
2. In Settings, paste the Client ID, click **Save**, then **Sign in** (PKCE, no client secret).

Controls (main window, Mini-HUD and global shortcuts) run one at a time, so rapid skips can't race. If Spotify reports **no active device**, the app:
1. Lists your devices (`GET /v1/me/player/devices`) and picks the active one, then the web player, then any device.
2. Opens the Spotify web app if nothing is available, and waits up to 12 s for it to appear.
3. Transfers playback (`PUT /v1/me/player`) and retries your command on that device.

The **Spotify** tab in the main window has Home (now playing and playlists), **Liked Songs** (loads more as you scroll) and live **Search** (tracks, playlists and albums); click anything to play it. The player bar at the bottom has Shuffle, Previous, Play/Pause, Next, Repeat (off → all → one), volume and a progress bar you can click to seek.

- Liked Songs needs the `user-library-read` scope. If you signed in before it was added, the tab shows **Sign in again**.
- Spotify apps in development mode get at most 10 search results per type, and `/me` no longer says whether you have Premium: the app assumes Premium until Spotify answers `PREMIUM_REQUIRED`, then shows the now-playing view with a visualizer instead of controls.

## Discord

Apsis talks to the Discord desktop app over its local socket (`$TMPDIR/discord-ipc-0…9` on macOS, the `\\?\pipe\discord-ipc-0…9` named pipe on Windows), with no extra packages and no Discord password. Apsis has no Discord chat reader, webhooks or bot tokens: only Rich Presence and the voice overlay. Code: `src/discord.js`.

- **Rich Presence** (Settings → Discord → *Enable Discord Rich Presence*, on by default once there's an application ID):
  - In the launcher: "Browsing Apsis Client"
  - Main menu: "Apsis Client • Minecraft 1.21.11"
  - Singleplayer: "Playing Singleplayer (1.21.11)"
  - Server: "Playing on mc.example.net (1.8.9)", or "Playing Multiplayer (1.8.9)" with *Hide the server address* on
  - Optional second line with the Spotify song that's playing.
  - The game reports menu / singleplayer / server through `<data>/apsis/gamestate.json` (written only when it changes). Profiles without the Apsis mod show the main-menu line.
  - Presence updates are limited to one every 4 s (Discord allows about 5 per 20 s) and cleared when Apsis quits.
- **Application ID:** Discord shows the application's name after "Playing", so create a free application named **Apsis Client** in the [Discord Developer Portal](https://discord.com/developers/applications) and paste its Application ID in Settings. Upload the logo as an art asset named `apsis` to show it. `DEFAULT_CLIENT_ID` in `src/discord.js` is the built-in fallback (empty until an official Apsis application exists).
- **Voice controls** (Settings → Discord → *Connect voice*): Discord asks you to allow Apsis in its own window (`AUTHORIZE` with PKCE, so no client secret). The token is encrypted in the Keychain-backed store (`discord-tokens.bin`).
  - Discord limits the `rpc.voice.*` scopes to approved apps, **plus the owner and up to 50 testers of any app**. Voice therefore works with your own application ID. In that app, turn on *OAuth2 → Public Client* and add the redirect shown in Settings (default `http://127.0.0.1`).
  - Without voice access, the in-game tab falls back to the connection and Rich Presence status.
- **In game:** the launcher mirrors voice state to `<data>/apsis/discord.json` (members, who's speaking, mute / deafen). Mute, Deafen and per-person volume go back as command files, like Spotify's.
  - **Discord Voice** HUD element: the people in your channel, with a glowing green ring around whoever is talking and mute / deafen icons. It only shows while you're in a voice channel. The first time, it picks a spot that doesn't cover other HUD elements; drag it in Edit HUD Layout.
  - **Discord tab** in the Right-Shift menu: connection and Rich Presence status, Mute / Deafen, the channel's members with a 0–200 % volume slider each, and an "Open key" box for the **Discord Panel** keybind.

## Shortcuts (work while Minecraft is focused)

| Shortcut (macOS / Windows) | Action |
|---|---|
| ⌘⇧M / Ctrl+Shift+M | Toggle Mini-HUD |
| ⌘⇧→ / Ctrl+Shift+→ | Next track |
| ⌘⇧← / Ctrl+Shift+← | Previous track |
| ⌘⇧Space / Ctrl+Shift+Space | Play / Pause |
| ⌘⇧B (Mac) | Bedrock mod menu, while Bedrock runs |

The media shortcuts can be turned off in Settings. While they're on, they replace ⌘⇧←/→ text selection in other apps. The Mini-HUD only opens from the sidebar switch or ⌘⇧M. Two settings, both off by default, open it when a game starts or flash it when you use a media shortcut.

## Notes

- `-Dapsis.selftest` runs a developer self-test: screenshots of the menus, HUD, hitboxes, keybinds, Spotify and Discord tabs, world modules, AutoText typing and the new visuals in a new world, then quits. `COMPANION_DATA=test/tmp/st ELECTRON_RUN_AS_NODE=1 ./node_modules/.bin/electron test/t_selftest.js 1.20.1 26.4.1 1.8.9 --jobs 2` runs it for any supported versions in an isolated folder with an offline test player (your profiles and accounts aren't touched).
- Other test scripts in `test/`: `t_updater.js` (signing, tampered updates, replacing the app), `t_friends.js` (the database's access rules in an in-memory Postgres, needs `@electric-sql/pglite`, and the real Supabase client), `t_auth.js` (sign-in persistence with a fake Keychain and Microsoft), `t_forge.js` (installs and boots Forge versions), `cdp.js` (drives a dev window over the DevTools port), `jp.sh` (javap against the game jars).
- `scripts/fix-deps.js` (run on `postinstall`) and the `overrides` block in `package.json` work around two broken `@xmcl/unzip@2.2.0` publishes.
- The app runs on Electron's bundled Node 24. Don't run the launcher modules under Node 26: its streams stall the zip library during Forge installs.

## Licence

[MIT](LICENSE). The programs that Bedrock on Mac downloads have their own licences, listed in [`NOTICE.md`](src/launcher/bedrock/NOTICE.md). Minecraft belongs to Mojang and Microsoft, and isn't included.
