// Installs Forge for each version below into an isolated data folder, then boots each to the
// title screen with an offline test profile (no real account) and stops it.
//   COMPANION_DATA=test/tmp/forge electron test/t_forge.js 1.7.10 1.20.1 1.21.1
const fs = require('node:fs');
const path = require('node:path');
const { launch } = require('@xmcl/core');
const install = require('../src/launcher/install');
const java = require('../src/launcher/java');
const paths = require('../src/launcher/paths');

const BOOTED = /Reloading ResourceManager|Sound engine started|Starting up SoundSystem|Loaded \d+ advancements|Created: \d+x\d+x\d+ minecraft:textures\/atlas/;
const progress = (v) => (p) => { if (p.phase && p.phase !== progress.last) { progress.last = p.phase; console.log(`  [${v}] ${p.phase}`); } };

async function one(v) {
  const t0 = Date.now();
  const { requirement } = await install.ensureVanilla(v, { onProgress: progress(v) });
  const runtime = await java.ensureJava(requirement, progress(v));
  console.log(`  [${v}] Java ${runtime.major} ${runtime.arch} (${runtime.source})`);
  const r = await install.ensureForge(v, null, runtime.path, { onProgress: progress(v), arch: requirement.arch });
  console.log(`  [${v}] installed ${r.versionId} in ${Math.round((Date.now() - t0) / 1000)} s`);
  const gameDir = path.join(paths.dataDir(), 'instances', v);
  fs.mkdirSync(gameDir, { recursive: true });
  // FORGE_MOD=slug: install that Modrinth mod (Forge build for this version) and check it loads.
  if (process.env.FORGE_MOD) {
    const q = new URLSearchParams({ loaders: '["forge"]', game_versions: JSON.stringify([v]) });
    const list = await (await fetch(`https://api.modrinth.com/v2/project/${process.env.FORGE_MOD}/version?${q}`, { headers: { 'User-Agent': 'apsis-client/1.0 (test)' } })).json();
    const file = list[0]?.files?.find((f) => f.primary) || list[0]?.files?.[0];
    if (!file) throw new Error(`no Forge build of ${process.env.FORGE_MOD} for ${v}`);
    fs.mkdirSync(path.join(gameDir, 'mods'), { recursive: true });
    fs.writeFileSync(path.join(gameDir, 'mods', file.filename), Buffer.from(await (await fetch(file.url)).arrayBuffer()));
    console.log(`  [${v}] added ${file.filename}`);
  }
  // Skip the first-run tutorial/narrator prompts.
  fs.writeFileSync(path.join(gameDir, 'options.txt'), 'tutorialStep:none\nonboardAccessibility:false\nnarrator:0\n');
  const proc = await launch({
    gamePath: gameDir, resourcePath: paths.root(), javaPath: runtime.path, version: r.versionId,
    gameProfile: { name: 'ApsisTest', id: '00000000000000000000000000000001' }, accessToken: 'offline', userType: 'legacy',
    minMemory: 512, maxMemory: 3072, platform: java.platformFor(requirement.arch),
  });
  const log = [];
  return new Promise((resolve) => {
    const done = (ok, why) => { clearTimeout(timer); try { proc.kill(); } catch {} resolve({ v, ok, why, versionId: r.versionId, secs: Math.round((Date.now() - t0) / 1000) }); };
    const timer = setTimeout(() => done(false, 'timeout; last lines:\n' + log.slice(-15).join('\n')), 300000);
    const onData = (d) => {
      for (const line of String(d).split('\n')) {
        log.push(line);
        if (process.env.FORGE_MOD && new RegExp(process.env.FORGE_MOD, 'i').test(line) && /Found mod|Loading|mod file|jei/i.test(line)) log.push('MODSEEN ' + line);
        if (BOOTED.test(line)) return done(true, line.trim().slice(0, 120) + (process.env.FORGE_MOD ? ` | mod lines seen: ${log.filter((l) => l.startsWith('MODSEEN')).length}` : ''));
      }
    };
    proc.stdout.on('data', onData); proc.stderr.on('data', onData);
    proc.on('exit', (c) => done(false, `exited ${c}; last lines:\n` + log.slice(-25).join('\n')));
  });
}

(async () => {
  const results = [];
  for (const v of process.argv.slice(2)) {
    try { results.push(await one(v)); } catch (e) { results.push({ v, ok: false, why: e.stack || e.message }); }
    console.log(JSON.stringify(results[results.length - 1]).slice(0, 2000));
  }
  console.log(results.every((r) => r.ok) ? 'ALL FORGE OK' : 'SOME FAILED');
  process.exit(0);
})();
