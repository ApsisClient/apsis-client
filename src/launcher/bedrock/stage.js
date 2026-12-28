// Runs between the game downloader and Wine (as plain Node, started through a tiny shell script).
// xodus-cli unlocks the game's protected files into nameless temporary files and passes them on as
//   WINE_DLL_FILE_MAP = "<fd>:\??\Z:\<path>|<fd>:..."
// This puts them in a private RAM disk beside links to the rest of the game, starts Wine there, and wipes it all
// when the game ends. The unlocked files never touch the real disk.
const { execFileSync, spawn } = require('node:child_process');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');

const EXE = process.env.APSIS_EXE || 'Minecraft.Windows.exe';

function parseMap(text, gameDir) {
  return (text || '').split('|').filter(Boolean).map((e) => {
    const m = /^(\d+):\\\?\?\\Z:(.+)$/.exec(e);
    if (!m) throw new Error('Unexpected file list from the game downloader.');
    const rel = path.relative(gameDir, m[2].replaceAll('\\', '/'));
    if (!rel || rel.startsWith('..') || path.isAbsolute(rel)) throw new Error('An unlocked file is outside the game folder.');
    return { fd: Number(m[1]), rel };
  });
}

function copyFd(fd, dest) {
  const size = fs.fstatSync(fd).size, buf = Buffer.allocUnsafe(1 << 20);
  const out = fs.openSync(dest, 'wx', 0o600);
  try {
    // Reads by position: the descriptor was left at the end of what xodus wrote.
    for (let at = 0; at < size;) {
      const n = fs.readSync(fd, buf, 0, buf.length, at);
      if (!n) throw new Error('An unlocked file is shorter than expected.');
      fs.writeSync(out, buf, 0, n);
      at += n;
    }
  } finally { fs.closeSync(out); }
  // xodus keeps its nameless copy open until the game ends; emptying it gives hundreds of megabytes of memory back.
  try { const s = fs.fstatSync(fd); if (s.isFile() && s.nlink === 0) fs.ftruncateSync(fd, 0); } catch { /* opened read-only: it stays */ }
}

/**
 * Links every entry of the game folder, then makes real folders only where an unlocked or restyled file has to go.
 * `skin` is a folder with changed copies of game files; only files the game already has are replaced.
 */
function mirror(gameDir, stage, files, skin = '') {
  const link = (from, to) => { for (const n of fs.readdirSync(from)) fs.symlinkSync(path.join(from, n), path.join(to, n)); };
  link(gameDir, stage);
  const open = (rel) => {
    let at = '';
    for (const part of path.dirname(rel).split('/').filter((p) => p !== '.')) {
      at = path.join(at, part);
      const here = path.join(stage, at);
      if (fs.lstatSync(here, { throwIfNoEntry: false })?.isSymbolicLink()) { fs.unlinkSync(here); fs.mkdirSync(here, 0o700); link(path.join(gameDir, at), here); }
      else fs.mkdirSync(here, { recursive: true, mode: 0o700 });
    }
    return path.join(stage, rel);
  };
  for (const { fd, rel } of files) {
    const dest = open(rel);
    fs.rmSync(dest, { force: true });
    copyFd(fd, dest);
  }
  const locked = new Set(files.map((x) => x.rel));
  for (const e of skin && fs.existsSync(skin) ? fs.readdirSync(skin, { recursive: true, withFileTypes: true }) : []) {
    if (!e.isFile()) continue;
    const from = path.join(e.parentPath, e.name), rel = path.relative(skin, from);
    if (locked.has(rel) || !fs.existsSync(path.join(gameDir, rel))) continue;
    const dest = open(rel);
    fs.unlinkSync(dest);
    fs.symlinkSync(from, dest);
  }
}

/** Under Wine the game's main thread needs a bigger stack than its file asks for: raise the reserve to 16 MB. */
function raiseStack(file, want = 16n << 20n) {
  const fd = fs.openSync(file, 'r+');
  try {
    const read = (len, at) => { const b = Buffer.alloc(len); return fs.readSync(fd, b, 0, len, at) === len ? b : null; };
    const dos = read(64, 0);
    if (!dos || dos.toString('latin1', 0, 2) !== 'MZ') return false;
    const pe = dos.readUInt32LE(60), head = read(26, pe);
    if (!head || head.toString('latin1', 0, 4) !== 'PE\0\0' || head.readUInt16LE(24) !== 0x20b) return false; // 64-bit programs only
    const at = pe + 24 + 72, now = read(8, at);
    if (!now || now.readBigUInt64LE() >= want) return false;
    const b = Buffer.alloc(8); b.writeBigUInt64LE(want);
    fs.writeSync(fd, b, 0, 8, at);
    return true;
  } finally { fs.closeSync(fd); }
}

function ramDisk(bytes) {
  const sh = (cmd, ...args) => execFileSync(cmd, args, { encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'] });
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'apsis-bedrock-'));
  let dev = '';
  const remove = () => {
    process.chdir('/');
    if (dev) {
      try { sh('/sbin/umount', '-f', dir); } catch { /* wasn't mounted */ }
      try { sh('/usr/bin/hdiutil', 'detach', '-force', dev); } catch { /* gone already */ }
    }
    try { fs.rmdirSync(dir); } catch { /* still mounted: macOS clears it at restart */ }
  };
  try {
    dev = sh('/usr/bin/hdiutil', 'attach', '-nomount', `ram://${Math.ceil((bytes + (64 << 20)) / 512)}`).trim();
    sh('/sbin/newfs_hfs', '-v', 'ApsisBedrock', dev);
    sh('/sbin/mount', '-t', 'hfs', '-o', 'nobrowse,nodev,nosuid', dev, dir);
    fs.chmodSync(dir, 0o700);
  } catch (e) { remove(); throw new Error(`Couldn't make a RAM disk: ${String(e.stderr || e.message).trim()}`); }
  return { dir: fs.realpathSync(dir), remove };
}

async function main() {
  const env = process.env, wine = env.APSIS_WINE, server = env.APSIS_WINESERVER;
  const status = (s) => { if (!env.APSIS_STATUS) return; fs.writeFileSync(`${env.APSIS_STATUS}.tmp`, JSON.stringify(s)); fs.renameSync(`${env.APSIS_STATUS}.tmp`, env.APSIS_STATUS); };
  const gameDir = fs.realpathSync(env.APSIS_GAME);
  const files = parseMap(env.WINE_DLL_FILE_MAP, gameDir);
  const game = files.find((x) => path.basename(x.rel).toLowerCase() === EXE.toLowerCase());
  if (!game) throw new Error(`${EXE} wasn't among the unlocked files.`);
  const disk = ramDisk(files.reduce((n, x) => n + fs.fstatSync(x.fd).size, 0));
  let code = 1;
  try {
    mirror(gameDir, disk.dir, files, env.APSIS_SKIN);
    const exe = path.join(disk.dir, game.rel);
    raiseStack(exe);
    const childEnv = { ...env, HOME: env.APSIS_HOME || env.HOME };
    for (const k of Object.keys(childEnv)) if (/^(APSIS_|XDG_|ELECTRON_)/.test(k) || k === 'WINE_DLL_FILE_MAP') delete childEnv[k];
    const child = spawn(wine, [`Z:${exe.replaceAll('/', '\\')}`], { cwd: disk.dir, env: childEnv, stdio: 'inherit' });
    for (const sig of ['SIGINT', 'SIGTERM', 'SIGHUP']) process.on(sig, () => child.kill('SIGTERM'));
    child.once('spawn', () => status({ state: 'started', at: Date.now() }));
    code = await new Promise((resolve, reject) => { child.once('error', reject); child.once('exit', (c, s) => resolve(c ?? (s ? 128 : 0))); });
    // Windows helper programs can outlive the game for a moment and still use these files.
    try { execFileSync(server, ['-w'], { env: childEnv, timeout: 20000, stdio: 'ignore' }); } catch { try { execFileSync(server, ['-k'], { env: childEnv, timeout: 20000, stdio: 'ignore' }); } catch { /* none left */ } }
  } finally { disk.remove(); }
  status({ state: 'ended', at: Date.now(), code });
  return code;
}

if (process.env.APSIS_STAGE_RUN) main().then((c) => process.exit(c), (e) => { console.error(`apsis: ${e.message}`); process.exit(1); });

module.exports = { parseMap, mirror, raiseStack };
