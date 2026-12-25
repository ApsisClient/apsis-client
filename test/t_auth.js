// Unit test for src/launcher/auth.js with fake safeStorage + fake msmc (no Keychain, no network).
const path = require('node:path');
const fs = require('node:fs');
const Module = require('node:module');
const dir = path.join(__dirname, 'tmp', 'auth');
fs.rmSync(dir, { recursive: true, force: true }); fs.mkdirSync(dir, { recursive: true });
process.env.COMPANION_DATA = dir;

let keychainOk = true;
const safeStorage = {
  isEncryptionAvailable: () => true,
  encryptString: (s) => Buffer.from('ENC:' + Buffer.from(s).toString('base64')),
  decryptString: (b) => { if (!keychainOk) throw new Error('Error while decrypting'); const s = b.toString(); if (!s.startsWith('ENC:')) throw new Error('bad'); return Buffer.from(s.slice(4), 'base64').toString(); },
};
let mode = 'ok'; // ok | revoked | network | needScope
let calls = [];
const mkMc = (n) => ({ isDemo: () => false, profile: { id: 'uuid1', name: 'Steve', skins: [] }, mcToken: 'mc-' + n, exp: Date.now() + 23 * 3600e3 });
const mkXbox = (n) => ({ save: () => 'refresh-' + n, getMinecraft: async () => mkMc(n) });
const resp = (status, body) => ({ status, ok: status < 300, clone() { return this; }, json: async () => body });
class Auth {
  constructor() { this.token = { client_id: '00000000402b5328', redirect: 'https://login.live.com/oauth20_desktop.srf' }; }
  async refresh(t) {
    calls.push(['refresh', t]);
    if (mode === 'network') throw new TypeError('fetch failed');
    if (mode === 'revoked') throw { ts: 'error.auth.microsoft', response: resp(400, { error: 'invalid_grant' }) };
    if (mode === 'needScope') throw { ts: 'error.auth.microsoft', response: resp(400, { error: 'invalid_request' }) };
    return mkXbox(calls.length);
  }
  async _get(body) {
    calls.push(['_get', body]);
    if (mode === 'needScope' && body.includes('scope=service')) return mkXbox(calls.length);
    throw { ts: 'error.auth.microsoft', response: resp(400, { error: 'invalid_request' }) };
  }
  async launch() { return mkXbox(0); }
}
const origResolve = Module._resolveFilename;
Module._resolveFilename = function (req, ...rest) { if (req === 'electron' || req === 'msmc') return req; return origResolve.call(this, req, ...rest); };
require.cache.electron = { id: 'electron', filename: 'electron', loaded: true, exports: { safeStorage, app: { getPath: () => dir } } };
require.cache.msmc = { id: 'msmc', filename: 'msmc', loaded: true, exports: { Auth } };

const auth = require('../src/launcher/auth.js');
let fails = 0;
const check = (n, c, x = '') => { console.log(`${c ? 'ok  ' : 'FAIL'} ${n} ${x}`); if (!c) fails++; };
const file = path.join(dir, 'accounts.bin');
const reload = () => { delete require.cache[require.resolve('../src/launcher/auth.js')]; return require('../src/launcher/auth.js'); };

(async () => {
  check('starts signed out', auth.status().active === null && !auth.status().locked);
  await auth.login();
  check('login saves', auth.status().active?.name === 'Steve' && fs.existsSync(file));
  let a = reload();
  check('persists across restart', a.status().active?.name === 'Steve');
  let r = await a.refreshIfNeeded();
  check('fresh token: no refresh', r.ok && !r.refreshed && calls.length === 0);
  // Simulate an expired token on disk.
  const d = JSON.parse(safeStorage.decryptString(fs.readFileSync(file))); d.accounts.uuid1.exp = Date.now() - 1000;
  fs.writeFileSync(file, safeStorage.encryptString(JSON.stringify(d)));
  a = reload();
  r = await a.refreshIfNeeded();
  check('startup refresh when expired', r.ok && r.refreshed && calls[0][1] === 'refresh-0', JSON.stringify(r));
  const creds = await a.launchCredentials();
  check('launch uses refreshed token', creds.accessToken.startsWith('mc-'));
  // Network failure keeps the account.
  const d2 = JSON.parse(safeStorage.decryptString(fs.readFileSync(file))); d2.accounts.uuid1.exp = Date.now() - 1000;
  fs.writeFileSync(file, safeStorage.encryptString(JSON.stringify(d2)));
  a = reload(); mode = 'network'; calls = [];
  r = await a.refreshIfNeeded();
  check('network error: not signed out', !r.ok && !r.needsLogin && a.status().active && !a.status().active.needsLogin);
  let err = null; try { await a.launchCredentials(); } catch (e) { err = e.message; }
  check('network error message', /internet/.test(err || ''), err);
  // Scope retry path.
  mode = 'needScope'; calls = [];
  r = await a.refreshIfNeeded();
  check('retries with scope + redirect', r.ok && r.refreshed && calls.some((c) => c[0] === '_get' && c[1].includes('redirect_uri=')), JSON.stringify(calls.map((c) => c[0])));
  // Revoked.
  const d3 = JSON.parse(safeStorage.decryptString(fs.readFileSync(file))); d3.accounts.uuid1.exp = Date.now() - 1000;
  fs.writeFileSync(file, safeStorage.encryptString(JSON.stringify(d3)));
  a = reload(); mode = 'revoked'; calls = [];
  r = await a.refreshIfNeeded();
  check('revoked: needsLogin', r.needsLogin && a.status().active.needsLogin);
  err = null; try { await a.launchCredentials(); } catch (e) { err = e.message; }
  check('revoked message', /Sign in again/.test(err || ''), err);
  mode = 'ok';
  await a.login();
  check('login clears needsLogin', !a.status().active.needsLogin);
  // Keychain locked.
  keychainOk = false; a = reload();
  check('locked is not signed out', a.status().locked === true);
  err = null; try { await a.launchCredentials(); } catch (e) { err = e.message; }
  check('locked message', /locked/.test(err || ''), err);
  keychainOk = true;
  check('unlock recovers', a.unlock().active?.name === 'Steve' && !a.status().locked);
  fs.writeFileSync(file, 'sealed with another key'); a = reload();
  check('unreadable file reports locked', a.status().locked === true);
  await a.login();
  check('login while locked keeps a backup', fs.readdirSync(dir).some((f) => f.startsWith('accounts.bin.locked-')));
  check('errorText for msmc objects', auth._test.errorText({ ts: 'error.auth.xboxLive', response: { status: 401 } }) === 'error.auth.xboxLive (HTTP 401)');
  fs.rmSync(dir, { recursive: true, force: true });
  console.log(fails ? `${fails} FAILED` : 'ALL OK');
  process.exit(fails ? 1 : 0);
})().catch((e) => { console.error(e); process.exit(1); });
