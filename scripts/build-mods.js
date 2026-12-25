// Builds the Apsis in-game mods into client-mods/dist with Gradle, plus index.json, which tells the
// launcher which jar belongs to which Minecraft version.
//   Fabric 1.20 – 1.21.11  (client-mods/fabric, one source tree with //#if blocks, JDK 25 for Loom)
//   Fabric 26.x            (client-mods/fabric-26)
//   Forge 1.8.9            (client-mods/forge, Essential Loom, JDK 21)
//   Forge 1.7.10           (client-mods/forge-1.7.10: the same sources, RetroFuturaGradle, JDK 25 + a Java 8 it fetches)
// Every version is compiled against its own Minecraft. Versions whose compiled mod is byte-for-byte
// the same share one jar, with all of them listed in its fabric.mod.json.
// Usage: npm run build:mods [-- fabric|fabric-26|forge|pack [version ...]]
const crypto = require('node:crypto');
const { execFileSync } = require('node:child_process');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');

const root = path.join(__dirname, '..', 'client-mods');
const JDK25 = ['/Library/Java/JavaVirtualMachines/temurin-25.jdk/Contents/Home'];
const JDK21 = ['/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home', ...JDK25];
const FABRIC = ['1.20', '1.20.1', '1.20.2', '1.20.3', '1.20.4', '1.20.5', '1.20.6', '1.21', '1.21.1', '1.21.2', '1.21.3',
  '1.21.4', '1.21.5', '1.21.6', '1.21.7', '1.21.8', '1.21.9', '1.21.10', '1.21.11'];
const FABRIC_26 = ['26.1', '26.1.1', '26.1.2', '26.2', '26.3', '26.4', '26.4.1'];
const FORGE = ['1.8.9', '1.7.10'];
const DIST = path.join(root, 'dist');
const STAGE = path.join(root, 'build', 'stage');

function jdk(candidates) {
  const found = candidates.find((d) => fs.existsSync(path.join(d, 'bin', 'javac')));
  if (!found) throw new Error(`No JDK found (looked in ${candidates.join(', ')})`);
  return found;
}

// ~/.gradle may be a link to an external drive that isn't plugged in: then use a local cache instead.
function gradleHome() {
  if (process.env.GRADLE_USER_HOME) return process.env.GRADLE_USER_HOME;
  const home = path.join(os.homedir(), '.gradle');
  let link = false;
  try { link = fs.lstatSync(home).isSymbolicLink(); } catch { /* not there yet: Gradle creates it */ }
  if (link && !fs.existsSync(home)) return path.join(os.homedir(), 'Library', 'Caches', 'apsis-gradle');
  return home;
}

function gradle(project, args, javaHome) {
  console.log(`\n▶ ${project}: gradlew ${args.join(' ')}`);
  execFileSync(path.join(root, project, 'gradlew'), [...args, '--console=plain', '-q'], {
    cwd: path.join(root, project), stdio: 'inherit', env: { ...process.env, JAVA_HOME: javaHome, GRADLE_USER_HOME: gradleHome() },
  });
}

/** Hash of what a jar really does: everything but the version-specific metadata. */
function jarHash(file) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'apsis-jar-'));
  try {
    execFileSync('unzip', ['-q', '-o', file, '-d', dir]);
    const h = crypto.createHash('sha256');
    for (const rel of fs.readdirSync(dir, { recursive: true }).map(String).sort()) {
      const full = path.join(dir, rel);
      if (!fs.statSync(full).isFile() || rel === 'fabric.mod.json' || rel.startsWith('META-INF')) continue;
      h.update(rel).update('\0').update(fs.readFileSync(full));
    }
    return h.digest('hex');
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
}

/** Writes the list of supported Minecraft versions into a jar's fabric.mod.json. */
function setVersions(file, versions) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'apsis-jar-'));
  try {
    execFileSync('unzip', ['-q', '-o', file, 'fabric.mod.json', '-d', dir]);
    const meta = path.join(dir, 'fabric.mod.json');
    const json = JSON.parse(fs.readFileSync(meta, 'utf8'));
    json.depends.minecraft = versions.length > 1 ? versions : versions[0]; // an array means "any of these"
    fs.writeFileSync(meta, JSON.stringify(json, null, 2));
    execFileSync('zip', ['-q', '-X', file, 'fabric.mod.json'], { cwd: dir });
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
}

const [only, ...wanted] = process.argv.slice(2);
const pick = (list) => (wanted.length ? list.filter((v) => wanted.includes(v)) : list);
fs.mkdirSync(STAGE, { recursive: true });
if (!only || only === 'fabric') for (const v of pick(FABRIC)) gradle('fabric', ['dist', `-Pminecraft_version=${v}`, `-Pdist_dir=${STAGE}`], jdk(JDK25));
if (!only || only === 'fabric-26') for (const v of pick(FABRIC_26)) gradle('fabric-26', ['dist', `-Pminecraft_version=${v}`, `-Pdist_dir=${STAGE}`], jdk(JDK25));
if (!only || only === 'forge') {
  if (pick(FORGE).includes('1.8.9')) gradle('forge', ['dist', `-Pdist_dir=${STAGE}`], jdk(JDK21));
  if (pick(FORGE).includes('1.7.10')) gradle('forge-1.7.10', ['dist', `-Pdist_dir=${STAGE}`], jdk(JDK25));
}
if (only === 'pack') console.log('Packing the jars already built.');

// Pack the staged jars: one per group of versions with identical contents.
const index = [];
const groups = new Map();
for (const v of [...FABRIC, ...FABRIC_26]) {
  const file = path.join(STAGE, `apsis-fabric-${v}.jar`);
  if (!fs.existsSync(file)) { console.warn(`  (no build for ${v} yet)`); continue; }
  const h = jarHash(file);
  if (!groups.has(h)) groups.set(h, { file, versions: [] });
  groups.get(h).versions.push(v);
}
fs.rmSync(DIST, { recursive: true, force: true });
fs.mkdirSync(DIST, { recursive: true });
for (const { file, versions } of groups.values()) {
  const name = `apsis-fabric-${versions[0]}${versions.length > 1 ? `-to-${versions[versions.length - 1]}` : ''}.jar`;
  fs.copyFileSync(file, path.join(DIST, name));
  setVersions(path.join(DIST, name), versions);
  index.push({ file: name, loader: 'fabric', versions });
}
for (const v of FORGE) {
  const name = `apsis-forge-${v}.jar`;
  if (!fs.existsSync(path.join(STAGE, name))) continue;
  fs.copyFileSync(path.join(STAGE, name), path.join(DIST, name));
  index.push({ file: name, loader: 'forge', versions: [v] });
}
fs.writeFileSync(path.join(DIST, 'index.json'), JSON.stringify(index, null, 2));
require('./gen-modules');
console.log('\nBuilt:\n' + index.map((e) => `  ${e.file}  (${e.versions.join(', ')})`).join('\n'));
