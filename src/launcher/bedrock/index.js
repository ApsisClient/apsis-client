// Bedrock Edition inside Apsis: sets up the engine, signs in, downloads the game and runs it. Apple Silicon Macs only.
const { execFileSync, spawn } = require('node:child_process');
const { EventEmitter } = require('node:events');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const custom = require('./custom');
const keys = require('./keys');
const engine = require('./engine');
const picker = require('./picker');
const store = require('./store');
const tools = require('./tools');
const wine = require('./wine');
const xbox = require('./xbox');

class Bedrock extends EventEmitter {
  /** vault: get/set for the encrypted Xbox sign-in. config: get/set for { version, retina, custom }. pickFiles: shows a file window. openUrl: opens a web page. */
  constructor({ root, vault, config, pickFiles, openUrl }) {
    super();
    Object.assign(this, { root, vault, config, pickFiles, openUrl });
    this.task = null; // the one thing being done now: { kind, phase, done, total, version }
    this.game = null; // { pid, version, startedAt }
    this.code = null; // Xbox sign-in code on screen
    this.list = [];
    this.error = '';
  }

  /** Every folder; `root` may be a function, asked once the app knows where its data is. */
  get f() { return (this.at ||= tools.folders(typeof this.root === 'function' ? this.root() : this.root)); }

  /** Picks up a game that was still running when Apsis was last closed. */
  resume() {
    if (this.support().ok) {
      try { const g = JSON.parse(fs.readFileSync(this.f.runFile, 'utf8')); if (this.alive(g.pid)) this.watch(g); else { this.finished(); this.pull(); } } catch { this.finished(); }
    }
  }

  support() {
    if (process.platform !== 'darwin') return { ok: false, why: 'platform' };
    if (process.arch !== 'arm64' || Number(os.release().split('.')[0]) < 24) return { ok: false, why: 'mac' }; // Darwin 24 = macOS 15
    return { ok: true, rosetta: fs.existsSync('/Library/Apple/usr/libexec/oah/libRosettaRuntime') };
  }

  view() {
    const f = this.f, sup = this.support(), v = this.vault.get(), c = this.config.get();
    let free = 0;
    try { const s = fs.statfsSync(os.homedir()); free = s.bavail * s.bsize; } catch { /* unknown */ }
    const known = new Set(this.list.map((x) => x.version));
    let local = [];
    try { local = fs.readdirSync(f.games).filter((n) => /^\d+(\.\d+){2,3}$/.test(n)); } catch { /* none */ }
    const versions = [...this.list, ...local.filter((n) => !known.has(n)).map((version) => ({ version, label: version }))]
      .map((x) => ({ version: x.version, label: x.label, installed: store.installed(f, x.version), partial: local.includes(x.version) && !store.installed(f, x.version), playSeconds: c.played?.[x.version]?.seconds || 0, lastPlayedAt: c.played?.[x.version]?.last || 0 }));
    const selected = versions.find((x) => x.version === c.version) || versions.find((x) => x.installed) || versions[0];
    for (const x of versions) x.pinned = Array.isArray(c.pinned) ? c.pinned.includes(x.version) : x === selected; // until the player picks: the one they use
    return {
      platform: process.platform, support: sup, free, setupSize: engine.ENGINE.size, setupDisk: engine.ENGINE.unpacked,
      ready: engine.engineReady(f) && engine.storeReady(f) && wine.ready(f),
      store: store.signedIn(f), xbox: v?.refresh ? { name: v.name || '' } : null, code: this.code,
      versions, selected: selected?.version || '', retina: c.retina === true, custom: custom.view(c.custom, c.keys),
      task: this.task, game: this.game && { version: this.game.version, startedAt: this.game.startedAt }, again: this.again === true, error: this.error,
    };
  }

  changed() {
    if (this.pending) return;
    this.pending = setTimeout(() => { this.pending = null; this.emit('state', this.view()); }, 200);
  }

  async refresh() {
    if (this.support().ok) this.list = await store.versions(this.f);
    return this.view();
  }

  /** One job at a time; cancel() stops it. */
  async job(kind, extra, fn) {
    if (!this.support().ok) throw new Error('Bedrock needs a Mac with Apple Silicon and macOS 15 or newer.');
    if (this.task) throw new Error('Something is still being done for Bedrock. Wait for it or cancel it first.');
    tools.ensure(this.f);
    const stop = new AbortController();
    this.abort = stop;
    this.error = '';
    this.task = { kind, phase: '', ...extra };
    this.changed();
    const onProgress = (p) => { this.task = { kind, ...extra, phase: this.task?.phase, ...p }; this.changed(); };
    try { return await fn(stop.signal, onProgress); } catch (e) {
      if (!e.cancelled) { this.error = e.message; throw e; }
    } finally { this.task = null; this.abort = null; this.code = null; this.changed(); }
  }

  cancel() { this.abort?.abort(); }

  idle() { if (this.game) throw new Error('Close Bedrock first.'); }

  setup() {
    return this.job('setup', {}, async (signal, onProgress) => {
      this.idle();
      if (!this.support().rosetta) throw new Error('This Mac needs Rosetta first. Open Terminal and run: softwareupdate --install-rosetta');
      const disk = fs.statfsSync(this.f.root), free = disk.bavail * disk.bsize, need = engine.engineReady(this.f) ? 1e9 : engine.ENGINE.size + engine.ENGINE.unpacked + 1e9;
      if (free < need) throw new Error(`Setting up needs about ${(need / 1e9).toFixed(1)} GB free; this Mac has ${(free / 1e9).toFixed(1)} GB.`);
      await engine.install(this.f, { signal, onProgress });
      try { await wine.setup(this.f, { signal, onProgress }); } catch (e) { await wine.stopAll(this.f); throw e; }
    });
  }

  storeSignIn() {
    return this.job('store', { phase: 'Sign in to Microsoft in the window that opens' }, (signal) => {
      if (!engine.storeReady(this.f)) throw new Error('Set up Bedrock first.');
      return store.signIn(this.f, signal);
    });
  }

  xboxSignIn() {
    return this.job('xbox', { phase: 'Getting a code from Microsoft' }, async (signal, onProgress) => {
      const s = await xbox.begin(this.vault, signal);
      this.code = { code: s.code, url: s.url };
      onProgress({ phase: 'Waiting for you to enter the code' });
      await s.finish(signal);
    });
  }

  openCodePage() { if (this.code) return this.openUrl(this.code.url); }

  signOut(kind) {
    return this.job('signout', { phase: 'Signing out' }, async () => {
      this.idle();
      if (kind === 'store') await store.signOut(this.f); else xbox.signOut(this.vault);
    });
  }

  install(version) {
    return this.job('install', { version }, async (signal, onProgress) => {
      const build = this.list.find((x) => x.version === version);
      if (!build) throw new Error("That version isn't in the list any more.");
      if (!engine.storeReady(this.f)) throw new Error('Set up Bedrock first.');
      if (!store.signedIn(this.f)) throw new Error('Sign in to the Microsoft Store first.');
      onProgress({ phase: `Downloading Bedrock ${build.label}` });
      await store.install(this.f, build, { signal, onProgress: (done, total) => onProgress({ phase: `Downloading Bedrock ${build.label}`, done, total }) });
      this.config.set({ version });
    });
  }

  remove(version) {
    return this.job('remove', { version, phase: 'Deleting' }, async () => {
      if (!/^\d+(\.\d+){2,3}$/.test(version)) throw new Error('Unknown version.');
      this.idle();
      for (const d of [this.f.game(version), path.join(this.f.root, 'skin')]) await fs.promises.rm(d, { recursive: true, force: true }); // the restyled clone would keep the space in use
    });
  }

  play(version) {
    return this.job('play', { version, phase: 'Starting' }, async (signal, onProgress) => {
      if (this.game) throw new Error('Bedrock is already running.');
      const f = this.f;
      if (!store.installed(f, version)) throw new Error("This version isn't downloaded yet.");
      if (!wine.ready(f) || !engine.engineReady(f) || !engine.storeReady(f)) throw new Error('Set up Bedrock first.');
      this.config.set({ version });
      await wine.stopAll(f); // helpers left from last time hold the settings files open
      this.finished();
      await wine.beforeGame(f, f.game(version), { retina: this.config.get().retina === true, onProgress });
      onProgress({ phase: 'Applying your Apsis settings' });
      try { for (const n of await custom.apply(f, version, this.config.get().custom)) this.emit('notice', n); } catch (e) { this.emit('notice', `Couldn't apply your Apsis settings: ${e.message}`); }
      let session = null;
      if (this.vault.get()?.refresh) {
        onProgress({ phase: 'Signing in to Xbox' });
        try { session = await xbox.session(this.vault); } catch (e) {
          if (e.expired) { xbox.signOut(this.vault); throw e; }
          this.emit('notice', `${e.message} Starting without Xbox.`); // single player still works
        }
      }
      if (signal.aborted) throw tools.cancelled();
      onProgress({ phase: 'Checking your licence and unlocking the game' });
      await this.start(version, session, signal);
    });
  }

  async start(version, session, signal) {
    const f = this.f, log = path.join(f.logs, 'game.log');
    // stage.js runs on Apsis's own copy of Node; xodus-cli can only start a program without arguments, hence this file.
    const shim = path.join(f.run, 'stage.sh');
    fs.writeFileSync(shim, '#!/bin/sh\nELECTRON_RUN_AS_NODE=1 APSIS_STAGE_RUN=1 exec "$APSIS_NODE" "$APSIS_STAGE"\n', { mode: 0o700 });
    fs.rmSync(f.status, { force: true });
    const env = {
      ...wine.gameEnv(f), ...custom.env(this.config.get().custom), ...store.cliEnv(f), APSIS_HOME: os.homedir(), APSIS_NODE: process.execPath, APSIS_STAGE: path.join(__dirname, 'stage.js'),
      APSIS_WINE: engine.starter(f), APSIS_WINESERVER: f.wineserver, APSIS_GAME: f.game(version), APSIS_STATUS: f.status, APSIS_SKIN: custom.skinFiles(f, this.config.get().custom),
    };
    if (session) {
      tools.writePrivate(f.session, JSON.stringify(session));
      env.WINEGDK_PREAUTH_DEVICE = tools.winPath(f.session);
      wine.writeToken(f, this.vault.get().refresh);
    }
    const out = fs.openSync(log, 'w', 0o600);
    const p = spawn(f.storeCli, ['run', f.game(version), shim], { cwd: f.game(version), env, stdio: ['ignore', out, out], detached: true });
    fs.closeSync(out);
    let gone = false;
    p.once('error', () => { gone = true; });
    p.once('exit', () => { gone = true; });
    p.unref();
    const kill = () => { try { process.kill(-p.pid, 'SIGTERM'); } catch { /* gone */ } };
    const until = Date.now() + 180000;
    for (;;) {
      await new Promise((r) => setTimeout(r, 250));
      let s = null;
      try { s = JSON.parse(fs.readFileSync(f.status, 'utf8')); } catch { /* not there yet */ }
      if (s?.state === 'started' && !gone) break;
      if (gone || Date.now() > until || signal.aborted) {
        if (!gone) kill();
        this.finished();
        if (signal.aborted) throw tools.cancelled();
        const text = fs.readFileSync(log, 'latin1');
        const said = text.split('\n').filter((l) => l.startsWith('apsis: ')).at(-1)?.slice(7);
        throw new Error(store.reason(text) || said || (gone ? 'Bedrock closed before it opened. See the logs.' : 'Bedrock took too long to start. See the logs.'));
      }
    }
    const game = { pid: p.pid, version, startedAt: Date.now() };
    tools.writePrivate(f.runFile, JSON.stringify(game));
    this.watch(game);
  }

  pin(version, on) {
    const v = this.view().versions;
    if (!v.some((x) => x.version === version)) throw new Error('Unknown version.');
    this.config.set({ pinned: v.filter((x) => (x.version === version ? on === true : x.pinned)).map((x) => x.version) });
    return this.view();
  }

  /** Still our process, not another one that got the same number. */
  alive(pid) {
    if (!Number.isInteger(pid) || pid < 2) return false;
    try { const c = execFileSync('/bin/ps', ['-ww', '-p', String(pid), '-o', 'command='], { encoding: 'utf8' }); return c.includes(this.f.storeCli) && c.includes(' run '); } catch { return false; }
  }

  watch(game) {
    this.game = game;
    this.stopPicker = picker.serve(this.f.pickers, (req) => this.pickFiles(req));
    const timer = setInterval(() => {
      if (this.alive(game.pid)) return;
      clearInterval(timer);
      this.stopPicker();
      const seconds = (Date.now() - game.startedAt) / 1000;
      const played = this.config.get().played || {}, before = played[game.version]?.seconds || 0;
      this.config.set({ played: { ...played, [game.version]: { seconds: before + Math.round(seconds), last: Date.now() } } });
      let code = null;
      try { code = JSON.parse(fs.readFileSync(this.f.status, 'utf8')).code; } catch { /* no word from it */ }
      this.game = null;
      this.finished();
      this.pull();
      const again = this.again && !this.forced && !(code && seconds < 90);
      this.again = false;
      if (code && !this.forced && seconds < 90) this.error = `Bedrock stopped after ${Math.round(seconds)} seconds (code ${code}). See the logs.`;
      this.forced = false;
      this.changed();
      if (again) this.play(game.version).catch(() => {}); // problems show on the Bedrock page
    }, 2000);
    timer.unref?.();
    this.changed();
  }

  /** After a game: take back the renewed sign-in, then remove it from the Windows folder. */
  finished() {
    const f = this.f, token = wine.readToken(f), v = this.vault.get();
    if (token) {
      if (v?.refresh && token !== v.refresh) this.vault.set({ ...v, refresh: token });
      try { wine.writeToken(f, null); } catch { /* next time */ }
    }
    for (const x of [f.session, f.runFile]) fs.rmSync(x, { force: true });
  }

  /** Ends a game that's stuck. Unsaved progress is lost. */
  async stop() {
    const g = this.game;
    if (!g) return;
    this.forced = true;
    await wine.stopAll(this.f);
    await new Promise((r) => setTimeout(r, 3000));
    if (this.alive(g.pid)) { try { process.kill(-g.pid, 'SIGTERM'); } catch { /* gone */ } }
  }

  setRetina(on) { this.config.set({ retina: on === true }); this.changed(); }

  /** Takes over what the player changed inside the game. */
  pull() { try { this.config.set({ custom: custom.pull(this.f, this.config.get().custom) }); } catch { /* keep the old choices */ } }

  /** Starts the game again once the player quits it, so that changed mods are used. */
  reopen(on) { this.again = Boolean(this.game) && on === true; this.changed(); return this.view(); }

  /** Used from the next start. */
  customise(id, value) { this.config.set({ custom: custom.change(this.config.get().custom, id, value) }); this.changed(); return this.view(); }

  /** The keys that are set: id -> key. `reserved` are the ones Apsis uses itself. */
  keys() { return keys.clean(this.config.get().keys, custom.NAMES); }
  setKey(id, key, reserved) { this.config.set({ keys: keys.set(this.config.get().keys, id, key, custom.NAMES, reserved) }); this.changed(); return this.view(); }

  /** A mod's key was pressed. Answers with what to tell the player. */
  flip(id) {
    const c = this.config.get(), r = custom.flip(c.custom, id, c.last);
    this.config.set({ custom: r.custom, last: r.last });
    this.changed();
    return { name: r.name, on: r.on, live: r.live };
  }

  folder(kind) {
    if (kind === 'logs') return this.f.logs;
    const dir = wine.dataFolder(this.f);
    if (!dir) throw new Error('Your worlds folder appears after you first start Bedrock.');
    return dir;
  }
}

module.exports = { Bedrock };
