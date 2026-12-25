// Imports settings, mods, packs and servers from Lunar Client into Apsis profiles.
//
// Lunar is only ever read: every source is opened read-only and nothing under ~/.lunarclient or
// ~/Library/Application Support/minecraft is written, moved or linked. Anything an import would
// replace in an Apsis profile is first copied to <instance>/apsis-import-backup/<time>/.
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const paths = require('./paths');
const profiles = require('./profiles');
const nbt = require('./nbt');
const zip = require('./ziputil');

const HOME = os.homedir();
// ~/.lunarclient on macOS and Linux, %USERPROFILE%\.lunarclient on Windows.
const LUNAR = process.env.APSIS_LUNAR_DIR || path.join(HOME, '.lunarclient');
// Lunar's shared game folder (the vanilla launcher's): saves, packs, options, servers.
const GAME = process.env.APSIS_MC_DIR || (process.platform === 'darwin' ? path.join(HOME, 'Library', 'Application Support', 'minecraft')
  : process.platform === 'win32' ? path.join(process.env.APPDATA || path.join(HOME, 'AppData', 'Roaming'), '.minecraft')
    : path.join(HOME, '.minecraft'));
const SUMMARY_FILE = () => path.join(paths.root(), 'apsis', 'lunar-import.json');

// Mods that only work inside Lunar (or are Lunar's own) are never copied.
const LUNAR_INTERNAL = /lunar|ichor|genesis|moonsworth|lcqt|apsis/i;
// Provided by Fabric Loader itself, not by a jar in mods/.
const LOADER_PROVIDES = new Set(['minecraft', 'fabricloader', 'fabric-loader', 'java', 'mixinextras']);

const exists = (p) => { try { fs.accessSync(p); return true; } catch { return false; } };
const isFile = (p) => { try { return fs.statSync(p).isFile(); } catch { return false; } };
const isDir = (p) => { try { return fs.statSync(p).isDirectory(); } catch { return false; } };
const list = (d) => (isDir(d) ? fs.readdirSync(d).filter((f) => !f.startsWith('.')) : []);
const mtime = (p) => { try { return fs.statSync(p).mtimeMs; } catch { return 0; } };

// ------------------------------------------------------------------ versions (Fabric predicates)

function parseVersion(v) {
  const s = String(v).trim().replace(/^v/, '').split('+')[0];
  const [core, pre] = s.split(/-(.*)/s);
  const nums = core.split('.').map((p) => (p === 'x' || p === 'X' || p === '*' ? 'x' : Number(p)));
  if (!nums.length || nums.some((n) => n !== 'x' && !Number.isFinite(n))) return null;
  return { nums, pre: pre || '' };
}

function cmp(a, b) {
  for (let i = 0; i < Math.max(a.nums.length, b.nums.length); i++) {
    const x = a.nums[i] ?? 0; const y = b.nums[i] ?? 0;
    if (x === 'x' || y === 'x') return 0;
    if (x !== y) return x < y ? -1 : 1;
  }
  if (a.pre && !b.pre) return -1;
  if (!a.pre && b.pre) return 1;
  return a.pre < b.pre ? -1 : a.pre > b.pre ? 1 : 0;
}

/** true / false, or null when the predicate can't be understood. */
function satisfies(version, predicate) {
  if (Array.isArray(predicate)) {
    const r = predicate.map((p) => satisfies(version, p));
    if (r.includes(true)) return true;
    return r.includes(null) ? null : false;
  }
  const v = parseVersion(version);
  if (!v) return null;
  const terms = String(predicate).trim().split(/\s+/).filter(Boolean);
  if (!terms.length) return true;
  for (const term of terms) {
    if (term === '*') continue;
    const m = term.match(/^(>=|<=|>|<|=|~|\^)?(.+)$/);
    const target = parseVersion(m[2]);
    if (!target) return null;
    const c = cmp(v, target);
    const op = m[1] || '=';
    let ok;
    if (op === '=') ok = c === 0;
    else if (op === '>=') ok = c >= 0;
    else if (op === '<=') ok = c <= 0;
    else if (op === '>') ok = c > 0;
    else if (op === '<') ok = c < 0;
    else {
      // ~1.21.11 -> same minor; ^1.21 -> same major.
      const idx = op === '~' ? 1 : 0;
      const upper = { nums: target.nums.slice(0, idx + 1).map((n, i) => (i === idx ? Number(n) + 1 : n)), pre: '' };
      ok = c >= 0 && cmp(v, upper) < 0;
    }
    if (!ok) return false;
  }
  return true;
}

// ------------------------------------------------------------------ mod jars

/** Reads fabric.mod.json (and nested jars) from a jar. */
function modInfo(file) {
  const read = (z, depth) => {
    const raw = z.read('fabric.mod.json');
    if (!raw) return null;
    let meta;
    try { meta = JSON.parse(raw.toString('utf8').replace(/^\uFEFF/, '')); } catch { meta = JSON.parse(raw.toString('utf8').replace(/[\n\r\t]+/g, ' ')); }
    const ids = new Set([meta.id, ...(meta.provides || [])]);
    if (depth < 2) {
      for (const n of z.names.filter((x) => x.startsWith('META-INF/jars/') && x.endsWith('.jar'))) {
        try {
          const inner = read(zip.openBuffer(z.read(n)), depth + 1);
          if (inner) for (const id of inner.provides) ids.add(id);
        } catch { /* unreadable nested jar */ }
      }
    }
    return { id: meta.id, name: meta.name || meta.id, version: String(meta.version || ''), depends: meta.depends || {}, breaks: meta.breaks || {}, provides: [...ids] };
  };
  try { return read(zip.openFile(file), 0); } catch { return null; }
}

// ------------------------------------------------------------------ scan

function lunarModProfile() {
  try {
    const mgr = JSON.parse(fs.readFileSync(path.join(LUNAR, 'settings', 'game', 'profile_manager.json'), 'utf8'));
    const active = mgr.find((p) => p.active) || mgr.find((p) => p.default) || mgr[0];
    const dir = path.join(LUNAR, 'settings', 'game', active.name);
    return isFile(path.join(dir, 'mods.json')) ? { name: active.displayName || active.name, dir } : null;
  } catch {
    return null;
  }
}

/** Fabric mod folders Lunar keeps per Minecraft version: { '26.3': [dir, ...] } */
function lunarModFolders() {
  const out = {};
  for (const prof of list(path.join(LUNAR, 'profiles'))) {
    const mods = path.join(LUNAR, 'profiles', prof, 'mods');
    for (const sub of list(mods)) {
      const m = sub.match(/^fabric-(.+)$/);
      if (m && isDir(path.join(mods, sub))) (out[m[1]] ||= []).push(path.join(mods, sub));
    }
  }
  return out;
}

/** Newest copy of a file among Lunar's shared game folder and its per-version profile folders. */
function newest(name) {
  const candidates = [path.join(GAME, name), ...list(path.join(LUNAR, 'profiles')).map((p) => path.join(LUNAR, 'profiles', p, name))];
  return candidates.filter(isFile).sort((a, b) => mtime(b) - mtime(a))[0] || null;
}

function scan() {
  const found = exists(LUNAR) || exists(GAME);
  const serverFiles = [path.join(GAME, 'servers.dat'), ...list(path.join(LUNAR, 'profiles')).map((p) => path.join(LUNAR, 'profiles', p, 'servers.dat'))].filter(isFile);
  const servers = new Set();
  for (const f of serverFiles) { try { for (const s of nbt.readServers(fs.readFileSync(f))) servers.add(s.ip.toLowerCase()); } catch { /* skip */ } }
  const folders = lunarModFolders();
  const mods = {};
  for (const [ver, dirs] of Object.entries(folders)) {
    const jars = new Set(dirs.flatMap((d) => list(d).filter((f) => f.endsWith('.jar'))));
    if (jars.size) mods[ver] = jars.size;
  }
  const modProfile = lunarModProfile();
  return {
    found,
    lunarDir: LUNAR.replace(HOME, '~'),
    gameDir: GAME.replace(HOME, '~'),
    options: ['options.txt', 'optionsof.txt', 'optionsshaders.txt'].filter((n) => newest(n)),
    servers: servers.size,
    resourcepacks: list(path.join(GAME, 'resourcepacks')).length,
    shaderpacks: list(path.join(GAME, 'shaderpacks')).length,
    mods,
    modProfile: modProfile?.name || null,
  };
}

// ------------------------------------------------------------------ import helpers

function backupTo(ctx, file) {
  if (!isFile(file)) return;
  const rel = path.relative(ctx.instance, file);
  const dest = path.join(ctx.backup, rel);
  fs.mkdirSync(path.dirname(dest), { recursive: true });
  fs.copyFileSync(file, dest);
  ctx.backedUp.push(rel);
}

function writeFileSafe(ctx, file, data) {
  backupTo(ctx, file);
  fs.mkdirSync(path.dirname(file), { recursive: true });
  const tmp = `${file}.apsis-tmp`;
  fs.writeFileSync(tmp, data);
  fs.renameSync(tmp, file);
}

// 1.8.9 stores keys as LWJGL 2 codes and FOV in degrees; modern files use names and 0..1.
const LWJGL2 = {
  'key.mouse.left': -100, 'key.mouse.right': -99, 'key.mouse.middle': -98, 'key.mouse.4': -97, 'key.mouse.5': -96,
  space: 57, 'left.shift': 42, 'right.shift': 54, 'left.control': 29, 'right.control': 157, 'left.alt': 56, 'right.alt': 184,
  tab: 15, 'caps.lock': 58, escape: 1, enter: 28, backspace: 14, 'grave.accent': 41, minus: 12, equal: 13,
  'left.bracket': 26, 'right.bracket': 27, semicolon: 39, apostrophe: 40, backslash: 43, comma: 51, period: 52, slash: 53,
  up: 200, down: 208, left: 203, right: 205,
  q: 16, w: 17, e: 18, r: 19, t: 20, y: 21, u: 22, i: 23, o: 24, p: 25, a: 30, s: 31, d: 32, f: 33, g: 34, h: 35, j: 36, k: 37, l: 38,
  z: 44, x: 45, c: 46, v: 47, b: 48, n: 49, m: 50,
  1: 2, 2: 3, 3: 4, 4: 5, 5: 6, 6: 7, 7: 8, 8: 9, 9: 10, 0: 11,
  f1: 59, f2: 60, f3: 61, f4: 62, f5: 63, f6: 64, f7: 65, f8: 66, f9: 67, f10: 68, f11: 87, f12: 88,
};
const LEGACY_KEYS = ['attack', 'use', 'forward', 'left', 'back', 'right', 'jump', 'sneak', 'sprint', 'drop', 'inventory', 'chat',
  'playerlist', 'pickItem', 'command', 'screenshot', 'togglePerspective', 'smoothCamera', 'fullscreen', 'spectatorOutlines',
  ...[1, 2, 3, 4, 5, 6, 7, 8, 9].map((n) => `hotbar.${n}`)];

function legacyKeyCode(modern) {
  if (modern === 'key.keyboard.unknown') return 0;
  if (modern.startsWith('key.mouse.')) return LWJGL2[modern] ?? null;
  return LWJGL2[modern.replace('key.keyboard.', '')] ?? null;
}

function parseOptions(text) {
  const map = new Map();
  for (const line of text.split(/\r?\n/)) {
    const i = line.indexOf(':');
    if (i > 0) map.set(line.slice(0, i), line.slice(i + 1));
  }
  return map;
}

/** Modern options.txt -> values 1.8.9 understands, merged into the profile's own file. */
function translateTo189(modernText, existingText) {
  const src = parseOptions(modernText);
  const out = parseOptions(existingText || '');
  const num = (k) => (src.has(k) ? Number(src.get(k)) : null);
  const set = (k, v) => { if (v !== null && v !== undefined && !Number.isNaN(v)) out.set(k, String(v)); };
  if (num('fov') !== null) set('fov', (70 + num('fov') * 40).toFixed(1));
  for (const k of ['gamma', 'mouseSensitivity', 'chatScale', 'chatOpacity', 'chatWidth']) set(k, num(k));
  for (const k of ['guiScale', 'renderDistance', 'maxFps']) if (num(k) !== null) set(k, Math.round(num(k)));
  for (const k of ['bobView', 'enableVsync', 'invertYMouse', 'autoJump']) if (src.has(k) && k !== 'autoJump') out.set(k, src.get(k));
  for (const [k, v] of src) if (k.startsWith('soundCategory_')) out.set(k, v);
  let keys = 0;
  for (const k of LEGACY_KEYS) {
    const v = src.get(`key_key.${k}`);
    if (!v) continue;
    const code = legacyKeyCode(v);
    if (code !== null) { out.set(`key_key.${k}`, String(code)); keys++; }
  }
  return { text: [...out].map(([k, v]) => `${k}:${v}`).join('\n') + '\n', keys };
}

// ------------------------------------------------------------------ Lunar HUD -> Apsis config

const REF_W = 500; const REF_H = 300; // a typical scaled GUI size; positions are fine-tuned in the layout editor
const EST = { fps: [45, 14], cps: [52, 14], armor: [44, 86], potions: [92, 50], coords: [96, 46], ping: [46, 14], reach: [62, 14], combo: [52, 14], keystrokes: [76, 100], spotify: [150, 34] };
const APSIS_DEFAULT_POS = { keystrokes: { x: 0.006, y: 0.29 }, spotify: { x: 0.70, y: 0.012 } };

/** Lunar grows some elements upward and Apsis grows down, so move overlapping elements apart. */
function separate(patches) {
  const order = ['fps', 'cps', 'coords', 'reach', 'combo', 'ping', 'keystrokes', 'armor', 'potions', 'spotify'];
  const placed = [];
  const rect = (id, p) => {
    const [w, h] = EST[id]; const sc = p.scale || 1;
    const pos = p.x !== undefined ? p : APSIS_DEFAULT_POS[id];
    if (!pos) return null;
    const rw = (w * sc) / REF_W; const rh = (h * sc) / REF_H;
    return { x: Math.min(pos.x, 1 - rw), y: Math.min(pos.y, 1 - rh), w: rw, h: rh };
  };
  const hit = (a, b) => a.x < b.x + b.w && b.x < a.x + a.w && a.y < b.y + b.h && b.y < a.y + a.h;
  for (const id of order) {
    const p = patches[id] || (patches[id] = { settings: {} });
    if (p.enabled === false) continue;
    const r = rect(id, p);
    if (!r) continue;
    // Nearest free spot: original place, then just below/above each placed element, then the other side.
    const gap = 2 / REF_H;
    const ys = [r.y, ...placed.flatMap((o) => [o.y + o.h + gap, o.y - r.h - gap])].filter((y) => y >= 0 && y + r.h <= 1);
    const xs = [r.x, r.x > 0.5 ? 0 : 1 - r.w];
    let best = null;
    for (const x of xs) {
      for (const y of ys.sort((a, b) => Math.abs(a - r.y) - Math.abs(b - r.y))) {
        if (!placed.some((o) => hit({ ...r, x, y }, o))) { best = { x, y }; break; }
      }
      if (best) break;
    }
    const def = APSIS_DEFAULT_POS[id];
    const moved = best && (best.x !== r.x || best.y !== r.y);
    if (best) { r.x = best.x; r.y = best.y; }
    if (p.x !== undefined || (def && moved)) { p.x = Math.round(r.x * 1000) / 1000; p.y = Math.round(r.y * 1000) / 1000; }
    placed.push(r);
  }
}

function hudPosition(id, entry, scale) {
  const [w, h] = EST[id] || [50, 14];
  const pos = entry.position || 'topLeft';
  const x = Number(entry.x) || 0; const y = Number(entry.y) || 0;
  const sw = w * scale; const sh = h * scale;
  let fx; let fy;
  if (/Left$/.test(pos)) fx = x / REF_W;
  else if (/Right$/.test(pos)) fx = Math.abs(x) < 2 ? 1 : (REF_W - Math.abs(x) - sw) / REF_W;
  else fx = (REF_W / 2 + x - sw / 2) / REF_W;
  if (/^top/.test(pos)) fy = y / REF_H;
  else if (/^bottom/.test(pos)) fy = Math.abs(y) < 2 ? 1 : (REF_H - Math.abs(y) - sh) / REF_H;
  else fy = (REF_H / 2 + y - sh / 2) / REF_H;
  const clamp = (v) => Math.round(Math.max(0, Math.min(1, v)) * 1000) / 1000;
  return { x: clamp(fx), y: clamp(fy) };
}

const lunarKey = (k) => (typeof k === 'string' && k.startsWith('KEY_') ? ({ KEY_EQUALS: 'EQUALS', KEY_MINUS: 'MINUS', KEY_GRAVE: 'GRAVE', KEY_LMENU: 'LEFT_ALT', KEY_RMENU: 'RIGHT_ALT', KEY_RSHIFT: 'RIGHT_SHIFT', KEY_LCONTROL: 'LEFT_CONTROL', KEY_TAB: 'TAB', KEY_CAPITAL: 'CAPS_LOCK' }[k] || k.slice(4)) : null);
const APSIS_KEYS = new Set(['C', 'V', 'X', 'Z', 'R', 'G', 'B', 'F', 'H', 'J', 'K', 'L', 'M', 'N', 'O', 'P', 'Q', 'T', 'U', 'Y', 'I', 'EQUALS', 'MINUS', 'GRAVE', 'TAB', 'CAPS_LOCK', 'LEFT_CONTROL', 'RIGHT_ALT', 'LEFT_ALT']);

/**
 * Lunar only stores what differs from its defaults. These are the HUD mods Lunar turns on by
 * default; a HUD mod you dragged in Lunar's editor (it has a stored position) also counts as on.
 */
const LUNAR_DEFAULT_ON = new Set(['FPS', 'CPS', 'KEYSTROKES', 'ARMORSTATUS', 'POTION_EFFECTS', 'COORDINATES', 'ZOOM']);

function translateLunarHud(modsJson) {
  const patches = {}; const notes = [];
  const enabledOf = (key, isHud) => {
    const e = modsJson[key];
    if (!e) return LUNAR_DEFAULT_ON.has(key);
    if (typeof e.enabled === 'boolean') return e.enabled;
    return LUNAR_DEFAULT_ON.has(key) || (isHud && ('x' in e || 'y' in e));
  };
  const hud = [['FPS', 'fps'], ['CPS', 'cps'], ['KEYSTROKES', 'keystrokes'], ['ARMORSTATUS', 'armor'], ['POTION_EFFECTS', 'potions'],
    ['COORDINATES', 'coords'], ['REACH_DISPLAY', 'reach'], ['COMBO', 'combo']];
  for (const [key, id] of hud) {
    const e = modsJson[key] || {};
    const p = { enabled: enabledOf(key, true), settings: {} };
    const scale = Number(e.options?.scale) || 1;
    if (e.options?.scale) p.scale = Math.max(0.5, Math.min(2.5, scale));
    // Keystrokes positions in Lunar are per-key layout units, not screen coordinates.
    if (id !== 'keystrokes' && ('x' in e || 'y' in e || e.position)) Object.assign(p, hudPosition(id, e, p.scale || 1));
    patches[id] = p;
  }
  // Ping: the PING mod can be on with its HUD hidden; only the HUD matters here.
  const ping = modsJson.PING || {};
  const pingHud = ping.PING_HUD || {};
  patches.ping = { enabled: (ping.enabled === true) && pingHud.enabled !== false, settings: {} };
  if (pingHud.options?.scale) patches.ping.scale = Math.max(0.5, Math.min(2.5, Number(pingHud.options.scale)));
  if ('x' in pingHud || 'y' in pingHud) Object.assign(patches.ping, hudPosition('ping', pingHud, patches.ping.scale || 1));
  if (modsJson.COORDINATES?.COORDINATES_BIOME_CHILD?.enabled) patches.coords.settings.biome = true;
  if (modsJson.ARMORSTATUS?.ARMORSTATUS_HELD_ITEM_CHILD?.enabled === false) patches.armor.settings.hand = false;

  patches.crosshair = { enabled: enabledOf('CROSSHAIR', false), settings: {} };
  if (modsJson.CROSSHAIR?.CROSSHAIR_NORMAL?.customCrosshair) notes.push('Lunar custom crosshair pixel art can\'t be converted; Apsis uses its own crosshair style instead.');

  patches.hitcolor = { enabled: enabledOf('HIT_COLOR', false), settings: { color: 'ffff0000', opacity: 0.3 } };

  const zoom = modsJson.ZOOM?.options || {};
  patches.zoom = { enabled: enabledOf('ZOOM', false), settings: {} };
  const zk = lunarKey(zoom.zoomKeybind);
  if (zk && APSIS_KEYS.has(zk)) patches.zoom.settings.key = zk; else if (zk) notes.push(`Zoom key ${zoom.zoomKeybind} isn't available in Apsis; kept C.`);
  if (typeof zoom.variableZoom === 'boolean') patches.zoom.settings.scroll = zoom.variableZoom;
  if (typeof zoom.smoothZoom === 'boolean') patches.zoom.settings.smooth = zoom.smoothZoom;

  const fl = modsJson.FREELOOK?.options || {};
  patches.freelook = { settings: {} };
  const fk = lunarKey(fl.freelook);
  if (fk && APSIS_KEYS.has(fk)) patches.freelook.settings.key = fk;
  if (typeof fl.toggleKeyFreelook === 'boolean') patches.freelook.settings.mode = fl.toggleKeyFreelook ? 'Toggle' : 'Hold';
  if (typeof modsJson.FREELOOK?.enabled === 'boolean') patches.freelook.enabled = modsJson.FREELOOK.enabled;

  const tc = modsJson.TIME_CHANGER || {};
  patches.timechanger = { enabled: enabledOf('TIME_CHANGER', false), settings: {} };
  if (Number.isFinite(tc.options?.timeChangerTime)) Object.assign(patches.timechanger.settings, { preset: 'Custom', custom: tc.options.timeChangerTime });

  const light = modsJson.LIGHTING?.options || {};
  patches.fullbright = { enabled: light.fullBright === true, settings: {} };
  if (Number.isFinite(light.brightnessBoost)) patches.fullbright.settings.gamma = Math.max(1, Math.min(15, light.brightnessBoost));

  const ts = modsJson.TOGGLE_SNEAK || {};
  patches.togglesprint = { settings: {} };
  if (typeof ts.enabled === 'boolean') patches.togglesprint.enabled = ts.enabled;
  if (ts.TOGGLE_SNEAK_HUD_CHILD?.enabled === false) patches.togglesprint.settings.text = false;
  if (ts.options?.toggleSneakContainer || ts.options?.toggleSneak) patches.togglesprint.settings.sneak = true;

  if (modsJson.MOTION_BLUR?.enabled) notes.push('Motion Blur has no Apsis equivalent and was skipped.');
  separate(patches);
  return { patches, notes };
}

function applyHud(ctx, patches) {
  const file = path.join(ctx.instance, 'config', 'apsis-client.json');
  let root = { version: '1.0.0', lastServer: '', modules: {} };
  if (isFile(file)) { try { root = JSON.parse(fs.readFileSync(file, 'utf8')); root.modules ||= {}; } catch { /* rewrite */ } }
  for (const [id, p] of Object.entries(patches)) {
    const m = root.modules[id] || {};
    if (typeof p.enabled === 'boolean') m.enabled = p.enabled;
    m.settings = { ...(m.settings || {}), ...p.settings };
    for (const k of ['x', 'y', 'scale']) if (p[k] !== undefined) m[k] = p[k];
    root.modules[id] = m;
  }
  writeFileSafe(ctx, file, JSON.stringify(root, null, 2));
  return Object.entries(patches).filter(([, p]) => p.enabled).map(([id]) => id);
}

// ------------------------------------------------------------------ per-profile import

function copyPacks(ctx, kind) {
  const src = path.join(GAME, kind);
  const dest = path.join(ctx.instance, kind);
  let copied = 0; let present = 0;
  for (const name of list(src)) {
    const from = path.join(src, name); const to = path.join(dest, name);
    if (exists(to)) { present++; continue; }
    fs.mkdirSync(dest, { recursive: true });
    if (isDir(from)) fs.cpSync(from, to, { recursive: true }); else fs.copyFileSync(from, to);
    copied++;
  }
  return { copied, present };
}

function mergeServers(ctx) {
  const sources = [path.join(GAME, 'servers.dat'), ...list(path.join(LUNAR, 'profiles')).map((p) => path.join(LUNAR, 'profiles', p, 'servers.dat'))].filter(isFile)
    .sort((a, b) => mtime(b) - mtime(a));
  const file = path.join(ctx.instance, 'servers.dat');
  let entries = [];
  if (isFile(file)) { try { entries = nbt.readServers(fs.readFileSync(file)); } catch { entries = []; } }
  const seen = new Set(entries.map((e) => e.ip.toLowerCase()));
  let added = 0;
  for (const src of sources) {
    let list2 = [];
    try { list2 = nbt.readServers(fs.readFileSync(src)); } catch { continue; }
    for (const e of list2) {
      const key = e.ip.toLowerCase();
      if (!key || seen.has(key)) continue;
      seen.add(key); entries.push(e); added++;
    }
  }
  if (added) writeFileSafe(ctx, file, nbt.writeServers(entries));
  return { added, total: entries.length };
}

function importMods(ctx, profile) {
  const result = { imported: [], skipped: [] };
  const dirs = lunarModFolders()[profile.mcVersion] || [];
  if (!dirs.length) { result.none = `Lunar has no Fabric mods for ${profile.mcVersion}`; return result; }
  const modsDir = path.join(ctx.instance, 'mods');
  fs.mkdirSync(modsDir, { recursive: true });

  // What the profile already has.
  const have = new Map();
  for (const f of list(modsDir).filter((x) => x.endsWith('.jar'))) {
    const info = modInfo(path.join(modsDir, f));
    if (info) have.set(info.id, { ...info, file: f });
  }
  // Candidates from Lunar, newest folder first; .disabled files stay disabled in Lunar and here.
  const candidates = new Map();
  for (const dir of dirs) {
    for (const f of list(dir)) {
      if (!f.endsWith('.jar')) continue;
      const file = path.join(dir, f);
      if (LUNAR_INTERNAL.test(f)) { result.skipped.push({ file: f, reason: 'Lunar-internal' }); continue; }
      const info = modInfo(file);
      if (!info) { result.skipped.push({ file: f, reason: 'not a Fabric mod' }); continue; }
      if (LUNAR_INTERNAL.test(info.id)) { result.skipped.push({ file: f, reason: 'Lunar-internal' }); continue; }
      if (have.has(info.id)) continue; // already installed (any version)
      if (candidates.has(info.id)) continue;
      const mc = info.depends.minecraft;
      const ok = mc === undefined ? true : satisfies(profile.mcVersion, mc);
      if (ok === false) { result.skipped.push({ file: f, reason: `needs Minecraft ${[].concat(mc).join(' or ')}` }); continue; }
      if (ok === null) { result.skipped.push({ file: f, reason: 'couldn\'t check its Minecraft version' }); continue; }
      candidates.set(info.id, { ...info, file, name: f });
    }
  }
  // Drop mods whose required dependencies won't be there, until nothing changes.
  let changed = true;
  while (changed) {
    changed = false;
    const provided = new Set(LOADER_PROVIDES);
    for (const m of [...have.values(), ...candidates.values()]) for (const id of m.provides) provided.add(id);
    for (const [id, m] of candidates) {
      const missing = Object.keys(m.depends).filter((d) => !provided.has(d));
      // `breaks` lists version ranges: only a present mod inside that range is a conflict.
      const breaks = Object.entries(m.breaks).filter(([d, range]) => {
        const other = d !== id && (have.get(d) || candidates.get(d));
        return other && satisfies(other.version, range) !== false;
      }).map(([d]) => d);
      if (missing.length || breaks.length) {
        candidates.delete(id);
        result.skipped.push({ file: m.name, reason: missing.length ? `missing ${missing.join(', ')}` : `conflicts with ${breaks.join(', ')}` });
        changed = true;
      }
    }
  }
  for (const m of candidates.values()) {
    fs.copyFileSync(m.file, path.join(modsDir, m.name));
    result.imported.push({ file: m.name, id: m.id, name: m.name.replace(/\.jar$/, '') });
  }
  return result;
}

function importProfile(profile, { hud, isRunning }) {
  const instance = paths.instance(profile.id);
  const stamp = new Date().toISOString().replace(/[:.]/g, '-');
  const ctx = { instance, backup: path.join(instance, 'apsis-import-backup', stamp), backedUp: [] };
  const r = { id: profile.id, name: profile.name, mcVersion: profile.mcVersion, loader: profile.loader };
  if (isRunning?.(profile.id)) { r.skippedReason = 'running: close the game and import again'; return r; }
  fs.mkdirSync(instance, { recursive: true });
  const legacy = profile.mcVersion === '1.8.9' || /^1\.[0-8](\.|$)/.test(profile.mcVersion);

  // Game & video settings.
  const options = newest('options.txt');
  if (options) {
    const text = fs.readFileSync(options, 'utf8');
    const target = path.join(instance, 'options.txt');
    if (legacy) {
      const t = translateTo189(text, isFile(target) ? fs.readFileSync(target, 'utf8') : '');
      writeFileSafe(ctx, target, t.text);
      r.options = `translated for ${profile.mcVersion} (${t.keys} keybinds)`;
    } else {
      writeFileSafe(ctx, target, text);
      r.options = 'copied';
    }
  }
  r.extraOptions = [];
  for (const n of ['optionsof.txt', 'optionsshaders.txt']) {
    const src = newest(n);
    if (src) { writeFileSafe(ctx, path.join(instance, n), fs.readFileSync(src)); r.extraOptions.push(n); }
  }

  r.servers = mergeServers(ctx);
  r.resourcepacks = copyPacks(ctx, 'resourcepacks');
  if (profile.loader === 'fabric') r.shaderpacks = copyPacks(ctx, 'shaderpacks');
  if (profile.loader === 'fabric') r.mods = importMods(ctx, profile);
  if (hud && profile.loader !== 'vanilla') r.hud = applyHud(ctx, hud.patches);
  r.backup = ctx.backedUp.length ? path.relative(paths.root(), ctx.backup) : null;
  r.backedUp = ctx.backedUp;
  return r;
}

/** Runs the import for every Apsis profile (or the given ids). Returns a summary. */
function run({ profileIds = null, isRunning = null } = {}) {
  const source = scan();
  if (!source.found) throw new Error(`No Lunar Client data found in ${source.lunarDir} or ${source.gameDir}.`);
  const lp = lunarModProfile();
  let hud = null; let notes = [];
  if (lp) {
    try {
      const t = translateLunarHud(JSON.parse(fs.readFileSync(path.join(lp.dir, 'mods.json'), 'utf8')));
      hud = t; notes = t.notes;
    } catch (e) { notes.push(`Couldn't read Lunar mod settings: ${e.message}`); }
  }
  const targets = profiles.list().filter((p) => !profileIds || profileIds.includes(p.id));
  const results = targets.map((p) => {
    try { return importProfile(p, { hud, isRunning }); } catch (e) { return { id: p.id, name: p.name, mcVersion: p.mcVersion, loader: p.loader, error: e.message }; }
  });
  const summary = { at: Date.now(), source, lunarModProfile: lp?.name || null, notes, profiles: results };
  fs.mkdirSync(path.dirname(SUMMARY_FILE()), { recursive: true });
  fs.writeFileSync(SUMMARY_FILE(), JSON.stringify(summary, null, 2));
  return summary;
}

function lastSummary() {
  try { return JSON.parse(fs.readFileSync(SUMMARY_FILE(), 'utf8')); } catch { return null; }
}

/** Writes module patches into a profile's Apsis config, backing up the old file first. */
function patchApsisConfig(profile, patches) {
  const instance = paths.instance(profile.id);
  const stamp = new Date().toISOString().replace(/[:.]/g, '-');
  const ctx = { instance, backup: path.join(instance, 'apsis-import-backup', stamp), backedUp: [] };
  return applyHud(ctx, patches);
}

module.exports = {
  scan, run, lastSummary, satisfies, translateLunarHud, translateTo189, modInfo, patchApsisConfig,
  LUNAR_DIR: LUNAR, GAME_DIR: GAME, LUNAR_DEFAULT_ON, lunarKey, APSIS_KEYS,
};
