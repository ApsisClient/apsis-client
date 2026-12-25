// Spotify Web API client: PKCE OAuth with a loopback callback server (no client secret),
// automatic token refresh, playback polling, and Premium/Free detection via /v1/me.
const http = require('node:http');
const crypto = require('node:crypto');
const { EventEmitter } = require('node:events');
const { shell } = require('electron');
const store = require('./store');

const REDIRECT_PORT = 8888;
// Spotify requires an explicit loopback IP (not "localhost") for http redirect URIs.
const REDIRECT_URI = `http://127.0.0.1:${REDIRECT_PORT}/callback`;
const SCOPES = [
  'user-read-private',
  'user-read-playback-state',
  'user-modify-playback-state',
  'user-read-currently-playing',
  'playlist-read-private',
  'playlist-read-collaborative',
  'user-library-read',
].join(' ');
// Scopes added after the first release: an older sign-in lacks them until the user signs in again.
const LIBRARY_SCOPE = 'user-library-read';

const b64url = (buf) => buf.toString('base64').replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');

class SpotifyClient extends EventEmitter {
  constructor() {
    super();
    this.tokens = store.getTokens();
    this.user = null; // { name, product }
    this.state = null; // normalized playback state
    this.pollTimer = null;
    this.pollMs = 1500;
    this.backoffUntil = 0;
    this.loginInFlight = null;
    this.premiumDenied = false;
    this.commandQueue = Promise.resolve();
  }

  get clientId() {
    return (store.getConfig().spotifyClientId || process.env.SPOTIFY_CLIENT_ID || '').trim();
  }

  status() {
    return {
      configured: Boolean(this.clientId),
      loggedIn: Boolean(this.tokens?.refresh_token),
      user: this.user,
      // Spotify stopped returning `product` to development-mode apps, so an unknown plan counts as
      // Premium until Spotify actually refuses a command with PREMIUM_REQUIRED.
      premium: this.user?.product === 'premium' || (this.user?.product === 'unknown' && !this.premiumDenied),
      // Liked Songs need user-library-read; tokens from before that scope was added don't have it.
      libraryAccess: Boolean(this.tokens?.refresh_token) && this._hasScope(LIBRARY_SCOPE),
      redirectUri: REDIRECT_URI,
    };
  }

  _hasScope(scope) {
    // Tokens saved before scopes were recorded: unknown, so assume missing and offer to re-sign-in.
    const granted = this.tokens?.scope;
    return typeof granted === 'string' && granted.split(' ').includes(scope);
  }

  emitStatus() {
    this.emit('status', this.status());
  }

  // ---------- OAuth (Authorization Code + PKCE) ----------
  login() {
    if (this.loginInFlight) return this.loginInFlight;
    this.loginInFlight = this._login().finally(() => { this.loginInFlight = null; });
    return this.loginInFlight;
  }

  async _login() {
    const clientId = this.clientId;
    if (!clientId) throw new Error('Add your Spotify Client ID in Settings first.');

    const verifier = b64url(crypto.randomBytes(64));
    const challenge = b64url(crypto.createHash('sha256').update(verifier).digest());
    const state = b64url(crypto.randomBytes(16));

    const authUrl = new URL('https://accounts.spotify.com/authorize');
    authUrl.search = new URLSearchParams({
      client_id: clientId,
      response_type: 'code',
      redirect_uri: REDIRECT_URI,
      code_challenge_method: 'S256',
      code_challenge: challenge,
      scope: SCOPES,
      state,
    }).toString();

    const code = await new Promise((resolve, reject) => {
      const server = http.createServer((req, res) => {
        const url = new URL(req.url, REDIRECT_URI);
        if (url.pathname !== '/callback') {
          res.writeHead(404).end();
          return;
        }
        const error = url.searchParams.get('error');
        const ok = !error && url.searchParams.get('state') === state;
        res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' }).end(callbackPage(ok, error));
        clearTimeout(timer);
        server.close();
        if (error) reject(new Error(`Spotify sign-in was cancelled (${error}).`));
        else if (!ok) reject(new Error('Sign-in state mismatch; please try again.'));
        else resolve(url.searchParams.get('code'));
      });
      const timer = setTimeout(() => { server.close(); reject(new Error('Sign-in timed out.')); }, 5 * 60 * 1000);
      server.on('error', (e) => {
        clearTimeout(timer);
        reject(e.code === 'EADDRINUSE' ? new Error(`Port ${REDIRECT_PORT} is busy; close whatever is using it and retry.`) : e);
      });
      server.listen(REDIRECT_PORT, '127.0.0.1', () => shell.openExternal(authUrl.toString()));
    });

    await this._tokenRequest({
      grant_type: 'authorization_code',
      code,
      redirect_uri: REDIRECT_URI,
      client_id: clientId,
      code_verifier: verifier,
    });
    await this.loadUser();
    this.startPolling();
    this.emitStatus();
  }

  logout() {
    this.tokens = null;
    this.user = null;
    this.state = null;
    store.setTokens(null);
    this.stopPolling();
    this.emit('state', null);
    this.emitStatus();
  }

  async _tokenRequest(params) {
    const res = await fetch('https://accounts.spotify.com/api/token', {
      method: 'POST',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      body: new URLSearchParams(params),
    });
    const body = await res.json().catch(() => ({}));
    if (!res.ok) {
      const err = new Error(body.error_description || body.error || `Token request failed (${res.status})`);
      err.code = body.error;
      throw err;
    }
    this.tokens = {
      access_token: body.access_token,
      // Refresh responses may omit refresh_token; keep the old one then.
      refresh_token: body.refresh_token || this.tokens?.refresh_token,
      expires_at: Date.now() + (body.expires_in - 60) * 1000,
      // Refresh responses repeat the granted scopes; keep the old value if one is missing.
      scope: body.scope || this.tokens?.scope,
    };
    store.setTokens(this.tokens);
  }

  async _ensureToken(force = false) {
    if (!this.tokens?.refresh_token) throw Object.assign(new Error('Not signed in to Spotify.'), { status: 401 });
    if (!force && this.tokens.access_token && Date.now() < this.tokens.expires_at) return;
    try {
      await this._tokenRequest({
        grant_type: 'refresh_token',
        refresh_token: this.tokens.refresh_token,
        client_id: this.clientId,
      });
    } catch (e) {
      if (e.code === 'invalid_grant' || e.code === 'invalid_client') this.logout();
      throw e;
    }
  }

  // ---------- Web API ----------
  async api(method, path, body, retried = false) {
    if (Date.now() < this.backoffUntil) throw Object.assign(new Error('Rate limited by Spotify; backing off.'), { status: 429 });
    await this._ensureToken();
    const res = await fetch(`https://api.spotify.com/v1${path}`, {
      method,
      headers: {
        Authorization: `Bearer ${this.tokens.access_token}`,
        ...(body ? { 'Content-Type': 'application/json' } : {}),
      },
      body: body ? JSON.stringify(body) : undefined,
    });
    if (res.status === 401 && !retried) {
      await this._ensureToken(true);
      return this.api(method, path, body, true);
    }
    if (res.status === 429) {
      const wait = Number(res.headers.get('retry-after') || 5);
      this.backoffUntil = Date.now() + wait * 1000;
    }
    const text = await res.text();
    const data = text ? safeParse(text) : null;
    if (!res.ok) {
      const err = new Error(data?.error?.message || `Spotify API error ${res.status}`);
      err.status = res.status;
      err.reason = data?.error?.reason;
      throw err;
    }
    return data;
  }

  async loadUser() {
    const me = await this.api('GET', '/me');
    this.user = { id: me.id, name: me.display_name || me.id, product: me.product || 'unknown' };
    return this.user;
  }

  async init() {
    // Re-read now: the constructor runs before the app is ready (and before the one-time
    // Keychain migration), when the encrypted token file can't be decrypted yet.
    this.tokens = store.getTokens();
    if (!this.tokens?.refresh_token) return this.emitStatus();
    try {
      await this.loadUser();
      this.startPolling();
    } catch (e) {
      console.warn('[spotify] init failed:', e.message);
    }
    this.emitStatus();
  }

  // ---------- Polling ----------
  startPolling() {
    if (this.pollTimer || !this.tokens) return;
    const tick = async () => {
      try {
        await this.refreshState();
      } catch (e) {
        if (e.status !== 429) console.warn('[spotify] poll:', e.message);
      }
      this.pollTimer = setTimeout(tick, this.pollMs);
    };
    this.pollTimer = setTimeout(tick, 0);
  }

  stopPolling() {
    clearTimeout(this.pollTimer);
    this.pollTimer = null;
  }

  setPollInterval(ms) {
    this.pollMs = ms;
  }

  async refreshState() {
    const p = await this.api('GET', '/me/player?additional_types=episode');
    this.state = normalize(p);
    this.emit('state', this.state);
    return this.state;
  }

  // ---------- Controls (Premium only) ----------
  // Commands run one at a time (rapid skips can't race each other). If Spotify says
  // there is no active device, we pick one, transfer playback to it, and retry.
  command(name, arg) {
    const run = this.commandQueue.then(() => this._command(name, arg));
    this.commandQueue = run.catch(() => {});
    return run;
  }

  async _command(name, arg) {
    // Play/pause must act on the *current* state, not a possibly 15s-old poll.
    if (name === 'toggle' && (!this.state || Date.now() - this.state.fetchedAt > 2500)) {
      await this.refreshState().catch(() => {});
    }
    const send = this._commandRequest(name, arg);
    try {
      await this._withDevice(send, name);
    } catch (e) {
      if (e.reason === 'PREMIUM_REQUIRED' && !this.premiumDenied) {
        this.premiumDenied = true;
        this.emitStatus();
      }
      const message = friendlyError(e);
      this.emit('command-error', { command: name, message });
      throw Object.assign(new Error(message), { status: e.status, reason: e.reason });
    }
    if (name === 'next' || name === 'previous') this.emit('skipped', name);
    // Spotify applies commands asynchronously; re-read twice to catch the new track.
    setTimeout(() => this.refreshState().catch(() => {}), 250);
    setTimeout(() => this.refreshState().catch(() => {}), 1100);
  }

  // Returns a function that sends the command, optionally targeting a device id.
  _commandRequest(name, arg) {
    const dev = (id, sep = '?') => (id ? `${sep}device_id=${encodeURIComponent(id)}` : '');
    switch (name) {
      case 'toggle':
        return this.state?.isPlaying
          ? (id) => this.api('PUT', `/me/player/pause${dev(id)}`)
          : (id) => this.api('PUT', `/me/player/play${dev(id)}`);
      case 'play':
        return (id) => this.api('PUT', `/me/player/play${dev(id)}`);
      case 'pause':
        return (id) => this.api('PUT', `/me/player/pause${dev(id)}`);
      case 'next':
        return (id) => this.api('POST', `/me/player/next${dev(id)}`);
      case 'previous':
        return (id) => this.api('POST', `/me/player/previous${dev(id)}`);
      case 'shuffle': {
        const next = !this.state?.shuffle;
        return (id) => this.api('PUT', `/me/player/shuffle?state=${next}${dev(id, '&')}`);
      }
      case 'repeat': {
        // off -> context (repeat all) -> track (repeat one) -> off
        const order = ['off', 'context', 'track'];
        const next = order[(order.indexOf(this.state?.repeat || 'off') + 1) % order.length];
        return (id) => this.api('PUT', `/me/player/repeat?state=${next}${dev(id, '&')}`);
      }
      case 'volume': {
        const v = Math.max(0, Math.min(100, Math.round(Number(arg))));
        if (!Number.isFinite(v)) throw new Error('Invalid volume');
        return (id) => this.api('PUT', `/me/player/volume?volume_percent=${v}${dev(id, '&')}`);
      }
      case 'playTrack': {
        // arg: { uri: 'spotify:track:…', context?: 'liked' | 'spotify:playlist:…' | 'spotify:album:…' }
        const uri = arg?.uri;
        if (typeof uri !== 'string' || !/^spotify:track:[A-Za-z0-9]+$/.test(uri)) throw new Error('Invalid track');
        let body = { uris: [uri] };
        if (arg.context === 'liked' && this.user?.id) {
          // Play inside Liked Songs so Next continues through the library.
          body = { context_uri: `spotify:user:${encodeURIComponent(this.user.id)}:collection`, offset: { uri } };
        } else if (typeof arg.context === 'string' && /^spotify:(playlist|album):[A-Za-z0-9]+$/.test(arg.context)) {
          body = { context_uri: arg.context, offset: { uri } };
        }
        return async (id) => {
          try {
            return await this.api('PUT', `/me/player/play${dev(id)}`, body);
          } catch (e) {
            // Some contexts refuse an offset (e.g. a track no longer in it): play the song alone.
            if (body.context_uri && !isNoActiveDevice(e) && e.status !== 429) {
              return this.api('PUT', `/me/player/play${dev(id)}`, { uris: [uri] });
            }
            throw e;
          }
        };
      }
      case 'seek': {
        const ms = Math.max(0, Math.round(Number(arg) || 0));
        return (id) => this.api('PUT', `/me/player/seek?position_ms=${ms}${dev(id, '&')}`);
      }
      case 'playContext':
        if (typeof arg !== 'string' || !/^spotify:(playlist|album|artist|show):[A-Za-z0-9]+$/.test(arg)) {
          throw new Error('Invalid Spotify URI');
        }
        return (id) => this.api('PUT', `/me/player/play${dev(id)}`, { context_uri: arg });
      default:
        throw new Error(`Unknown command ${name}`);
    }
  }

  async _withDevice(send, name) {
    try {
      return await send(null);
    } catch (e) {
      if (!isNoActiveDevice(e)) throw e;
    }
    const device = await this._findDevice();
    // Transfer playback to that device, then retry the original command against it.
    await this.api('PUT', '/me/player', { device_ids: [device.id], play: name !== 'pause' });
    await sleep(700);
    if (name === 'toggle' || name === 'play') return; // the transfer already started playback
    try {
      return await send(device.id);
    } catch (e) {
      if (!isNoActiveDevice(e)) throw e;
      await sleep(1200); // device still waking up; one more try
      return send(device.id);
    }
  }

  async _listDevices() {
    const { devices = [] } = (await this.api('GET', '/me/player/devices')) || {};
    return devices.filter((d) => d.id && !d.is_restricted);
  }

  // Prefer the active device, then the Spotify web player, then anything available.
  // If nothing is open, ask main to launch the Spotify web app and wait for it.
  async _findDevice() {
    const pick = (list) =>
      list.find((d) => d.is_active) || list.find((d) => /web player/i.test(d.name)) || list[0];
    let device = pick(await this._listDevices());
    if (device) return device;
    this.emit('need-device');
    for (let i = 0; i < 12 && !device; i++) {
      await sleep(1000);
      device = pick(await this._listDevices().catch(() => []));
    }
    if (!device) {
      throw Object.assign(
        new Error('No Spotify device found. Open Spotify and play any song once, then try again.'),
        { status: 404, reason: 'NO_ACTIVE_DEVICE' },
      );
    }
    return device;
  }

  // ---------- Library and search ----------
  _track(t, addedAt) {
    if (!t || !t.uri || t.is_local) return null;
    return {
      uri: t.uri,
      name: t.name,
      artists: (t.artists || []).map((a) => a.name).join(', '),
      album: t.album?.name || '',
      durationMs: t.duration_ms || 0,
      image: pickImage(t.album?.images, 64),
      explicit: Boolean(t.explicit),
      addedAt: addedAt || null,
    };
  }

  /** One page of Liked Songs (newest first). */
  async likedTracks(offset = 0, limit = 50) {
    if (!this._hasScope(LIBRARY_SCOPE)) {
      throw Object.assign(new Error('Sign in to Spotify again to allow Apsis to read your Liked Songs.'), { status: 403, reason: 'SCOPE' });
    }
    offset = Math.max(0, Math.floor(Number(offset) || 0));
    limit = Math.max(1, Math.min(50, Math.floor(Number(limit) || 50)));
    const data = await this.api('GET', `/me/tracks?limit=${limit}&offset=${offset}`);
    const items = (data?.items || []).map((i) => this._track(i.track, i.added_at)).filter(Boolean);
    return { items, total: data?.total ?? items.length, offset, next: data?.next ? offset + limit : null };
  }

  /** Up to `max` Liked Songs, for the in-game list (cached by the caller). */
  async likedSample(max = 200) {
    const out = [];
    let offset = 0;
    while (out.length < max) {
      const page = await this.likedTracks(offset, 50);
      out.push(...page.items);
      if (page.next == null) break;
      offset = page.next;
    }
    return out.slice(0, max);
  }

  async search(query, types = 'track,playlist,album', limit = 10) {
    const q = String(query || '').trim().slice(0, 200);
    if (!q) return { tracks: [], playlists: [], albums: [] };
    const allowed = String(types).split(',').filter((t) => ['track', 'playlist', 'album'].includes(t));
    if (!allowed.length) throw new Error('Invalid search type');
    limit = Math.max(1, Math.min(10, Math.floor(Number(limit) || 10)));
    const params = new URLSearchParams({ q, type: allowed.join(','), limit: String(limit) });
    const data = await this.api('GET', `/search?${params}`);
    return {
      tracks: (data?.tracks?.items || []).map((t) => this._track(t)).filter(Boolean),
      playlists: (data?.playlists?.items || []).filter(Boolean).map((p) => ({
        uri: p.uri, name: p.name, owner: p.owner?.display_name || '', image: pickImage(p.images, 64),
        tracks: p.tracks?.total ?? p.items?.total ?? null,
      })),
      albums: (data?.albums?.items || []).filter(Boolean).map((a) => ({
        uri: a.uri, name: a.name, artists: (a.artists || []).map((x) => x.name).join(', '), image: pickImage(a.images, 64),
        year: (a.release_date || '').slice(0, 4),
      })),
    };
  }

  async playlists() {
    const data = await this.api('GET', '/me/playlists?limit=50');
    return (data?.items || []).filter(Boolean).map((p) => ({
      id: p.id,
      uri: p.uri,
      name: p.name,
      owner: p.owner?.display_name,
      tracks: p.tracks?.total ?? p.items?.total ?? null,
      image: pickImage(p.images, 120),
      url: p.external_urls?.spotify,
    }));
  }
}

function normalize(p) {
  if (!p || !p.item) return { active: Boolean(p), isPlaying: false, item: null, fetchedAt: Date.now() };
  const it = p.item;
  const isEpisode = it.type === 'episode';
  const images = isEpisode ? it.images || it.show?.images : it.album?.images;
  return {
    active: true,
    isPlaying: Boolean(p.is_playing),
    progressMs: p.progress_ms || 0,
    durationMs: it.duration_ms || 0,
    shuffle: Boolean(p.shuffle_state),
    repeat: p.repeat_state,
    device: p.device ? {
      name: p.device.name, type: p.device.type, volume: p.device.volume_percent,
      canVolume: p.device.supports_volume !== false,
    } : null,
    item: {
      uri: it.uri,
      name: it.name,
      artists: isEpisode ? it.show?.name : (it.artists || []).map((a) => a.name).join(', '),
      album: isEpisode ? it.show?.publisher : it.album?.name,
      art: pickImage(images, 300),
      artSmall: pickImage(images, 64),
      url: it.external_urls?.spotify,
    },
    fetchedAt: Date.now(),
  };
}

function pickImage(images, target) {
  if (!images?.length) return null;
  const sorted = [...images].sort((a, b) => (a.width || 0) - (b.width || 0));
  return (sorted.find((i) => (i.width || 0) >= target) || sorted[sorted.length - 1]).url;
}

function isNoActiveDevice(e) {
  return Boolean(e) && e.status === 404 && (!e.reason || e.reason === 'NO_ACTIVE_DEVICE' || /active device/i.test(e.message || ''));
}

function friendlyError(e) {
  if (e.reason === 'PREMIUM_REQUIRED') return 'Spotify Premium is required for playback control.';
  if (e.status === 403) return "Spotify refused that (nothing to skip to, or this device can't do it).";
  if (e.status === 429) return 'Spotify is rate limiting requests; try again in a moment.';
  return e.message || 'Spotify command failed.';
}

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

function safeParse(t) {
  try { return JSON.parse(t); } catch { return null; }
}

function callbackPage(ok, error) {
  const msg = ok ? 'Signed in. You can close this tab and return to Apsis Client.' : `Sign-in failed${error ? `: ${String(error).replace(/[<>&"]/g, '')}` : ''}.`;
  return `<!doctype html><meta charset="utf-8"><title>Apsis Client</title>
<body style="margin:0;height:100vh;display:grid;place-items:center;background:#0c0d11;color:#e8e9ee;font:15px -apple-system,sans-serif">
<div style="padding:28px 36px;border:1px solid #ffffff1a;border-radius:14px;background:#ffffff08">${msg}</div></body>`;
}

module.exports = { SpotifyClient, REDIRECT_URI };
