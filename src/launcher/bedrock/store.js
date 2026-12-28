// The game itself, from Microsoft: which versions exist, signing in to the Store, and downloading with the
// player's own licence. Signing in and downloading are done by xodus-cli, a separate program.
const { spawn } = require('node:child_process');
const fs = require('node:fs');
const path = require('node:path');
const { baseEnv } = require('./wine');
const { run, cancelled } = require('./tools');

const INDEX = 'https://raw.githubusercontent.com/MinecraftBedrockArchiver/GdkLinks/master/urls.json';
const PRODUCT = '7792d9ce-355a-493c-afbd-768f4a77c3b0'; // Minecraft for Windows, release builds
const EXE = 'Minecraft.Windows.exe';

const parts = (v) => v.split('.').map(Number);
const newer = (a, b) => { const x = parts(a), y = parts(b); for (let i = 0; i < 4; i++) if ((x[i] || 0) !== (y[i] || 0)) return (y[i] || 0) - (x[i] || 0); return 0; };
/** 1.26.71.1 is called 26.71 in the game since 2026. */
const label = (v) => { const p = parts(v); return p[1] >= 26 ? `${p[1]}.${p[2]}` : p.slice(0, 3).join('.'); };

/** The list is made by the community, so only Microsoft's own download servers and this product are accepted. */
function official(url) {
  let u;
  try { u = new URL(url); } catch { return false; }
  return /^https?:$/.test(u.protocol) && /(^|\.)xboxlive\.com$/.test(u.hostname) && !u.username && !u.port
    && u.pathname.toLowerCase().includes(`/${PRODUCT}/`) && u.pathname.toLowerCase().endsWith('.msixvc');
}

function parseIndex(json) {
  const seen = new Set(), out = [];
  for (const version of Object.keys(json?.release || {}).filter((v) => /^\d+(\.\d+){2,3}$/.test(v)).sort(newer)) {
    const urls = (Array.isArray(json.release[version]) ? json.release[version] : []).filter((u) => typeof u === 'string' && official(u));
    const name = label(version);
    if (!urls.length || seen.has(name)) continue;
    seen.add(name);
    out.push({ version, label: name, urls });
  }
  return out;
}

async function versions(f, { maxAge = 6 * 3600e3, fetchImpl = fetch } = {}) {
  const cache = path.join(f.root, 'versions.json');
  const read = () => parseIndex(JSON.parse(fs.readFileSync(cache, 'utf8')));
  try { if (Date.now() - fs.statSync(cache).mtimeMs < maxAge) return read(); } catch { /* none yet */ }
  try {
    const res = await fetchImpl(INDEX, { signal: AbortSignal.timeout(15000) });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    const text = await res.text(), list = parseIndex(JSON.parse(text));
    if (!list.length) throw new Error('empty list');
    fs.mkdirSync(f.root, { recursive: true });
    fs.writeFileSync(cache, text);
    return list;
  } catch (e) {
    try { return read(); } catch { throw new Error(`Couldn't load the list of Bedrock versions (${e.message}).`); }
  }
}

// ---------- account ----------
/** xodus-cli gets its own home folder, so its sign-in stays inside Apsis's data and out of the player's. */
const cliEnv = (f) => ({ ...baseEnv(f), HOME: f.storeHome, XDG_DATA_HOME: path.join(f.storeHome, 'data'), XDG_CACHE_HOME: path.join(f.storeHome, 'cache'), XDG_STATE_HOME: path.join(f.storeHome, 'state'), TERM: 'xterm-256color' });
const keyring = (f) => path.join(f.storeHome, '.xodus-keyring.ron');

function signedIn(f) {
  try { const t = fs.readFileSync(keyring(f), 'latin1'); return t.includes('"user-tokens"') && t.includes('"user-DA"'); } catch { return false; }
}

const forgetPage = (f) => { for (const d of ['data', 'cache', 'state']) fs.rmSync(path.join(f.storeHome, d), { recursive: true, force: true }); };

/** Opens Microsoft's sign-in page in xodus-cli's own window; the password goes to Microsoft only. */
async function signIn(f, signal) {
  forgetPage(f);
  await run(f.storeCli, ['login'], { env: cliEnv(f), log: path.join(f.logs, 'store.log'), timeout: 15 * 60000, signal });
  try { fs.chmodSync(keyring(f), 0o600); } catch { /* nothing saved */ }
  if (!signedIn(f)) throw new Error('The Microsoft sign-in wasn’t finished. Try again.');
}

async function signOut(f) {
  await run(f.storeCli, ['logout'], { env: cliEnv(f), log: path.join(f.logs, 'store.log'), timeout: 60000 }).catch(() => {});
  forgetPage(f);
  if (signedIn(f)) fs.rmSync(keyring(f), { force: true });
}

// ---------- download ----------
/** What xodus-cli's messages mean for the player. */
const REASONS = [
  [/device group is full/i, 'This Microsoft account already has ten Store devices. Remove one at account.microsoft.com/devices/content, then try again.'],
  [/package was not found|owned by the user|not entitled/i, "This Microsoft account doesn't own Minecraft for Windows (Bedrock)."],
  [/initialize credentials|invalid sts token|no user token|not logged in|didn't log in|(unsupported|unspported) (user )?token|exchange ms token/i, 'Your Microsoft Store sign-in has run out. Sign in again.'],
  [/not enough free disk|determine available space/i, "There isn't enough free disk space."],
];
const reason = (text) => REASONS.find(([re]) => re.test(text))?.[1] || null;

const UNIT = { B: 1, KiB: 2 ** 10, MiB: 2 ** 20, GiB: 2 ** 30, TiB: 2 ** 40 };
const plain = (line) => line.replace(/\x1b\[[0-9;?]*[A-Za-z]/g, '').replaceAll('\0', '').trim();

/** One line of xodus-cli output -> { done, total } for the overall bar, or { text } for a message, or null. */
function readLine(raw) {
  const line = plain(raw);
  const m = /^(\S.*?)\s+([\d.]+)\s*([KMGT]?i?B)\s*\/\s*([\d.]+)\s*([KMGT]?i?B)\b/.exec(line);
  if (!m) return line ? { text: line.slice(0, 500) } : null;
  // A message can land on the same line, right after a bar's percentage.
  const after = /\]\s*\d{1,3}%\s*(\S.*)$/.exec(line);
  if (after) return { text: after[1].slice(0, 500) };
  if (!/^(Initializing|Downloading)$/.test(m[1])) return null; // bars for single files
  return { done: m[2] * (UNIT[m[3]] || 1), total: m[4] * (UNIT[m[5]] || 1) };
}

const installed = (f, version) => {
  const at = (n) => fs.existsSync(path.join(f.game(version), n));
  return at('.apsis-complete') && at(EXE) && at('.xodus-streaming.msixvc');
};

async function sizeOf(urls, signal) {
  for (const u of urls) {
    try {
      const res = await fetch(u, { method: 'HEAD', signal: AbortSignal.any([AbortSignal.timeout(15000), ...(signal ? [signal] : [])]) });
      const n = Number(res.headers.get('content-length'));
      if (res.ok && n) return n;
    } catch { if (signal?.aborted) throw cancelled(); }
  }
  return 0;
}

function stream(f, url, dest, { signal, onProgress, silence = 180000 }) {
  return new Promise((resolve, reject) => {
    // `script` gives it a terminal: it only draws progress on one.
    const p = spawn('/usr/bin/script', ['-q', '/dev/null', '/bin/sh', '-c', 'stty cols 140 rows 30 2>/dev/null; exec "$0" streaming "$1" "$2"', f.storeCli, url, dest],
      { env: cliEnv(f), stdio: ['ignore', 'pipe', 'pipe'], detached: true });
    const log = fs.createWriteStream(path.join(f.logs, 'store.log'), { flags: 'a', mode: 0o600 });
    log.write(`== ${new Date().toISOString()} ${path.basename(new URL(url).pathname)}\n`);
    const said = [];
    let buf = '', why = null, timer;
    const stop = (e) => { why ||= e; try { process.kill(-p.pid, 'SIGTERM'); } catch { /* gone */ } };
    const alive = () => { clearTimeout(timer); timer = setTimeout(() => stop(new Error('The download went silent for three minutes and was stopped. Try again.')), silence); };
    const onAbort = () => stop(cancelled());
    if (signal.aborted) onAbort(); else signal.addEventListener('abort', onAbort, { once: true });
    alive();
    const take = (raw) => {
      const r = readLine(raw);
      if (r?.total) onProgress(r.done, r.total);
      if (!r?.text) return;
      said.push(r.text); if (said.length > 40) said.shift();
      log.write(`${r.text}\n`);
      if (reason(r.text)) stop(new Error(reason(r.text))); // it can keep retrying for ever after these
    };
    const data = (d) => { alive(); const l = (buf + d).split(/[\r\n]/); buf = l.pop(); l.forEach(take); };
    p.stdout.setEncoding('utf8').on('data', data);
    p.stderr.setEncoding('utf8').on('data', data);
    p.once('error', (e) => { clearTimeout(timer); reject(e); });
    p.once('close', (code) => {
      clearTimeout(timer); signal.removeEventListener('abort', onAbort);
      take(buf); log.end();
      if (why) reject(why); else resolve({ code, said });
    });
  });
}

async function install(f, build, { signal, onProgress }) {
  const dest = f.game(build.version), done = path.join(dest, '.apsis-complete');
  fs.mkdirSync(dest, { recursive: true });
  fs.rmSync(done, { force: true });
  const has = (n) => fs.existsSync(path.join(dest, n));
  // Leftovers of a stopped download would make the next one think there's nothing to do.
  const tidy = () => { for (const n of fs.readdirSync(dest)) if (/^\.xodus-streaming-tmp.*\.msixvc$/.test(n) || (n === '.xodus-streaming.msixvc' && !has(EXE))) fs.rmSync(path.join(dest, n), { force: true }); };
  const size = await sizeOf(build.urls, signal);
  const disk = fs.statfsSync(dest), free = disk.bavail * disk.bsize, need = (size || 2e9) * 1.15 + 1e9;
  if (!has(EXE) && free < need) throw new Error(`Bedrock ${build.label} needs about ${(need / 1e9).toFixed(1)} GB free; this Mac has ${(free / 1e9).toFixed(1)} GB.`);
  let last = '';
  for (const url of build.urls) {
    tidy();
    const { code, said } = await stream(f, url, dest, { signal, onProgress });
    if (code === 0 && has(EXE) && has('.xodus-streaming.msixvc')) { fs.writeFileSync(done, new Date().toISOString()); return; }
    last = said.at(-1) || '';
  }
  throw new Error(`The Bedrock download didn't finish${last ? `: ${last}` : '.'}`);
}

module.exports = { EXE, versions, parseIndex, official, readLine, reason, cliEnv, signedIn, signIn, signOut, install, installed };
