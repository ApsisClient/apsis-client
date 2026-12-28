// Bedrock Edition on a Mac: Apsis finds an installed app that can run it and opens that app. The game
// itself runs through that app's own Wine engine with the player's own Microsoft licence; Apsis ships
// none of it, and the Apsis in-game mods (Java Edition) don't load there.
const { execFile } = require('node:child_process');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');

const APPS = [
  {
    id: 'blockintosh', name: 'Blockintosh', page: 'https://blockintosh.org',
    match: (p) => /^blockintosh/i.test(p.name),
    about: 'Free and open source. Worlds, add-ons, Realms, servers and controllers. Can also load client mods. About 800 MB plus the game.',
  },
  {
    id: 'flarial', name: 'Flarial', page: 'https://flarial.xyz/download/',
    match: (p) => p.bundleId === 'xyz.flarial.launcher',
    about: 'Bedrock with the Flarial mods (HUD, zoom, freelook). Mac support is experimental, with no controller support yet.',
  },
];

function plist(app) {
  return new Promise((resolve) => execFile('/usr/bin/plutil', ['-convert', 'json', '-o', '-', path.join(app, 'Contents', 'Info.plist')], (e, out) => {
    try { resolve(e ? null : JSON.parse(out)); } catch { resolve(null); }
  }));
}

/** Folders to look in; a mounted disk image doesn't count, since these apps can't run properly from one. */
const DIRS = [path.join('/', 'Applications'), path.join(os.homedir(), 'Applications')];

async function list({ dirs = DIRS, platform = process.platform, arch = process.arch } = {}) {
  const found = new Map();
  if (platform === 'darwin') {
    for (const dir of dirs) {
      let names = [];
      try { names = fs.readdirSync(dir).filter((n) => /^(blockintosh|flarial).*\.app$/i.test(n)); } catch { /* no such folder */ }
      for (const n of names) {
        const info = await plist(path.join(dir, n));
        if (!info) continue;
        const app = APPS.find((a) => a.match({ name: n, bundleId: info.CFBundleIdentifier }));
        if (app && !found.has(app.id)) found.set(app.id, { path: path.join(dir, n), version: String(info.CFBundleShortVersionString || '') });
      }
    }
  }
  return {
    supported: platform === 'win32' || (platform === 'darwin' && arch === 'arm64' && Number(os.release().split('.')[0]) >= 24), // Darwin 24 = macOS 15
    platform,
    apps: platform === 'darwin' ? APPS.map(({ id, name, page, about }) => ({ id, name, page, about, installed: found.has(id), version: found.get(id)?.version || '', path: found.get(id)?.path || '' })) : [],
  };
}

const page = (id) => APPS.find((a) => a.id === id)?.page;

module.exports = { list, page };
