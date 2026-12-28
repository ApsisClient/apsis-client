// Packages Apsis Client as an Apple Silicon .app and installs it into /Applications.
//   npm run package              build the .app and install it
//   npm run package -- --no-install
const { execFileSync } = require('node:child_process');
const fs = require('node:fs');
const path = require('node:path');

const repo = path.join(__dirname, '..');
const run = (cmd, args, opts = {}) => execFileSync(cmd, args, { cwd: repo, stdio: 'inherit', ...opts });

const jars = fs.existsSync(path.join(repo, 'client-mods', 'dist'))
  ? fs.readdirSync(path.join(repo, 'client-mods', 'dist')).filter((f) => f.endsWith('.jar')) : [];
if (!jars.length) {
  console.error('No client mod jars in client-mods/dist. Run `npm run build:mods` first.');
  process.exit(1);
}
console.log('Bundling client mods:', jars.join(', '));

fs.rmSync(path.join(repo, 'dist-app'), { recursive: true, force: true });
run(path.join(repo, 'node_modules', '.bin', 'electron-builder'), ['--mac', 'dir', '--arm64', '--publish', 'never']);

const app = path.join(repo, 'dist-app', 'mac-arm64', 'Apsis Client.app');
if (!fs.existsSync(app)) throw new Error(`Build output missing: ${app}`);
// The maintainer's own copy gets their private tools, if this folder has them.
// scripts/release.js never does this, so copies for other people don't contain it.
const adminOut = path.join(app, 'Contents', 'Resources', 'admin');
if (fs.existsSync(path.join(repo, 'admin'))) {
  fs.mkdirSync(adminOut, { recursive: true });
  for (const f of ['main.js', 'preload.js', 'panel.js', 'secrets.js']) fs.copyFileSync(path.join(repo, 'admin', f), path.join(adminOut, f));
  fs.writeFileSync(path.join(adminOut, 'root.json'), JSON.stringify({ root: repo }));
}
// No Developer ID here: sign ad hoc so Apple Silicon runs the modified bundle.
run('codesign', ['--force', '--deep', '--sign', '-', app]);
run('codesign', ['--verify', '--deep', '--strict', app]);
console.log(`Built ${app}`);

if (process.argv.includes('--no-install')) process.exit(0);
const dest = '/Applications/Apsis Client.app';
try { execFileSync('pkill', ['-f', `${dest}/Contents/MacOS/`]); } catch { /* not running */ }
fs.rmSync(dest, { recursive: true, force: true });
run('ditto', [app, dest]);
// Register with Launch Services so Spotlight/Launchpad pick up the new icon right away.
try {
  run('/System/Library/Frameworks/CoreServices.framework/Frameworks/LaunchServices.framework/Support/lsregister', ['-f', dest]);
} catch { /* not fatal */ }
console.log(`Installed ${dest}`);
