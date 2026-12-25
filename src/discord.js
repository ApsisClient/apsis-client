// Discord integration over the desktop client's local IPC socket (no native modules):
// Rich Presence ("Playing on … (1.8.9)") and, once you authorize it, live voice-channel state
// plus mute / deafen / per-user volume for the in-game Discord tab and Voice HUD.
//
// Protocol: Unix socket $TMPDIR/discord-ipc-{0..9}. Each frame is
//   int32 LE opcode | int32 LE length | UTF-8 JSON
// opcodes 0 HANDSHAKE ({v:1, client_id}), 1 FRAME, 2 CLOSE, 3 PING, 4 PONG.
const net = require('node:net');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const crypto = require('node:crypto');
const { EventEmitter } = require('node:events');

/**
 * Application ID used when Settings has none. Discord shows the application's name after
 * "Playing", so this should be a Discord app named "Apsis Client". Empty until one is created
 * (Settings → Discord explains how); Rich Presence stays off without an ID.
 */
const DEFAULT_CLIENT_ID = '';

const OP = { HANDSHAKE: 0, FRAME: 1, CLOSE: 2, PING: 3, PONG: 4 };
const VOICE_SCOPES = ['rpc', 'rpc.voice.read', 'rpc.voice.write'];
const TOKEN_URL = 'https://discord.com/api/oauth2/token';
const ACTIVITY_INTERVAL = 4000; // Discord allows about 5 presence updates per 20 s
const RETRY_INTERVAL = 15000;

function socketPaths() {
  // Windows: Discord listens on named pipes.
  if (process.platform === 'win32') return Array.from({ length: 10 }, (_, i) => `\\\\?\\pipe\\discord-ipc-${i}`);
  const dirs = [process.env.XDG_RUNTIME_DIR, process.env.TMPDIR, os.tmpdir(), process.env.TMP, process.env.TEMP, '/tmp'];
  const seen = new Set();
  const out = [];
  for (const d of dirs) {
    if (!d) continue;
    const dir = path.resolve(d);
    if (seen.has(dir)) continue;
    seen.add(dir);
    for (let i = 0; i < 10; i++) out.push(path.join(dir, `discord-ipc-${i}`));
  }
  return out;
}

/** One IPC connection: handshake, request/response by nonce, and DISPATCH events. */
class IpcConnection extends EventEmitter {
  constructor(clientId) {
    super();
    this.clientId = clientId;
    this.sock = null;
    this.buf = Buffer.alloc(0);
    this.pending = new Map();
    this.closed = false;
  }

  /** Resolves with the READY payload ({user, config, v}). */
  async open() {
    const candidates = socketPaths().filter((p) => {
      try { return fs.statSync(p).isSocket(); } catch { return false; }
    });
    if (!candidates.length) throw Object.assign(new Error('Discord is not running.'), { code: 'NOT_RUNNING' });
    let lastErr = null;
    for (const p of candidates) {
      try {
        return await this._openAt(p);
      } catch (e) {
        lastErr = e;
        this._teardown();
        if (e.code === 'CLOSED_BY_DISCORD') throw e; // a real answer (e.g. bad client ID), not a stale socket
      }
    }
    throw lastErr || Object.assign(new Error('Discord is not running.'), { code: 'NOT_RUNNING' });
  }

  _openAt(file) {
    this.closed = false;
    this.buf = Buffer.alloc(0);
    return new Promise((resolve, reject) => {
      const timer = setTimeout(() => fail(Object.assign(new Error('Discord did not answer.'), { code: 'TIMEOUT' })), 6000);
      const fail = (e) => { clearTimeout(timer); this.removeListener('ready', ok); reject(e); };
      const ok = (data) => { clearTimeout(timer); resolve(data); };
      this.once('ready', ok);
      this.once('handshake-closed', (data) => fail(Object.assign(new Error(data?.message || 'Discord closed the connection.'), { code: 'CLOSED_BY_DISCORD', discordCode: data?.code })));
      const sock = net.createConnection(file);
      this.sock = sock;
      sock.on('connect', () => this._send(OP.HANDSHAKE, { v: 1, client_id: this.clientId }));
      sock.on('data', (d) => this._onData(d));
      sock.on('error', (e) => { if (!this.ready) fail(e); });
      sock.on('close', () => {
        if (!this.ready) fail(Object.assign(new Error('Discord closed the connection.'), { code: 'CLOSED' }));
        this._closed();
      });
    });
  }

  _send(op, data) {
    if (!this.sock || this.sock.destroyed) return false;
    const body = Buffer.from(JSON.stringify(data), 'utf8');
    const head = Buffer.alloc(8);
    head.writeInt32LE(op, 0);
    head.writeInt32LE(body.length, 4);
    this.sock.write(Buffer.concat([head, body]));
    return true;
  }

  _onData(chunk) {
    this.buf = Buffer.concat([this.buf, chunk]);
    while (this.buf.length >= 8) {
      const op = this.buf.readInt32LE(0);
      const len = this.buf.readInt32LE(4);
      if (len < 0 || len > 16 * 1024 * 1024) { this.close(); return; }
      if (this.buf.length < 8 + len) return;
      let msg = null;
      try { msg = JSON.parse(this.buf.subarray(8, 8 + len).toString('utf8')); } catch { /* skip */ }
      this.buf = this.buf.subarray(8 + len);
      if (msg) this._onMessage(op, msg);
    }
  }

  _onMessage(op, msg) {
    if (op === OP.PING) { this._send(OP.PONG, msg); return; }
    if (op === OP.CLOSE) {
      if (!this.ready) this.emit('handshake-closed', msg);
      this.close();
      return;
    }
    if (op !== OP.FRAME) return;
    if (msg.cmd === 'DISPATCH') {
      if (msg.evt === 'READY') { this.ready = true; this.emit('ready', msg.data); }
      else this.emit('event', msg.evt, msg.data);
      return;
    }
    const p = msg.nonce && this.pending.get(msg.nonce);
    if (!p) return;
    this.pending.delete(msg.nonce);
    clearTimeout(p.timer);
    if (msg.evt === 'ERROR') p.reject(Object.assign(new Error(msg.data?.message || 'Discord error'), { discordCode: msg.data?.code }));
    else p.resolve(msg.data);
  }

  request(cmd, args, evt, timeoutMs = 10000) {
    return new Promise((resolve, reject) => {
      const nonce = crypto.randomUUID();
      const timer = setTimeout(() => {
        this.pending.delete(nonce);
        reject(Object.assign(new Error(`Discord did not answer ${cmd}.`), { code: 'TIMEOUT' }));
      }, timeoutMs);
      this.pending.set(nonce, { resolve, reject, timer });
      const payload = { cmd, nonce, args: args || {} };
      if (evt) payload.evt = evt;
      if (!this._send(OP.FRAME, payload)) {
        clearTimeout(timer);
        this.pending.delete(nonce);
        reject(Object.assign(new Error('Not connected to Discord.'), { code: 'CLOSED' }));
      }
    });
  }

  _teardown() {
    if (this.sock) { this.sock.removeAllListeners(); this.sock.destroy(); }
    this.sock = null;
  }

  _closed() {
    if (this.closed) return;
    this.closed = true;
    for (const p of this.pending.values()) {
      clearTimeout(p.timer);
      p.reject(Object.assign(new Error('Discord connection closed.'), { code: 'CLOSED' }));
    }
    this.pending.clear();
    const wasReady = this.ready;
    this.ready = false;
    if (wasReady) this.emit('close');
  }

  close() {
    if (this.sock && !this.sock.destroyed) {
      try { this._send(OP.CLOSE, {}); } catch { /* ignore */ }
      this.sock.end();
      this.sock.destroy();
    }
    this._closed();
  }
}

const b64url = (buf) => buf.toString('base64').replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
const clip = (s, n = 128) => {
  const t = String(s || '').trim();
  return t.length > n ? `${t.slice(0, n - 1)}…` : t;
};
const VERSION_RE = /^[0-9A-Za-z.\-_ ]{1,32}$/;

/**
 * Discord Rich Presence + voice. Emits:
 *   'status'  (status())   connection / presence / voice authorization changed
 *   'voice'   (voiceSnapshot()) voice channel, members, speaking, mute / deafen changed
 */
class DiscordClient extends EventEmitter {
  /** @param {{getConfig: Function, getSecret: Function, setSecret: Function}} store */
  constructor(store, fetchImpl = globalThis.fetch) {
    super();
    this.store = store;
    this.fetch = fetchImpl;
    this.conn = null;
    this.connecting = null;
    this.connection = 'off'; // off | no-client-id | not-running | connecting | connected | error
    this.connError = null;
    this.user = null;
    this.retryTimer = null;
    // Presence
    this.context = { kind: 'launcher', since: Date.now() };
    this.music = null;
    this.lastActivityKey = null;
    this.activityText = null;
    this.activityTimer = null;
    this.lastActivityAt = 0;
    // Voice
    this.voice = 'unauthorized'; // unauthorized | authorizing | ok | error
    this.voiceError = null;
    this.channel = null; // {id, name, guildId, guild}
    this.members = new Map(); // id -> member
    this.speaking = new Set();
    this.self = { mute: false, deaf: false };
    this.voiceTimer = null;
  }

  // ---------------------------------------------------------------- settings

  settings() {
    const c = this.store.getConfig();
    const own = typeof c.discordClientId === 'string' ? c.discordClientId.trim() : '';
    return {
      presence: c.discordRpc !== false,
      clientId: own || DEFAULT_CLIENT_ID,
      ownClientId: own,
      hideServer: c.discordHideServer === true,
      showSpotify: c.discordShowSpotify !== false,
      redirectUri: typeof c.discordRedirectUri === 'string' && c.discordRedirectUri ? c.discordRedirectUri : 'http://127.0.0.1',
    };
  }

  _tokens() {
    const t = this.store.getSecret('discord-tokens');
    return t && t.clientId === this.settings().clientId ? t : null;
  }

  /** Connect while presence is on, or while voice controls are authorized. */
  _wanted() {
    const s = this.settings();
    return Boolean(s.clientId) && (s.presence || Boolean(this._tokens()));
  }

  start() {
    this.reconfigure();
  }

  /** Call after any Discord setting changed. */
  reconfigure() {
    const s = this.settings();
    if (this.conn && this.conn.clientId !== s.clientId) this._disconnect();
    if (!s.clientId) {
      this._disconnect();
      this._setConnection('no-client-id');
      return;
    }
    if (!this._wanted()) {
      if (this.conn) this.conn.request('SET_ACTIVITY', { pid: process.pid }).catch(() => {}).finally(() => this._disconnect());
      this._setConnection('off');
      return;
    }
    if (this.conn) this._queueActivity(true);
    else this._connect();
  }

  _setConnection(state, err = null) {
    const changed = this.connection !== state || this.connError !== err;
    this.connection = state;
    this.connError = err;
    if (changed) this._emitStatus();
  }

  _scheduleRetry() {
    clearTimeout(this.retryTimer);
    this.retryTimer = setTimeout(() => { if (!this.conn && this._wanted()) this._connect(); }, RETRY_INTERVAL);
  }

  async _connect() {
    if (this.connecting || this.conn) return this.connecting;
    const { clientId } = this.settings();
    const conn = new IpcConnection(clientId);
    if (this.connection !== 'not-running') this._setConnection('connecting');
    this.connecting = (async () => {
      try {
        const ready = await conn.open();
        this.conn = conn;
        this.user = ready?.user ? { id: ready.user.id, name: ready.user.global_name || ready.user.username || 'Discord user' } : null;
        conn.on('event', (evt, data) => this._onEvent(evt, data));
        conn.on('close', () => {
          if (this.conn !== conn) return;
          this.conn = null;
          this.user = null;
          this.lastActivityKey = null;
          this._clearVoice();
          if (this.voice === 'ok') this.voice = 'unauthorized';
          this._setConnection(this._wanted() ? 'not-running' : 'off');
          this._emitVoice();
          if (this._wanted()) this._scheduleRetry();
        });
        this._setConnection('connected');
        this._queueActivity(true);
        if (this._tokens()) this._authenticate().catch(() => {});
      } catch (e) {
        if (e.code === 'CLOSED_BY_DISCORD') this._setConnection('error', e.discordCode === 4000 ? 'Discord rejected the application ID.' : e.message);
        else this._setConnection('not-running');
        this._scheduleRetry();
      } finally {
        this.connecting = null;
      }
    })();
    return this.connecting;
  }

  _disconnect() {
    clearTimeout(this.retryTimer);
    const c = this.conn;
    this.conn = null;
    this.user = null;
    this.lastActivityKey = null;
    if (c) c.close();
    if (this.voice === 'ok' || this.voice === 'authorizing') this.voice = 'unauthorized';
    this._clearVoice();
    this._emitVoice();
  }

  // ---------------------------------------------------------------- presence

  /**
   * What you're doing, for Rich Presence.
   * @param {{kind:'launcher'|'menu'|'singleplayer'|'server', version?:string, server?:string}} ctx
   */
  setContext(ctx) {
    const kind = ['launcher', 'menu', 'singleplayer', 'server'].includes(ctx?.kind) ? ctx.kind : 'launcher';
    const version = typeof ctx?.version === 'string' && VERSION_RE.test(ctx.version) ? ctx.version : '';
    const server = typeof ctx?.server === 'string' ? clip(ctx.server, 80) : '';
    const prev = this.context;
    if (prev.kind === kind && prev.version === version && prev.server === server) return;
    // The elapsed timer restarts when you start a game or join a different world/server.
    const sameSession = prev.kind !== 'launcher' && kind !== 'launcher' && kind === prev.kind && server === prev.server;
    this.context = { kind, version, server, since: sameSession ? prev.since : Date.now() };
    this._queueActivity();
  }

  /** Spotify's current track (or null). */
  setMusic(state) {
    const m = state && state.active && state.isPlaying && state.item ? { title: state.item.name || '', artist: state.item.artists || '' } : null;
    if (JSON.stringify(m) === JSON.stringify(this.music)) return;
    this.music = m;
    if (this.settings().showSpotify) this._queueActivity();
  }

  /** The two presence lines for the current context ({details, state}). */
  presenceLines() {
    const s = this.settings();
    const { kind, version, server } = this.context;
    const v = version ? ` (${version})` : '';
    let details;
    if (kind === 'menu') details = `Apsis Client • Minecraft ${version || ''}`.trim();
    else if (kind === 'singleplayer') details = `Playing Singleplayer${v}`;
    else if (kind === 'server') details = s.hideServer || !server ? `Playing Multiplayer${v}` : `Playing on ${server}${v}`;
    else details = 'Browsing Apsis Client';
    const state = s.showSpotify && this.music && this.music.title
      ? clip(`♫ ${this.music.title}${this.music.artist ? ` — ${this.music.artist}` : ''}`)
      : null;
    return { details: clip(details), state };
  }

  _activity() {
    const { details, state } = this.presenceLines();
    const a = {
      type: 0,
      details,
      timestamps: { start: Math.floor(this.context.since / 1000) },
      assets: { large_image: 'apsis', large_text: 'Apsis Client' },
      instance: false,
    };
    if (state && state.length >= 2) a.state = state;
    return a;
  }

  _queueActivity(force = false) {
    if (force) this.lastActivityKey = null;
    if (this.activityTimer) return;
    const wait = Math.max(0, this.lastActivityAt + ACTIVITY_INTERVAL - Date.now());
    this.activityTimer = setTimeout(() => {
      this.activityTimer = null;
      this._sendActivity();
    }, force ? 0 : wait);
  }

  _sendActivity() {
    if (!this.conn) return;
    const s = this.settings();
    const activity = s.presence ? this._activity() : null;
    const key = JSON.stringify(activity && { ...activity, timestamps: activity.timestamps });
    if (key === this.lastActivityKey) return;
    this.lastActivityKey = key;
    this.lastActivityAt = Date.now();
    this.activityText = activity ? [activity.details, activity.state].filter(Boolean).join(' · ') : null;
    this.conn.request('SET_ACTIVITY', activity ? { pid: process.pid, activity } : { pid: process.pid })
      .then(() => this._emitStatus())
      .catch((e) => { this.lastActivityKey = null; console.warn('[discord] SET_ACTIVITY:', e.message); });
  }

  // ---------------------------------------------------------------- voice auth

  /** Asks Discord (in its own window) to allow voice access, then signs in with PKCE. */
  async authorizeVoice() {
    const s = this.settings();
    if (!s.clientId) throw new Error('Set a Discord application ID first.');
    if (!this.conn) await this._connect();
    if (!this.conn) throw new Error(this.connection === 'not-running' ? 'Open the Discord app first.' : this.connError || 'Could not reach Discord.');
    this.voice = 'authorizing';
    this.voiceError = null;
    this._emitStatus();
    this._emitVoice();
    try {
      const verifier = b64url(crypto.randomBytes(48));
      const challenge = b64url(crypto.createHash('sha256').update(verifier).digest());
      const res = await this.conn.request('AUTHORIZE', {
        client_id: s.clientId, scopes: VOICE_SCOPES, code_challenge: challenge, code_challenge_method: 'S256',
      }, null, 180000);
      if (!res?.code) throw new Error('Discord did not return an authorization code.');
      const tokens = await this._tokenRequest({
        grant_type: 'authorization_code', code: res.code, code_verifier: verifier, redirect_uri: s.redirectUri,
      });
      this.store.setSecret('discord-tokens', tokens);
      await this._authenticate();
    } catch (e) {
      this.voice = 'error';
      this.voiceError = voiceErrorText(e);
      this._emitStatus();
      this._emitVoice();
      throw new Error(this.voiceError);
    }
  }

  async _tokenRequest(params) {
    const { clientId } = this.settings();
    const body = new URLSearchParams({ client_id: clientId, ...params });
    const res = await this.fetch(TOKEN_URL, {
      method: 'POST',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded', Accept: 'application/json' },
      body: body.toString(),
    });
    const json = await res.json().catch(() => ({}));
    if (!res.ok || !json.access_token) {
      throw Object.assign(new Error(json.error_description || json.error || `Discord token request failed (${res.status}).`), { oauth: json.error, status: res.status });
    }
    return {
      clientId,
      access_token: json.access_token,
      refresh_token: json.refresh_token || params.refresh_token || null,
      expires_at: Date.now() + (Number(json.expires_in) || 604800) * 1000 - 60000,
      scope: json.scope || '',
    };
  }

  async _authenticate() {
    let t = this._tokens();
    if (!t) return;
    if (Date.now() > t.expires_at) {
      if (!t.refresh_token) { this.store.setSecret('discord-tokens', null); this.voice = 'unauthorized'; this._emitStatus(); return; }
      try {
        t = await this._tokenRequest({ grant_type: 'refresh_token', refresh_token: t.refresh_token });
        this.store.setSecret('discord-tokens', t);
      } catch (e) {
        if (e.status === 400 || e.status === 401) this.store.setSecret('discord-tokens', null);
        this.voice = e.status === 400 || e.status === 401 ? 'unauthorized' : 'error';
        this.voiceError = this.voice === 'error' ? voiceErrorText(e) : null;
        this._emitStatus();
        return;
      }
    }
    try {
      await this.conn.request('AUTHENTICATE', { access_token: t.access_token });
    } catch (e) {
      this.store.setSecret('discord-tokens', null);
      this.voice = 'unauthorized';
      this.voiceError = 'Discord signed Apsis out of voice controls. Connect again.';
      this._emitStatus();
      this._emitVoice();
      return;
    }
    this.voice = 'ok';
    this.voiceError = null;
    this._emitStatus();
    await this._setupVoice();
  }

  /** Forget the voice authorization (presence keeps working). */
  disconnectVoice() {
    this.store.setSecret('discord-tokens', null);
    this.voice = 'unauthorized';
    this.voiceError = null;
    // AUTHENTICATE can't be undone on a live connection: reconnect without it.
    this._disconnect();
    this.reconfigure();
    this._emitStatus();
  }

  // ---------------------------------------------------------------- voice state

  async _setupVoice() {
    const c = this.conn;
    if (!c) return;
    try {
      const vs = await c.request('GET_VOICE_SETTINGS');
      this.self = { mute: Boolean(vs?.mute), deaf: Boolean(vs?.deaf) };
    } catch { /* keep defaults */ }
    await c.request('SUBSCRIBE', {}, 'VOICE_SETTINGS_UPDATE').catch(() => {});
    await c.request('SUBSCRIBE', {}, 'VOICE_CHANNEL_SELECT').catch(() => {});
    try {
      await this._loadChannel(await c.request('GET_SELECTED_VOICE_CHANNEL'));
    } catch (e) {
      this.voiceError = voiceErrorText(e);
      this._emitVoice();
    }
  }

  async _loadChannel(ch) {
    const c = this.conn;
    if (!c) return;
    const old = this.channel;
    if (old && (!ch || ch.id !== old.id)) {
      for (const evt of ['VOICE_STATE_CREATE', 'VOICE_STATE_UPDATE', 'VOICE_STATE_DELETE', 'SPEAKING_START', 'SPEAKING_STOP']) {
        c.request('UNSUBSCRIBE', { channel_id: old.id }, evt).catch(() => {});
      }
    }
    this._clearVoice();
    if (!ch || !ch.id) { this._emitVoice(); return; }
    this.channel = { id: ch.id, name: ch.name || 'Voice channel', guildId: ch.guild_id || null, guild: '' };
    for (const st of ch.voice_states || []) this._upsert(st);
    this._emitVoice();
    for (const evt of ['VOICE_STATE_CREATE', 'VOICE_STATE_UPDATE', 'VOICE_STATE_DELETE', 'SPEAKING_START', 'SPEAKING_STOP']) {
      c.request('SUBSCRIBE', { channel_id: ch.id }, evt).catch(() => {});
    }
    if (ch.guild_id) {
      c.request('GET_GUILD', { guild_id: ch.guild_id, timeout: 5 })
        .then((g) => { if (this.channel && this.channel.id === ch.id) { this.channel.guild = g?.name || ''; this._emitVoice(); } })
        .catch(() => {});
    }
  }

  _clearVoice() {
    this.channel = null;
    this.members.clear();
    this.speaking.clear();
  }

  _upsert(st) {
    const u = st?.user;
    if (!u || !u.id) return;
    const vs = st.voice_state || {};
    this.members.set(u.id, {
      id: u.id,
      name: clip(st.nick || u.global_name || u.username || 'Someone', 40),
      bot: Boolean(u.bot),
      serverMute: Boolean(vs.mute || vs.suppress),
      selfMute: Boolean(vs.self_mute),
      serverDeaf: Boolean(vs.deaf),
      selfDeaf: Boolean(vs.self_deaf),
      localMute: Boolean(st.mute),
      volume: Number.isFinite(st.volume) ? Math.round(st.volume) : 100,
    });
  }

  _onEvent(evt, data) {
    switch (evt) {
      case 'VOICE_CHANNEL_SELECT':
        if (!data?.channel_id) { this._loadChannel(null); return; }
        if (this.channel && data.channel_id === this.channel.id) return;
        this.conn?.request('GET_CHANNEL', { channel_id: data.channel_id }).then((ch) => this._loadChannel(ch)).catch(() => {});
        return;
      case 'VOICE_STATE_CREATE':
      case 'VOICE_STATE_UPDATE':
        this._upsert(data);
        this._emitVoice();
        return;
      case 'VOICE_STATE_DELETE':
        if (data?.user?.id) { this.members.delete(data.user.id); this.speaking.delete(data.user.id); }
        this._emitVoice();
        return;
      case 'SPEAKING_START':
        if (data?.user_id) { this.speaking.add(data.user_id); this._emitVoice(); }
        return;
      case 'SPEAKING_STOP':
        if (data?.user_id && this.speaking.delete(data.user_id)) this._emitVoice();
        return;
      case 'VOICE_SETTINGS_UPDATE':
        if (data) { this.self = { mute: Boolean(data.mute), deaf: Boolean(data.deaf) }; this._emitVoice(); }
        return;
      default:
    }
  }

  // ---------------------------------------------------------------- voice commands

  _needVoice() {
    if (!this.conn || this.voice !== 'ok') throw new Error('Connect Discord voice controls first.');
  }

  async setMute(on) {
    this._needVoice();
    const want = typeof on === 'boolean' ? on : !this.self.mute;
    this.self.mute = want;
    this._emitVoice();
    const r = await this.conn.request('SET_VOICE_SETTINGS', { mute: want });
    if (r) this.self = { mute: Boolean(r.mute), deaf: Boolean(r.deaf) };
    this._emitVoice();
  }

  async setDeaf(on) {
    this._needVoice();
    const want = typeof on === 'boolean' ? on : !this.self.deaf;
    this.self.deaf = want;
    this._emitVoice();
    const r = await this.conn.request('SET_VOICE_SETTINGS', { deaf: want });
    if (r) this.self = { mute: Boolean(r.mute), deaf: Boolean(r.deaf) };
    this._emitVoice();
  }

  /** Per-user volume, 0–200 (100 = normal). Only for other people in the channel. */
  async setUserVolume(userId, volume) {
    this._needVoice();
    const m = this.members.get(String(userId));
    if (!m || (this.user && m.id === this.user.id)) throw new Error('Unknown voice channel member.');
    const v = Math.max(0, Math.min(200, Math.round(Number(volume))));
    m.volume = v;
    this._emitVoice();
    await this.conn.request('SET_USER_VOICE_SETTINGS', { user_id: m.id, volume: v });
  }

  // ---------------------------------------------------------------- snapshots

  status() {
    const s = this.settings();
    return {
      presenceEnabled: s.presence,
      hideServer: s.hideServer,
      showSpotify: s.showSpotify,
      clientId: s.ownClientId,
      hasDefaultClientId: Boolean(DEFAULT_CLIENT_ID),
      usingDefault: !s.ownClientId && Boolean(DEFAULT_CLIENT_ID),
      redirectUri: s.redirectUri,
      connection: this.connection,
      error: this.connError,
      user: this.user ? this.user.name : null,
      activity: this.conn && s.presence ? this.activityText : null,
      voice: this.voice,
      voiceError: this.voiceError,
    };
  }

  voiceSnapshot() {
    const selfId = this.user?.id;
    const members = [...this.members.values()]
      .map((m) => ({
        id: m.id,
        name: m.name,
        self: m.id === selfId,
        speaking: this.speaking.has(m.id),
        mute: m.serverMute || m.selfMute || (m.id === selfId && this.self.mute),
        deaf: m.serverDeaf || m.selfDeaf || (m.id === selfId && this.self.deaf),
        localMute: m.localMute,
        volume: m.volume,
        bot: m.bot,
      }))
      .sort((a, b) => (a.self !== b.self ? (a.self ? -1 : 1) : a.name.localeCompare(b.name)));
    const st = this.status();
    return {
      connection: st.connection,
      error: st.error,
      user: st.user,
      activity: st.activity,
      presenceEnabled: st.presenceEnabled,
      voice: st.voice,
      voiceError: st.voiceError,
      channel: this.channel ? { name: this.channel.name, guild: this.channel.guild } : null,
      self: { mute: this.self.mute, deaf: this.self.deaf },
      members,
    };
  }

  _emitStatus() { this.emit('status', this.status()); }

  _emitVoice() {
    // Speaking events can arrive many times a second: coalesce to one update per ~50 ms.
    if (this.voiceTimer) return;
    this.voiceTimer = setTimeout(() => {
      this.voiceTimer = null;
      this.emit('voice', this.voiceSnapshot());
    }, 50);
  }
}

function voiceErrorText(e) {
  const code = e?.discordCode;
  if (code === 5000 || /cancel|denied|reject/i.test(e?.message || '')) return 'You declined the request in Discord.';
  if (e?.oauth === 'invalid_scope' || code === 4006 || /scope/i.test(e?.message || '')) {
    return 'Discord only allows voice access for apps you own (or are a tester of). Use your own application ID.';
  }
  if (e?.oauth === 'invalid_grant' || e?.oauth === 'invalid_request') {
    return `Discord refused the sign-in (${e.message}). Check that the Redirect URI is added to your Discord app.`;
  }
  if (e?.oauth === 'invalid_client' || e?.oauth === 'unauthorized_client') {
    return 'Discord refused the application. In your Discord app, open OAuth2 and turn on "Public Client".';
  }
  return e?.message || 'Discord voice controls failed.';
}

module.exports = { DiscordClient, IpcConnection, socketPaths, DEFAULT_CLIENT_ID, VOICE_SCOPES };
