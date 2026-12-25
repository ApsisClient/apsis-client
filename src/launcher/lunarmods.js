// "Import Mods from Lunar Client": finds the third-party mod jars Lunar has downloaded, lets the
// player pick which to copy into an Apsis profile, and maps the Lunar mods they had enabled to
// Apsis modules (or an open-source Modrinth mod when Apsis has no equivalent).
//
// Lunar is only ever read. Jars are copied out of ~/.lunarclient (Windows:
// %USERPROFILE%\.lunarclient); nothing there is written, moved, renamed or deleted.
const fs = require('node:fs');
const path = require('node:path');
const paths = require('./paths');
const profiles = require('./profiles');
const zip = require('./ziputil');
const lunarimport = require('./lunarimport');

const LUNAR = lunarimport.LUNAR_DIR;
const tilde = (p) => p.replace(require('node:os').homedir(), '~');

// Lunar's own jars (closed source, only work inside Lunar) are never offered.
const PROPRIETARY_FILE = /^(lunar|ichor|genesis|moonsworth|lcqt|common|modern|client-natives|optifine-lunar)[-_.]/i;
const PROPRIETARY_ID = /lunar|ichor|genesis|moonsworth|apsis/i;
// Mods known to break or hang an Apsis launch: offered, but unchecked and with a warning.
const CAUTION = {
  essential: 'Essential needs its own launcher integration and can hang Apsis at startup.',
  'essential-container': 'Essential needs its own launcher integration and can hang Apsis at startup.',
  optifabric: 'OptiFine doesn\'t mix with Sodium/Iris; Apsis profiles use those instead.',
};
const LOADER_PROVIDES = new Set(['minecraft', 'fabricloader', 'fabric-loader', 'java', 'mixinextras', 'forge', 'neoforge', 'fml', 'mcp']);

const isDir = (p) => { try { return fs.statSync(p).isDirectory(); } catch { return false; } };
const isFile = (p) => { try { return fs.statSync(p).isFile(); } catch { return false; } };
const list = (d) => (isDir(d) ? fs.readdirSync(d).filter((f) => !f.startsWith('.')) : []);

// ------------------------------------------------------------------ reading jars

/** Minimal mods.toml reader: the first [[mods]] entry and the minecraft dependency range. */
function parseModsToml(text) {
  const get = (block, key) => (block.match(new RegExp(`^\\s*${key}\\s*=\\s*"([^"]*)"`, 'm')) || [])[1];
  const modsBlock = text.split(/^\s*\[\[mods\]\]\s*$/m)[1] || '';
  const firstMod = modsBlock.split(/^\s*\[/m)[0];
  const id = get(firstMod, 'modId');
  if (!id) return null;
  let mc = null;
  for (const dep of text.split(/^\s*\[\[dependencies\.[^\]]+\]\]\s*$/m).slice(1)) {
    if (get(dep, 'modId') === 'minecraft') { mc = get(dep, 'versionRange') || null; break; }
  }
  const deps = [];
  for (const dep of text.split(/^\s*\[\[dependencies\.[^\]]+\]\]\s*$/m).slice(1)) {
    const d = get(dep, 'modId');
    const mandatory = /mandatory\s*=\s*true/.test(dep) || /type\s*=\s*"required"/.test(dep);
    if (d && mandatory) deps.push(d);
  }
  return { id, name: get(firstMod, 'displayName') || id, version: get(firstMod, 'version') || '', mcRange: mc, depends: deps };
}

/** Maven range "[1.20.1,1.21)" -> a Fabric-style predicate the satisfies() helper understands. */
function mavenToPredicate(range) {
  if (!range) return null;
  const m = String(range).trim().match(/^([[(])\s*([^,\])]*)\s*(?:,\s*([^\])]*))?\s*([\])])$/);
  if (!m) return null;
  const [, open, lo, hi, close] = m;
  if (hi === undefined) return lo ? `=${lo}` : null; // [1.20.1]
  const parts = [];
  if (lo) parts.push(`${open === '[' ? '>=' : '>'}${lo}`);
  if (hi) parts.push(`${close === ']' ? '<=' : '<'}${hi}`);
  return parts.join(' ') || '*';
}

/** What a jar is: { loader, id, name, version, mc (predicate or null), depends[], provides[] } or null. */
function readJar(file) {
  const fabric = lunarimport.modInfo(file);
  if (fabric) {
    return {
      loader: 'fabric', id: fabric.id, name: fabric.name, version: fabric.version,
      mc: fabric.depends.minecraft ?? null, depends: Object.keys(fabric.depends), provides: fabric.provides, breaks: fabric.breaks,
    };
  }
  let z;
  try { z = zip.openFile(file); } catch { return null; }
  const toml = z.read('META-INF/mods.toml') || z.read('META-INF/neoforge.mods.toml');
  if (toml) {
    const t = parseModsToml(toml.toString('utf8'));
    if (t) {
      return {
        loader: z.names.includes('META-INF/neoforge.mods.toml') ? 'neoforge' : 'forge',
        id: t.id, name: t.name, version: t.version === '${file.jarVersion}' ? '' : t.version,
        mc: mavenToPredicate(t.mcRange), depends: t.depends, provides: [t.id], breaks: {},
      };
    }
  }
  const info = z.read('mcmod.info');
  if (info) {
    try {
      const raw = JSON.parse(info.toString('utf8').replace(/^\uFEFF/, ''));
      const m = Array.isArray(raw) ? raw[0] : (raw.modList || [])[0];
      if (m && m.modid) {
        return {
          loader: 'forge', id: String(m.modid), name: m.name || m.modid, version: String(m.version || ''),
          mc: m.mcversion && !/\$\{/.test(m.mcversion) ? `=${m.mcversion}` : null, depends: [], provides: [String(m.modid)], breaks: {},
        };
      }
    } catch { /* not readable */ }
  }
  return null;
}

// ------------------------------------------------------------------ scanning Lunar

/** Every folder under ~/.lunarclient that can hold third-party mod jars, with a label and version hint. */
function jarFolders() {
  const out = [];
  // Per-version mod folders: profiles/<group>/mods/fabric-26.3/, and flat profiles/<name>/mods/.
  for (const prof of list(path.join(LUNAR, 'profiles'))) {
    const mods = path.join(LUNAR, 'profiles', prof, 'mods');
    if (!isDir(mods)) continue;
    out.push({ dir: mods, label: `Lunar profile ${prof}`, loader: null, mcVersion: null });
    for (const sub of list(mods)) {
      const m = sub.match(/^(fabric|forge|neoforge)-(.+)$/);
      if (m && isDir(path.join(mods, sub))) out.push({ dir: path.join(mods, sub), label: `Lunar profile ${prof} (${m[1]} ${m[2]})`, loader: m[1], mcVersion: m[2] });
    }
  }
  // Offline copies and download caches (Modrinth / CurseForge) Lunar keeps for its mod browser.
  const walk = (dir, label, depth) => {
    if (depth < 0 || !isDir(dir)) return;
    if (list(dir).some((f) => f.endsWith('.jar'))) out.push({ dir, label, loader: null, mcVersion: null });
    for (const f of list(dir)) {
      if (f === 'jre' || f === 'natives') continue;
      if (isDir(path.join(dir, f))) walk(path.join(dir, f), label, depth - 1);
    }
  };
  walk(path.join(LUNAR, 'offline'), 'Lunar offline files', 3);
  for (const c of ['cache', 'launcher-cache', 'game-cache', 'mx-cache', 'shared']) {
    for (const sub of list(path.join(LUNAR, c))) {
      if (/modrinth|curse|mods?$/i.test(sub)) walk(path.join(LUNAR, c, sub), `Lunar ${c}/${sub}`, 4);
    }
  }
  return out;
}

let cache = null; // { at, jars }

/**
 * All third-party mod jars Lunar has. Each: { key, file (~-path), filename, name, id, version,
 * loader, mcVersion (exact, from its folder) or mc (predicate), source }.
 */
function scanJars({ fresh = false } = {}) {
  if (!fresh && cache && Date.now() - cache.at < 15000) return cache.jars;
  const byKey = new Map();
  const skipped = [];
  for (const folder of jarFolders()) {
    for (const f of list(folder.dir)) {
      if (!f.endsWith('.jar')) continue;
      const full = path.join(folder.dir, f);
      if (!isFile(full)) continue;
      if (PROPRIETARY_FILE.test(f)) continue; // Lunar's own code
      const info = readJar(full);
      if (!info) { skipped.push({ file: f, reason: 'not a Fabric or Forge mod' }); continue; }
      if (PROPRIETARY_ID.test(info.id)) continue;
      const loader = folder.loader || info.loader;
      const key = `${loader}|${folder.mcVersion || info.mc || '?'}|${info.id}|${info.version}`;
      if (byKey.has(key)) continue;
      byKey.set(key, {
        key, path: full, file: tilde(full), filename: f, name: info.name, id: info.id, version: info.version,
        loader, mcVersion: folder.mcVersion, mc: info.mc, depends: info.depends, provides: info.provides, breaks: info.breaks || {},
        source: folder.label,
      });
    }
  }
  const jars = [...byKey.values()].sort((a, b) => a.name.localeCompare(b.name) || String(b.mcVersion).localeCompare(String(a.mcVersion)));
  cache = { at: Date.now(), jars, skipped };
  return jars;
}

/** true, false, or null (unknown) for whether a Lunar jar fits this Apsis profile. */
function fits(jar, profile) {
  if (jar.loader !== profile.loader) return false;
  if (jar.mcVersion) return jar.mcVersion === profile.mcVersion;
  if (!jar.mc) return null;
  return lunarimport.satisfies(profile.mcVersion, jar.mc);
}

const modsDir = (profile) => path.join(paths.instance(profile.id), 'mods');

/** Mod ids already in the profile's mods folder. */
function installedIds(profile) {
  const ids = new Map();
  for (const f of list(modsDir(profile))) {
    if (!f.endsWith('.jar')) continue;
    const info = readJar(path.join(modsDir(profile), f));
    if (info) for (const id of info.provides || [info.id]) ids.set(id, f);
  }
  return ids;
}

/**
 * What the wizard shows for one profile: the jars that fit (with their state) and how many
 * didn't. Each candidate: { key, name, version, file, source, state: 'new'|'installed'|'unknown', missing[] }.
 */
function plan(profileId) {
  const profile = profiles.get(profileId);
  if (!profile) throw new Error('Profile not found.');
  const found = isDir(LUNAR);
  if (!found) return { found, lunarDir: tilde(LUNAR), profile: summary(profile), candidates: [], otherVersions: 0 };
  const jars = scanJars({ fresh: true });
  const have = installedIds(profile);
  const candidates = [];
  let otherVersions = 0;
  const seenIds = new Set();
  // Exact-version folder builds first, so they win over a flat-folder copy of the same mod.
  const ordered = [...jars].sort((a, b) => Number(b.mcVersion === profile.mcVersion) - Number(a.mcVersion === profile.mcVersion));
  for (const j of ordered) {
    const ok = fits(j, profile);
    if (ok === false) { otherVersions++; continue; }
    if (seenIds.has(j.id)) continue; // one build per mod id: the first is the exact-version one
    seenIds.add(j.id);
    candidates.push({
      key: j.key, id: j.id, name: j.name, version: j.version, file: j.file, source: j.source,
      state: have.has(j.id) ? 'installed' : ok === null ? 'unknown' : 'new', depends: j.depends, provides: j.provides,
      caution: CAUTION[j.id] || null,
    });
  }
  // Dependencies: present in the profile, Fabric itself, or another candidate.
  const provided = new Set([...LOADER_PROVIDES, ...have.keys(), ...candidates.flatMap((c) => c.provides || [c.id])]);
  for (const c of candidates) c.missing = (c.depends || []).filter((d) => !provided.has(d));
  for (const c of candidates) { delete c.depends; delete c.provides; }
  return { found, lunarDir: tilde(LUNAR), profile: summary(profile), candidates, otherVersions };
}

const summary = (p) => ({ id: p.id, name: p.name, mcVersion: p.mcVersion, loader: p.loader });

/** Copies the chosen jars (by key) from Lunar into the profile. Lunar's files are only read. */
function copy(profileId, keys, { isRunning } = {}) {
  const profile = profiles.get(profileId);
  if (!profile) throw new Error('Profile not found.');
  if (profile.loader === 'vanilla') throw new Error('Switch this profile to Fabric or Forge first.');
  if (isRunning?.(profileId)) throw new Error('Close the game first: mods are loaded at startup.');
  const wanted = new Set(keys);
  const jars = scanJars().filter((j) => wanted.has(j.key));
  const have = installedIds(profile);
  const selectedProvides = new Set(jars.flatMap((j) => j.provides || [j.id]));
  const result = { copied: [], skipped: [] };
  const dir = modsDir(profile);
  fs.mkdirSync(dir, { recursive: true });
  const lunarRoot = path.resolve(LUNAR) + path.sep;
  for (const j of jars) {
    if (fits(j, profile) === false) { result.skipped.push({ name: j.name, reason: `made for ${j.loader} ${j.mcVersion || j.mc}` }); continue; }
    if (have.has(j.id)) { result.skipped.push({ name: j.name, reason: 'already installed' }); continue; }
    const missing = (j.depends || []).filter((d) => !LOADER_PROVIDES.has(d) && !have.has(d) && !selectedProvides.has(d));
    if (missing.length) { result.skipped.push({ name: j.name, reason: `needs ${missing.join(', ')}` }); continue; }
    let dest = path.join(dir, path.basename(j.filename));
    if (path.resolve(dest).startsWith(lunarRoot)) throw new Error('Refusing to write inside the Lunar folder.');
    if (fs.existsSync(dest)) dest = path.join(dir, `${path.basename(j.filename, '.jar')}-lunar.jar`);
    fs.copyFileSync(j.path, dest, fs.constants.COPYFILE_EXCL);
    have.set(j.id, path.basename(dest));
    result.copied.push({ name: j.name, version: j.version, file: path.basename(dest) });
  }
  return result;
}

// ------------------------------------------------------------------ Lunar mod settings -> Apsis

/** Lunar mods that Apsis has built in (Lunar key -> Apsis module id). */
const BUILT_IN = {
  FPS: 'fps', CPS: 'cps', KEYSTROKES: 'keystrokes', ARMORSTATUS: 'armor', POTION_EFFECTS: 'potions', COORDINATES: 'coords',
  TOGGLE_SNEAK: 'togglesprint', WAYPOINTS: 'waypoints', ITEM_PHYSICS: 'itemphysics', TNT_COUNTDOWN: 'tnttimer',
  BLOCK_OUTLINE: 'blockoutline', CROSSHAIR: 'crosshair', HIT_COLOR: 'hitcolor', PING: 'ping', ZOOM: 'zoom', FREELOOK: 'freelook',
  TIME_CHANGER: 'timechanger', WEATHER_CHANGER: 'weather', COMBO: 'combo', REACH_DISPLAY: 'reach', SCOREBOARD: 'scoreboard',
  BOSSBAR: 'bossbar', CHAT: 'chattweaks', SHULKER_PREVIEW: 'tooltips', TOOLTIP_PREVIEW: 'tooltips', HITBOX: 'hitboxes',
  AUTO_TEXT_HOTKEY: 'autotext', SERVER_ADDRESS: 'serverip', PACK_DISPLAY: 'packdisplay', MEMORY: 'memory', MEDIA_PLAYER: 'spotify',
  LIGHTING: 'fullbright',
};

/** Open-source Modrinth mods for Lunar features Apsis doesn't build in. */
const MODRINTH = {
  REPLAYMOD: { slug: 'replaymod', title: 'Replay Mod' },
  SATURATION: { slug: 'appleskin', title: 'AppleSkin' },
  MINIMAP: { slug: 'xaeros-minimap-fair', title: 'Xaero\'s Minimap (Fair-Play)', note: 'Fair-Play edition: no entity radar or cave map, so it\'s allowed on Hypixel.' },
  WAILA: { slug: 'jade', title: 'Jade' },
  '3D_SKINS': { slug: '3dskinlayers', title: '3D Skin Layers' },
  WORLDEDIT_CUI: { slug: 'worldedit-cui', title: 'WorldEdit CUI' },
  LIGHT_OVERLAY: { slug: 'light-overlay', title: 'Light Overlay' },
  CHUNK_BORDERS: { slug: 'light-overlay', title: 'Light Overlay', skip: true },
  SCROLLABLE_TOOLTIPS: { slug: 'shulkerboxtooltip', title: 'Shulker Box Tooltip', skip: true },
};

function lunarProfiles() {
  const dir = path.join(LUNAR, 'settings', 'game');
  let mgr = [];
  try { mgr = JSON.parse(fs.readFileSync(path.join(dir, 'profile_manager.json'), 'utf8')); } catch { /* none */ }
  const out = [];
  for (const name of list(dir)) {
    if (!isFile(path.join(dir, name, 'mods.json'))) continue;
    const m = mgr.find((p) => p.name === name) || {};
    out.push({ name, displayName: m.displayName || name, active: Boolean(m.active) });
  }
  return out.sort((a, b) => Number(b.active) - Number(a.active) || a.displayName.localeCompare(b.displayName));
}

function readModsJson(name) {
  const dir = path.join(LUNAR, 'settings', 'game');
  const safe = path.basename(String(name || ''));
  const file = path.join(dir, safe, 'mods.json');
  if (!isFile(file)) throw new Error('That Lunar profile has no mod settings.');
  return JSON.parse(fs.readFileSync(file, 'utf8'));
}

const pretty = (key) => key.toLowerCase().split('_').map((w) => w[0].toUpperCase() + w.slice(1)).join(' ').replace(/^(\d)d /, '$1D ');

/** Which Lunar mods were on, and what each becomes in Apsis. */
function settingsPlan(lunarProfile) {
  const all = lunarProfiles();
  const chosen = lunarProfile || all[0]?.name;
  if (!chosen) return { profiles: all, chosen: null, builtIn: [], modrinth: [], unsupported: [] };
  const mods = readModsJson(chosen);
  const isOn = (key) => {
    const e = mods[key];
    if (key === 'LIGHTING') return e?.options?.fullBright === true;
    if (!e || typeof e !== 'object') return lunarimport.LUNAR_DEFAULT_ON.has(key);
    if (typeof e.enabled === 'boolean') return e.enabled;
    return lunarimport.LUNAR_DEFAULT_ON.has(key);
  };
  const keys = Object.keys(mods).filter((k) => /^[A-Z0-9_]+$/.test(k));
  for (const k of lunarimport.LUNAR_DEFAULT_ON) if (!keys.includes(k)) keys.push(k);
  const catalog = require('./clientmods').catalog();
  const builtIn = []; const modrinth = []; const unsupported = [];
  const seenModule = new Set();
  for (const key of keys.filter(isOn).sort()) {
    if (BUILT_IN[key]) {
      if (seenModule.has(BUILT_IN[key])) continue;
      seenModule.add(BUILT_IN[key]);
      const mod = catalog.find((m) => m.id === BUILT_IN[key]);
      builtIn.push({ lunar: key, lunarLabel: pretty(key), label: mod?.name || pretty(key), module: BUILT_IN[key], description: mod?.description || '' });
    } else if (MODRINTH[key] && !MODRINTH[key].skip) {
      modrinth.push({ lunar: key, label: pretty(key), ...MODRINTH[key] });
    } else {
      unsupported.push({ lunar: key, label: pretty(key) });
    }
  }
  // Shaders and connected-texture packs in Lunar's game folder: Iris and Continuity read them.
  const game = lunarimport.GAME_DIR;
  if (list(path.join(game, 'shaderpacks')).length) modrinth.push({ lunar: 'SHADERS', label: 'Shaders', slug: 'iris', title: 'Iris Shaders', note: 'Runs your shader packs (needs Sodium, installed with it).' });
  if (list(path.join(game, 'resourcepacks')).length) modrinth.push({ lunar: 'CONNECTED_TEXTURES', label: 'Connected textures', slug: 'continuity', title: 'Continuity', note: 'Connected glass and other CTM resource packs.' });
  return { profiles: all, chosen, builtIn, modrinth, unsupported };
}

/**
 * Turns on the chosen Apsis modules in an Apsis profile, with Lunar's HUD positions and settings
 * where the existing importer knows them. Only the profile's Apsis config changes (backed up first).
 */
function applySettings(profileId, lunarProfile, moduleIds, { isRunning } = {}) {
  const profile = profiles.get(profileId);
  if (!profile) throw new Error('Profile not found.');
  if (profile.loader === 'vanilla') throw new Error('Apsis modules need a Fabric or Forge profile.');
  if (isRunning?.(profileId)) throw new Error('Close the game first: it saves its own settings when it quits.');
  const want = new Set(moduleIds);
  const t = lunarimport.translateLunarHud(readModsJson(lunarProfile));
  const patches = {};
  for (const id of want) {
    const p = t.patches[id] ? { ...t.patches[id] } : { settings: {} };
    p.enabled = true;
    patches[id] = p;
  }
  const enabled = lunarimport.patchApsisConfig(profile, patches);
  return { enabled, notes: t.notes };
}

module.exports = { scanJars, plan, copy, settingsPlan, applySettings, lunarProfiles, readJar, mavenToPredicate, fits, BUILT_IN, MODRINTH };
