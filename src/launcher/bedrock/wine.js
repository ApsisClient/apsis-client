// The private Windows folder ("prefix") Bedrock runs in: created by Wine, then given the Xbox runtime and a few settings.
const fs = require('node:fs');
const path = require('node:path');
const { ENGINE } = require('./engine');
const { run, winPath, sha256 } = require('./tools');

const SETUP = 1; // raise to run the setup again on existing folders
const PICKERS = 'blockintosh.pickers.dll';
// Windows features the game asks for by name, and the engine DLL that provides each.
const PROVIDERS = {
  'twinapi.appcore.dll': ['Windows.ApplicationModel.Core.CoreApplication', 'Windows.ApplicationModel.DataTransfer.DataTransferManager',
    'Windows.Security.ExchangeActiveSyncProvisioning.EasClientDeviceInformation', 'Windows.System.Profile.AnalyticsInfo',
    'Windows.System.UserProfile.AdvertisingManager', 'Windows.UI.ViewManagement.ApplicationView'],
  'wintypes.dll': ['Windows.Foundation.Metadata.ApiInformation'],
  'windows.ui.core.textinput.dll': ['Windows.UI.ViewManagement.Core.CoreInputView'],
  'windows.web.dll': ['Windows.Data.Json.JsonArray', 'Windows.Data.Json.JsonObject', 'Windows.Data.Json.JsonValue'],
  [PICKERS]: ['Microsoft.Windows.Storage.Pickers.FileOpenPicker', 'Microsoft.Windows.Storage.Pickers.FileSavePicker',
    'Windows.Storage.Pickers.FileSavePicker', 'Windows.Storage.StorageFile'],
};
const DLLS = Object.keys(PROVIDERS).map((d) => d.slice(0, -4));

/** Registry entries -> a .reg file in the format regedit reads (UTF-16 with a byte-order mark). */
function regFile(entries) {
  const q = (s) => `"${s.replaceAll('\\', '\\\\').replaceAll('"', '\\"')}"`;
  const lines = ['Windows Registry Editor Version 5.00', ''];
  for (const [key, values] of Object.entries(entries)) {
    lines.push(`[${key}]`);
    for (const [name, v] of Object.entries(values)) lines.push(`${q(name)}=${typeof v === 'number' ? `dword:${v.toString(16).padStart(8, '0')}` : q(v)}`);
    lines.push('');
  }
  return Buffer.from(`\ufeff${lines.join('\r\n')}\r\n`, 'utf16le');
}

function settings() {
  const LM = 'HKEY_LOCAL_MACHINE\\', CU = 'HKEY_CURRENT_USER\\';
  const e = {
    [`${LM}Software\\Microsoft\\Windows NT\\CurrentVersion\\OEM`]: { ConsoleMode: 8 },
    // TLS 1.2 for the game's own web requests; Wine's 1.3 support isn't reliable here.
    [`${LM}Software\\Microsoft\\Windows\\CurrentVersion\\Internet Settings\\WinHttp`]: { DefaultSecureProtocols: 0xa00 },
    [`${LM}Software\\Microsoft\\SchannelTLS\\Protocols\\TLS 1.3\\Client`]: { DisabledByDefault: 1 },
    // A helper service that crashes should just end, without a debugger window.
    [`${LM}Software\\Microsoft\\Windows NT\\CurrentVersion\\AeDebug`]: { Debugger: '', Auto: '1' },
    [`${CU}Environment`]: Object.fromEntries(['BOOTSTRAP_INITIALIZE_SHOWUI', 'BOOTSTRAP_INITIALIZE_FAILFAST', 'DEPLOYMENT_INITIALIZE_ONERRORSHOWUI'].map((n) => [`MICROSOFT_WINDOWSAPPRUNTIME_${n}`, '0'])),
  };
  for (const [dll, classes] of Object.entries(PROVIDERS)) {
    for (const c of classes) e[`${LM}Software\\Microsoft\\WindowsRuntime\\ActivatableClassId\\${c}`] = { DllPath: `C:\\windows\\system32\\${dll}`, ActivationType: 0, Threading: 0, ThreadingModel: 'Both' };
  }
  return e;
}

/** Retina draws every pixel (sharper, a lot more work); off draws at the display's normal size. */
const display = (retina) => ({
  'HKEY_CURRENT_USER\\Software\\Wine\\Mac Driver': { RetinaMode: retina ? 'y' : 'n' },
  'HKEY_CURRENT_USER\\Control Panel\\Desktop': { LogPixels: retina ? 192 : 96 },
  'HKEY_LOCAL_MACHINE\\System\\CurrentControlSet\\Hardware Profiles\\Current\\Software\\Fonts': { LogPixels: retina ? 192 : 96 },
});

/** The parts of our own environment Wine needs, and nothing else (no Electron variables). */
function baseEnv(f) {
  const env = { WINEPREFIX: f.prefix, WINEARCH: 'win64', WINEMSYNC: '0', ROSETTA_ADVERTISE_AVX: '1' };
  for (const k of ['HOME', 'PATH', 'USER', 'LOGNAME', 'SHELL', 'TMPDIR', 'LANG', 'LC_ALL', '__CF_USER_TEXT_ENCODING']) if (process.env[k]) env[k] = process.env[k];
  return env;
}

function gameEnv(f) {
  return {
    ...baseEnv(f),
    WINEDEBUG: '-all,err+all,+loaddll',
    WINEDLLOVERRIDES: `d3d12,d3d12core,d3d11,dxgi,d3d10core,winemetal=b;amd_ags_x64=d;winemenubuilder.exe,mscoree,mshtml=d;gameinput=b;gameinputredist=n,b;xgameruntime,${DLLS.join(',')}=n,b`,
    CX_ACTIVE_GRAPHICS_BACKEND: 'dxmt',
    DXMT_RUNTIME_DIR: f.renderer,
    WINEDLLPATH_PREPEND: f.renderer,
    DXMT_SHADER_CACHE_PATH: f.shaders,
    MULLION_CONFIG: 'mullion.shaderMetalVersion=320',
    MULLION_D3D12_METAL4: '0',
    MTL_DEBUG_LAYER: '0',
    BOM_FILE_PICKER_DIR: winPath(f.pickers), // where the engine asks for a Mac file window (picker.js answers)
  };
}

const log = (f) => path.join(f.logs, 'windows.log');
const helperEnv = (f) => ({ ...baseEnv(f), WINEDEBUG: '-all,err+all', WINEDLLOVERRIDES: 'winemenubuilder.exe=d;mscoree=d;mshtml=d' });

async function wine(f, args, { timeout = 180000, signal } = {}) {
  const env = helperEnv(f);
  const code = await run(f.wine, args, { env, log: log(f), timeout, signal });
  await run(f.wineserver, ['-w'], { env, log: log(f), timeout: 60000, signal }); // settings are on disk once this returns
  if (code) throw new Error(`Windows setup step "${args[0]}" failed (${code}).`);
}

const stopAll = (f) => run(f.wineserver, ['-k'], { env: helperEnv(f), log: log(f), timeout: 20000 }).catch(() => {});

async function setRegistry(f, entries, opts) {
  const file = path.join(f.run, 'settings.reg');
  fs.writeFileSync(file, regFile(entries), { mode: 0o600 });
  try { await wine(f, ['regedit', '/S', winPath(file)], opts); } finally { fs.rmSync(file, { force: true }); }
}

const marker = (f, name) => path.join(f.prefix, `.apsis-${name}`);
const marked = (f, name, value) => { try { return fs.readFileSync(marker(f, name), 'utf8') === value; } catch { return false; } };
const mark = (f, name, value) => fs.writeFileSync(marker(f, name), value);

function valid(f) {
  const reg = (n) => { try { return fs.readFileSync(path.join(f.prefix, n), 'latin1').startsWith('WINE REGISTRY Version '); } catch { return false; } };
  return fs.existsSync(f.sys32) && reg('system.reg') && reg('user.reg');
}
const WANT = `${SETUP}|${ENGINE.rev}`;
const ready = (f) => marked(f, 'setup', WANT) && valid(f);

async function setup(f, { signal, onProgress }) {
  if (ready(f)) return;
  fs.mkdirSync(f.prefix, { recursive: true });
  onProgress({ phase: 'Preparing Windows (this takes a few minutes the first time)' });
  await wine(f, ['wineboot', '-u'], { timeout: 10 * 60000, signal });
  if (!valid(f)) throw new Error("The engine couldn't create its Windows folder. See the logs.");
  await wine(f, ['winecfg', '-v', 'win10'], { signal });
  const part = (dir, name) => fs.copyFileSync(path.join(f.engine, 'artifacts', dir, name), path.join(f.sys32, name));
  part('gdk-build', 'xgameruntime.dll');
  part('gdk-runtime', 'xgameruntime.dll.threading');
  for (const dll of Object.keys(PROVIDERS)) part('winrt-build', dll);
  onProgress({ phase: 'Applying settings' });
  await setRegistry(f, settings(), { signal });
  mark(f, 'setup', WANT);
}

/** Things that depend on the game version or a setting; quick when nothing changed. */
async function beforeGame(f, gameDir, { retina, onProgress }) {
  const msi = path.join(gameDir, 'Installers', 'GameInputRedist.msi');
  if (fs.existsSync(msi)) {
    const sha = await sha256(msi), dest = path.join(f.sys32, 'GameInputRedist.dll');
    if (!marked(f, 'input', sha) || !fs.existsSync(dest)) {
      onProgress({ phase: 'Setting up keyboard and mouse' });
      await wine(f, ['msiexec', '/i', winPath(msi), '/qn']);
      const dir = path.join(f.prefix, 'drive_c', 'Program Files', 'Microsoft GameInput', 'x64');
      if (!fs.existsSync(path.join(dir, 'GameInputRedist.dll'))) throw new Error("The game's input package didn't install. See the logs.");
      fs.copyFileSync(path.join(dir, 'GameInputRedist.dll'), dest);
      await setRegistry(f, { 'HKEY_LOCAL_MACHINE\\Software\\Microsoft\\GameInput': { RedistDir: 'C:\\Program Files\\Microsoft GameInput\\x64' } });
      mark(f, 'input', sha);
    }
  }
  const want = retina ? 'retina' : 'normal';
  if (!marked(f, 'display', want)) { await setRegistry(f, display(retina)); mark(f, 'display', want); }
}

// ---- one value in the saved registry, edited while no Wine process is running
const HEADER = '[Software\\\\Wine\\\\WineGDK]';
const NAME = '"RefreshToken"=';

function readToken(f) {
  let lines;
  try { lines = fs.readFileSync(path.join(f.prefix, 'system.reg'), 'latin1').split('\n'); } catch { return null; }
  const at = lines.findIndex((l) => l.startsWith(HEADER));
  for (let i = at + 1; at >= 0 && i < lines.length && lines[i]; i++) {
    if (lines[i].startsWith(NAME)) { try { return JSON.parse(lines[i].slice(NAME.length)) || null; } catch { return null; } }
  }
  return null;
}

/** token null removes it. */
function writeToken(f, token) {
  if (token && !/^[\x20-\x7e]+$/.test(token)) throw new Error('Unexpected sign-in data.');
  const file = path.join(f.prefix, 'system.reg');
  const lines = fs.readFileSync(file, 'latin1').split('\n');
  const line = token && NAME + JSON.stringify(token);
  const at = lines.findIndex((l) => l.startsWith(HEADER));
  if (at < 0) {
    if (!line) return;
    while (lines.at(-1) === '') lines.pop();
    lines.push('', `${HEADER} ${Math.floor(Date.now() / 1000)}`, line, '');
  } else {
    let end = at + 1;
    while (end < lines.length && lines[end]) end++;
    const i = lines.findIndex((l, n) => n > at && n < end && l.startsWith(NAME));
    if (i >= 0) lines.splice(i, 1, ...(line ? [line] : []));
    else if (line) lines.splice(end, 0, line);
    else return;
  }
  const tmp = `${file}.apsis`;
  fs.writeFileSync(tmp, lines.join('\n'), { encoding: 'latin1', mode: 0o600 });
  fs.renameSync(tmp, file);
}

/** Where the game keeps worlds, packs and settings (inside the Windows folder), once it exists. */
function dataFolder(f) {
  const users = path.join(f.prefix, 'drive_c', 'users');
  let names = [];
  try { names = fs.readdirSync(users).filter((n) => n.toLowerCase() !== 'public'); } catch { /* not set up */ }
  for (const n of names) {
    const dir = path.join(users, n, 'AppData', 'Roaming', 'Minecraft Bedrock');
    if (fs.existsSync(dir)) return dir;
  }
  return null;
}

module.exports = { setup, ready, beforeGame, gameEnv, baseEnv, stopAll, readToken, writeToken, dataFolder, regFile, settings };
