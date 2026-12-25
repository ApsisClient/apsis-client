// Small persisted store: plain JSON config + OS-encrypted Spotify tokens.
const path = require('node:path');
const fs = require('node:fs');
const { app, safeStorage } = require('electron');

const dir = () => app.getPath('userData');
const configPath = () => path.join(dir(), 'config.json');
const tokenPath = () => path.join(dir(), 'spotify-tokens.bin');

const DEFAULT_CONFIG = {
  spotifyClientId: '',
  msClientId: '',
  mediaShortcuts: true,
  // Opt-in. (The older hudOnLaunch / peekHud keys were saved as "on" for everyone, so they're ignored.)
  hudPeek: false,
  hudAutoOpen: false,
  hudBounds: null,
};

let config = null;

function getConfig() {
  if (config) return config;
  try {
    config = { ...DEFAULT_CONFIG, ...JSON.parse(fs.readFileSync(configPath(), 'utf8')) };
  } catch {
    config = { ...DEFAULT_CONFIG };
  }
  return config;
}

function setConfig(patch) {
  config = { ...getConfig(), ...patch };
  fs.mkdirSync(dir(), { recursive: true });
  fs.writeFileSync(configPath(), JSON.stringify(config, null, 2));
  return config;
}

function getTokens() {
  try {
    const buf = fs.readFileSync(tokenPath());
    const json = safeStorage.isEncryptionAvailable() ? safeStorage.decryptString(buf) : buf.toString('utf8');
    return JSON.parse(json);
  } catch {
    return null;
  }
}

function setTokens(tokens) {
  if (!tokens) {
    fs.rmSync(tokenPath(), { force: true });
    return;
  }
  const json = JSON.stringify(tokens);
  const data = safeStorage.isEncryptionAvailable() ? safeStorage.encryptString(json) : Buffer.from(json);
  fs.mkdirSync(dir(), { recursive: true });
  fs.writeFileSync(tokenPath(), data, { mode: 0o600 });
}

/** Other encrypted secrets (e.g. Discord voice tokens), one file each: <name>.bin. */
function getSecret(name) {
  try {
    const buf = fs.readFileSync(path.join(dir(), `${name}.bin`));
    if (!safeStorage.isEncryptionAvailable()) return null;
    return JSON.parse(safeStorage.decryptString(buf));
  } catch {
    return null;
  }
}

function setSecret(name, value) {
  const file = path.join(dir(), `${name}.bin`);
  if (!value) {
    fs.rmSync(file, { force: true });
    return;
  }
  // Never store these in plain text: without the Keychain they live in memory only.
  if (!safeStorage.isEncryptionAvailable()) return;
  fs.mkdirSync(dir(), { recursive: true });
  fs.writeFileSync(file, safeStorage.encryptString(JSON.stringify(value)), { mode: 0o600 });
}

module.exports = { getConfig, setConfig, getTokens, setTokens, getSecret, setSecret };
