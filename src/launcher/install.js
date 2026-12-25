// Installs vanilla Minecraft versions plus Fabric / Forge on top, using @xmcl.
const fs = require('node:fs');
const path = require('node:path');
const { MinecraftFolder, Version } = require('@xmcl/core');
const I = require('@xmcl/installer');
const paths = require('./paths');
const versions = require('./versions');
const java = require('./java');
const { withRuntime, runFiles } = require('./progress');

const folder = () => MinecraftFolder.from(paths.root());
const markerPath = (id) => path.join(paths.root(), 'versions', id, '.companion-installed');
const readJson = (id) => JSON.parse(fs.readFileSync(path.join(paths.root(), 'versions', id, `${id}.json`), 'utf8'));

// Download version JSON, client jar, libraries (incl. natives) and assets.
// A marker skips the expensive re-checksum on later launches; "repair" ignores it.
async function ensureVanilla(id, { onProgress, repair = false } = {}) {
  const mc = folder();
  if (!repair && fs.existsSync(markerPath(id))) {
    const raw = readJson(id);
    return { raw, requirement: java.requirementFor(raw) };
  }
  const meta = await versions.find(id);
  await runFiles([I.resolveMinecraftVersionJsonInstallFile(meta, mc)], `Minecraft ${id}: version info`, onProgress);

  const raw = readJson(id);
  const requirement = java.requirementFor(raw);
  const resolved = await Version.parse(mc, id, java.platformFor(requirement.arch));

  const jar = I.resolveMinecraftJarInstallFile(resolved);
  const libs = I.resolveLibraryInstallFiles(resolved.libraries, mc);
  const assetIndex = I.resolveAssetMetadataInstallFiles(resolved, mc);
  await runFiles([jar, ...libs, ...assetIndex].filter(Boolean), `Minecraft ${id}: game files`, onProgress);

  const assets = await I.resolveAssetObjectInstallFiles(resolved, mc);
  await runFiles(assets, `Minecraft ${id}: assets`, onProgress);

  fs.writeFileSync(markerPath(id), new Date().toISOString());
  return { raw, requirement };
}

async function fabricLoaderFor(mcVersion) {
  const list = await I.getLoaderArtifactListFor(mcVersion).catch(() => []);
  const pick = list.find((a) => a.loader.stable) || list[0];
  return pick ? pick.loader.version : null;
}

async function forgeBuildFor(mcVersion) {
  const list = await I.getForgeVersionList({ minecraft: mcVersion }).catch(() => null);
  const builds = list?.versions || [];
  return builds.find((b) => b.type === 'recommended') || builds.find((b) => b.type === 'latest') || builds[0] || null;
}

/** Loader builds for a version, newest first: [{ version, type }] (type: recommended/latest/stable/beta). */
async function loaderBuilds(mcVersion, loader) {
  if (loader === 'forge') {
    const list = await I.getForgeVersionList({ minecraft: mcVersion }).catch(() => null);
    return (list?.versions || []).slice(0, 40).map((b) => ({ version: b.version, type: b.type === 'common' ? '' : b.type }));
  }
  if (loader === 'fabric') {
    const list = await I.getLoaderArtifactListFor(mcVersion).catch(() => []);
    return list.slice(0, 25).map((a) => ({ version: a.loader.version, type: a.loader.stable ? 'stable' : 'beta' }));
  }
  return [];
}

// Which loaders exist for a Minecraft version (shown in the profile editor).
async function loaderSupport(mcVersion) {
  const [fabric, forge] = await Promise.all([fabricLoaderFor(mcVersion), forgeBuildFor(mcVersion)]);
  return { fabric, forge: forge?.version || null };
}

// Download every library a (loader) version needs. Files that already verify are skipped.
async function ensureLibraries(versionId, arch, label, onProgress) {
  const mc = folder();
  const resolved = await Version.parse(mc, versionId, java.platformFor(arch));
  await runFiles(I.resolveLibraryInstallFiles(resolved.libraries, mc), label, onProgress);
}

async function ensureFabric(mcVersion, loaderVersion, { onProgress, repair = false, arch = 'arm64' } = {}) {
  const loader = loaderVersion || (await fabricLoaderFor(mcVersion));
  if (!loader) throw new Error(`Fabric doesn't support Minecraft ${mcVersion}.`);
  const versionId = await withRuntime(onProgress, `Fabric ${loader}`, (runtime) =>
    I.executeInstallWorkflow(
      I.createFabricInstallWorkflow({ minecraftVersion: mcVersion, version: loader, minecraft: paths.root() }),
      runtime,
    ),
  );
  // The Fabric workflow writes the version JSON; the loader/intermediary/mixin jars
  // still need downloading.
  await ensureLibraries(versionId, arch, `Fabric ${loader}: libraries`, onProgress);
  fs.writeFileSync(markerPath(versionId), new Date().toISOString());
  return { versionId, loaderVersion: loader };
}

async function ensureForge(mcVersion, forgeVersion, javaPath, { onProgress, repair = false, arch = 'x64' } = {}) {
  const build = forgeVersion
    ? (await I.getForgeVersionList({ minecraft: mcVersion })).versions.find((b) => b.version === forgeVersion)
    : await forgeBuildFor(mcVersion);
  if (!build) throw new Error(`Forge doesn't have a build for Minecraft ${mcVersion}.`);

  const artifactVersion = I.resolveForgeArtifactVersion(mcVersion, build.version);
  const mc = folder();
  const { file } = I.resolveForgeInstallerFile(artifactVersion, build.installer, mc, {}, false);
  const result = await withRuntime(onProgress, `Forge ${build.version}`, (runtime) =>
    I.executeInstallWorkflow(
      I.createModernForgeInstallWorkflow({
        id: `forge-${artifactVersion}`,
        minecraft: mc,
        minecraftVersion: mcVersion,
        installer: file,
        artifactVersion,
        java: javaPath,
        installOptions: {},
      }),
      runtime,
    ),
  );
  await ensureLibraries(result.version, arch, `Forge ${build.version}: libraries`, onProgress);
  fs.writeFileSync(markerPath(result.version), new Date().toISOString());
  return { versionId: result.version, loaderVersion: build.version };
}

// Loader versions get installed once; the profile remembers the resulting version id.
function isInstalledId(id) {
  return Boolean(id) && fs.existsSync(markerPath(id));
}

module.exports = { ensureVanilla, ensureFabric, ensureForge, loaderSupport, loaderBuilds, isInstalledId, ensureLibraries, folder };
