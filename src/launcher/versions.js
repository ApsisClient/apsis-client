// Mojang version manifest: every release, snapshot, beta and alpha.
const fs = require('node:fs');
const path = require('node:path');
const paths = require('./paths');

const MANIFEST_URL = 'https://piston-meta.mojang.com/mc/game/version_manifest_v2.json';
const TTL = 10 * 60 * 1000;
let cached = null;
let cachedAt = 0;

async function manifest(force = false) {
  if (!force && cached && Date.now() - cachedAt < TTL) return cached;
  const file = path.join(paths.cache(), 'version_manifest_v2.json');
  try {
    const res = await fetch(MANIFEST_URL);
    if (!res.ok) throw new Error(`Mojang manifest HTTP ${res.status}`);
    cached = await res.json();
    cachedAt = Date.now();
    fs.mkdirSync(paths.cache(), { recursive: true });
    fs.writeFileSync(file, JSON.stringify(cached));
  } catch (e) {
    // Offline: fall back to the last copy we saw.
    if (!cached && fs.existsSync(file)) cached = JSON.parse(fs.readFileSync(file, 'utf8'));
    if (!cached) throw e;
  }
  return cached;
}

async function find(id) {
  const m = await manifest();
  const v = m.versions.find((x) => x.id === id);
  if (!v) throw new Error(`Unknown Minecraft version ${id}`);
  return v;
}

function isInstalled(id) {
  return fs.existsSync(path.join(paths.root(), 'versions', id, '.companion-installed'));
}

// Java requirement read from the installed version JSON (exact, no guessing).
function installedJava(id) {
  try {
    const raw = JSON.parse(fs.readFileSync(path.join(paths.root(), 'versions', id, `${id}.json`), 'utf8'));
    return require('./java').requirementFor(raw);
  } catch {
    return null;
  }
}

async function list() {
  const m = await manifest();
  return {
    latest: m.latest,
    versions: m.versions.map((v) => {
      const installed = isInstalled(v.id);
      return {
        id: v.id,
        type: v.type, // release | snapshot | old_beta | old_alpha
        releaseTime: v.releaseTime,
        installed,
        java: installed ? installedJava(v.id) : null,
      };
    }),
  };
}

module.exports = { manifest, find, list, isInstalled };
