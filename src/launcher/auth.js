// Microsoft -> Xbox Live -> Minecraft sign-in via msmc. Refresh tokens are encrypted with
// Electron safeStorage (macOS Keychain / Windows DPAPI). Once you're signed in, the launcher
// refreshes the Minecraft token silently: at startup, every 30 minutes while it runs, and
// before a launch, so you only sign in again if Microsoft actually ends the session.
const fs = require('node:fs');
const path = require('node:path');
const { EventEmitter } = require('node:events');
const { Auth } = require('msmc');
const { safeStorage } = require('electron');
const paths = require('./paths');
const store = require('../store');

const events = new EventEmitter();
const file = () => path.join(paths.dataDir(), 'accounts.bin');
const EMPTY = () => ({ active: null, accounts: {} });
// { active, accounts: { [uuid]: { uuid, name, skin, refreshToken, mcToken, exp, needsLogin? } } }
let data = null;
// The file exists but couldn't be decrypted (e.g. the Keychain prompt was declined). We don't
// cache that as "signed out": the next status() call tries again, and nothing overwrites the file
// without keeping a backup.
let locked = false;

function load() {
  if (data) return data;
  let buf;
  try {
    buf = fs.readFileSync(file());
  } catch {
    locked = false;
    data = EMPTY();
    return data;
  }
  try {
    if (!safeStorage.isEncryptionAvailable()) throw new Error('encryption unavailable');
    data = JSON.parse(safeStorage.decryptString(buf));
    if (!data || typeof data !== 'object' || !data.accounts) data = EMPTY();
    locked = false;
    return data;
  } catch (e) {
    locked = true;
    console.warn('[auth] saved sign-in could not be unlocked:', e.message);
    return EMPTY(); // not cached
  }
}

function save() {
  if (!safeStorage.isEncryptionAvailable()) throw new Error('Secure storage (Keychain) is unavailable; refusing to store tokens in plain text.');
  fs.mkdirSync(path.dirname(file()), { recursive: true });
  if (locked && fs.existsSync(file())) {
    // Keep the sign-in we couldn't read, in case access comes back.
    fs.copyFileSync(file(), `${file()}.locked-${Date.now()}`);
    locked = false;
  }
  const tmp = `${file()}.tmp`;
  fs.writeFileSync(tmp, safeStorage.encryptString(JSON.stringify(data)), { mode: 0o600 });
  fs.renameSync(tmp, file());
}

function authClient() {
  // Default: msmc's built-in public client (the same flow most third-party launchers use).
  // Advanced: your own Azure app registration, once Mojang has approved it for Minecraft.
  const { msClientId, msRedirect } = store.getConfig();
  if (msClientId) {
    return new Auth({ client_id: msClientId, redirect: msRedirect || 'https://login.microsoftonline.com/common/oauth2/nativeclient', prompt: 'select_account' });
  }
  return new Auth('select_account');
}

function publicAccount(a) {
  return { uuid: a.uuid, name: a.name, skin: a.skin || null, needsLogin: Boolean(a.needsLogin) };
}

function status() {
  const d = load();
  return {
    active: d.active && d.accounts[d.active] ? publicAccount(d.accounts[d.active]) : null,
    accounts: Object.values(d.accounts).map(publicAccount),
    locked,
  };
}

function remember(xbox, mc) {
  if (mc.isDemo() || !mc.profile) {
    throw new Error("This Microsoft account doesn't own Minecraft: Java Edition.");
  }
  if (!data) data = load();
  const skin = mc.profile.skins?.find((s) => s.state === 'ACTIVE')?.url || mc.profile.skins?.[0]?.url || null;
  data.accounts[mc.profile.id] = {
    uuid: mc.profile.id,
    name: mc.profile.name,
    skin,
    refreshToken: xbox.save(),
    mcToken: mc.mcToken,
    exp: mc.exp,
  };
  data.active = mc.profile.id;
  save();
  events.emit('changed', status());
  return publicAccount(data.accounts[mc.profile.id]);
}

async function login() {
  const xbox = await authClient().launch('electron', {
    width: 520,
    height: 680,
    title: 'Sign in with Microsoft',
    backgroundColor: '#0b0c10',
    autoHideMenuBar: true,
    webPreferences: { contextIsolation: true, sandbox: true, nodeIntegration: false },
  }).catch((e) => {
    throw new Error(e === 'error.gui.closed' ? 'Sign-in window was closed.' : `Microsoft sign-in failed: ${errorText(e)}`);
  });
  return remember(xbox, await xbox.getMinecraft());
}

function setActive(uuid) {
  const d = load();
  if (locked) throw new Error('Your saved sign-in is locked. Click "Unlock" first.');
  if (!d.accounts[uuid]) throw new Error('Unknown account');
  d.active = uuid;
  data = d;
  save();
  return status();
}

function logout(uuid) {
  const d = load();
  if (locked) throw new Error('Your saved sign-in is locked. Click "Unlock" first.');
  delete d.accounts[uuid];
  if (d.active === uuid) d.active = Object.keys(d.accounts)[0] || null;
  data = d;
  save();
  return status();
}

/** Try reading the saved sign-in again (after the Keychain prompt was declined). */
function unlock() {
  data = null;
  return status();
}

// ---------------------------------------------------------------- refresh

function errorText(e) {
  if (!e) return 'unknown error';
  if (typeof e === 'string') return e;
  if (e.message) return e.message;
  if (e.ts) return `${e.ts}${e.response?.status ? ` (HTTP ${e.response.status})` : ''}`;
  return String(e);
}

/** True when Microsoft refused the refresh token itself (a real sign-out), not a network hiccup. */
async function isRevoked(e) {
  if (!e || !e.response || e.ts !== 'error.auth.microsoft') return false;
  if (e.response.status !== 400 && e.response.status !== 401) return false;
  try {
    const body = await e.response.clone().json();
    return ['invalid_grant', 'interaction_required', 'consent_required'].includes(body?.error);
  } catch {
    return e.response.status === 400;
  }
}

async function refreshXbox(client, refreshToken) {
  try {
    return await client.refresh(refreshToken);
  } catch (e) {
    // Some refresh tokens from the live.com public client need the scope and redirect
    // repeated in the refresh request; msmc's own refresh leaves them out.
    if (e?.ts !== 'error.auth.microsoft' || typeof client._get !== 'function' || !client.token) throw e;
    if (await isRevoked(e)) throw e;
    const body = new URLSearchParams({
      client_id: client.token.client_id,
      refresh_token: refreshToken,
      grant_type: 'refresh_token',
      redirect_uri: client.token.redirect,
      scope: 'service::user.auth.xboxlive.com::MBI_SSL',
    }).toString();
    try {
      return await client._get(body);
    } catch {
      throw e; // report the original failure
    }
  }
}

let refreshing = null;

/**
 * Refreshes the active account's Minecraft token if it expires within `withinMs`.
 * Never throws: returns {ok, refreshed, needsLogin, error}.
 */
function refreshIfNeeded(withinMs = 2 * 60 * 60 * 1000) {
  if (refreshing) return refreshing;
  refreshing = (async () => {
    const d = load();
    const acc = d.active && d.accounts[d.active];
    if (!acc || locked) return { ok: false, refreshed: false, needsLogin: false, error: locked ? 'locked' : 'no account' };
    if (acc.needsLogin) return { ok: false, refreshed: false, needsLogin: true };
    if (acc.mcToken && acc.exp - Date.now() > withinMs) return { ok: true, refreshed: false };
    try {
      const xbox = await refreshXbox(authClient(), acc.refreshToken);
      const mc = await xbox.getMinecraft();
      remember(xbox, mc);
      return { ok: true, refreshed: true };
    } catch (e) {
      if (await isRevoked(e)) {
        acc.needsLogin = true;
        data = d;
        try { save(); } catch { /* keep in memory */ }
        events.emit('changed', status());
        return { ok: false, refreshed: false, needsLogin: true, error: errorText(e) };
      }
      console.warn('[auth] background refresh failed (will retry):', errorText(e));
      return { ok: false, refreshed: false, needsLogin: false, error: errorText(e) };
    }
  })().finally(() => { refreshing = null; });
  return refreshing;
}

// Fresh Minecraft credentials for launching, refreshing silently when needed.
async function launchCredentials() {
  const d = load();
  if (locked) throw new Error('Your saved sign-in is locked by the system keychain. Click "Unlock" in Settings → Account (choose "Always Allow").');
  const acc = d.active && d.accounts[d.active];
  if (!acc) throw new Error('Sign in with your Microsoft account first (Account tab).');
  if (acc.mcToken && acc.exp - Date.now() > 10 * 60 * 1000) {
    return { name: acc.name, uuid: acc.uuid, accessToken: acc.mcToken };
  }
  const r = await refreshIfNeeded(10 * 60 * 1000);
  const now = load().accounts[acc.uuid];
  if (r.ok && now?.mcToken) return { name: now.name, uuid: now.uuid, accessToken: now.mcToken };
  if (r.needsLogin) throw new Error('Microsoft ended your session (password change or 90 days unused). Sign in again.');
  throw new Error(`Couldn't refresh your Minecraft login (${r.error}). Check your internet connection and try again.`);
}

module.exports = { status, login, setActive, logout, unlock, launchCredentials, refreshIfNeeded, events, _test: { isRevoked, errorText } };
