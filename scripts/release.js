// Builds shareable Apsis Client downloads into dist-release/:
//   Apsis-Client-<ver>-mac-arm64.dmg / .zip   (Apple Silicon, ad-hoc signed)
//   Apsis-Client-<ver>-win-x64-Setup.exe      (Windows 10/11 installer, per-user, no admin)
//   Apsis-Client-<ver>-win-x64.zip            (Windows portable: unzip and run "Apsis Client.exe")
// then scans everything it built for personal data (home paths, user name, e-mail, tokens).
//   node scripts/release.js [--mac] [--win]      (both by default)
const { execFileSync } = require('node:child_process');
const crypto = require('node:crypto');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');

const repo = path.join(__dirname, '..');
const out = path.join(repo, 'dist-release');
const stage = path.join(repo, 'dist-app', 'release-stage');
const pkg = require(path.join(repo, 'package.json'));
const ver = pkg.version;
const builder = path.join(repo, 'node_modules', '.bin', 'electron-builder');
const run = (cmd, args, opts = {}) => execFileSync(cmd, args, { cwd: repo, stdio: 'inherit', ...opts });
const want = (p) => !process.argv.includes('--mac') && !process.argv.includes('--win') || process.argv.includes(p);

const dist = path.join(repo, 'client-mods', 'dist');
const jars = fs.existsSync(dist) ? fs.readdirSync(dist).filter((f) => f.endsWith('.jar')) : [];
let covered = [];
try { covered = JSON.parse(fs.readFileSync(path.join(dist, 'index.json'), 'utf8')).filter((e) => jars.includes(e.file)).flatMap((e) => e.versions); } catch { /* reported below */ }
const missing = ['1.7.10', '1.8.9', '1.20.1', '1.21.1', '1.21.11', '26.3', '26.4.1'].filter((v) => !covered.includes(v));
if (missing.length || !fs.existsSync(path.join(dist, 'modules.json'))) {
  console.error(`client-mods/dist is incomplete (missing: ${missing.join(', ') || 'modules.json'}). Run \`npm run build:mods\` first.`);
  process.exit(1);
}
console.log('Bundling client mods:', jars.join(', '));
fs.mkdirSync(out, { recursive: true });

// ---------------------------------------------------------------- Windows icon (PNG-in-ICO)
function makeIco() {
  const src = path.join(repo, 'assets', 'brand', 'out', 'icon-1024.png');
  const dest = path.join(repo, 'assets', 'brand', 'apsis.ico');
  const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'apsis-ico-'));
  const sizes = [256, 128, 64, 48, 32, 16];
  const pngs = sizes.map((s) => {
    const f = path.join(tmp, `${s}.png`);
    execFileSync('sips', ['-z', String(s), String(s), src, '--out', f], { stdio: 'ignore' });
    return fs.readFileSync(f);
  });
  const header = Buffer.alloc(6 + 16 * sizes.length);
  header.writeUInt16LE(0, 0); header.writeUInt16LE(1, 2); header.writeUInt16LE(sizes.length, 4);
  let offset = header.length;
  sizes.forEach((s, i) => {
    const e = 6 + i * 16;
    header.writeUInt8(s >= 256 ? 0 : s, e); header.writeUInt8(s >= 256 ? 0 : s, e + 1);
    header.writeUInt16LE(1, e + 4); header.writeUInt16LE(32, e + 6);
    header.writeUInt32LE(pngs[i].length, e + 8); header.writeUInt32LE(offset, e + 12);
    offset += pngs[i].length;
  });
  fs.writeFileSync(dest, Buffer.concat([header, ...pngs]));
  fs.rmSync(tmp, { recursive: true, force: true });
  return dest;
}

const made = [];

// ---------------------------------------------------------------- macOS
if (want('--mac')) {
  fs.rmSync(stage, { recursive: true, force: true });
  run(builder, ['--mac', 'dir', '--arm64', '--publish', 'never', `-c.directories.output=${stage}`]);
  const app = path.join(stage, 'mac-arm64', 'Apsis Client.app');
  // No Developer ID: sign ad hoc so Apple Silicon runs it (first open: right-click > Open).
  run('codesign', ['--force', '--deep', '--sign', '-', app]);
  run('codesign', ['--verify', '--deep', '--strict', app]);
  const zip = path.join(out, `Apsis-Client-${ver}-mac-arm64.zip`);
  fs.rmSync(zip, { force: true });
  run('ditto', ['-c', '-k', '--sequesterRsrc', '--keepParent', app, zip]);
  made.push(zip);
  // Drag-to-Applications disk image.
  const dmgDir = path.join(stage, 'dmg');
  fs.mkdirSync(dmgDir, { recursive: true });
  run('ditto', [app, path.join(dmgDir, 'Apsis Client.app')]);
  fs.symlinkSync('/Applications', path.join(dmgDir, 'Applications'));
  const dmg = path.join(out, `Apsis-Client-${ver}-mac-arm64.dmg`);
  fs.rmSync(dmg, { force: true });
  run('hdiutil', ['create', '-volname', 'Apsis Client', '-srcfolder', dmgDir, '-ov', '-format', 'UDZO', '-fs', 'HFS+', dmg]);
  made.push(dmg);
}

// ---------------------------------------------------------------- Windows
if (want('--win')) {
  const ico = makeIco();
  const winStage = path.join(stage, 'win');
  fs.rmSync(winStage, { recursive: true, force: true });
  run(builder, ['--win', 'nsis', 'zip', '--x64', '--publish', 'never',
    `-c.directories.output=${winStage}`, `-c.win.icon=${ico}`]);
  for (const f of fs.readdirSync(winStage)) {
    if (!/\.(exe|zip)$/i.test(f) || /uninstall/i.test(f)) continue;
    const name = f.endsWith('.exe') ? `Apsis-Client-${ver}-win-x64-Setup.exe` : `Apsis-Client-${ver}-win-x64.zip`;
    fs.copyFileSync(path.join(winStage, f), path.join(out, name));
    made.push(path.join(out, name));
  }
}

// ---------------------------------------------------------------- privacy scan
// Unpacks every app.asar and checks all text for this machine's home path, user name, e-mail
// addresses and token-looking strings; also checks the mod jars.
const asar = require(path.join(repo, 'node_modules', '@electron', 'asar'));
const user = os.userInfo().username;
const needles = [os.homedir(), `/Users/${user}`, `\\Users\\${user}`, ...(user.length >= 5 ? [user] : [])];
const asars = [];
(function walk(d) {
  for (const e of fs.readdirSync(d, { withFileTypes: true })) {
    const p = path.join(d, e.name);
    if (e.isDirectory() && !e.isSymbolicLink()) walk(p);
    else if (e.name === 'app.asar') asars.push(p);
  }
})(stage);
const problems = [];
// The publisher (admin/) must never leave this machine.
(function walk(d) {
  for (const e of fs.readdirSync(d, { withFileTypes: true })) {
    const p = path.join(d, e.name);
    if (e.isDirectory() && !e.isSymbolicLink()) { if (e.name === 'admin') problems.push(`${path.relative(repo, p)}: ships the publisher`); walk(p); }
    else if (/^\.env/.test(e.name)) problems.push(`${path.relative(repo, p)}: ships an .env file`);
  }
})(stage);
// Public by design: the signing key's public half and Supabase's anon key. Anything stronger is a mistake.
const shipped = require(path.join(repo, 'src', 'config.js'));
const anon = shipped.friends.supabaseAnonKey;
const role = (() => { try { return JSON.parse(Buffer.from(anon.split('.')[1], 'base64url')).role; } catch { return null; } })();
if (anon && role !== 'anon' && !/^sb_publishable_/.test(anon)) problems.push('src/config.js: supabaseAnonKey is not a public (anon / publishable) key');
const EMAIL = /[A-Za-z0-9._%+-]+@(gmail|outlook|hotmail|icloud|yahoo|live|proton)\.[a-z]{2,}/i;
const TOKEN = /\b(eyJ[A-Za-z0-9_-]{20,}\.[A-Za-z0-9_-]{20,}|M\.C\d{3}_[A-Za-z0-9!*$_-]{20,}|[MN][A-Za-z\d]{23}\.[\w-]{6}\.[\w-]{27}|gh[pousr]_[A-Za-z0-9]{30,}|github_pat_[A-Za-z0-9_]{30,}|sb_secret_[A-Za-z0-9_-]{10,})/;
// This machine's own git e-mail is checked everywhere (read at build time, never stored).
let ownEmail = '';
try { ownEmail = execFileSync('git', ['config', '--global', 'user.email'], { encoding: 'utf8' }).trim(); } catch { /* no git identity */ }
if (ownEmail) needles.push(ownEmail);
function scanText(label, text) {
  if (anon) text = text.split(anon).join('');
  for (const n of needles) if (text.includes(n)) problems.push(`${label}: contains ${n === ownEmail ? 'your e-mail address' : n}`);
  // Any other personal-looking address only counts in Apsis's own files: open-source packages
  // under node_modules list their authors' public addresses.
  const m = !/node_modules/.test(label) && text.match(EMAIL); if (m) problems.push(`${label}: e-mail ${m[0]}`);
  const t = text.match(TOKEN); if (t) problems.push(`${label}: token-like ${t[0].slice(0, 12)}…`);
}
for (const a of asars) {
  const files = asar.listPackage(a).filter((f) => !/node_modules/.test(f) || /\.(js|json)$/.test(f));
  let n = 0;
  for (const f of files) {
    let buf;
    try { buf = asar.extractFile(a, f.replace(/^[\\/]/, '')); } catch { continue; }
    if (!buf || buf.length > 8e6) continue;
    scanText(`${path.relative(repo, a)}:${f}`, buf.toString('latin1'));
    n++;
  }
  const names = files.map((f) => f.replace(/\\/g, '/'));
  for (const bad of ['/admin/', '/test/', '/dist-release/', '/.env', 'accounts.bin', 'profiles.json', 'secrets', 'apsis-client.json']) {
    if (names.some((f) => f.includes(bad))) problems.push(`${path.relative(repo, a)}: ships ${bad}`);
  }
  console.log(`Scanned ${n} files in ${path.relative(repo, a)}`);
}
for (const j of jars) scanText(`mod ${j}`, fs.readFileSync(path.join(dist, j)).toString('latin1'));

// ---------------------------------------------------------------- checksums
const sums = made.map((f) => `${crypto.createHash('sha256').update(fs.readFileSync(f)).digest('hex')}  ${path.basename(f)}`);
if (sums.length) fs.writeFileSync(path.join(out, 'SHA256SUMS.txt'), sums.join('\n') + '\n');
for (const f of made) console.log(`  ${path.basename(f)}  ${(fs.statSync(f).size / 1048576).toFixed(1)} MB`);
if (problems.length) {
  console.error('PRIVACY SCAN FAILED:\n  ' + problems.join('\n  '));
  process.exit(2);
}
console.log('Privacy scan: clean (no home paths, user name, e-mail addresses or tokens).');
