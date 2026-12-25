// Launch pipeline: account -> vanilla files -> Java -> loader -> spawn the game.
const fs = require('node:fs');
const path = require('node:path');
const { EventEmitter } = require('node:events');
const { launch } = require('@xmcl/core');
const paths = require('./paths');
const profiles = require('./profiles');
const install = require('./install');
const java = require('./java');
const clientmods = require('./clientmods');
const perf = require('./perf');
const auth = require('./auth');

const events = new EventEmitter();
const running = new Map(); // profileId -> { proc, startedAt, log: string[] }
const busy = new Set();

function emitProgress(profileId, p) {
  events.emit('progress', { profileId, ...p });
}

const LOADER_NAME = { fabric: 'Fabric', forge: 'Forge' };

/** Something the user should read (shown as a toast), not just a progress line. */
function notice(profileId, text, isError = true) {
  events.emit('notice', { profileId, text, isError });
}

// Install everything a profile needs; returns what launch() needs.
async function prepare(profileId, { repair = false } = {}) {
  let profile = profiles.get(profileId);
  const onProgress = (p) => emitProgress(profileId, p);

  // Built-in mods on a vanilla profile: give it the loader they need. Anything we can't cover is said out loud.
  const plan = clientmods.plan(profile);
  const attached = plan.state === 'attach';
  if (attached) profile = profiles.update(profileId, { loader: plan.loader });
  else if (plan.state === 'none') notice(profileId, plan.reason);

  const { requirement } = await install.ensureVanilla(profile.mcVersion, { onProgress, repair });
  onProgress({ phase: `Checking Java ${requirement.major}` });
  const runtime = await java.ensureJava(requirement, onProgress);

  let versionId = profile.mcVersion;
  if (profile.loader !== 'vanilla') {
    if (!repair && install.isInstalledId(profile.versionId)) {
      versionId = profile.versionId;
    } else {
      try {
        const r = profile.loader === 'fabric'
          ? await install.ensureFabric(profile.mcVersion, profile.loaderVersion, { onProgress, repair, arch: requirement.arch })
          : await install.ensureForge(profile.mcVersion, profile.loaderVersion, runtime.path, { onProgress, repair, arch: requirement.arch });
        versionId = r.versionId;
        profiles.patchInternal(profileId, { versionId: r.versionId, loaderVersion: r.loaderVersion });
      } catch (e) {
        if (!attached) throw e;
        // We added this loader ourselves: don't let it stop a vanilla profile from starting.
        profiles.update(profileId, { loader: 'vanilla' });
        notice(profileId, `Couldn't add ${LOADER_NAME[plan.loader]} (${e.message}). Starting vanilla without the Apsis mods.`);
      }
    }
  }
  if (attached && versionId !== profile.mcVersion) notice(profileId, `Added ${LOADER_NAME[plan.loader]} to this profile so the Apsis menus and mods load.`, false);
  // Cheap self-heal before every launch: verify the final version's libraries
  // (checksums only; missing or corrupt jars are re-downloaded).
  await install.ensureLibraries(versionId, requirement.arch, 'Verifying libraries', onProgress);
  return { profile: profiles.get(profileId), versionId, runtime, requirement };
}

const BOOTED = /Reloading ResourceManager|Sound engine started|Starting up SoundSystem|Loaded \d+ advancements/;

async function start(profileId, { repair = false, retried = false } = {}) {
  if (running.has(profileId)) throw new Error('This profile is already running.');
  if (busy.has(profileId)) throw new Error('This profile is already being prepared.');
  busy.add(profileId);
  try {
    emitProgress(profileId, { phase: 'Checking your Microsoft account' });
    const creds = await auth.launchCredentials();
    const { profile, versionId, runtime, requirement } = await prepare(profileId, { repair });

    // Apsis built-in client mods: install/update (or remove) the jar for this profile.
    try {
      clientmods.sync(profile);
    } catch (e) {
      notice(profileId, `Couldn't install the Apsis mods for this launch: ${e.message}`);
    }
    const gameDir = paths.instance(profileId);
    const tuning = perf.launchTuning(profile, requirement.major, gameDir);
    emitProgress(profileId, { phase: tuning.summary ? `Starting Minecraft · ${tuning.summary}` : 'Starting Minecraft' });
    fs.mkdirSync(path.join(gameDir, 'logs'), { recursive: true });
    const proc = await launch({
      gamePath: gameDir,
      resourcePath: paths.root(),
      javaPath: runtime.path,
      version: versionId,
      gameProfile: { name: creds.name, id: creds.uuid },
      accessToken: creds.accessToken,
      userType: 'msa',
      minMemory: tuning.minMemory,
      maxMemory: tuning.maxMemory,
      platform: java.platformFor(requirement.arch),
      launcherName: 'apsis-client',
      launcherBrand: 'apsis-client',
      extraJVMArgs: [
        ...tuning.jvmArgs,
        '-Dfml.ignoreInvalidMinecraftCertificates=true',
        '-Dfml.ignorePatchDiscrepancies=true',
        // The in-game Spotify widgets read this file instead of calling Spotify themselves.
        `-Dapsis.nowplaying=${clientmods.nowPlayingFile()}`,
        // The in-game pause menu asks the launcher to skip/pause Spotify through this folder.
        `-Dapsis.control=${clientmods.controlDir()}`,
        // Developer self-test of the in-game mod (screenshots, then quit). Off unless the env var is set.
        ...(process.env.APSIS_SELFTEST ? ['-Dapsis.selftest=1'] : []),
      ],
      extraExecOption: { detached: false },
    });

    const logFile = fs.createWriteStream(path.join(gameDir, 'logs', 'launcher-output.log'));
    const entry = { proc, startedAt: Date.now(), log: [] };
    running.set(profileId, entry);
    profiles.patchInternal(profileId, { lastPlayedAt: Date.now(), launchCount: (profile.launchCount || 0) + 1 });
    events.emit('started', { profileId, pid: proc.pid });

    const onData = (chunk) => {
      logFile.write(chunk);
      for (const line of chunk.toString().split('\n')) {
        if (!line.trim()) continue;
        entry.log.push(line);
        if (entry.log.length > 400) entry.log.shift();
        // Resources load only after the window/GL context exists: past the fragile part.
        if (!entry.booted && BOOTED.test(line)) entry.booted = true;
      }
      events.emit('log', { profileId, text: chunk.toString() });
    };
    proc.stdout?.on('data', onData);
    proc.stderr?.on('data', onData);
    proc.on('exit', (code, signal) => {
      logFile.end();
      running.delete(profileId);
      const seconds = Math.round((Date.now() - entry.startedAt) / 1000);
      const p = profiles.get(profileId);
      profiles.patchInternal(profileId, { playSeconds: (p.playSeconds || 0) + seconds });
      // A stop from the launcher (SIGTERM -> 143) is not a crash. A native crash ends
      // with a signal and a null exit code, so `code !== 0` covers both cases.
      const failedStartup = !entry.stopping && code !== 0 && !entry.booted;
      // LWJGL 2 (≤1.12) on current macOS occasionally segfaults while creating the
      // window. It's intermittent, so retry such a startup crash once automatically.
      if (failedStartup && !retried) {
        events.emit('progress', { profileId, phase: 'Minecraft crashed while starting; retrying once…' });
        start(profileId, { retried: true }).catch((e) => {
          events.emit('exited', { profileId, code, signal, seconds, crashed: true, tail: [String(e.message || e)] });
        });
        return;
      }
      const crashed = !entry.stopping && code !== 0;
      events.emit('exited', { profileId, code, signal, seconds, crashed, tail: crashed ? entry.log.slice(-25) : [] });
    });
    return { pid: proc.pid };
  } finally {
    busy.delete(profileId);
  }
}

function stop(profileId) {
  const r = running.get(profileId);
  if (r) {
    r.stopping = true;
    r.proc.kill('SIGTERM');
  }
}

function status() {
  return {
    running: [...running.keys()],
    preparing: [...busy],
  };
}

function log(profileId) {
  return running.get(profileId)?.log || [];
}

function runningCount() {
  return running.size;
}

function isRunning(profileId) { return running.has(profileId) || busy.has(profileId); }

module.exports = { events, start, stop, status, log, prepare, runningCount, isRunning };
