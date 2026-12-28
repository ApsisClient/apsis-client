// The parts Apsis needs to run the Windows version of Bedrock. Apsis ships none of them: each is downloaded
// from its makers' own release when the player clicks Set up, checked against a fixed SHA-256, and run as a separate program.
const fs = require('node:fs');
const path = require('node:path');
const { execFileSync } = require('node:child_process');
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

/**
 * The Dock and the menu bar take a program's name and icon from the app its file really is in. The engine hands over from
 * its outer starter to a second one, lib/wine/x86_64-unix/wine, which isn't in any app and so shows as plain "wine".
 * So this makes `face` in the engine folder: a clone of the engine (macOS clones share their contents, it takes hardly
 * any space) whose second starter sits in an app called "Apsis Bedrock". The engine stays as its makers signed it.
 * Answers with the starter to use: the engine's own one if anything here doesn't work.
 */
const FACE = 'Apsis Bedrock', FACE_REV = '1';
const LSREGISTER = '/System/Library/Frameworks/CoreServices.framework/Frameworks/LaunchServices.framework/Support/lsregister';
function starter(f) {
  const dir = path.join(f.engine, 'face'), copy = path.join(dir, 'engine'), at = path.join(dir, `${FACE}.app`, 'Contents'), wine = path.join(at, 'MacOS', 'wine');
  const want = `${ENGINE.rev} ${FACE_REV}`, second = path.join('lib', 'wine', 'x86_64-unix', 'wine');
  if (readRev(dir) === want && fs.existsSync(wine)) return wine;
  const sh = (cmd, ...args) => execFileSync(cmd, args, { encoding: 'utf8', timeout: 60000, stdio: ['ignore', 'pipe', 'ignore'] });
  try {
    fs.rmSync(dir, { recursive: true, force: true });
    for (const d of ['MacOS', 'Resources']) fs.mkdirSync(path.join(at, d), { recursive: true });
    sh('/bin/cp', '-c', '-R', fs.realpathSync(f.wineRoot), copy);
    const own = path.join(copy, second);
    fs.copyFileSync(own, wine);
    fs.rmSync(own); fs.symlinkSync(wine, own);
    for (const n of ['lib', 'share', 'libexec']) if (fs.existsSync(path.join(copy, n))) fs.symlinkSync(path.join(copy, n), path.join(at, n));
    fs.symlinkSync('MacOS', path.join(at, 'bin'));
    fs.symlinkSync(path.join(path.dirname(own), 'ntdll.so'), path.join(at, 'MacOS', 'ntdll.so')); // it looks for this beside itself
    for (const n of fs.readdirSync(path.join(copy, 'MacOS'))) if (n !== 'wine') fs.symlinkSync(path.join(copy, 'MacOS', n), path.join(at, 'MacOS', n));
    const icon = [path.join(process.resourcesPath || '', 'icon.icns'), path.join(__dirname, '..', '..', '..', 'assets', 'brand', 'apsis.icns')].find((x) => fs.existsSync(x));
    if (icon) fs.writeFileSync(path.join(at, 'Resources', 'Apsis.icns'), fs.readFileSync(icon));
    const keys = { CFBundleName: FACE, CFBundleDisplayName: FACE, CFBundleExecutable: 'wine', CFBundleIdentifier: 'dev.apsis.client.bedrock', CFBundlePackageType: 'APPL', CFBundleShortVersionString: '1.0', CFBundleVersion: FACE_REV, CFBundleIconFile: 'Apsis', NSPrincipalClass: 'WineApplication', LSUIElement: '1', LSApplicationCategoryType: 'public.app-category.games', LSMinimumSystemVersion: '15.0' };
    fs.writeFileSync(path.join(at, 'Info.plist'), `<?xml version="1.0" encoding="UTF-8"?>\n<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">\n<plist version="1.0"><dict>${Object.entries(keys).map(([k, v]) => `<key>${k}</key><string>${v}</string>`).join('')}<key>BlockintoshPreserveApplicationIcon</key><true/><key>LSArchitecturePriority</key><array><string>x86_64</string></array></dict></plist>\n`);
    // Signed on this Mac, with the same permissions the engine's makers gave their starter.
    const rights = path.join(dir, 'rights.plist');
    fs.writeFileSync(rights, sh('/usr/bin/codesign', '-d', '--entitlements', '-', '--xml', path.join(f.wineRoot, second)));
    sh('/usr/bin/codesign', '--force', '--sign', '-', '--options', 'runtime', '--entitlements', rights, path.join(dir, `${FACE}.app`));
    if (!/^wine-/.test(sh(wine, '--version'))) throw new Error('It does not start.');
    try { sh(LSREGISTER, '-f', path.join(dir, `${FACE}.app`)); } catch { /* the Mac notices later */ }
    fs.writeFileSync(path.join(dir, '.rev'), want);
    return wine;
  } catch (e) { starter.error = e; fs.rmSync(dir, { recursive: true, force: true }); return f.wine; }
}

module.exports = { starter, ENGINE, STORE, install, engineReady, storeReady };
