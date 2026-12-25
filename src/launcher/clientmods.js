// Apsis Client's own in-game mods (HUD, main menu, PvP modules), built from client-mods/.
// They're copied into a profile's mods folder before each launch while "Built-in client mods" is on.
const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');
const paths = require('./paths');

const MANAGED = 'apsis-client.jar';

function bundledDir() {
  // Packaged app: Contents/Resources/client-mods. Development: client-mods/dist in the repo.
  const packaged = path.join(process.resourcesPath || '', 'client-mods');
  if (process.resourcesPath && fs.existsSync(packaged)) return packaged;
  return path.join(__dirname, '..', '..', 'client-mods', 'dist');
}

/** index.json, written by scripts/build-mods.js: [{ file, loader, versions: ['1.20', '1.20.1'] }]. */
function index() {
  try {
    return JSON.parse(fs.readFileSync(path.join(bundledDir(), 'index.json'), 'utf8'))
      .filter((e) => fs.existsSync(path.join(bundledDir(), e.file)));
  } catch { return []; }
}

/** The bundled jar that fits this profile's version and loader, or null. */
function jarFor(profile) {
  if (!profile) return null;
  const e = index().find((x) => x.loader === profile.loader && x.versions.includes(profile.mcVersion));
  return e ? path.join(bundledDir(), e.file) : null;
}

/** The loader the Apsis mod needs on this Minecraft version ('fabric' / 'forge'), or null if there's no build. */
function loaderFor(mcVersion) {
  return index().find((x) => x.versions.includes(mcVersion))?.loader || null;
}

const byVersion = (a, b) => a.localeCompare(b, 'en', { numeric: true });

/** "Fabric 1.20 to 26.4.1, Forge 1.7.10 and 1.8.9" for notes in the UI. */
function coverage() {
  const all = (loader) => index().filter((e) => e.loader === loader).flatMap((e) => e.versions).sort(byVersion);
  const fabric = all('fabric'), forge = all('forge');
  const out = [];
  if (fabric.length) out.push(`Fabric ${fabric[0]} to ${fabric[fabric.length - 1]}`);
  if (forge.length) out.push(`Forge ${forge.join(' and ')}`);
  return out.join(', ');
}

/**
 * What launching this profile does with the built-in mods:
 *   off     switched off for the profile
 *   ready   the loader and version have a jar
 *   attach  vanilla profile: `loader` is added on launch so the mods can load
 *   none    no jar for this version (or for this version on this loader); `reason` says so
 */
function plan(profile) {
  if (profile.builtinMods === false) return { state: 'off' };
  if (jarFor(profile)) return { state: 'ready' };
  const loader = loaderFor(profile.mcVersion);
  if (loader && profile.loader === 'vanilla') return { state: 'attach', loader };
  const name = loader === 'forge' ? 'Forge' : 'Fabric';
  return {
    state: 'none',
    reason: loader
      ? `On ${profile.mcVersion} the Apsis mods need ${name}. This profile uses ${profile.loader === 'forge' ? 'Forge' : 'Fabric'}, so it runs without them.`
      : `There's no Apsis mod build for Minecraft ${profile.mcVersion}, so it runs without the in-game menus and mods. Available: ${coverage()}.`,
  };
}

function sha1(file) {
  return crypto.createHash('sha1').update(fs.readFileSync(file)).digest('hex');
}

/** Installs, updates or removes the managed jar. Returns a short status for the UI. */
function sync(profile) {
  const modsDir = path.join(paths.instance(profile.id), 'mods');
  const target = path.join(modsDir, MANAGED);
  const jar = jarFor(profile);
  const wanted = profile.builtinMods !== false && jar;
  if (!wanted) {
    if (fs.existsSync(target)) fs.rmSync(target);
    return { installed: false, available: Boolean(jar) };
  }
  fs.mkdirSync(modsDir, { recursive: true });
  const want = sha1(jar);
  if (!fs.existsSync(target) || sha1(target) !== want) {
    const tmp = `${target}.tmp`;
    fs.copyFileSync(jar, tmp);
    fs.renameSync(tmp, target);
    if (sha1(target) !== want) throw new Error('the copied jar is damaged');
  }
  return { installed: true, available: true };
}

function status(profile) {
  const jar = jarFor(profile);
  const target = path.join(paths.instance(profile.id), 'mods', MANAGED);
  return { available: Boolean(jar), enabled: profile.builtinMods !== false, installed: fs.existsSync(target), plan: plan(profile), attach: loaderFor(profile.mcVersion), coverage: coverage() };
}

/** Where the launcher writes Spotify's now-playing state for the in-game HUD. */
function nowPlayingFile() {
  return path.join(paths.dataDir(), 'apsis', 'nowplaying.json');
}

/** Folder where the game drops Spotify command files for the launcher (see takeControlCommands). */
function controlDir() {
  return path.join(paths.dataDir(), 'apsis', 'control');
}

/** Liked Songs snapshot for the in-game Spotify tab. */
function likedFile() {
  return path.join(paths.dataDir(), 'apsis', 'spotify-liked.json');
}

/** Answer to the game's latest search request. */
function searchFile() {
  return path.join(paths.dataDir(), 'apsis', 'spotify-search.json');
}

/** Discord voice channel and connection state for the in-game Discord tab and Voice HUD. */
function discordFile() {
  return path.join(paths.dataDir(), 'apsis', 'discord.json');
}

/** Written by the game: menu / singleplayer / server, for Discord Rich Presence. */
function gameStateFile() {
  return path.join(paths.dataDir(), 'apsis', 'gamestate.json');
}

const SIMPLE_ACTIONS = new Set(['next', 'previous', 'toggle', 'shuffle', 'repeat']);

/**
 * Validates one command from the game. A file holds either a bare word (next, previous, toggle,
 * shuffle, repeat) or a small JSON object:
 *   {"action":"playTrack","uri":"spotify:track:…","context":"liked"}
 *   {"action":"playContext","uri":"spotify:playlist:…"}
 *   {"action":"search","query":"…","id":"…"}
 *   {"action":"liked"}            (refresh the Liked Songs snapshot)
 *   {"action":"volume","value":0-100}
 *   {"action":"discordMute"} / {"action":"discordDeafen"}   (toggle; optional "on": true|false)
 *   {"action":"discordVolume","userId":"123…","volume":0-200}
 *   {"action":"discordAuthorize"}  (asks Discord to allow voice controls)
 *   {"action":"friendOpen","id":"…"} / {"action":"friendClose"}   (the chat on screen in game)
 *   {"action":"friendSend","id":"…","text":"…"}, {"action":"friendAdd","handle":"…"}
 *   {"action":"friendAccept","id":"…"} / {"action":"friendDecline","id":"…"}
 * Returns null for anything else.
 */
function parseCommand(text) {
  const t = String(text || '').trim();
  if (SIMPLE_ACTIONS.has(t)) return { action: t };
  if (!t.startsWith('{') || t.length > 4000) return null;
  let o;
  try { o = JSON.parse(t); } catch { return null; }
  if (!o || typeof o !== 'object') return null;
  switch (o.action) {
    case 'next': case 'previous': case 'toggle': case 'shuffle': case 'repeat':
      return { action: o.action };
    case 'playTrack':
      if (typeof o.uri !== 'string' || !/^spotify:track:[A-Za-z0-9]+$/.test(o.uri)) return null;
      return { action: 'playTrack', uri: o.uri, context: o.context === 'liked' ? 'liked' : null };
    case 'playContext':
      if (typeof o.uri !== 'string' || !/^spotify:(playlist|album|artist):[A-Za-z0-9]+$/.test(o.uri)) return null;
      return { action: 'playContext', uri: o.uri };
    case 'search': {
      const query = typeof o.query === 'string' ? o.query.trim().slice(0, 200) : '';
      const id = typeof o.id === 'string' ? o.id.slice(0, 40) : String(Date.now());
      return query ? { action: 'search', query, id } : null;
    }
    case 'liked':
      return { action: 'liked' };
    case 'volume': {
      const v = Number(o.value);
      return Number.isFinite(v) ? { action: 'volume', value: Math.max(0, Math.min(100, Math.round(v))) } : null;
    }
    case 'discordMute': case 'discordDeafen':
      return { action: o.action, on: typeof o.on === 'boolean' ? o.on : null };
    case 'discordVolume': {
      const v = Number(o.volume);
      if (typeof o.userId !== 'string' || !/^[0-9]{1,25}$/.test(o.userId) || !Number.isFinite(v)) return null;
      return { action: 'discordVolume', userId: o.userId, volume: Math.max(0, Math.min(200, Math.round(v))) };
    }
    case 'discordAuthorize':
      return { action: 'discordAuthorize' };
    case 'friendClose':
      return { action: 'friendClose' };
    case 'friendAdd': {
      const handle = typeof o.handle === 'string' ? o.handle.trim().slice(0, 40) : '';
      return handle ? { action: 'friendAdd', handle } : null;
    }
    case 'friendOpen': case 'friendAccept': case 'friendDecline': case 'friendSend': {
      if (typeof o.id !== 'string' || !/^[0-9A-Za-z-]{1,40}$/.test(o.id)) return null;
      if (o.action !== 'friendSend') return { action: o.action, id: o.id };
      const text = typeof o.text === 'string' ? o.text.trim().slice(0, 500) : '';
      return text ? { action: 'friendSend', id: o.id, text } : null;
    }
    default:
      return null;
  }
}

/** Reads and deletes pending command files; returns the valid commands, oldest first. */
function takeControlCommands() {
  const dir = controlDir();
  let files;
  try { files = fs.readdirSync(dir).filter((f) => f.endsWith('.cmd')).sort(); } catch { return []; }
  const out = [];
  for (const f of files) {
    const file = path.join(dir, f);
    try {
      const text = fs.readFileSync(file, 'utf8');
      fs.rmSync(file, { force: true });
      // Ignore stale commands (e.g. left over from a crash) and anything unexpected.
      const cmd = parseCommand(text);
      if (cmd && Date.now() - Number(f.split('-')[0].split('.')[0]) < 10000) out.push(cmd);
    } catch { /* raced with another reader */ }
  }
  return out;
}

function writeJson(file, data) {
  try {
    fs.mkdirSync(path.dirname(file), { recursive: true });
    fs.writeFileSync(`${file}.tmp`, JSON.stringify(data));
    fs.renameSync(`${file}.tmp`, file);
  } catch { /* the game just shows nothing */ }
}

function writeNowPlaying(state) {
  const data = state && state.active && state.item
    ? {
      active: true, playing: Boolean(state.isPlaying), title: state.item.name || '', artist: state.item.artists || '',
      uri: state.item.uri || '', progressMs: state.progressMs || 0, durationMs: state.durationMs || 0,
      shuffle: Boolean(state.shuffle), repeat: state.repeat || 'off',
      volume: state.device?.volume ?? -1, device: state.device?.name || '',
      updatedAt: state.fetchedAt || Date.now(),
    }
    : { active: false, playing: false, title: '', artist: '', progressMs: 0, durationMs: 0, updatedAt: Date.now() };
  writeJson(nowPlayingFile(), data);
}

/** Only what the in-game list shows: no images or other account details. */
const slim = (t) => ({ uri: t.uri, name: t.name, artists: t.artists, durationMs: t.durationMs });

function writeLiked(tracks, error) {
  writeJson(likedFile(), { updatedAt: Date.now(), error: error || null, tracks: (tracks || []).map(slim) });
}

function writeSearch(id, query, result, error) {
  writeJson(searchFile(), {
    id, query, updatedAt: Date.now(), error: error || null,
    tracks: (result?.tracks || []).map(slim),
    playlists: (result?.playlists || []).map((p) => ({ uri: p.uri, name: p.name, artists: p.owner ? `Playlist · ${p.owner}` : 'Playlist' })),
    albums: (result?.albums || []).map((a) => ({ uri: a.uri, name: a.name, artists: `Album · ${a.artists}` })),
  });
}

function writeDiscord(snapshot) {
  writeJson(discordFile(), { updatedAt: Date.now(), ...(snapshot || { connection: 'off', members: [] }) });
}

/** Friends list and open chat for the in-game Friends tab. No sign-in details are ever in here. */
function writeFriends(snapshot) {
  writeJson(path.join(paths.dataDir(), 'apsis', 'friends.json'), snapshot);
}

/**
 * The game's latest state ({kind, version, server}) if the file was written after `sinceMs`,
 * else null. Only these three fields are used; anything malformed is ignored.
 */
function readGameState(sinceMs = 0) {
  try {
    const file = gameStateFile();
    const st = fs.statSync(file);
    if (st.mtimeMs < sinceMs) return null;
    const o = JSON.parse(fs.readFileSync(file, 'utf8'));
    const kind = ['menu', 'singleplayer', 'server'].includes(o.state) ? o.state : null;
    if (!kind) return null;
    return {
      kind,
      version: typeof o.version === 'string' ? o.version.slice(0, 32) : '',
      server: kind === 'server' && typeof o.server === 'string' ? o.server.slice(0, 80) : '',
      mtimeMs: st.mtimeMs,
    };
  } catch {
    return null;
  }
}

// ------------------------------------------------------------------ module toggles (launcher Mods tab)

/** Every Apsis module, from the modules.json the build writes next to the jars. */
function catalog() {
  try { return JSON.parse(fs.readFileSync(path.join(bundledDir(), 'modules.json'), 'utf8')); } catch { return []; }
}

const configFile = (profile) => path.join(paths.instance(profile.id), 'config', 'apsis-client.json');

function readConfig(profile) {
  try { return JSON.parse(fs.readFileSync(configFile(profile), 'utf8')); } catch { return null; }
}

/** Module list with this profile's on/off state (its saved config, else each module's default). */
function moduleStates(profile) {
  const cfg = readConfig(profile);
  return catalog().map((m) => {
    const saved = cfg?.modules?.[m.id];
    return { ...m, enabled: typeof saved?.enabled === 'boolean' ? saved.enabled : m.enabledByDefault };
  });
}

/** Turns one module on or off in the profile's Apsis config. Only while the game isn't running. */
function setModule(profile, id, on) {
  if (!catalog().some((m) => m.id === id)) throw new Error('Unknown module.');
  const cfg = readConfig(profile) || { version: '1.0.0', lastServer: '', modules: {} };
  cfg.modules ||= {};
  cfg.modules[id] = { ...(cfg.modules[id] || {}), enabled: Boolean(on) };
  const file = configFile(profile);
  fs.mkdirSync(path.dirname(file), { recursive: true });
  const tmp = `${file}.tmp`;
  fs.writeFileSync(tmp, JSON.stringify(cfg, null, 2));
  fs.renameSync(tmp, file);
  return moduleStates(profile);
}

module.exports = {
  catalog, moduleStates, setModule,
  discordFile, gameStateFile, writeDiscord, writeFriends, readGameState,
  jarFor, loaderFor, coverage, plan, sync, status, nowPlayingFile, controlDir, likedFile, searchFile, parseCommand, takeControlCommands,
  writeNowPlaying, writeLiked, writeSearch, MANAGED,
};
