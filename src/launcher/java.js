// Picks (or downloads) the right Java for a Minecraft version.
//
// Apple Silicon rule, from the version JSONs themselves: 1.19+ ships arm64 natives,
// so it runs on native arm64 Java. 1.18.2 and older only ship x64 natives (LWJGL 2 /
// early LWJGL 3), and Mojang publishes no arm64 Java 8/16 — so those run on Mojang's
// x64 runtime under Rosetta, exactly like the official launcher.
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { execFile } = require('node:child_process');
const I = require('@xmcl/installer');
const paths = require('./paths');
const { withRuntime } = require('./progress');

function requirementFor(versionJson) {
  const major = versionJson.javaVersion?.majorVersion ?? 8;
  const component = versionJson.javaVersion?.component ?? 'jre-legacy';
  const hasArmNatives = (versionJson.libraries || []).some(
    (l) => /macos-arm64/.test(l.name || '') || JSON.stringify(l.natives || {}).includes('arm64'),
  );
  // Only Apple Silicon Macs pick arm64 Java; Windows and Linux use x64 Java (Mojang ships x64 runtimes).
  const arch = process.platform === 'darwin' && process.arch === 'arm64' && hasArmNatives ? 'arm64' : 'x64';
  return { major, component, arch };
}

const OS_NAME = process.platform === 'win32' ? 'windows' : process.platform === 'darwin' ? 'osx' : 'linux';

function platformFor(arch) {
  return { name: OS_NAME, arch, version: os.release() };
}

// Windows: javaw.exe runs the game without a console window; java.exe answers -version.
const JAVA_NAMES = process.platform === 'win32' ? ['javaw.exe', 'java.exe'] : ['java'];

function findJavaBinary(dir, depth = 0) {
  if (depth > 5 || !fs.existsSync(dir)) return null;
  for (const n of JAVA_NAMES) {
    const direct = path.join(dir, 'bin', n);
    if (fs.existsSync(direct)) return direct;
  }
  for (const name of fs.readdirSync(dir)) {
    const sub = path.join(dir, name);
    try {
      if (fs.statSync(sub).isDirectory()) {
        const hit = findJavaBinary(sub, depth + 1);
        if (hit) return hit;
      }
    } catch { /* unreadable entry */ }
  }
  return null;
}

function parseRelease(file) {
  const text = fs.readFileSync(file, 'utf8');
  const get = (k) => (text.match(new RegExp(`^${k}="?([^"\\n]+)"?`, 'm')) || [])[1];
  const ver = get('JAVA_VERSION') || '';
  const major = ver.startsWith('1.') ? Number(ver.split('.')[1]) : Number(ver.split('.')[0]);
  const rawArch = get('OS_ARCH') || '';
  const arch = /aarch64|arm64/.test(rawArch) ? 'arm64' : /x86_64|amd64/.test(rawArch) ? 'x64' : rawArch;
  return { major, arch, version: ver, vendor: get('IMPLEMENTOR') };
}

function findRelease(dir, depth = 0) {
  if (depth > 4 || !fs.existsSync(dir)) return null;
  const f = path.join(dir, 'release');
  if (fs.existsSync(f)) return f;
  for (const name of fs.readdirSync(dir)) {
    const sub = path.join(dir, name);
    try {
      if (fs.statSync(sub).isDirectory()) {
        const hit = findRelease(sub, depth + 1);
        if (hit) return hit;
      }
    } catch { /* ignore */ }
  }
  return null;
}

// Every Java we can use without downloading: our own Mojang runtimes + Lunar's cache.
function scanRuntimes() {
  const out = [];
  const own = paths.runtimes();
  if (fs.existsSync(own)) {
    for (const name of fs.readdirSync(own)) {
      const dir = path.join(own, name);
      const markerFile = path.join(dir, '.companion-runtime.json');
      if (!fs.existsSync(markerFile)) continue;
      const marker = JSON.parse(fs.readFileSync(markerFile, 'utf8'));
      const bin = findJavaBinary(dir);
      if (bin) out.push({ ...marker, path: bin, source: 'mojang' });
    }
  }
  const lunar = paths.lunarJre();
  if (fs.existsSync(lunar)) {
    for (const name of fs.readdirSync(lunar)) {
      const release = findRelease(path.join(lunar, name));
      if (!release) continue;
      const info = parseRelease(release);
      const bin = JAVA_NAMES.map((n) => path.join(path.dirname(release), 'bin', n)).find((b) => fs.existsSync(b));
      if (bin && info.major) out.push({ ...info, path: bin, source: 'lunar' });
    }
  }
  return out;
}

function checkJava(bin) {
  // javaw.exe has no console to print -version to: ask java.exe next to it.
  const console = bin.replace(/javaw\.exe$/i, 'java.exe');
  if (console !== bin && fs.existsSync(console)) bin = console;
  return new Promise((resolve) => {
    execFile(bin, ['-version'], { timeout: 15000 }, (err, _out, stderr) => resolve(!err && /version/.test(stderr)));
  });
}

async function ensureJava(req, onProgress) {
  const candidates = scanRuntimes()
    .filter((r) => r.arch === req.arch && r.major === req.major)
    // Prefer Mojang's runtime (exact match for the game), then the newest Lunar one.
    .sort((a, b) => (a.source === b.source ? String(b.version).localeCompare(String(a.version)) : a.source === 'mojang' ? -1 : 1));
  for (const c of candidates) {
    if (await checkJava(c.path)) return c;
  }

  onProgress?.({ phase: `Downloading Java ${req.major} (${req.arch === 'x64' ? 'x64 · Rosetta' : 'arm64'})` });
  const manifest = await I.fetchJavaRuntimeManifest({ target: req.component, platform: platformFor(req.arch) });
  const dest = path.join(paths.runtimes(), `${req.component}-${req.arch}`);
  fs.mkdirSync(dest, { recursive: true });
  await withRuntime(onProgress, `Java ${req.major}`, (runtime) =>
    I.executeInstallWorkflow(I.createJavaRuntimeManifestInstallWorkflow(manifest, dest), runtime),
  );
  const marker = { major: req.major, arch: req.arch, component: req.component, version: manifest.version?.name };
  fs.writeFileSync(path.join(dest, '.companion-runtime.json'), JSON.stringify(marker));
  const bin = findJavaBinary(dest);
  if (!bin || !(await checkJava(bin))) {
    throw new Error(
      req.arch === 'x64' && process.arch === 'arm64' && process.platform === 'darwin'
        ? 'The x64 Java runtime would not start. Is Rosetta installed? (softwareupdate --install-rosetta)'
        : `Downloaded Java ${req.major} but it would not start.`,
    );
  }
  return { ...marker, path: bin, source: 'mojang' };
}

module.exports = { requirementFor, platformFor, ensureJava, scanRuntimes };
