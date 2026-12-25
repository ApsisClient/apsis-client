// Updates for people you share Apsis with: looks for a newer GitHub Release when the app opens, then
// downloads and installs it on one click. The in-game mods are part of the app, so they update too
// (each profile gets the new jar the next time it's launched). Read-only: there's no token in here.
const crypto = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const { spawn, execFile } = require('node:child_process');
const { EventEmitter } = require('node:events');
const { promisify } = require('node:util');
const feed = require('./updatefeed');

const run = promisify(execFile);
const BUNDLE_ID = 'dev.apsis.client';

class Updater extends EventEmitter {
  /**
   * @param o.repo, o.publicKey  from config.js
   * @param o.version            the running version
   * @param o.dir                folder for downloads
   * @param o.appPath            the installed .app (macOS) or the folder with the .exe (Windows)
   * @param o.packaged, o.admin  development and publisher builds only check, they never replace themselves
   * @param o.base               where release files are (tests point this at a local server)
   */
  constructor(o) {
    super();
    this.o = { platform: process.platform, arch: process.arch, pid: process.pid, relaunch: true, ...o };
    this.base = o.base || `https://github.com/${o.repo}/releases`;
    this.state = { status: this.configured() ? 'idle' : 'off', current: o.version, version: null, notes: '', progress: 0, error: null, mode: this.mode() };
    this.manifest = null;
  }

  configured() { return feed.REPO.test(this.o.repo || '') && Boolean(this.o.publicKey); }

  /** install = one click does everything; download = fetch the file and show it; none = only tell. */
  mode() {
    if (!this.o.packaged || this.o.admin) return 'none';
    if (this.o.platform === 'darwin') return 'install';
    if (this.o.platform === 'win32') return this.portable() ? 'download' : 'install';
    return 'none';
  }

  /** The unzipped Windows copy has no uninstaller next to it. */
  portable() { return !fs.existsSync(path.join(this.o.appPath, 'Uninstall Apsis Client.exe')); }

  key() {
    if (this.o.platform === 'darwin') return `mac-${this.o.arch}`;
    return this.portable() ? 'win-x64-zip' : 'win-x64-setup';
  }

  set(patch) { this.state = { ...this.state, ...patch }; this.emit('state', this.state); return this.state; }

  async check() {
    if (!this.configured() || ['checking', 'downloading', 'installing'].includes(this.state.status)) return this.state;
    this.set({ status: 'checking', error: null });
    try {
      const res = await fetch(`${this.base}/latest/download/latest.json`, { cache: 'no-store', signal: AbortSignal.timeout(15000) });
      if (res.status === 404) return this.set({ status: 'current' }); // nothing published yet
      if (!res.ok) throw new Error(`GitHub answered ${res.status}.`);
      const m = feed.verify(await res.json(), this.o.publicKey);
      if (feed.compare(m.version, this.o.version) <= 0) return this.set({ status: 'current', version: null });
      if (!m.files[this.key()]) return this.set({ status: 'current', version: null }); // no build for this system
      this.manifest = m;
      return this.set({ status: 'available', version: m.version, notes: m.notes });
    } catch (e) {
      return this.set({ status: 'error', error: e.name === 'TimeoutError' || e.message === 'fetch failed' ? "Couldn't reach GitHub to check for updates." : e.message });
    }
  }

  /** Downloads into o.dir and checks size and SHA-256 against the signed manifest. */
  async download() {
    const m = this.manifest, f = m.files[this.key()];
    fs.rmSync(this.o.dir, { recursive: true, force: true });
    fs.mkdirSync(this.o.dir, { recursive: true });
    const target = path.join(this.o.dir, f.name);
    const res = await fetch(`${this.base}/download/v${m.version}/${f.name}`);
    if (!res.ok || !res.body) throw new Error(`The download failed (${res.status}).`);
    const hash = crypto.createHash('sha256');
    const out = fs.createWriteStream(target);
    let got = 0, shown = 0;
    try {
      for await (const chunk of res.body) {
        got += chunk.length;
        if (got > f.size) throw new Error('The download is larger than expected, so it was thrown away.');
        hash.update(chunk);
        if (!out.write(chunk)) await new Promise((r) => out.once('drain', r));
        const pct = Math.floor((got / f.size) * 100);
        if (pct > shown) { shown = pct; this.set({ progress: pct }); }
      }
    } finally {
      await new Promise((r) => out.end(r));
    }
    if (got !== f.size || hash.digest('hex') !== f.sha256) {
      fs.rmSync(target, { force: true });
      throw new Error("The download doesn't match the published file, so it was thrown away. Try again.");
    }
    return target;
  }

  /**
   * One click: download, check, install. Resolves to 'quit' when the app has to close now so the
   * new version can take its place, or { reveal: file } for the portable Windows copy.
   */
  async install() {
    if (this.state.status !== 'available' && !(this.state.status === 'error' && this.manifest)) throw new Error('There is no update to install.');
    if (this.state.mode === 'none') throw new Error('This copy of Apsis is updated from its source folder.');
    try {
      this.set({ status: 'downloading', progress: 0, error: null });
      const file = await this.download();
      if (this.state.mode === 'download') { this.set({ status: 'downloaded' }); return { reveal: file }; }
      this.set({ status: 'installing' });
      if (this.o.platform === 'darwin') await this.installMac(file);
      else this.installWindows(file);
      return 'quit';
    } catch (e) {
      this.set({ status: 'error', error: e.message });
      throw e;
    }
  }

  async installMac(zip) {
    const app = this.o.appPath;
    if (app.includes('/AppTranslocation/')) throw new Error('Move Apsis Client to your Applications folder first, then open it from there and update.');
    try { fs.accessSync(path.dirname(app), fs.constants.W_OK); fs.accessSync(app, fs.constants.W_OK); } catch {
      throw new Error(`Apsis isn't allowed to change ${path.dirname(app)}. Download the new version from the releases page instead.`);
    }
    const stage = path.join(this.o.dir, 'new');
    await run('/usr/bin/ditto', ['-x', '-k', zip, stage]);
    const fresh = path.join(stage, 'Apsis Client.app');
    await run('/usr/bin/codesign', ['--verify', '--deep', '--strict', fresh]);
    const plist = async (k) => (await run('/usr/bin/plutil', ['-extract', k, 'raw', path.join(fresh, 'Contents', 'Info.plist')])).stdout.trim();
    if (await plist('CFBundleIdentifier') !== BUNDLE_ID || await plist('CFBundleShortVersionString') !== this.manifest.version) throw new Error("The downloaded app isn't the version it says it is.");
    // Runs after we quit. The old app is only removed once the new one is in place, and is put back if that fails.
    const script = `
pid="$1"; app="$2"; new="$3"; relaunch="$4"; old="$app.old"
for i in $(seq 1 150); do kill -0 "$pid" 2>/dev/null || break; sleep 0.2; done
kill -0 "$pid" 2>/dev/null && exit 1
rm -rf "$old"
mv "$app" "$old" || exit 1
if ditto "$new" "$app"; then rm -rf "$old"; else rm -rf "$app"; mv "$old" "$app"; fi
# macOS can refuse to open an app the moment after it was replaced: try again for a few seconds.
[ "$relaunch" = 1 ] && for i in 1 2 3 4 5; do sleep 1; open "$app" && break; done
rm -rf "$(dirname "$new")"
`;
    spawn('/bin/sh', ['-c', script, 'apsis-update', String(this.o.pid), app, fresh, this.o.relaunch ? '1' : '0'], { detached: true, stdio: 'ignore' }).unref();
  }

  /** The NSIS installer replaces the installed copy quietly and starts it again (--force-run). */
  installWindows(setup) {
    spawn(setup, ['--updated', '/S', '--force-run'], { detached: true, stdio: 'ignore' }).unref();
  }
}

module.exports = { Updater };
