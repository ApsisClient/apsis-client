// Friends backend and client, end to end: node test/t_friends.js [folder with @electric-sql/pglite installed]
// Runs supabase/schema.sql in a real (in-memory) Postgres, checks its access rules as an attacker would,
// then drives src/friends.js through the real Supabase SDK against a small server in front of it.
const assert = require('node:assert');
const fs = require('node:fs');
const http = require('node:http');
const path = require('node:path');
const { createRequire } = require('node:module');
const { Friends, SupabaseBackend } = require('../src/friends');

const from = createRequire(path.join(process.argv[2] || process.cwd(), 'x.js'));
let n = 0;
const ok = (name) => console.log(`ok ${++n} ${name}`);
const wait = (ms) => new Promise((r) => setTimeout(r, ms));

(async () => {
  const { PGlite } = await import(from.resolve('@electric-sql/pglite'));
  const db = new PGlite();
  // What Supabase provides before our schema runs, including its generous default grants.
  await db.exec(`create role anon; create role authenticated; create schema auth; create table auth.users (id uuid primary key default gen_random_uuid());
    create function auth.uid() returns uuid language sql stable as 'select (nullif(current_setting(''request.jwt.claims'', true), '''')::json ->> ''sub'')::uuid';
    grant usage on schema public, auth to anon, authenticated; grant execute on function auth.uid() to anon, authenticated;
    alter default privileges in schema public grant all on tables to anon, authenticated; alter default privileges in schema public grant execute on functions to anon, authenticated;
    create publication supabase_realtime;`);
  const schema = fs.readFileSync(path.join(__dirname, '..', 'supabase', 'schema.sql'), 'utf8');
  await db.exec(schema); await db.exec(schema); ok('schema.sql installs, and can be run again');

  const as = (id, sql, params = [], role = 'authenticated') => db.transaction(async (t) => {
    await t.query(`select set_config('request.jwt.claims', $1, true)`, [id ? JSON.stringify({ sub: id }) : '']);
    await t.exec(`set local role ${role}`);
    return (await t.query(sql, params)).rows;
  });
  const user = async () => (await db.query('insert into auth.users default values returning id')).rows[0].id;
  const [ann, bob, eve] = [await user(), await user(), await user()];
  for (const [id, name] of [[ann, 'Ann'], [bob, 'Bob_7'], [eve, 'Eve']]) await as(id, 'select set_username($1)', [name]);
  await assert.rejects(as(eve, `select set_username('ann')`), /taken/); await assert.rejects(as(eve, `select set_username('a b')`), /3 to 16/);
  const code = (await as(ann, 'select friend_code from profiles')).map((r) => r.friend_code); assert.equal(code.length, 1); assert.match(code[0], /^[A-HJ-NP-Z2-9]{8}$/); ok('usernames are unique, friend codes are made');

  assert.equal((await as(ann, 'select send_friend_request($1) r', ['bob_7']))[0].r, 'pending');
  const fr = (await as(ann, 'select id from friendships'))[0].id;
  await assert.rejects(as(ann, 'select accept_friend_request($1)', [fr]), /gone/); await assert.rejects(as(eve, 'select accept_friend_request($1)', [fr]), /gone/);
  await assert.rejects(as(ann, `insert into messages (sender, recipient, body) values ($1, $2, 'x')`, [ann, bob]), /row-level security/);
  await as(bob, `select set_status('ingame', '1.8.9', 'secret.example')`);
  assert.equal((await as(ann, 'select * from presence')).length, 0); ok('a request alone gives no messages and no status; only the person asked can accept');

  await as(bob, 'select accept_friend_request($1)', [fr]);
  await as(ann, 'select send_message($1, $2)', [bob, ' hello ']);
  const chat = (await as(bob, 'select get_messages($1) m', [ann]))[0].m; assert.equal(chat[0].body, 'hello'); assert.equal(chat[0].mine, false);
  assert.equal((await as(ann, 'select activity from presence'))[0].activity, 'secret.example'); ok('friends can message and see status');

  for (const t of ['messages', 'friendships', 'presence']) assert.equal((await as(eve, `select * from ${t}`)).length, 0, t);
  assert.deepEqual((await as(eve, 'select username from profiles')).map((r) => r.username), ['Eve']); assert.deepEqual((await as(eve, 'select get_messages($1) m', [ann]))[0].m, []);
  assert.equal((await as(eve, 'delete from friendships returning id')).length, 0); ok('a stranger sees nobody, reads nothing, deletes nothing');
  const denied = /permission denied|row-level security/;
  await assert.rejects(as(eve, `insert into messages (sender, recipient, body) values ($1, $2, 'forged')`, [ann, bob]), denied);
  await assert.rejects(as(eve, 'select send_message($1, $2)', [bob, 'spam']), denied);
  await assert.rejects(as(eve, `insert into friendships (requester, addressee, status) values ($1, $2, 'accepted')`, [bob, eve]), denied);
  await assert.rejects(as(ann, `update friendships set status = 'accepted'`), denied);
  await assert.rejects(as(ann, `update messages set body = 'edited'`), denied); await assert.rejects(as(ann, 'delete from messages'), denied);
  await assert.rejects(as(eve, `update profiles set friend_code = 'AAAAAAAA'`), denied);
  assert.equal((await as(eve, `update profiles set username = 'Hacked' where username <> 'Eve' returning id`)).length, 0);
  await assert.rejects(as(eve, `insert into presence (user_id, status) values ($1, 'online')`, [ann]), denied);
  await assert.rejects(as(eve, `insert into presence (user_id, updated_at) values ($1, now() + interval '1 day')`, [eve]), denied); ok('forging, self-accepting, editing and impersonating are refused');
  for (const q of ['select * from profiles', 'select * from messages', 'select get_social()', `select send_friend_request('Ann')`]) await assert.rejects(as(null, q, [], 'anon'), denied, q); ok('the anon key without an account can do nothing');
  await assert.rejects((async () => { for (let i = 0; i < 20; i++) await as(ann, 'select send_message($1, $2)', [bob, `m${i}`]); })(), /too fast/); ok('message flooding is limited');
  await db.exec(`update messages set created_at = now() - interval '1 minute'`);
  await as(bob, 'select remove_friend($1)', [fr]);
  await assert.rejects(as(ann, 'select send_message($1, $2)', [bob, 'still there?']), denied); assert.equal((await as(ann, 'select * from messages')).length, 0); assert.equal((await as(ann, 'select * from presence')).length, 0); ok('unfriending closes everything');

  // ---- the app's client, through the real SDK
  const b64 = (o) => Buffer.from(JSON.stringify(o)).toString('base64url');
  const server = http.createServer((req, res) => {
    let body = '';
    req.on('data', (c) => { body += c; }).on('end', async () => {
      const send = (c, o) => { res.writeHead(c, { 'content-type': 'application/json' }); res.end(o === undefined ? '' : JSON.stringify(o)); };
      try {
        assert.equal(req.headers.apikey, 'public-anon-key');
        if (req.url.startsWith('/auth/v1/signup')) {
          const id = await user(), exp = Math.floor(Date.now() / 1000) + 3600;
          return send(200, { access_token: `${b64({ alg: 'HS256', typ: 'JWT' })}.${b64({ sub: id, exp, role: 'authenticated' })}.c2ln`, token_type: 'bearer', expires_in: 3600, expires_at: exp, refresh_token: 'r', user: { id, is_anonymous: true, aud: 'authenticated' } });
        }
        const m = req.url.match(/^\/rest\/v1\/rpc\/(\w+)/); if (!m) return send(404, {});
        const args = body ? JSON.parse(body) : {}, keys = Object.keys(args);
        const sub = JSON.parse(Buffer.from(req.headers.authorization.split(' ')[1].split('.')[1], 'base64url')).sub;
        const rows = await as(sub, `select ${m[1]}(${keys.map((k, i) => `${k} => $${i + 1}`).join(', ')}) r`, keys.map((k) => args[k]));
        send(200, rows[0].r);
      } catch (e) { send(400, { message: e.message, code: e.code }); }
    });
  });
  await new Promise((r) => server.listen(0, '127.0.0.1', r));
  const url = `http://127.0.0.1:${server.address().port}`;
  const client = (store = new Map(), o = {}) => {
    const f = new Friends({ backend: new SupabaseBackend({ url, key: 'public-anon-key', storage: { getItem: async (k) => store.get(k) ?? null, setItem: async (k, v) => { store.set(k, v); }, removeItem: async (k) => { store.delete(k); } } }), ...o });
    f.events = []; f.on('message', (m) => f.events.push(`message ${m.username}`)); f.on('request', (m) => f.events.push(`request ${m.username}`)); return f;
  };
  const box = new Map(); const a = client(box), b = client();
  await a.start(); await b.start(); assert.equal(a.state.status, 'needs-name'); assert.equal(box.size, 0); ok('no account is made until a username is picked');
  await a.setUsername('Nova'); await b.setUsername('Comet'); assert.equal(a.state.status, 'ready'); await assert.rejects(b.setUsername('nova'), /taken/); await b.useMinecraftName('Nova'); assert.equal(b.state.me.username, 'Nova_2'); await b.useMinecraftName('Comet'); assert.equal(b.state.me.username, 'Comet'); await assert.rejects(b.useMinecraftName(''), /Sign in/); await assert.rejects(a.add('nobody'), /No one/);
  await a.add(b.state.me.code.toLowerCase().replace(/^(.{4})/, '$1-')); await b.refresh(); assert.deepEqual(b.events, ['request Nova']);
  const an = () => b.state.friends[0], bn = () => a.state.friends[0]; await assert.rejects(a.send(bn().id, 'early'), /only message friends/);
  await b.accept(an().id); await a.refresh(); assert.equal(bn().state, 'friend'); ok('add by friend code, get notified, accept');
  b.setContext({ kind: 'server', version: '1.21.4', server: 'mc.example.net' }); await wait(150); await a.refresh(); assert.deepEqual([bn().status, bn().version, bn().activity], ['ingame', '1.21.4', 'mc.example.net']);
  b.o.shareServer = () => false; await b.heartbeat(); await a.refresh(); assert.equal(bn().activity, 'Multiplayer'); ok('friends see version and server; hiding the server works');
  await a.send(bn().id, 'gg'); await Promise.all([b.refresh(), b.refresh()]); assert.equal(an().unread, 1); assert.equal(b.events.filter((e) => e === 'message Nova').length, 1);
  const msgs = await b.open(an().id); assert.equal(msgs[0].body, 'gg'); await b.refresh(); assert.equal(an().unread, 0); b.close(); await a.send(bn().id, 'again'); await b.refresh(); assert.equal(an().unread, 1); ok('direct messages, unread counts, one notification each');
  const again = client(box); await again.start(); assert.equal(again.state.me.username, 'Nova'); await again.stop(); ok('restarting keeps the account');
  await b.stop(); await a.refresh(); assert.equal(bn().status, 'offline'); ok('quitting shows as offline'); await a.stop();

  const demo = new Friends({ config: { supabaseUrl: '', supabaseAnonKey: '' } }); await demo.start(); await demo.setUsername('Tester');
  assert.equal(demo.state.mode, 'demo'); const kai = demo.state.friends.find((f) => f.state === 'received'); await demo.accept(kai.id); await demo.open('demo-1'); await demo.send('demo-1', 'hey'); await wait(1600);
  assert.equal(demo.chats.get('demo-1').at(-1).mine, false); await demo.stop(); ok('offline demo works without any keys');
  server.close(); console.log(`${n} checks passed`); process.exit(0);
})().catch((e) => { console.error('FAILED', e); process.exit(1); });
