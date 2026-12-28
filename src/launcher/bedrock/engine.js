// The parts Apsis needs to run the Windows version of Bedrock. Apsis ships none of them: each is downloaded
// from its makers' own release when the player clicks Set up, checked against a fixed SHA-256, and run as a separate program.
const fs = require('node:fs');
const path = require('node:path');
const { download, run } = require('./tools');

// Wine for Windows programs, Direct3D 12 on Metal and the Xbox runtime, from the Blockintosh project.
const ENGINE = {
  rev: 'blockintosh-0.7.0-build84',
  url: 'https://github.com/multision/blockintosh-releases/releases/download/v0.7.0-beta.84/Blockintosh-0.7.0-build84.zip',
  sha: '6b9ea801ce62545755820114e6d8298f374bee28f87ce4dcd2d2bb22bac73d75',
  size: 813861812,
  unpacked: 1.4e9,
};
// xodus: downloads and unlocks the game with the player's own Microsoft Store licence.
const STORE = {
  rev: '64d39eb87a56-p7',
  url: 'https://github.com/flarialmc/macos/releases/download/xodus-64d39eb87a56-p7/xodus-cli-64d39eb87a56-p7-macos-arm64.tar.gz',
  sha: '4456dbfc26f2f582daae2be52377d7f5415807f40d45ba03a99b4f90fe923247',
  size: 7277090,
};
const INSIDE = 'Blockintosh.app/Contents/Resources/backend/';
const NEEDED = ['runtime/wine', 'artifacts/gdk-build', 'artifacts/gdk-runtime', 'artifacts/winrt-build'];

const readRev = (dir) => { try { return fs.readFileSync(path.join(dir, '.rev'), 'utf8').trim(); } catch { return ''; } };

const engineFiles = (f) => [f.wine, f.wineserver, path.join(f.renderer, 'x86_64-windows', 'd3d12.dll'), path.join(f.renderer, 'x86_64-unix', 'winemetal.so'),
  path.join(f.engine, 'artifacts', 'gdk-build', 'xgameruntime.dll'), path.join(f.engine, 'artifacts', 'gdk-runtime', 'xgameruntime.dll.threading')];

const engineReady = (f) => readRev(f.engine) === ENGINE.rev && engineFiles(f).every((x) => fs.existsSync(x));
const storeReady = (f) => readRev(f.store) === STORE.rev && fs.existsSync(f.storeCli);

/** Unpacks into a side folder first, so a half-finished unpack never counts as installed. */
async function unpack(f, archive, dest, args, rev, check, signal) {
  const tmp = `${dest}.new`;
  fs.rmSync(tmp, { recursive: true, force: true });
  fs.mkdirSync(tmp, { recursive: true });
  try {
    const code = await run('/usr/bin/tar', ['-xf', archive, '-C', tmp, ...args], { log: path.join(f.logs, 'setup.log'), timeout: 20 * 60000, signal });
    if (code) throw new Error(`Couldn't unpack ${path.basename(archive)} (tar ${code}).`);
    fs.rmSync(dest, { recursive: true, force: true });
    fs.renameSync(tmp, dest);
    if (!check()) throw new Error(`${path.basename(archive)} is missing files Apsis needs.`);
    fs.writeFileSync(path.join(dest, '.rev'), rev);
  } finally { fs.rmSync(tmp, { recursive: true, force: true }); }
  fs.rmSync(archive, { force: true });
}

async function install(f, { signal, onProgress, engine = ENGINE, store = STORE }) {
  if (!storeReady(f)) {
    onProgress({ phase: 'Downloading the game downloader', done: 0, total: store.size });
    const tar = await download(store.url, path.join(f.downloads, 'xodus-cli.tar.gz'), { ...store, signal, onProgress: (done, total) => onProgress({ phase: 'Downloading the game downloader', done, total }) });
    await unpack(f, tar, f.store, [], store.rev, () => fs.existsSync(f.storeCli), signal);
    fs.chmodSync(f.storeCli, 0o700);
  }
  if (!engineReady(f)) {
    onProgress({ phase: 'Downloading the engine', done: 0, total: engine.size });
    const zip = await download(engine.url, path.join(f.downloads, `${engine.rev}.zip`), { ...engine, signal, onProgress: (done, total) => onProgress({ phase: done >= total ? 'Checking the engine' : 'Downloading the engine', done, total }) });
    onProgress({ phase: 'Unpacking the engine' });
    await unpack(f, zip, f.engine, ['--strip-components', '4', ...NEEDED.map((n) => INSIDE + n)], engine.rev, () => engineFiles(f).every((x) => fs.existsSync(x)), signal);
  }
}

module.exports = { ENGINE, STORE, install, engineReady, storeReady };
