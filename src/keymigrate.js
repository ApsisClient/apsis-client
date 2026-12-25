// One-time move of saved logins from the old "Lunar Companion" Keychain key to the
// "Apsis Client" one. Electron's safeStorage key is named after the app, so after the
// rename the old files can't be decrypted directly. A short-lived child process runs
// under the old name, decrypts the files and passes the contents back over a pipe
// (never written to disk in plain text); this process re-encrypts them with its own key.
const fs = require('node:fs');
const path = require('node:path');
const { spawn } = require('node:child_process');

const OLD_NAME = 'Lunar Companion';
const FLAG = '--apsis-migrate-keys';
const FILES = ['accounts.bin', 'spotify-tokens.bin'];

/** Child side: call at the very top of main.js. Returns true if this process is the helper. */
function runHelperIfRequested(app, safeStorage) {
  if (!process.argv.includes(FLAG)) return false;
  const dir = process.argv[process.argv.indexOf(FLAG) + 1];
  app.setName(OLD_NAME);
  if (app.dock) app.dock.hide();
  app.whenReady().then(() => {
    const out = {};
    for (const f of FILES) {
      const file = path.join(dir, f);
      if (!fs.existsSync(file)) continue;
      try {
        out[f] = safeStorage.decryptString(fs.readFileSync(file));
      } catch (e) {
        out[f] = { error: String(e.message || e) };
      }
    }
    process.stdout.write(JSON.stringify(out), () => app.exit(0));
  });
  return true;
}

function decryptsWithCurrentKey(safeStorage, file) {
  try {
    safeStorage.decryptString(fs.readFileSync(file));
    return true;
  } catch {
    return false;
  }
}

/** Parent side: call after app ready, before anything reads the token files. */
async function migrateIfNeeded(app, safeStorage, dir, log = console.log) {
  const pending = FILES.map((f) => path.join(dir, f)).filter((f) => fs.existsSync(f) && !decryptsWithCurrentKey(safeStorage, f));
  if (!pending.length || !safeStorage.isEncryptionAvailable()) return { migrated: [], failed: [] };

  const args = app.isPackaged ? [FLAG, dir] : [app.getAppPath(), FLAG, dir];
  const result = await new Promise((resolve) => {
    let stdout = '';
    const child = spawn(process.execPath, args, { stdio: ['ignore', 'pipe', 'ignore'] });
    const timer = setTimeout(() => child.kill(), 60000); // the Keychain prompt may wait on the user
    child.stdout.on('data', (d) => { stdout += d; });
    child.on('exit', () => {
      clearTimeout(timer);
      try { resolve(JSON.parse(stdout)); } catch { resolve({}); }
    });
    child.on('error', () => { clearTimeout(timer); resolve({}); });
  });

  const migrated = [];
  const failed = [];
  for (const file of pending) {
    const name = path.basename(file);
    const plain = result[name];
    if (typeof plain !== 'string') { failed.push(name); continue; }
    const enc = safeStorage.encryptString(plain);
    if (safeStorage.decryptString(enc) !== plain) { failed.push(name); continue; }
    fs.copyFileSync(file, `${file}.lunar-companion-backup`);
    fs.writeFileSync(`${file}.tmp`, enc, { mode: 0o600 });
    fs.renameSync(`${file}.tmp`, file);
    migrated.push(name);
  }
  log(`[keys] migrated: ${migrated.join(', ') || 'none'}${failed.length ? `; could not migrate: ${failed.join(', ')}` : ''}`);
  return { migrated, failed };
}

module.exports = { runHelperIfRequested, migrateIfNeeded };
