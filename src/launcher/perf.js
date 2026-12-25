// FPS Boost Mode: garbage-collector flags and memory sizing tuned for low stutter on Apple Silicon.
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');

let globalDefault = true; // Settings → "FPS Boost Mode for new and inheriting profiles"

function setGlobalDefault(on) { globalDefault = on !== false; }
function enabledFor(profile) { return typeof profile.fpsBoost === 'boolean' ? profile.fpsBoost : globalDefault; }

/**
 * Low-pause collector per Java version.
 *  - Java 21+: generational ZGC (sub-millisecond pauses; generational is the only mode from 24 on,
 *    and the old -XX:+ZGenerational switch is obsolete there, so only pass it on 21–23).
 *  - Java 17 and 8: G1 tuned for a game client (short pause target, young-gen sized for the
 *    allocation bursts of chunk loading, no explicit GCs from mods).
 */
function gcFlags(javaMajor) {
  if (javaMajor >= 21) {
    return ['-XX:+UseZGC', ...(javaMajor < 24 ? ['-XX:+ZGenerational'] : []), '-XX:+DisableExplicitGC', '-XX:+PerfDisableSharedMem'];
  }
  const g1 = ['-XX:+UseG1GC', '-XX:+ParallelRefProcEnabled', '-XX:MaxGCPauseMillis=40', '-XX:+UnlockExperimentalVMOptions',
    '-XX:+DisableExplicitGC', '-XX:G1NewSizePercent=30', '-XX:G1MaxNewSizePercent=40', '-XX:G1HeapRegionSize=8M',
    '-XX:G1ReservePercent=20', '-XX:InitiatingHeapOccupancyPercent=15'];
  return javaMajor >= 17 ? [...g1, '-XX:+PerfDisableSharedMem'] : g1;
}

function jarCount(gameDir) {
  try { return fs.readdirSync(path.join(gameDir, 'mods')).filter((f) => f.endsWith('.jar')).length; } catch { return 0; }
}

/**
 * Memory with FPS Boost on. Too small a heap collects constantly; too large a heap on an 8 GB Mac
 * pushes macOS into swap, which stutters far worse. Never more than half the machine's RAM.
 *  - 1.8.9-era (Java 8, x64 under Rosetta): 2–3 GB is plenty.
 *  - Modded/PvP: at least 4 GB; 6 GB for big packs (40+ mods) when the Mac has 16 GB or more.
 *  - Vanilla: at least 3 GB.
 */
function memoryFor(profile, javaMajor, gameDir) {
  const totalMb = Math.floor(os.totalmem() / 1048576);
  const cap = Math.max(2048, Math.floor(totalMb / 2));
  const base = profile.memoryMb || 4096;
  let mb;
  if (javaMajor <= 8) mb = Math.min(Math.max(base, 2048), 3072);
  else if (profile.loader !== 'vanilla') mb = Math.max(base, jarCount(gameDir) >= 40 && totalMb >= 16384 ? 6144 : 4096);
  else mb = Math.max(base, 3072);
  return Math.min(mb, cap);
}

/** { minMemory, maxMemory, jvmArgs, summary } for a launch. */
function launchTuning(profile, javaMajor, gameDir) {
  if (!enabledFor(profile)) return { minMemory: 512, maxMemory: profile.memoryMb, jvmArgs: [], summary: null };
  const maxMemory = memoryFor(profile, javaMajor, gameDir);
  const zgc = javaMajor >= 21;
  return {
    // ZGC sizes its heap well on its own; G1 pauses less with a pre-sized heap.
    minMemory: zgc ? 1024 : Math.min(maxMemory, 2048),
    maxMemory,
    jvmArgs: gcFlags(javaMajor),
    summary: `FPS Boost: ${zgc ? 'generational ZGC' : 'tuned G1'}, ${(maxMemory / 1024).toFixed(maxMemory % 1024 ? 1 : 0)} GB`,
  };
}

module.exports = { setGlobalDefault, enabledFor, gcFlags, memoryFor, launchTuning };
