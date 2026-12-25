// Launcher profiles (our own, not Lunar's): a Minecraft version + loader + settings.
const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');
const paths = require('./paths');

const file = () => path.join(paths.dataDir(), 'profiles.json');
const LOADERS = ['vanilla', 'fabric', 'forge'];
let cache = null;

function defaults(latestRelease) {
  const now = Date.now();
  const mk = (name, mcVersion, loader, memoryMb, accent) => ({
    id: crypto.randomUUID(), name, mcVersion, loader, loaderVersion: null, versionId: null,
    memoryMb, accent, mods: [], pinned: true, createdAt: now, lastPlayedAt: null, playSeconds: 0, launchCount: 0,
  });
  return [
    mk(`Minecraft ${latestRelease}`, latestRelease, 'vanilla', 4096, 'blue'),
    mk('1.21.11 Fabric', '1.21.11', 'fabric', 4096, 'violet'),
    mk('1.8.9 PvP', '1.8.9', 'forge', 2048, 'amber'),
  ];
}

function load() {
  if (cache) return cache;
  try {
    cache = JSON.parse(fs.readFileSync(file(), 'utf8'));
  } catch {
    cache = null;
  }
  return cache;
}

function save() {
  fs.mkdirSync(path.dirname(file()), { recursive: true });
  fs.writeFileSync(file(), JSON.stringify(cache, null, 2));
}

function ensureSeeded(latestRelease) {
  if (load()) return cache;
  cache = defaults(latestRelease || '1.21.11');
  save();
  return cache;
}

function list() {
  return load() || [];
}

function get(id) {
  const p = list().find((x) => x.id === id);
  if (!p) throw new Error('Profile not found');
  return p;
}

function sanitize(patch) {
  const out = {};
  if (typeof patch.name === 'string') out.name = patch.name.trim().slice(0, 48) || 'Untitled';
  if (typeof patch.mcVersion === 'string' && /^[\w.\- ]{1,40}$/.test(patch.mcVersion)) out.mcVersion = patch.mcVersion;
  if (LOADERS.includes(patch.loader)) out.loader = patch.loader;
  if (patch.memoryMb != null) out.memoryMb = Math.min(32768, Math.max(1024, Math.round(Number(patch.memoryMb) || 4096)));
  if (typeof patch.pinned === 'boolean') out.pinned = patch.pinned;
  if (typeof patch.builtinMods === 'boolean') out.builtinMods = patch.builtinMods;
  if (typeof patch.fpsBoost === 'boolean' || patch.fpsBoost === null) out.fpsBoost = patch.fpsBoost;
  if (typeof patch.accent === 'string') out.accent = patch.accent.slice(0, 16);
  // A specific Forge / Fabric build, or null for the recommended one.
  if (patch.loaderVersion === null || (typeof patch.loaderVersion === 'string' && /^[\w.+\-]{1,64}$/.test(patch.loaderVersion))) out.loaderVersion = patch.loaderVersion || null;
  return out;
}

function create(patch) {
  const p = {
    id: crypto.randomUUID(), name: 'New profile', mcVersion: '1.21.11', loader: 'vanilla', loaderVersion: null,
    versionId: null, memoryMb: 4096, accent: 'blue', mods: [], pinned: false, builtinMods: true,
    createdAt: Date.now(), lastPlayedAt: null, playSeconds: 0, launchCount: 0,
    ...sanitize(patch),
  };
  list().push(p);
  save();
  return p;
}

function update(id, patch) {
  const p = get(id);
  const clean = sanitize(patch);
  // Changing version or loader invalidates the installed version id (and mods).
  if ((clean.mcVersion && clean.mcVersion !== p.mcVersion) || (clean.loader && clean.loader !== p.loader)) {
    p.versionId = null;
    p.loaderVersion = null;
  } else if ('loaderVersion' in clean && clean.loaderVersion !== p.loaderVersion) {
    p.versionId = null; // install the chosen build on the next launch
  }
  Object.assign(p, clean);
  save();
  return p;
}

// Internal updates from the launcher (version ids, stats, mods).
function patchInternal(id, patch) {
  const p = get(id);
  Object.assign(p, patch);
  save();
  return p;
}

function remove(id) {
  cache = list().filter((x) => x.id !== id);
  save();
  // The game folder (worlds!) is kept on purpose; the UI tells the user where it is.
}

module.exports = { ensureSeeded, list, get, create, update, patchInternal, remove };
