// Runs the Apsis in-game self-test (-Dapsis.selftest) for each version in an isolated data folder,
// with an offline test player, and collects its log lines and screenshots.
//   COMPANION_DATA=test/tmp/st electron test/t_selftest.js 1.20.1 1.21.11 26.4.1 1.8.9 [--jobs 2]
const fs = require('node:fs');
const path = require('node:path');
const { launch } = require('@xmcl/core');
const install = require('../src/launcher/install');
const java = require('../src/launcher/java');
const paths = require('../src/launcher/paths');

const DIST = path.join(__dirname, '..', 'client-mods', 'dist');
const INDEX = JSON.parse(fs.readFileSync(path.join(DIST, 'index.json'), 'utf8'));
const entryFor = (v) => { const e = INDEX.find((x) => x.versions.includes(v)); if (!e) throw new Error('No jar covers ' + v); return e; };
const progress = (v) => (p) => { if (p.phase && p.phase !== progress.last) { progress.last = p.phase; console.log(`  [${v}] ${p.phase}`); } };

let queue = Promise.resolve();
function exclusive(fn) { const p = queue.then(fn, fn); queue = p.catch(() => {}); return p; }

async function prepare(v) {
  const { loader, file } = entryFor(v);
  const { requirement } = await install.ensureVanilla(v, { onProgress: progress(v) });
  const runtime = await java.ensureJava(requirement, progress(v));
  const r = loader === 'fabric'
    ? await install.ensureFabric(v, null, { onProgress: progress(v), arch: requirement.arch })
    : await install.ensureForge(v, null, runtime.path, { onProgress: progress(v), arch: requirement.arch });
  await install.ensureLibraries(r.versionId, requirement.arch, 'libraries', progress(v));
  return { loader, file, runtime, r, requirement };
}

async function one(v) {
  const t0 = Date.now();
  const { file, runtime, r, requirement } = await exclusive(() => prepare(v));
  const gameDir = path.join(paths.dataDir(), 'instances', 'st-' + v);
  fs.rmSync(gameDir, { recursive: true, force: true });
  fs.mkdirSync(path.join(gameDir, 'mods'), { recursive: true });
  fs.copyFileSync(path.join(DIST, file), path.join(gameDir, 'mods', 'apsis-client.jar'));
  fs.writeFileSync(path.join(gameDir, 'options.txt'), 'pauseOnLostFocus:false\ntutorialStep:none\nonboardAccessibility:false\nnarrator:0\nskipMultiplayerWarning:true\n');
  const side = path.join(gameDir, 'apsis');
  fs.mkdirSync(path.join(side, 'control'), { recursive: true });
  const friend = (n, username, state, status, version, activity, unread = 0) => ({ id: `demo-${n}`, username, state, status, version, activity, unread });
  const friendsJson = JSON.stringify({
    status: 'ready', mode: 'live', username: 'ApsisTest', code: 'TEST2345', chatId: 'demo-1',
    friends: [friend(1, 'DemoAlex', 'friend', 'ingame', '1.8.9', 'play.example.net', 2), friend(4, 'DemoKai', 'received', 'offline'),
      friend(2, 'DemoSam', 'friend', 'online'), friend(3, 'DemoRiley', 'friend', 'offline'), friend(5, 'DemoLou', 'sent', 'offline')],
    messages: ['Hey! Up for some bedwars later?', 'Sure, give me ten minutes. I need to finish building the storage room before the creepers find it again, then I will join you.', 'ok see you on play.example.net'].map((body, i) => ({ mine: i === 1, body })),
  });
  // The launcher writes this again whenever something changes, e.g. after the game opens a chat.
  const writeFriends = () => fs.writeFileSync(path.join(side, 'friends.json'), friendsJson);
  writeFriends();
  const friendsTimer = setInterval(writeFriends, 500);
  const proc = await launch({
    gamePath: gameDir, resourcePath: paths.root(), javaPath: runtime.path, version: r.versionId,
    gameProfile: { name: 'ApsisTest', id: '00000000000000000000000000000001' }, accessToken: 'offline', userType: 'legacy',
    minMemory: 512, maxMemory: 3072, platform: java.platformFor(requirement.arch),
    extraJVMArgs: ['-Dapsis.selftest=1', '-Dfml.ignoreInvalidMinecraftCertificates=true', '-Dfml.ignorePatchDiscrepancies=true',
      `-Dapsis.nowplaying=${path.join(side, 'nowplaying.json')}`, `-Dapsis.control=${path.join(side, 'control')}`],
  });
  const lines = [], tail = [];
  fs.mkdirSync(path.join(gameDir, 'logs'), { recursive: true });
  const out = fs.createWriteStream(path.join(gameDir, 'logs', 'selftest-output.log'));
  return new Promise((resolve) => {
    const done = (ok, why) => {
      clearInterval(friendsTimer); clearTimeout(timer); try { proc.kill(); } catch {}
      const shots = fs.existsSync(path.join(gameDir, 'screenshots')) ? fs.readdirSync(path.join(gameDir, 'screenshots')).filter((f) => f.startsWith('selftest-')).length : 0;
      resolve({ v, ok, why, secs: Math.round((Date.now() - t0) / 1000), shots, lines });
    };
    const timer = setTimeout(() => done(false, 'timeout; last lines:\n' + tail.slice(-20).join('\n')), 15 * 60000);
    const onData = (d) => {
      out.write(d);
      for (const line of String(d).split('\n')) {
        if (!line.trim()) continue;
        tail.push(line); if (tail.length > 60) tail.shift();
        const m = line.match(/\[Apsis selftest\] (.*)/);
        if (m) { lines.push(m[1]); console.log(`  [${v}] ${m[1].slice(0, 300)}`); }
        if (/Exception|Mixin apply failed|InvalidInjectionException|Caused by/.test(line) && !/selftest/.test(line)) console.log(`  [${v}] !! ${line.trim().slice(0, 300)}`);
      }
    };
    proc.stdout.on('data', onData); proc.stderr.on('data', onData);
    proc.on('exit', (c) => { out.end(); done(lines.some((l) => /^done|finished/i.test(l)) || c === 0, `exited ${c}; last lines:\n` + tail.slice(-25).join('\n')); });
  });
}

(async () => {
  const args = process.argv.slice(2);
  const j = args.indexOf('--jobs');
  const jobs = j >= 0 ? Number(args.splice(j, 2)[1]) : 1;
  const results = [];
  // Installs share library folders, so they run one at a time; the games themselves may overlap.
  const worker = async () => {
    for (let v = args.shift(); v; v = args.shift()) {
      let r;
      try { r = await one(v); } catch (e) { r = { v, ok: false, why: e.stack || e.message, lines: [], secs: 0, shots: 0 }; }
      results.push(r);
      console.log(`== ${v}: ${r.ok ? 'OK' : 'FAILED'} in ${r.secs}s, ${r.shots} screenshots${r.ok ? '' : '\n' + r.why}`);
    }
  };
  await Promise.all(Array.from({ length: jobs }, worker));
  console.log(results.every((r) => r.ok) ? 'ALL SELFTESTS OK' : 'SOME FAILED: ' + results.filter((r) => !r.ok).map((r) => r.v).join(', '));
  process.exit(0);
})();
