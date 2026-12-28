// Friends: who's online, what they're playing, and direct messages. Talks to a Supabase project with
// only its public anon key; the database's own rules (supabase/schema.sql) decide what anyone can see.
// Without a project in config.js it runs an offline demo, so the screens still work.
const { EventEmitter } = require('node:events');

const USERNAME = /^[A-Za-z0-9_]{3,16}$/;
const MAX_MESSAGE = 500;

/** The real service. Your account is an anonymous Supabase user kept (encrypted) on this computer: no e-mail or password. */
class SupabaseBackend {
  constructor({ url, key, storage }) {
    const { createClient } = require('@supabase/supabase-js');
    this.sb = createClient(url, key, {
      auth: { storage, storageKey: 'session', persistSession: true, autoRefreshToken: true, detectSessionInUrl: false },
    });
    this.live = false;
  }

  async signedIn() {
    const { data, error } = await this.sb.auth.getSession();
    if (error) throw error;
    return Boolean(data.session);
  }

  async signUp() {
    const { error } = await this.sb.auth.signInAnonymously();
    if (error) throw error;
  }

  async rpc(name, args) {
    const { data, error } = await this.sb.rpc(name, args);
    if (error) throw new Error(error.message || 'The friends server had a problem.');
    return data;
  }

  /** Calls back on any change we're allowed to see. */
  async subscribe(onChange) {
    await this.sb.realtime.setAuth();
    const ch = this.sb.channel('apsis-friends');
    for (const table of ['presence', 'friendships', 'messages']) ch.on('postgres_changes', { event: '*', schema: 'public', table }, onChange);
    ch.subscribe((status) => { this.live = status === 'SUBSCRIBED'; if (this.live) onChange(); });
  }

  social() { return this.rpc('get_social'); }
  setUsername(name) { return this.rpc('set_username', { name }); }
  request(handle) { return this.rpc('send_friend_request', { handle }); }
  accept(friendship) { return this.rpc('accept_friend_request', { request: friendship }); }
  remove(friendship) { return this.rpc('remove_friend', { friendship }); }
  messages(friend) { return this.rpc('get_messages', { friend }); }
  send(friend, message) { return this.rpc('send_message', { friend, message }); }
  markRead(friend) { return this.rpc('mark_read', { friend }); }
  setStatus(s) { return this.rpc('set_status', { new_status: s.status, new_version: s.version || null, new_activity: s.activity || null }); }
  async stop() { await this.sb.removeAllChannels(); this.sb.auth.stopAutoRefresh(); }
}

/** Offline stand-in with made-up friends. Nothing leaves this computer and nothing is saved. */
class DemoBackend {
  constructor() {
    this.live = true;
    this.me = null;
    const ago = (min) => new Date(Date.now() - min * 60000).toISOString();
    const f = (n, username, state, status, version, activity) => ({ id: `demo-${n}`, friendship: n, state, username, status, version, activity, seen: ago(n * 7), unread: 0, last: null });
    this.friends = [
      f(1, 'DemoAlex', 'friend', 'ingame', '1.8.9', 'play.example.net'),
      f(2, 'DemoSam', 'friend', 'online', null, null),
      f(3, 'DemoRiley', 'friend', 'offline', null, null),
      f(4, 'DemoKai', 'received', 'offline', null, null),
    ];
    this.log = new Map([['demo-1', [{ id: 1, mine: false, body: 'Hi! This is a demo chat.', at: ago(3) }]]]);
    this.friends[0].unread = 1; this.friends[0].last = 1;
    this.n = 1;
    this.onChange = () => {};
  }

  async signedIn() { return Boolean(this.me); }
  async signUp() { /* nothing to sign up for */ }
  async subscribe(cb) { this.onChange = cb; }
  async social() { return { me: this.me, friends: this.me ? this.friends.map((f) => ({ ...f })) : [] }; }
  async setUsername(name) { this.me = { id: 'demo-me', username: name, code: 'DEMO2345' }; }
  find(id) { const f = this.friends.find((x) => x.id === id || x.friendship === id); if (!f) throw new Error('Not in your list.'); return f; }

  async request(handle) {
    if (this.friends.some((x) => x.username.toLowerCase() === handle.toLowerCase())) throw new Error(`${handle} is already in your list.`);
    const n = 100 + this.friends.length;
    this.friends.push({ id: `demo-${n}`, friendship: n, state: 'sent', username: handle.slice(0, 16), status: 'offline', version: null, activity: null, seen: null, unread: 0, last: null });
    return 'pending';
  }

  async accept(id) { Object.assign(this.find(id), { state: 'friend', status: 'online' }); }
  async remove(id) { const f = this.find(id); this.friends = this.friends.filter((x) => x !== f); }
  async messages(id) { return [...(this.log.get(id) || [])]; }
  add(id, mine, body) {
    const m = { id: ++this.n, mine, body, at: new Date().toISOString() };
    this.log.set(id, [...(this.log.get(id) || []), m]);
    const f = this.find(id); f.last = m.id; if (!mine) f.unread++;
    return m;
  }

  async send(id, body) {
    const m = this.add(id, true, body);
    setTimeout(() => { try { this.add(id, false, `Demo reply to "${body.slice(0, 40)}"`); this.onChange(); } catch { /* removed */ } }, 1200).unref?.();
    return m;
  }

  async markRead(id) { this.find(id).unread = 0; }
  async setStatus() { /* no one to tell */ }
  async stop() { /* nothing open */ }
}

class Friends extends EventEmitter {
  /**
   * @param o.config        { supabaseUrl, supabaseAnonKey }
   * @param o.storage       async key/value store for the session (encrypted by the app)
   * @param o.shareServer   () => boolean: may friends see which server you're on?
   */
  constructor(o) {
    super();
    this.o = o;
    const { supabaseUrl: url, supabaseAnonKey: key } = o.config || {};
    const live = /^https?:\/\/[^\s]+$/.test(url || '') && Boolean(key);
    this.backend = o.backend || (live ? new SupabaseBackend({ url, key, storage: o.storage }) : new DemoBackend());
    this.state = { mode: this.backend instanceof DemoBackend ? 'demo' : 'live', status: 'connecting', error: null, me: null, friends: [] };
    this.context = { kind: 'launcher' };
    this.watching = new Map(); // 'ui' | 'game' -> friend id whose chat is on screen
    this.chats = new Map();
    this.timers = [];
  }

  set(patch) { this.state = { ...this.state, ...patch }; this.emit('state', this.state); }

  async start() {
    try {
      // No account is made until you join.
      if (!(await this.backend.signedIn())) return this.set({ status: 'needs-name' });
      await this.connect();
    } catch (e) { this.fail(e); this.retry(); }
  }

  retry() { clearTimeout(this.retryTimer); this.retryTimer = setTimeout(() => this.start(), 30000); this.retryTimer.unref?.(); }

  fail(e) {
    const offline = /fetch failed|network|ENOTFOUND|ECONN/i.test(e.message || '');
    this.set({ status: 'error', error: offline ? "Can't reach the friends server. Trying again soon." : e.message });
  }

  async connect() {
    if (!this.connected) {
      this.connected = true;
      try { await this.backend.subscribe(() => this.soon()); } catch (e) { this.connected = false; throw e; }
      let beat = 0;
      const t = setInterval(() => {
        // Live updates do the work; this catches friends going offline, and covers for a dropped connection.
        beat++;
        if (beat % 3 === 0) this.heartbeat();
        if (!this.backend.live || beat % 3 === 0) this.refresh();
      }, 20000);
      t.unref?.();
      this.timers.push(t);
    }
    await this.refresh(true);
    await this.heartbeat();
  }

  soon() { clearTimeout(this.soonTimer); this.soonTimer = setTimeout(() => this.refresh(), 150); }

  /** One at a time, so a new message is only announced once. */
  refresh(strict = false) {
    const run = () => this.load(strict);
    const p = (this.queue || Promise.resolve()).then(run, run);
    this.queue = p.catch(() => {});
    return p;
  }

  async load(strict) {
    try {
      const s = await this.backend.social();
      if (!s.me) return this.set({ status: 'needs-name', me: null, friends: [], error: null });
      const before = new Map(this.state.friends.map((f) => [f.id, f]));
      const known = this.state.status === 'ready' || this.wasReady;
      const order = { ingame: 0, online: 1, offline: 2 };
      const friends = s.friends.sort((a, b) => order[a.status] - order[b.status] || a.username.localeCompare(b.username));
      const open = new Set(this.watching.values());
      for (const f of friends) {
        const old = before.get(f.id);
        if (open.has(f.id) && (f.last !== old?.last || f.unread > 0)) await this.loadChat(f.id);
        if (open.has(f.id)) f.unread = 0;
        else if (known && f.unread > (old?.unread || 0)) this.emit('message', { id: f.id, username: f.username });
        if (known && f.state === 'received' && !old) this.emit('request', { username: f.username });
      }
      this.wasReady = true;
      this.set({ status: 'ready', error: null, me: s.me, friends });
    } catch (e) {
      if (strict) throw e;
      this.fail(e);
    }
  }

  async setUsername(name) {
    name = String(name || '').trim();
    if (!USERNAME.test(name)) throw new Error('Use 3 to 16 letters, numbers or underscores.');
    if (!(await this.backend.signedIn())) await this.backend.signUp();
    await this.backend.setUsername(name);
    await this.connect();
    return this.state;
  }

  /** You go by your Minecraft name. If someone already has it here, a number is added: Name_2, Name_3… */
  async useMinecraftName(name) {
    if (!name) throw new Error('Sign in with your Microsoft account first.');
    if (!USERNAME.test(name)) throw new Error("Your Minecraft username can't be used here. It needs 3 to 16 letters, numbers or underscores.");
    for (let n = 1; ; n++) {
      const end = n === 1 ? '' : `_${n}`;
      try { return await this.setUsername(name.slice(0, 16 - end.length) + end); } catch (e) { if (n >= 9 || !/is taken/.test(e.message)) throw e; }
    }
  }

  friend(id) {
    const f = this.state.friends.find((x) => x.id === id);
    if (!f) throw new Error("That person isn't in your list any more.");
    return f;
  }

  async add(handle) {
    handle = String(handle || '').trim().slice(0, 40);
    if (!handle) throw new Error('Type a username or friend code.');
    const r = await this.backend.request(handle);
    await this.refresh();
    return r;
  }

  async accept(id) { await this.backend.accept(this.friend(id).friendship); await this.refresh(); }

  /** Unfriend, decline, or cancel a request. */
  async remove(id) {
    await this.backend.remove(this.friend(id).friendship);
    this.chats.delete(id);
    for (const [who, open] of this.watching) if (open === id) this.watching.delete(who);
    await this.refresh();
  }

  async loadChat(id) {
    const messages = await this.backend.messages(id);
    this.chats.set(id, messages);
    if (messages.some((m) => !m.mine)) await this.backend.markRead(id);
    this.emit('chat', { id, messages });
    return messages;
  }

  /** Shows a chat in the launcher ('ui') or the game ('game'): it stays up to date and counts as read. */
  async open(id, who = 'ui') {
    if (this.friend(id).state !== 'friend') throw new Error('You can message each other once the request is accepted.');
    this.watching.set(who, id);
    const messages = await this.loadChat(id);
    this.set({ friends: this.state.friends.map((f) => (f.id === id ? { ...f, unread: 0 } : f)) });
    return messages;
  }

  close(who = 'ui') { this.watching.delete(who); }

  async send(id, text) {
    text = String(text || '').trim().slice(0, MAX_MESSAGE);
    if (!text) return;
    if (this.friend(id).state !== 'friend') throw new Error('You can only message friends.');
    await this.backend.send(id, text);
    await this.loadChat(id);
  }

  /** Same shape as Discord's: { kind: launcher | menu | singleplayer | server, version, server }. */
  setContext(ctx) {
    const next = { kind: ctx.kind, version: ctx.version || null, server: ctx.server || null };
    if (JSON.stringify(next) === JSON.stringify(this.context)) return;
    this.context = next;
    this.heartbeat();
  }

  status() {
    const c = this.context;
    if (c.kind === 'launcher') return { status: 'online' };
    const activity = c.kind === 'server' ? (this.o.shareServer?.() !== false && c.server ? c.server : 'Multiplayer') : c.kind === 'singleplayer' ? 'Singleplayer' : 'Main menu';
    return { status: 'ingame', version: c.version, activity };
  }

  async heartbeat() {
    if (!this.state.me) return;
    try { await this.backend.setStatus(this.status()); } catch { /* the next one will do */ }
  }

  async stop() {
    for (const t of this.timers) clearInterval(t);
    clearTimeout(this.soonTimer); clearTimeout(this.retryTimer);
    if (this.state.me) await Promise.race([this.backend.setStatus({ status: 'offline' }).catch(() => {}), new Promise((r) => setTimeout(r, 1500))]);
    await this.backend.stop().catch(() => {});
  }
}

module.exports = { Friends, SupabaseBackend, DemoBackend, MAX_MESSAGE };
