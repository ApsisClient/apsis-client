// Where the launcher keeps game files. Works inside Electron and in plain Node
// (for tests) via COMPANION_DATA.
const path = require('node:path');
const os = require('node:os');

function dataDir() {
  if (process.env.COMPANION_DATA) return process.env.COMPANION_DATA;
  const { app } = require('electron');
  return app.getPath('userData');
}

module.exports = {
  dataDir,
  // Shared Minecraft folder: versions/, libraries/, assets/
  root: () => path.join(dataDir(), 'minecraft'),
  // Per-profile game directories (saves, mods, options, logs)
  instances: () => path.join(dataDir(), 'minecraft', 'instances'),
  instance: (id) => path.join(dataDir(), 'minecraft', 'instances', id),
  // Java runtimes downloaded from Mojang
  runtimes: () => path.join(dataDir(), 'minecraft', 'runtimes'),
  // Existing Lunar Client Java runtimes we can reuse read-only
  lunarJre: () => path.join(os.homedir(), '.lunarclient', 'jre'),
  cache: () => path.join(dataDir(), 'cache'),
};
