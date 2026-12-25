// Modrinth mods: one-click presets, search, install with required dependencies.
const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');
const paths = require('./paths');
const profiles = require('./profiles');
const { modInfo } = require('./lunarimport');

const API = 'https://api.modrinth.com/v2';
const HEADERS = { 'User-Agent': 'apsis-client/1.0 (personal Minecraft launcher)' };

const PRESETS = {
  fabric: {
    title: 'Performance & QoL',
    description: 'Sodium, Lithium, Zoomify and Mod Menu (with Fabric API).',
    projects: ['fabric-api', 'sodium', 'lithium', 'zoomify', 'modmenu'],
  },
  'fabric-fps': {
    title: 'Max FPS stack',
    description: 'Sodium, Lithium, FerriteCore, EntityCulling and ImmediatelyFast.',
    projects: ['sodium', 'lithium', 'ferrite-core', 'entityculling', 'immediatelyfast'],
  },
  forge: {
    title: 'PvP essentials',
    description: 'EntityCulling, 3D Skin Layers, Wavey Capes and ReplayMod.',
    projects: ['entityculling', '3dskinlayers', 'wavey-capes', 'replaymod'],
  },
};

async function get(url) {
  const res = await fetch(`${API}${url}`, { headers: HEADERS });
  if (res.status === 404) return null;
  if (!res.ok) throw new Error(`Modrinth HTTP ${res.status}`);
  return res.json();
}

async function bestVersion(project, mcVersion, loader) {
  const q = new URLSearchParams({ loaders: JSON.stringify([loader]), game_versions: JSON.stringify([mcVersion]) });
  const list = (await get(`/project/${encodeURIComponent(project)}/version?${q}`)) || [];
  return list.find((v) => v.version_type === 'release') || list[0] || null;
}

const modsDir = (profile) => path.join(paths.instance(profile.id), 'mods');

async function download(file, dest) {
  const res = await fetch(file.url, { headers: HEADERS });
  if (!res.ok) throw new Error(`Download failed (${res.status}) for ${file.filename}`);
  const buf = Buffer.from(await res.arrayBuffer());
  const sha1 = crypto.createHash('sha1').update(buf).digest('hex');
  if (file.hashes?.sha1 && sha1 !== file.hashes.sha1) throw new Error(`Checksum mismatch for ${file.filename}`);
  fs.mkdirSync(path.dirname(dest), { recursive: true });
  fs.writeFileSync(dest, buf);
}

// Installs a project and its required dependencies. Returns { installed, skipped }.
async function installProject(profileId, project, seen = new Set(), dependencyOf = null) {
  const profile = profiles.get(profileId);
  if (profile.loader === 'vanilla') throw new Error('Switch this profile to Fabric or Forge to add mods.');
  const result = { installed: [], skipped: [] };
  const version = await bestVersion(project, profile.mcVersion, profile.loader);
  if (!version) {
    result.skipped.push(project);
    return result;
  }
  if (seen.has(version.project_id)) return result;
  seen.add(version.project_id);

  if (profile.mods.some((m) => m.projectId === version.project_id)) return result; // already there

  for (const dep of version.dependencies || []) {
    if (dep.dependency_type !== 'required' || !dep.project_id) continue;
    const sub = await installProject(profileId, dep.project_id, seen, version.project_id);
    result.installed.push(...sub.installed);
    result.skipped.push(...sub.skipped);
    if (sub.present) (result.present ||= []).push(...sub.present);
  }

  const file = version.files.find((f) => f.primary) || version.files[0];
  const dest = path.join(modsDir(profile), file.filename);
  const before = new Set(listJars(profile));
  await download(file, dest);
  // A jar added another way (e.g. imported from Lunar) may already provide this mod: two copies
  // of one mod id stop Fabric from starting, so keep the existing one.
  const info = profile.loader === 'fabric' ? modInfo(dest) : null;
  if (info) {
    const dup = [...before].find((f) => f !== file.filename && modInfo(path.join(modsDir(profile), f))?.id === info.id);
    if (dup) {
      fs.rmSync(dest, { force: true });
      result.present = [...(result.present || []), info.name || info.id];
      return result;
    }
  }
  const meta = await get(`/project/${version.project_id}`);
  const entry = {
    projectId: version.project_id,
    slug: meta?.slug || project,
    title: meta?.title || project,
    icon: meta?.icon_url || null,
    versionId: version.id,
    versionNumber: version.version_number,
    filename: file.filename,
    dependencyOf,
  };
  const fresh = profiles.get(profileId);
  profiles.patchInternal(profileId, { mods: [...fresh.mods.filter((m) => m.projectId !== entry.projectId), entry] });
  result.installed.push(entry.title);
  return result;
}

function listJars(profile) {
  try { return fs.readdirSync(modsDir(profile)).filter((f) => f.endsWith('.jar')); } catch { return []; }
}

/** Jars in the mods folder that weren't installed from Modrinth here (imported, copied by hand). */
function folderMods(profileId) {
  const profile = profiles.get(profileId);
  const tracked = new Set(profile.mods.map((m) => path.basename(m.filename)));
  let files = [];
  try { files = fs.readdirSync(modsDir(profile)); } catch { return []; }
  return files
    .filter((f) => (f.endsWith('.jar') || f.endsWith('.jar.disabled')) && !tracked.has(f) && f !== 'apsis-client.jar')
    .map((f) => {
      const info = f.endsWith('.jar') && profile.loader === 'fabric' ? modInfo(path.join(modsDir(profile), f)) : null;
      return { file: f, name: info?.name || f.replace(/\.jar(\.disabled)?$/, ''), version: info?.version || '', disabled: f.endsWith('.disabled') };
    })
    .sort((a, b) => a.name.localeCompare(b.name));
}

async function installFpsStack(profileId) {
  const profile = profiles.get(profileId);
  if (profile.loader !== 'fabric') throw new Error('The Max FPS stack is for Fabric profiles.');
  return installPreset(profileId, 'fabric-fps');
}

async function installPreset(profileId, key) {
  const profile = profiles.get(profileId);
  const preset = PRESETS[key || profile.loader];
  if (!preset) throw new Error('No preset for this loader.');
  const seen = new Set();
  const total = { installed: [], skipped: [] };
  for (const project of preset.projects) {
    const r = await installProject(profileId, project, seen);
    total.installed.push(...r.installed);
    total.skipped.push(...r.skipped);
    if (r.present) (total.present ||= []).push(...r.present);
  }
  return total;
}

async function search(profileId, query) {
  const profile = profiles.get(profileId);
  if (profile.loader === 'vanilla') return [];
  const facets = [[`categories:${profile.loader}`], [`versions:${profile.mcVersion}`], ['project_type:mod']];
  const q = new URLSearchParams({ query: query || '', facets: JSON.stringify(facets), limit: '20', index: query ? 'relevance' : 'downloads' });
  const data = await get(`/search?${q}`);
  const installed = new Set(profile.mods.map((m) => m.projectId));
  return (data?.hits || []).map((h) => ({
    projectId: h.project_id, slug: h.slug, title: h.title, description: h.description,
    icon: h.icon_url, downloads: h.downloads, installed: installed.has(h.project_id),
  }));
}

function remove(profileId, projectId) {
  const profile = profiles.get(profileId);
  const mod = profile.mods.find((m) => m.projectId === projectId);
  if (!mod) return;
  const target = path.join(modsDir(profile), path.basename(mod.filename));
  fs.rmSync(target, { force: true });
  profiles.patchInternal(profileId, { mods: profile.mods.filter((m) => m.projectId !== projectId) });
}

function presetFor(loader) {
  return PRESETS[loader] || null;
}

/**
 * Every mod jar in the profile's mods folder (Modrinth installs, Lunar imports, hand-added),
 * enabled or not. The Apsis jar is managed by the launcher and left out.
 */
function installedAll(profileId) {
  const profile = profiles.get(profileId);
  if (!profile) return [];
  const { readJar } = require('./lunarmods');
  const tracked = new Map(profile.mods.map((m) => [path.basename(m.filename), m]));
  let files = [];
  try { files = fs.readdirSync(modsDir(profile)); } catch { return []; }
  return files
    .filter((f) => (f.endsWith('.jar') || f.endsWith('.jar.disabled')) && f !== 'apsis-client.jar')
    .map((f) => {
      const enabledName = f.replace(/\.disabled$/, '');
      const t = tracked.get(enabledName);
      const info = readJar(path.join(modsDir(profile), f));
      return {
        file: f, enabled: !f.endsWith('.disabled'), name: t?.title || info?.name || enabledName.replace(/\.jar$/, ''),
        version: t?.versionNumber || info?.version || '', icon: t?.icon || null, projectId: t?.projectId || null,
        loader: info?.loader || null, dependencyOf: t?.dependencyOf || null, source: t ? 'Modrinth' : 'Folder',
      };
    })
    .sort((a, b) => a.name.localeCompare(b.name));
}

const safeJar = (f) => {
  const name = path.basename(String(f || ''));
  if (!/\.jar(\.disabled)?$/.test(name) || name === 'apsis-client.jar') throw new Error('Not a mod jar.');
  return name;
};

/** Turns a jar on or off by renaming it to .jar / .jar.disabled (how every loader skips a mod). */
function setJarEnabled(profileId, file, on) {
  const profile = profiles.get(profileId);
  const name = safeJar(file);
  const base = name.replace(/\.disabled$/, '');
  const from = path.join(modsDir(profile), name);
  const to = path.join(modsDir(profile), on ? base : `${base}.disabled`);
  if (from !== to) fs.renameSync(from, to);
  return installedAll(profileId);
}

/** Path of a jar in the profile's mods folder (for moving it to the Trash). Forgets a Modrinth entry. */
function jarPathForRemoval(profileId, file) {
  const profile = profiles.get(profileId);
  const name = safeJar(file);
  const base = name.replace(/\.disabled$/, '');
  const tracked = profile.mods.find((m) => path.basename(m.filename) === base);
  if (tracked) profiles.patchInternal(profileId, { mods: profile.mods.filter((m) => m !== tracked) });
  return path.join(modsDir(profile), name);
}

module.exports = {
  installProject, installPreset, installFpsStack, folderMods, search, remove, presetFor, modsDir,
  installedAll, setJarEnabled, jarPathForRemoval,
};
