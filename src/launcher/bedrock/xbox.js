// Xbox sign-in for multiplayer, Realms and friends. The player types a short code on Microsoft's own page; Apsis never
// sees a password. What comes back is kept encrypted by the caller (`vault`) and handed to the game only while it runs.
// The order of requests and the hand-over file follow BedrockOnLinux (MIT, see NOTICE.md).
const crypto = require('node:crypto');
const { cancelled } = require('./tools');

const CLIENT = '0000000048183522'; // Minecraft for Windows
const SCOPE = 'service::user.auth.xboxlive.com::MBI_SSL';
const CONNECT = 'https://login.live.com/oauth20_connect.srf';
const TOKEN = 'https://login.live.com/oauth20_token.srf';
const XBL = 'http://xboxlive.com';
// Services the game signs in to -> the prefix each one has in the hand-over file.
const SERVICES = { sisu: 'https://b980a380.minecraft.playfabapi.com/', mp: 'https://multiplayer.minecraft.net/', realms: 'https://pocket.realms.minecraft.net/', lic: 'http://licensing.xboxlive.com' };
const XERR = {
  2148916233: "This Microsoft account has no Xbox profile yet. Make one at xbox.com, then try again.",
  2148916235: "Xbox Live isn't available in this account's country.",
  2148916236: 'This account needs an age check on xbox.com first.',
  2148916237: 'This account needs an age check on xbox.com first.',
  2148916238: 'This is a child account: a parent has to add it to a Microsoft family first.',
};

const wait = (ms, signal) => new Promise((resolve, reject) => {
  if (signal?.aborted) return reject(cancelled());
  const stop = () => { clearTimeout(t); reject(cancelled()); };
  const t = setTimeout(() => { signal?.removeEventListener('abort', stop); resolve(); }, ms);
  signal?.addEventListener('abort', stop, { once: true });
});

async function form(url, fields, signal) {
  const res = await fetch(url, { method: 'POST', body: new URLSearchParams(fields), signal: AbortSignal.any([AbortSignal.timeout(20000), ...(signal ? [signal] : [])]) });
  return res.json();
}

/** Starts a sign-in: { code, url, finish(signal) }. */
async function begin(vault, signal) {
  const d = await form(CONNECT, { client_id: CLIENT, scope: SCOPE, response_type: 'device_code' }, signal);
  if (!d.device_code || !d.user_code) throw new Error("Microsoft didn't start the sign-in. Try again in a minute.");
  const url = /^https:\/\/([a-z0-9-]+\.)*(microsoft|live)\.com\//.test(d.verification_uri || '') ? d.verification_uri : 'https://www.microsoft.com/link';
  return {
    code: d.user_code, url,
    async finish(stop) {
      const until = Date.now() + (Number(d.expires_in) || 900) * 1000;
      let gap = Math.max(1, Number(d.interval) || 5) * 1000;
      while (Date.now() < until) {
        await wait(gap, stop);
        let t;
        try { t = await form(TOKEN, { client_id: CLIENT, grant_type: 'device_code', device_code: d.device_code }, stop); } catch { if (stop?.aborted) throw cancelled(); continue; }
        if (t.refresh_token) { vault.set({ ...device(vault), refresh: t.refresh_token, session: null }); return session(vault, t.access_token); }
        if (t.error === 'slow_down') gap += 5000;
        else if (t.error !== 'authorization_pending') throw new Error(t.error === 'authorization_declined' ? 'The sign-in was declined.' : 'The sign-in code stopped working. Try again.');
      }
      throw new Error('The sign-in code ran out. Try again.');
    },
  };
}

/** This Mac's identity towards Xbox: a random id and key, made once. */
function device(vault) {
  const v = vault.get() || {};
  if (v.id && v.key) return v;
  const { privateKey } = crypto.generateKeyPairSync('ec', { namedCurve: 'P-256' });
  const made = { ...v, id: `{${crypto.randomUUID().toUpperCase()}}`, key: privateKey.export({ type: 'pkcs8', format: 'pem' }) };
  vault.set(made);
  return made;
}

/** Every Xbox request is signed with that key: version, Windows time, method, path and body, each followed by a zero byte. */
function signature(key, pathname, body, now = Date.now()) {
  const version = Buffer.from([0, 0, 0, 1]), time = Buffer.alloc(8), zero = Buffer.alloc(1);
  time.writeBigUInt64BE((BigInt(now) + 11644473600000n) * 10000n);
  const text = Buffer.concat([version, time, Buffer.from('POST'), Buffer.from(pathname), Buffer.alloc(0), body].flatMap((p) => [p, zero]));
  return Buffer.concat([version, time, crypto.sign('sha256', text, { key, dsaEncoding: 'ieee-p1363' })]).toString('base64');
}

const keyParts = (key) => { const j = key.export({ format: 'jwk' }); return ['x', 'y', 'd'].map((n) => Buffer.from(j[n], 'base64url')); };
function proof(key) {
  const [x, y] = keyParts(key);
  return { alg: 'ES256', crv: 'P-256', kty: 'EC', use: 'sig', x: x.toString('base64'), y: y.toString('base64') };
}

async function post(key, url, body) {
  const data = Buffer.from(JSON.stringify(body));
  const res = await fetch(url, {
    method: 'POST', body: data, signal: AbortSignal.timeout(15000),
    headers: { 'content-type': 'application/json', 'x-xbl-contract-version': '1', Signature: signature(key, new URL(url).pathname, data) },
  });
  const text = await res.text();
  let json = null;
  try { json = JSON.parse(text); } catch { /* no details */ }
  if (res.ok && json) return json;
  throw Object.assign(new Error(XERR[json?.XErr] || `Xbox sign-in failed (${new URL(url).hostname}, ${res.status}).`), { known: Boolean(XERR[json?.XErr]) });
}

const deviceToken = (key, id) => post(key, 'https://device.auth.xboxlive.com/device/authenticate', {
  RelyingParty: 'http://auth.xboxlive.com', TokenType: 'JWT',
  Properties: { AuthMethod: 'ProofOfPossession', Id: id, DeviceType: 'Win32', Version: '10.0.22631', ProofKey: proof(key) },
});

const seconds = (iso) => Math.floor(Date.parse(iso) / 1000);
const live = (s, margin) => Boolean(s?.xbl_xuid) && ['device', 'user', 'xbl'].every((n) => seconds(s[`${n}_token_expiry`]) - margin > Date.now() / 1000)
  && ['sisu', 'mp', 'realms'].every((n) => s[`${n}_token`] && seconds(s[`${n}_expiry`]) - margin > Date.now() / 1000);

async function build(v, access) {
  const key = crypto.createPrivateKey(v.key), pk = proof(key);
  const dev = await deviceToken(key, v.id);
  const user = await post(key, 'https://user.auth.xboxlive.com/user/authenticate', {
    RelyingParty: 'http://auth.xboxlive.com', TokenType: 'JWT',
    Properties: { AuthMethod: 'RPS', SiteName: 'user.auth.xboxlive.com', RpsTicket: `t=${access}` },
  });
  const xsts = (rp, bound) => post(key, 'https://xsts.auth.xboxlive.com/xsts/authorize', {
    RelyingParty: rp, TokenType: 'JWT',
    Properties: { SandboxId: 'RETAIL', UserTokens: [user.Token], ...(bound && { DeviceToken: dev.Token, ProofKey: pk }) },
  });
  /** The first way also returns the player's full name; some accounts are refused there and need one of the others. */
  const authorize = async (rp) => {
    let problem;
    const ways = [
      async () => (await post(key, 'https://sisu.xboxlive.com/authorize', {
        AccessToken: `t=${access}`, AppId: CLIENT, deviceToken: dev.Token, Sandbox: 'RETAIL', UseModernGamertag: true,
        SiteName: 'user.auth.xboxlive.com', RelyingParty: rp, ProofKey: pk,
      })).AuthorizationToken,
      () => xsts(rp, true), () => xsts(rp, false),
    ];
    for (const way of ways) {
      try { const t = await way(); if (t?.Token) return t; } catch (e) { if (!problem?.known) problem = e; }
    }
    throw problem || new Error('Xbox sign-in failed.');
  };
  const claims = (t) => t?.DisplayClaims?.xui?.[0] || {};

  const main = await authorize(XBL), me = claims(main), [x, y, d] = keyParts(key);
  const s = {
    _account_epoch: 'legacy', device_id: v.id, obtained: Math.floor(Date.now() / 1000),
    // The same key in Windows' own format: "ECS2", length 32, x, y, d.
    ecc_private_blob_b64: Buffer.concat([Buffer.from('ECS2'), Buffer.from([32, 0, 0, 0]), x, y, d]).toString('base64'),
    device_token: dev.Token, device_token_expiry: dev.NotAfter, user_token: user.Token, user_token_expiry: user.NotAfter,
    xbl_token: main.Token, xbl_token_expiry: main.NotAfter, xbl_uhs: me.uhs, xbl_xuid: me.xid, xbl_gamertag: me.gtg, xbl_age_group: me.agg,
  };
  for (const [name, claim] of [['xbl_modern_gamertag', 'mgt'], ['xbl_modern_gamertag_suffix', 'mgs'], ['xbl_unique_modern_gamertag', 'umg']]) if (me[claim]) s[name] = me[claim];
  if (me.prv) s.xbl_privileges = [...new Set(String(me.prv).split(/[\s,]+/).filter((n) => /^\d+$/.test(n)).map(Number))].sort((a, b) => a - b).join(' ');
  for (const [name, rp] of Object.entries(SERVICES)) {
    const t = name === 'lic' ? await authorize(rp).catch(() => null) : await authorize(rp);
    if (t) Object.assign(s, { [`${name}_rp`]: rp, [`${name}_token`]: t.Token, [`${name}_uhs`]: claims(t).uhs, [`${name}_expiry`]: t.NotAfter });
  }
  const ach = await xsts(XBL, false).catch(() => null);
  if (ach?.Token) Object.assign(s, { achievements_token: ach.Token, achievements_uhs: claims(ach).uhs, achievements_expiry: ach.NotAfter });
  // The engine reads times as plain seconds.
  for (const k of Object.keys(s)) if (k.endsWith('_expiry')) s[`${k}_epoch`] = String(seconds(s[k]));
  if (!live(s, 60)) throw new Error("Xbox sign-in didn't return everything the game needs. Check that this Mac's clock is right.");
  return s;
}

/** A session that's good for a while: the saved one, or a new one. Null when nobody is signed in. */
async function session(vault, access) {
  let v = vault.get();
  if (!v?.refresh) return null;
  if (!access) {
    if (live(v.session, 3600)) return v.session;
    const t = await form(TOKEN, { client_id: CLIENT, scope: SCOPE, grant_type: 'refresh_token', refresh_token: v.refresh });
    if (!t.access_token) {
      if (t.error === 'invalid_grant') throw Object.assign(new Error('Your Xbox sign-in has run out. Sign in again.'), { expired: true });
      throw new Error("Microsoft didn't renew the Xbox sign-in.");
    }
    access = t.access_token;
    v = { ...v, refresh: t.refresh_token || v.refresh };
    vault.set(v);
  }
  const s = await build(v, access);
  vault.set({ ...v, session: s, name: s.xbl_modern_gamertag || s.xbl_gamertag || '' });
  return s;
}

/** Keeps the device identity, forgets the account. */
const signOut = (vault) => { const v = vault.get(); if (v) vault.set({ id: v.id, key: v.key }); };

module.exports = { begin, session, signOut, device, deviceToken, signature, live };
