// Small shared pieces: folders, downloads and running other programs.
const { spawn } = require('node:child_process');
const crypto = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');

function folders(root) {
  const at = (...p) => path.join(root, ...p);
  const wine = at('engine', 'runtime', 'wine', 'Blockintosh Wine x86_64.app', 'Contents');
  return {
    root, downloads: at('downloads'), logs: at('logs'), run: at('run'), games: at('games'), shaders: at('shader-cache'),
    engine: at('engine'), wineRoot: wine, wine: path.join(wine, 'bin', 'wine'), wineserver: path.join(wine, 'bin', 'wineserver'),
    renderer: path.join(wine, 'lib', 'dxmt'), store: at('store'), storeCli: at('store', 'xodus-cli'), storeHome: at('store-account'),
    prefix: at('windows'), sys32: at('windows', 'drive_c', 'windows', 'system32'),
    session: at('run', 'xbox', 'device.json'), pickers: at('run', 'pickers'), runFile: at('run', 'game.json'), status: at('run', 'status.json'),
    game: (version) => at('games', version),
  };
}

function ensure(f) {
  for (const d of [f.downloads, f.logs, f.run, f.games, f.shaders]) fs.mkdirSync(d, { recursive: true });
  // Sign-in files live in these: this user only.
  for (const d of [f.storeHome, path.dirname(f.session), f.pickers]) { fs.mkdirSync(d, { recursive: true, mode: 0o700 }); fs.chmodSync(d, 0o700); }
}

const cancelled = () => Object.assign(new Error('Cancelled.'), { cancelled: true });

async function sha256(file, signal) {
  const h = crypto.createHash('sha256');
  for await (const chunk of fs.createReadStream(file, { highWaterMark: 1 << 20 })) {
    if (signal?.aborted) throw cancelled();
    h.update(chunk);
  }
  return h.digest('hex');
}

/** Downloads to `file`, picking up where an interrupted download stopped. The result must match `sha`. */
async function download(url, file, { sha, size, signal, onProgress, fetchImpl = fetch }) {
  if (fs.existsSync(file)) {
    if (await sha256(file, signal) === sha) return file;
    fs.rmSync(file);
  }
  const part = `${file}.part`;
  let have = fs.existsSync(part) ? fs.statSync(part).size : 0;
  if (have > size) { fs.rmSync(part); have = 0; }
  if (have < size) {
    // Give up on a connection that has gone silent for a minute; the part stays for next time.
    const quiet = new AbortController();
    let timer;
    const alive = () => { clearTimeout(timer); timer = setTimeout(() => quiet.abort(), 60000); };
    alive();
    try {
      const res = await fetchImpl(url, { headers: have ? { range: `bytes=${have}-` } : {}, signal: AbortSignal.any([quiet.signal, ...(signal ? [signal] : [])]) });
      if (!res.ok) throw new Error(`The download server answered ${res.status}.`);
      if (have && res.status !== 206) have = 0;
      const out = await fs.promises.open(part, have ? 'a' : 'w');
      try {
        for await (const chunk of res.body) {
          alive();
          await out.write(chunk);
          have += chunk.length;
          onProgress?.(have, size);
        }
      } finally { await out.close(); }
    } catch (e) {
      if (signal?.aborted) throw cancelled();
      throw quiet.signal.aborted ? new Error('The download stopped responding. Try again; it carries on from here.') : e;
    } finally { clearTimeout(timer); }
  }
  if (await sha256(part, signal) !== sha) {
    fs.rmSync(part, { force: true });
    throw new Error("The download didn't match the file Apsis expects, so it was deleted. Try again.");
  }
  fs.renameSync(part, file);
  return file;
}

/** Runs a program to the end, output to a log file. Resolves with its exit code. */
function run(cmd, args, { env, cwd, log, timeout = 120000, signal } = {}) {
  return new Promise((resolve, reject) => {
    if (signal?.aborted) return reject(cancelled());
    const out = log ? fs.openSync(log, 'a', 0o600) : 'ignore';
    const p = spawn(cmd, args, { env, cwd, stdio: ['ignore', out, out] });
    if (log) fs.closeSync(out);
    let why = null;
    const stop = (e) => { why ||= e; p.kill('SIGKILL'); };
    const timer = setTimeout(() => stop(new Error(`${path.basename(cmd)} ${args[0] || ''} took too long.`)), timeout);
    const onAbort = () => stop(cancelled());
    signal?.addEventListener('abort', onAbort, { once: true });
    const done = () => { clearTimeout(timer); signal?.removeEventListener('abort', onAbort); };
    p.once('error', (e) => { done(); reject(e); });
    p.once('exit', (code, sig) => { done(); if (why) reject(why); else resolve(code ?? (sig ? 128 : 0)); });
  });
}

const winPath = (p) => `Z:${p.replaceAll('/', '\\')}`;

/** Replaces a file in one step, readable by this user only. */
function writePrivate(file, data) {
  const tmp = `${file}.${process.pid}.tmp`;
  fs.writeFileSync(tmp, data, { mode: 0o600 });
  fs.renameSync(tmp, file);
}

module.exports = { folders, ensure, sha256, download, run, winPath, writePrivate, cancelled };
