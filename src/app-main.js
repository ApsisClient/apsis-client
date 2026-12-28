const path = require('node:path');
const os = require('node:os');
const fs = require('node:fs');
const { app, BrowserWindow, ipcMain, globalShortcut, shell, screen, safeStorage, session, Notification, dialog } = require('electron');
const store = require('./store');
const { SpotifyClient } = require('./spotify');
const { DiscordClient } = require('./discord');
const { Friends } = require('./friends');
const paths = require('./launcher/paths');
const versions = require('./launcher/versions');
const profiles = require('./launcher/profiles');
const install = require('./launcher/install');
const { Bedrock } = require('./launcher/bedrock');
const { BedrockOverlay } = require('./bedrock-overlay');
const java = require('./launcher/java');
const mods = require('./launcher/mods');
const auth = require('./launcher/auth');
const game = require('./launcher/game');
const clientmods = require('./launcher/clientmods');
const perf = require('./launcher/perf');
const lunarimport = require('./launcher/lunarimport');
const lunarmods = require('./launcher/lunarmods');
const appConfig = require('./config');
const { Updater } = require('./updater');

const SHORTCUTS = {
  hud: 'CommandOrControl+Shift+M',
  next: 'CommandOrControl+Shift+Right',
  previous: 'CommandOrControl+Shift+Left',
  toggle: 'CommandOrControl+Shift+Space',
};
const SPOTIFY_PWA = path.join(os.homedir(), 'Applications', 'Chrome Apps.localized', 'Spotify.app');
const RENDERER = path.join(__dirname, '..', 'renderer');

const spotify = new SpotifyClient();
const discord = new DiscordClient(store);
// The account lives encrypted on this computer; in memory only if there's no Keychain.
let friendsSession = null;
const friends = new Friends({
  config: appConfig.friends,
  shareServer: () => store.getConfig().friendsHideServer !== true,
  storage: {
    getItem: async (k) => (friendsSession ??= store.getSecret('friends') || {})[k] ?? null,
    setItem: async (k, v) => { friendsSession = { ...(friendsSession || store.getSecret('friends')), [k]: v }; store.setSecret('friends', friendsSession); },
    removeItem: async (k) => { friendsSession = { ...(friendsSession || store.getSecret('friends')) }; delete friendsSession[k]; store.setSecret('friends', friendsSession); },
  },
});
// Bedrock Edition. The Xbox sign-in is encrypted like the others; in memory only if there's no Keychain.
let xboxAccount;
const bedrock = new Bedrock({
  root: () => path.join(paths.dataDir(), 'bedrock'),
  vault: {
    get: () => (xboxAccount === undefined ? (xboxAccount = store.getSecret('bedrock-xbox')) : xboxAccount),
    set: (v) => { xboxAccount = v; store.setSecret('bedrock-xbox', v); },
  },
  config: { get: () => store.getConfig().bedrock || {}, set: (patch) => store.setConfig({ bedrock: { ...store.getConfig().bedrock, ...patch } }) },
  openUrl: (url) => shell.openExternal(url),
  async pickFiles({ save, multiple, name, ext }) {
    app.focus({ steal: true });
    const filters = ext.length ? [{ name: 'Minecraft files', extensions: ext }] : [];
    if (save) { const r = await dialog.showSaveDialog({ defaultPath: path.join(app.getPath('downloads'), name || 'Minecraft'), filters }); return r.canceled ? [] : [r.filePath]; }
    const r = await dialog.showOpenDialog({ filters, properties: ['openFile', ...(multiple ? ['multiSelections'] : [])] });
    return r.canceled ? [] : r.filePaths;
  },
});
let mainWin = null;
let hudWin = null;
let hudPinned = false; // user turned the HUD on (vs. a temporary peek)
let peekTimer = null;
let admin = null; // the publisher panel; only on the publisher's own Mac

const webPrefs = {
  preload: path.join(__dirname, 'preload.js'),
  contextIsolation: true,
  sandbox: true,
  nodeIntegration: false,
};
const overlay = new BedrockOverlay({ renderer: RENDERER, webPrefs, config: { get: () => store.getConfig().bedrock || {}, set: (patch) => store.setConfig({ bedrock: { ...store.getConfig().bedrock, ...patch } }) } });

function createMainWindow() {
  mainWin = new BrowserWindow({
    width: 1240,
    height: 800,
    minWidth: 1000,
    minHeight: 660,
    title: 'Apsis Client',
    ...(process.platform === 'darwin' ? {
      titleBarStyle: 'hiddenInset',
      trafficLightPosition: { x: 18, y: 18 },
      vibrancy: 'under-window',
      visualEffectState: 'active',
      backgroundColor: '#00000000',
    } : {
      // Windows/Linux: no native title bar; the system draws minimise/maximise/close over the top strip.
      titleBarStyle: 'hidden',
      titleBarOverlay: { color: '#0b0c10', symbolColor: '#c9cdd8', height: 44 },
      backgroundColor: '#0b0c10',
    }),
    show: false,
    webPreferences: webPrefs,
  });
  if (admin) admin.attach(mainWin);
  mainWin.loadFile(path.join(RENDERER, 'index.html'));
  mainWin.once('ready-to-show', () => mainWin.show());
  for (const ev of ['show', 'hide', 'minimize', 'restore']) mainWin.on(ev, updatePolling);
  mainWin.on('closed', () => { mainWin = null; updatePolling(); });
}

function defaultHudBounds() {
  const { workArea } = screen.getPrimaryDisplay();
  const width = 360;
  const height = 96;
  return { width, height, x: workArea.x + workArea.width - width - 16, y: workArea.y + 16 };
}

function createHud() {
  const saved = store.getConfig().hudBounds;
  const bounds = saved ? { ...defaultHudBounds(), x: saved.x, y: saved.y } : defaultHudBounds();
  hudWin = new BrowserWindow({
    ...bounds,
    frame: false,
    transparent: true,
    resizable: false,
    minimizable: false,
    maximizable: false,
    fullscreenable: false,
    hasShadow: false,
    skipTaskbar: true,
    // A non-activating NSPanel: clicking the HUD doesn't take focus from Minecraft.
    type: 'panel',
    show: false,
    webPreferences: { ...webPrefs, backgroundThrottling: true },
  });
  hudWin.setAlwaysOnTop(true, 'screen-saver');
  hudWin.setVisibleOnAllWorkspaces(true, { visibleOnFullScreen: true });
  hudWin.loadFile(path.join(RENDERER, 'hud.html'));
  hudWin.on('moved', () => {
    const { x, y } = hudWin.getBounds();
    store.setConfig({ hudBounds: { x, y } });
  });
  hudWin.on('show', updatePolling);
  hudWin.on('hide', updatePolling);
  hudWin.on('closed', () => { hudWin = null; updatePolling(); });
}

function showHud() {
  if (!hudWin) createHud();
  hudWin.showInactive();
  if (spotify.state) hudWin.webContents.send('spotify:state', spotify.state);
}

function toggleHud(force) {
  if (!hudWin) createHud();
  clearTimeout(peekTimer);
  const show = typeof force === 'boolean' ? force : !(hudPinned && hudWin.isVisible());
  hudPinned = show;
  if (show) showHud();
  else hudWin.hide();
  broadcast('hud:visibility', show);
}

// Briefly show the HUD after a media shortcut so you can see what's playing.
function peekHud() {
  if (hudPinned || store.getConfig().hudPeek !== true) return;
  showHud();
  clearTimeout(peekTimer);
  peekTimer = setTimeout(() => { if (!hudPinned && hudWin) hudWin.hide(); }, 3500);
}

function broadcast(channel, payload) {
  for (const w of [mainWin, hudWin, ...(channel === 'bedrock:state' ? overlay.windows() : [])]) {
    if (w && !w.isDestroyed()) w.webContents.send(channel, payload);
  }
}

function updatePolling() {
  const mainVisible = mainWin && mainWin.isVisible() && !mainWin.isMinimized();
  const hudVisible = hudWin && hudWin.isVisible();
  // Keep the in-game Spotify widget fresh while Minecraft runs, even with every window hidden.
  const playing = game.runningCount() > 0;
  spotify.setPollInterval(mainVisible || hudVisible ? 1500 : playing ? 4000 : 15000);
  if (mainVisible || hudVisible) spotify.refreshState().catch(() => {});
}

async function openSpotifyApp() {
  if (fs.existsSync(SPOTIFY_PWA) && !(await shell.openPath(SPOTIFY_PWA))) return;
  await shell.openExternal('https://open.spotify.com/');
}

// ---------- Global shortcuts ----------
const RESERVED = { [SHORTCUTS.hud]: 'the music overlay', [SHORTCUTS.next]: 'the next song', [SHORTCUTS.previous]: 'the previous song', [SHORTCUTS.toggle]: 'play and pause' };
/** The mod menu's key and the ones set for mods; only while Bedrock runs. */
function bedrockKeys() {
  for (const [id, key] of Object.entries(bedrock.keys())) {
    const press = id === 'open' ? () => overlay.toggleMenu() : () => {
      const r = bedrock.flip(id);
      overlay.say(`${r.name} ${r.on ? 'on' : 'off'}`, r.live ? '' : 'Used when the game opens again');
    };
    let ok = false;
    try { ok = globalShortcut.register(key, press); } catch { /* not a key on this Mac */ }
    if (!ok) broadcast('bedrock:notice', `${key.replace('CommandOrControl', 'Command')} is taken by another app, so it won't work in Bedrock.`);
  }
}
/** While the player picks a key, none may go off. Comes back by itself. */
let pickTimer = null;
function pickingKey(on) {
  clearTimeout(pickTimer);
  if (!on) return registerShortcuts();
  globalShortcut.unregisterAll();
  pickTimer = setTimeout(registerShortcuts, 15000);
}
const shortcutState = {};
function registerShortcuts() {
  globalShortcut.unregisterAll();
  shortcutState.hud = globalShortcut.register(SHORTCUTS.hud, () => toggleHud());
  const media = store.getConfig().mediaShortcuts !== false;
  for (const cmd of ['next', 'previous', 'toggle']) {
    shortcutState[cmd] = media
      ? globalShortcut.register(SHORTCUTS[cmd], () => {
          peekHud();
          spotify.command(cmd).catch(() => {}); // errors are broadcast via 'command-error'
        })
      : false;
  }
  if (bedrock.game) bedrockKeys();
  for (const [k, ok] of Object.entries(shortcutState)) {
    if (!ok && (k === 'hud' || media)) console.warn(`[shortcuts] Could not register ${SHORTCUTS[k]} (another app may own it).`);
  }
}

// ---------- Spotify events ----------
spotify.on('state', (s) => {
  broadcast('spotify:state', s);
  discord.setMusic(s);
  if (game.runningCount() > 0) clientmods.writeNowPlaying(s);
});
spotify.on('status', (s) => {
  broadcast('spotify:status', s);
  if (game.runningCount() > 0) refreshLikedForGame(true).catch(() => {});
});
spotify.on('command-error', (e) => broadcast('spotify:error', e));
spotify.on('need-device', () => {
  broadcast('spotify:notice', 'No Spotify device was active, so Spotify is opening. Retrying…');
  openSpotifyApp().catch(() => {});
});

// ---------- Discord ----------
discord.on('status', (s) => {
  broadcast('discord:status', s);
  if (game.runningCount() > 0) clientmods.writeDiscord(discord.voiceSnapshot());
});
discord.on('voice', (v) => {
  broadcast('discord:voice', v);
  if (game.runningCount() > 0) clientmods.writeDiscord(v);
});

// Rich Presence follows the game: the Apsis mod writes menu / singleplayer / server to a file.
const gameVersions = new Map(); // profileId -> {version, startedAt}
let gameStateSeen = 0;
function updatePresenceFromGame() {
  if (game.runningCount() === 0) {
    discord.setContext({ kind: 'launcher' });
    friends.setContext({ kind: 'launcher' });
    return;
  }
  let since = Infinity;
  let latest = null;
  for (const [id, g] of gameVersions) {
    if (!game.isRunning(id)) continue;
    since = Math.min(since, g.startedAt);
    if (!latest || g.startedAt > latest.startedAt) latest = g;
  }
  const st = clientmods.readGameState(since === Infinity ? Date.now() : since);
  if (st && st.mtimeMs !== gameStateSeen) {
    gameStateSeen = st.mtimeMs;
    discord.setContext(st);
    friends.setContext(st);
  } else if (!st && latest) {
    // No Apsis mod (vanilla profile) or not written yet: at least show the version.
    discord.setContext({ kind: 'menu', version: latest.version });
    friends.setContext({ kind: 'menu', version: latest.version });
  }
}

// ---------- Friends ----------
let friendsNotice = null; // answer to the last in-game request
let friendsPing = null; // "New message from …"
function writeFriendsForGame() {
  if (game.runningCount() === 0) return;
  const st = friends.state;
  const chatId = friends.watching.get('game') || '';
  clientmods.writeFriends({
    status: st.status, mode: st.mode, error: st.error || '', username: st.me?.username || '', code: st.me?.code || '',
    friends: st.friends.slice(0, 200).map(({ id, username, state, status, version, activity, unread }) => ({ id, username, state, status, version, activity, unread })),
    chatId, messages: (friends.chats.get(chatId) || []).slice(-50).map(({ mine, body }) => ({ mine, body })),
    notice: friendsNotice, ping: friendsPing,
  });
}
function friendsView() {
  return { ...friends.state, hideServer: store.getConfig().friendsHideServer === true };
}
function announce(text) {
  friendsPing = { at: Date.now(), text };
  writeFriendsForGame();
  // In game the message shows there; otherwise use a notification, unless the launcher is in front.
  if (game.runningCount() === 0 && !mainWin?.isFocused() && Notification.isSupported()) {
    const n = new Notification({ title: 'Apsis Client', body: text });
    n.on('click', () => { if (mainWin) mainWin.show(); else createMainWindow(); broadcast('friends:show'); });
    n.show();
  }
}
friends.on('state', () => { broadcast('friends:state', friendsView()); writeFriendsForGame(); });
friends.on('chat', (c) => { broadcast('friends:chat', c); writeFriendsForGame(); });
friends.on('message', (m) => announce(`New message from ${m.username}`));
friends.on('request', (m) => announce(`${m.username} wants to be friends`));
async function friendFromGame(cmd) {
  try {
    if (cmd.action === 'friendOpen') await friends.open(cmd.id, 'game');
    else if (cmd.action === 'friendClose') friends.close('game');
    else if (cmd.action === 'friendSend') await friends.send(cmd.id, cmd.text);
    else if (cmd.action === 'friendAccept') await friends.accept(cmd.id);
    else if (cmd.action === 'friendDecline') {
      if (friends.friend(cmd.id).state !== 'friend') await friends.remove(cmd.id);
    } else {
      const now = await friends.add(cmd.handle);
      friendsNotice = { at: Date.now(), text: now === 'accepted' ? "You're now friends!" : 'Request sent.' };
    }
  } catch (e) {
    friendsNotice = { at: Date.now(), text: e.message, bad: true };
  }
  writeFriendsForGame();
}

// ---------- Game events ----------
game.events.on('progress', (p) => broadcast('game:progress', p));
game.events.on('notice', (p) => broadcast('game:notice', p));
// In-game Spotify controls (pause menu, Right-Shift Spotify tab): command files from the game,
// checked while it runs. The game never calls Spotify itself; answers go back as JSON files.
let controlTimer = null;
let likedCache = { at: 0, tracks: null };
async function refreshLikedForGame(force = false) {
  if (!spotify.status().loggedIn) return clientmods.writeLiked([], 'Sign in to Spotify in the Apsis launcher.');
  if (!spotify.status().libraryAccess) {
    return clientmods.writeLiked([], 'Open the Apsis launcher and sign in to Spotify again to show Liked Songs.');
  }
  // Liked Songs change rarely: reuse the list for 10 minutes unless the game asks again.
  if (!force && likedCache.tracks && Date.now() - likedCache.at < 10 * 60 * 1000) return clientmods.writeLiked(likedCache.tracks);
  try {
    likedCache = { at: Date.now(), tracks: await spotify.likedSample(200) };
    clientmods.writeLiked(likedCache.tracks);
  } catch (e) {
    clientmods.writeLiked(likedCache.tracks || [], e.message);
  }
}

async function runGameCommand(cmd) {
  switch (cmd.action) {
    case 'search':
      try {
        clientmods.writeSearch(cmd.id, cmd.query, await spotify.search(cmd.query, 'track,playlist,album', 10));
      } catch (e) {
        clientmods.writeSearch(cmd.id, cmd.query, null, e.message);
      }
      return;
    case 'liked':
      return refreshLikedForGame(true);
    case 'playTrack':
      return spotify.command('playTrack', { uri: cmd.uri, context: cmd.context });
    case 'playContext':
      return spotify.command('playContext', cmd.uri);
    case 'volume':
      return spotify.command('volume', cmd.value);
    case 'discordMute':
      return discord.setMute(cmd.on ?? undefined);
    case 'discordDeafen':
      return discord.setDeaf(cmd.on ?? undefined);
    case 'discordVolume':
      return discord.setUserVolume(cmd.userId, cmd.volume);
    case 'discordAuthorize':
      return discord.authorizeVoice();
    case 'friendOpen': case 'friendClose': case 'friendSend': case 'friendAdd': case 'friendAccept': case 'friendDecline':
      return friendFromGame(cmd);
    default:
      return spotify.command(cmd.action);
  }
}

function updateControlWatch() {
  const want = game.runningCount() > 0;
  if (want && !controlTimer) {
    refreshLikedForGame().catch(() => {});
    controlTimer = setInterval(() => {
      for (const cmd of clientmods.takeControlCommands()) {
        runGameCommand(cmd).catch((e) => { if (cmd.action.startsWith('discord')) console.warn('[discord] game command:', e.message); });
      }
      updatePresenceFromGame();
    }, 300);
  } else if (!want && controlTimer) {
    clearInterval(controlTimer);
    controlTimer = null;
  }
}

game.events.on('started', (p) => {
  broadcast('game:started', p);
  try {
    gameVersions.set(p.profileId, { version: profiles.get(p.profileId).mcVersion, startedAt: Date.now() - 1000 });
  } catch { /* profile deleted meanwhile */ }
  clientmods.writeDiscord(discord.voiceSnapshot());
  writeFriendsForGame();
  updatePresenceFromGame();
  updateControlWatch();
  clientmods.writeNowPlaying(spotify.state);
  updatePolling();
  // The Mini-HUD stays closed unless this was switched on in Settings.
  if (store.getConfig().hudAutoOpen === true && spotify.status().loggedIn) toggleHud(true);
});
game.events.on('exited', (p) => {
  broadcast('game:exited', p);
  gameVersions.delete(p.profileId);
  if (game.runningCount() === 0) friends.close('game');
  updatePresenceFromGame();
  updateControlWatch();
  updatePolling();
});
game.events.on('log', (p) => mainWin && !mainWin.isDestroyed() && mainWin.webContents.send('game:log', p));

// ---------- IPC ----------
const handle = (channel, fn) =>
  ipcMain.handle(channel, async (_e, ...args) => {
    try {
      return { ok: true, data: await fn(...args) };
    } catch (e) {
      console.error(`[ipc] ${channel}:`, e);
      return { ok: false, error: e?.message || String(e), status: e?.status, reason: e?.reason };
    }
  });

// Settings
handle('config:get', () => {
  const c = store.getConfig();
  return {
    appVersion: app.getVersion(),
    keyMigrationFailed: keyMigration.failed,
    spotifyClientId: c.spotifyClientId,
    msClientId: c.msClientId || '',
    mediaShortcuts: c.mediaShortcuts !== false,
    hudPeek: c.hudPeek === true,
    hudAutoOpen: c.hudAutoOpen === true,
    fpsBoostDefault: c.fpsBoostDefault !== false,
    shortcuts: SHORTCUTS,
    shortcutState,
    dataDir: paths.dataDir(),
  };
});
handle('config:set', (patch) => {
  const allowed = {};
  for (const k of ['mediaShortcuts', 'hudPeek', 'hudAutoOpen', 'fpsBoostDefault']) if (typeof patch[k] === 'boolean') allowed[k] = patch[k];
  if (typeof patch.msClientId === 'string') {
    const id = patch.msClientId.trim();
    if (id && !/^[0-9a-f-]{16,40}$/i.test(id)) throw new Error('That does not look like an Azure application (client) ID.');
    allowed.msClientId = id;
  }
  store.setConfig(allowed);
  if ('mediaShortcuts' in allowed) registerShortcuts();
  if ('fpsBoostDefault' in allowed) perf.setGlobalDefault(allowed.fpsBoostDefault);
  return true;
});
handle('config:setClientId', (id) => {
  const clean = String(id || '').trim();
  if (clean && !/^[A-Za-z0-9]{16,64}$/.test(clean)) throw new Error('That does not look like a Spotify Client ID.');
  if (clean !== spotify.clientId) spotify.logout();
  store.setConfig({ spotifyClientId: clean });
  spotify.emitStatus();
  return clean;
});

// Spotify
handle('spotify:status', () => spotify.status());
handle('spotify:state', () => spotify.state);
handle('spotify:login', () => spotify.login());
handle('spotify:logout', () => spotify.logout());
handle('spotify:command', (name, arg) => spotify.command(name, arg));
handle('spotify:playlists', () => spotify.playlists());
handle('spotify:liked', (offset) => spotify.likedTracks(offset, 50));
handle('spotify:search', (query) => spotify.search(query, 'track,playlist,album', 10));
handle('spotify:openApp', () => openSpotifyApp());
handle('spotify:openUrl', (url) => {
  if (typeof url !== 'string' || !url.startsWith('https://open.spotify.com/')) throw new Error('Invalid URL');
  return shell.openExternal(url);
});

// Bedrock Edition
let bedrockOn = false;
bedrock.on('state', (s) => {
  overlay.update(s);
  if (Boolean(s.game) !== bedrockOn) { bedrockOn = Boolean(s.game); registerShortcuts(); }
  broadcast('bedrock:state', s);
});
bedrock.on('notice', (t) => broadcast('bedrock:notice', t));
handle('bedrock:state', () => bedrock.view());
handle('bedrock:refresh', () => bedrock.refresh());
handle('bedrock:setup', () => bedrock.setup());
handle('bedrock:storeSignIn', () => bedrock.storeSignIn());
handle('bedrock:xboxSignIn', () => bedrock.xboxSignIn());
handle('bedrock:codePage', () => bedrock.openCodePage());
handle('bedrock:signOut', (kind) => bedrock.signOut(kind === 'store' ? 'store' : 'xbox'));
handle('bedrock:install', (version) => bedrock.install(String(version)));
handle('bedrock:remove', (version) => bedrock.remove(String(version)));
handle('bedrock:pin', (version, on) => bedrock.pin(String(version), on === true));
handle('bedrock:cancel', () => bedrock.cancel());
handle('bedrock:play', (version) => (process.platform === 'win32' ? shell.openExternal('minecraft://') : bedrock.play(String(version))));
handle('bedrock:stop', () => bedrock.stop());
handle('bedrock:retina', (on) => bedrock.setRetina(on));
handle('bedrock:reopen', (on) => bedrock.reopen(on));
handle('bedrock:closeMenu', () => { overlay.closeMenu(); pickingKey(false); });
handle('bedrock:pickingKey', (on) => { pickingKey(on === true); });
handle('bedrock:setKey', (id, key) => { try { return bedrock.setKey(String(id), key ? String(key) : '', RESERVED); } finally { pickingKey(false); } });
handle('bedrock:customise', (id, value) => bedrock.customise(String(id), value));
handle('bedrock:folder', async (kind) => { const err = await shell.openPath(bedrock.folder(kind)); if (err) throw new Error(err); });

// Friends
handle('friends:state', () => friendsView());
handle('friends:join', async () => { await friends.useMinecraftName(auth.status().active?.name); return friendsView(); }); // the name never comes from the page
handle('friends:add', (h) => friends.add(h));
handle('friends:accept', (id) => friends.accept(String(id)));
handle('friends:remove', (id) => friends.remove(String(id)));
handle('friends:open', (id) => friends.open(String(id)));
handle('friends:close', () => friends.close());
handle('friends:send', (id, text) => friends.send(String(id), text));
handle('friends:hideServer', (on) => { store.setConfig({ friendsHideServer: on === true }); friends.heartbeat(); return friendsView(); });

// Discord
handle('discord:status', () => discord.status());
handle('discord:voice', () => discord.voiceSnapshot());
handle('discord:set', (patch) => {
  const allowed = {};
  if (typeof patch?.presence === 'boolean') allowed.discordRpc = patch.presence;
  if (typeof patch?.hideServer === 'boolean') allowed.discordHideServer = patch.hideServer;
  if (typeof patch?.showSpotify === 'boolean') allowed.discordShowSpotify = patch.showSpotify;
  if (typeof patch?.clientId === 'string') {
    const id = patch.clientId.trim();
    if (id && !/^[0-9]{15,25}$/.test(id)) throw new Error('A Discord application ID is a long number (General Information → Application ID).');
    allowed.discordClientId = id;
  }
  if (typeof patch?.redirectUri === 'string') {
    const uri = patch.redirectUri.trim();
    if (uri && !/^https?:\/\/[^\s]{1,200}$/.test(uri)) throw new Error('The redirect URI must start with http:// or https://.');
    allowed.discordRedirectUri = uri;
  }
  store.setConfig(allowed);
  discord.reconfigure();
  return discord.status();
});
handle('discord:authorize', () => discord.authorizeVoice());
handle('discord:disconnectVoice', () => discord.disconnectVoice());
handle('discord:mute', () => discord.setMute());
handle('discord:deafen', () => discord.setDeaf());
handle('discord:volume', (userId, v) => discord.setUserVolume(String(userId), Number(v)));
handle('discord:openPortal', () => shell.openExternal('https://discord.com/developers/applications'));

// HUD
handle('hud:toggle', (force) => toggleHud(force));
handle('hud:visible', () => Boolean(hudPinned && hudWin && hudWin.isVisible()));

// Versions & profiles
handle('versions:list', () => versions.list());
handle('versions:loaders', (mc) => install.loaderSupport(String(mc)));
handle('versions:loaderBuilds', (mc, loader) => install.loaderBuilds(String(mc), String(loader)));
handle('profiles:list', () => profiles.list());
handle('profiles:create', (patch) => profiles.create(patch || {}));
handle('profiles:update', (id, patch) => profiles.update(id, patch || {}));
handle('profiles:delete', (id) => {
  if (game.status().running.includes(id)) throw new Error('Quit the game first.');
  profiles.remove(id);
  return paths.instance(id);
});
handle('profiles:openFolder', async (id) => {
  profiles.get(id);
  fs.mkdirSync(paths.instance(id), { recursive: true });
  const err = await shell.openPath(paths.instance(id));
  if (err) throw new Error(err);
});

// Game
handle('game:launch', (id, opts) => game.start(id, { repair: Boolean(opts?.repair) }));
handle('game:stop', (id) => game.stop(id));
handle('game:status', () => game.status());
handle('game:log', (id) => game.log(id));
handle('java:list', () => java.scanRuntimes().map(({ major, arch, source, version }) => ({ major, arch, source, version })));

// Mods
handle('mods:preset', (loader) => mods.presetFor(loader));
handle('mods:fpsStack', (id) => mods.installFpsStack(id));
handle('mods:folder', (id) => mods.folderMods(id));
handle('perf:status', (id) => {
  const p = profiles.get(id);
  return { enabled: perf.enabledFor(p), explicit: typeof p.fpsBoost === 'boolean', globalDefault: store.getConfig().fpsBoostDefault !== false };
});
handle('lunar:scan', () => lunarimport.scan());
handle('lunar:last', () => lunarimport.lastSummary());
handle('lunar:import', () => lunarimport.run({ isRunning: (id) => game.isRunning(id) }));
handle('clientmods:status', (id) => clientmods.status(profiles.get(id)));
handle('clientmods:set', (id, on) => {
  const p = profiles.update(id, { builtinMods: Boolean(on) });
  // Copy (or remove) the jar right away, unless the game is running from that folder.
  if (!game.status().running.includes(id)) clientmods.sync(p);
  return clientmods.status(p);
});
handle('mods:installPreset', (id) => mods.installPreset(id));
handle('mods:install', (id, project) => mods.installProject(id, String(project)));
handle('mods:search', (id, q) => mods.search(id, String(q || '')));
handle('mods:remove', (id, projectId) => mods.remove(id, String(projectId)));
handle('mods:openFolder', async (id) => {
  const dir = mods.modsDir(profiles.get(id));
  fs.mkdirSync(dir, { recursive: true });
  const err = await shell.openPath(dir);
  if (err) throw new Error(err);
});
handle('mods:optifinePage', () => shell.openExternal('https://optifine.net/downloads'));

// Mods tab: Apsis modules per profile, every jar in the mods folder, and the Lunar mod wizard.
const profileOrThrow = (id) => {
  const p = profiles.get(String(id));
  if (!p) throw new Error('Profile not found.');
  return p;
};
const notRunning = (id, what) => {
  if (game.isRunning(String(id))) throw new Error(`Close the game first: ${what}`);
};
handle('apsismods:list', (id) => {
  const p = profileOrThrow(id);
  return { available: Boolean(clientmods.jarFor(p)) || clientmods.plan(p).state === 'attach', reason: clientmods.plan(p).reason || null, builtin: p.builtinMods !== false, running: game.isRunning(p.id), modules: clientmods.moduleStates(p) };
});
handle('apsismods:set', (id, moduleId, on) => {
  const p = profileOrThrow(id);
  notRunning(p.id, 'the game saves its own module settings while it runs. Use Right Shift in game instead.');
  return clientmods.setModule(p, String(moduleId), Boolean(on));
});
handle('mods:installed', (id) => mods.installedAll(String(id)));
handle('mods:setEnabled', (id, file, on) => {
  notRunning(id, 'mods are loaded when the game starts.');
  return mods.setJarEnabled(String(id), String(file), Boolean(on));
});
handle('mods:trash', async (id, file) => {
  notRunning(id, 'mods are loaded when the game starts.');
  await shell.trashItem(mods.jarPathForRemoval(String(id), String(file)));
  return mods.installedAll(String(id));
});
handle('lunarmods:plan', (id) => lunarmods.plan(String(id)));
handle('lunarmods:copy', (id, keys) => lunarmods.copy(String(id), Array.isArray(keys) ? keys.map(String) : [], { isRunning: (x) => game.isRunning(x) }));
handle('lunarmods:settings', (name) => lunarmods.settingsPlan(name ? String(name) : null));
handle('lunarmods:apply', (id, name, moduleIds) => lunarmods.applySettings(String(id), String(name), Array.isArray(moduleIds) ? moduleIds.map(String) : [], { isRunning: (x) => game.isRunning(x) }));

// Microsoft account
handle('account:status', () => auth.status());
handle('account:login', () => auth.login());
handle('account:setActive', (uuid) => auth.setActive(String(uuid)));
handle('account:logout', (uuid) => auth.logout(String(uuid)));
handle('account:unlock', () => auth.unlock());
auth.events.on('changed', (s) => broadcast('account:changed', s));
// Keep the Minecraft login fresh without asking: at startup and every 30 minutes.
function refreshLogin() {
  auth.refreshIfNeeded().then((r) => {
    if (r.refreshed) console.log('[auth] Minecraft login refreshed');
    else if (r.needsLogin) console.log('[auth] Microsoft session ended; sign-in needed');
  });
}
setInterval(refreshLogin, 30 * 60 * 1000).unref?.();

// ---------- Updates ----------
const adminDir = [path.join(process.resourcesPath || '', 'admin'), path.join(__dirname, '..', 'admin')].find((d) => fs.existsSync(path.join(d, 'main.js')));
let updater = null;
function startUpdater() {
  updater = new Updater({
    ...appConfig.updates,
    version: app.getVersion(),
    dir: path.join(app.getPath('userData'), 'update'),
    appPath: process.platform === 'darwin' ? path.resolve(process.execPath, '..', '..', '..') : path.dirname(process.execPath),
    packaged: app.isPackaged,
    admin: Boolean(adminDir),
  });
  updater.on('state', (s) => broadcast('update:state', s));
  updater.check();
  setInterval(() => updater.check(), 6 * 60 * 60 * 1000).unref?.();
}
handle('update:state', () => updater.state);
handle('update:check', () => updater.check());
handle('update:install', async () => {
  if (game.runningCount() > 0) throw new Error('Close Minecraft first, then install the update.');
  const r = await updater.install();
  if (r === 'quit') setTimeout(() => app.quit(), 600);
  else shell.showItemInFolder(r.reveal);
  return true;
});

// ---------- App lifecycle ----------
app.setName('Apsis Client');
// macOS: data stays in ~/Library/Application Support/lunar-companion (the folder name from before
// the rename), so profiles, game files and logins carry over. Windows: %APPDATA%\apsis-client.
// Linux: ~/.config/apsis-client. APSIS_DATA_DIR points a test run somewhere else.
app.setPath('userData', process.env.APSIS_DATA_DIR
  || path.join(app.getPath('appData'), process.platform === 'darwin' ? 'lunar-companion' : 'apsis-client'));

let keyMigration = { migrated: [], failed: [] };

app.whenReady().then(async () => {
  perf.setGlobalDefault(store.getConfig().fpsBoostDefault !== false);
  // Saved logins were encrypted under the old app name's Keychain key: move them over first.
  try {
    // Only Macs ever had the old "Lunar Companion" key.
    if (process.platform === 'darwin') keyMigration = await require('./keymigrate').migrateIfNeeded(app, safeStorage, app.getPath('userData'));
  } catch (e) {
    console.warn('[keys] migration error:', e.message);
  }
  try {
    const m = await versions.manifest();
    profiles.ensureSeeded(m.latest.release);
  } catch (e) {
    console.warn('[versions] Could not load Mojang manifest:', e.message);
    profiles.ensureSeeded(null);
  }
  if (adminDir) {
    try { admin = require(path.join(adminDir, 'main.js')).start({ session, handle, window: () => mainWin }) || null; } catch (e) { console.warn('[admin]', e.message); }
  }
  startUpdater();
  createMainWindow();
  refreshLogin();
  createHud();
  registerShortcuts();
  spotify.init();
  discord.start();
  friends.start();
  bedrock.resume();

  app.on('activate', () => {
    if (!mainWin) createMainWindow();
    else mainWin.show();
  });
});

let signedOff = false;
app.on('will-quit', (e) => {
  if (!signedOff) {
    // Tell friends you went offline first (at most 1.5 s). Quitting again has to wait for this event to finish.
    e.preventDefault();
    signedOff = true;
    bedrock.cancel(); // stop a download; a running game keeps going
    friends.stop().catch(() => {}).finally(() => setTimeout(() => app.quit(), 0));
    return;
  }
  globalShortcut.unregisterAll();
  discord._disconnect(); // closing the socket clears the Rich Presence
});
app.on('window-all-closed', () => {
  // Keep running (HUD + shortcuts) until quit.
});
