// Bedrock launcher, with stand-ins for the engine, the game downloader and Wine (nothing big is downloaded, no account used):
//   ELECTRON_RUN_AS_NODE=1 ./node_modules/.bin/electron test/t_bedrock.js [--net]
// --net also checks the public version list and Xbox's device endpoint.
const assert = require('node:assert');
const crypto = require('node:crypto');
const { execFileSync } = require('node:child_process');
const fs = require('node:fs');
const http = require('node:http');
const path = require('node:path');
const { Bedrock } = require('../src/launcher/bedrock');
const custom = require('../src/launcher/bedrock/custom');
const pack = require('../src/launcher/bedrock/pack');
const png = require('../src/launcher/bedrock/png');
const engine = require('../src/launcher/bedrock/engine');
const picker = require('../src/launcher/bedrock/picker');
const stage = require('../src/launcher/bedrock/stage');
const store = require('../src/launcher/bedrock/store');
const tools = require('../src/launcher/bedrock/tools');
const wine = require('../src/launcher/bedrock/wine');
const xbox = require('../src/launcher/bedrock/xbox');

const tmp = path.join(__dirname, 'tmp', 'bed rock'); // a space, like "Application Support"
fs.rmSync(tmp, { recursive: true, force: true });
fs.mkdirSync(tmp, { recursive: true });
let n = 0;
const ok = (name) => console.log(`ok ${++n} ${name}`);
const put = (file, data, mode = 0o644) => { fs.mkdirSync(path.dirname(file), { recursive: true }); fs.writeFileSync(file, data, { mode }); };
const sha = (b) => crypto.createHash('sha256').update(b).digest('hex');
const V = '1.26.71.1', ID = '7792d9ce-355a-493c-afbd-768f4a77c3b0';
const link = (v, host = 'assets1.xboxlive.com') => `http://${host}/Z/a/${ID}/${v}/Microsoft.MinecraftUWP_${v}_x64.msixvc`;

const FAKE_WINESERVER = '#!/bin/sh\nexit 0\n';
const FAKE_WINE = `#!/bin/sh
case "$1" in
  wineboot) mkdir -p "$WINEPREFIX/drive_c/windows/system32" "$WINEPREFIX/drive_c/users/me/AppData/Roaming/Minecraft Bedrock"
    printf 'WINE REGISTRY Version 2\\n;; test\\n\\n[Software\\\\\\\\Other] 1\\n"A"="b"\\n' > "$WINEPREFIX/system.reg"; cp "$WINEPREFIX/system.reg" "$WINEPREFIX/user.reg";;
  winecfg|regedit) ;;
  msiexec) d="$WINEPREFIX/drive_c/Program Files/Microsoft GameInput/x64"; mkdir -p "$d"; echo dll > "$d/GameInputRedist.dll";;
  Z:*) # the game
    { pwd; cat data/pack.txt; cat Minecraft.Windows.exe | wc -c; cat sub/secret.dll; ls -l data | head -1 >/dev/null; [ -L data ] && echo linked; [ -L sub/plain.txt ] && echo sublinked
      printf "preauth=%s\\n" "$WINEGDK_PREAUTH_DEVICE"; echo "home=$HOME"; env | grep -E '^(APSIS_|ELECTRON_|WINE_DLL)' ; grep -c RefreshToken "$WINEPREFIX/system.reg"; } > "$FAKE_OUT"
    cp Minecraft.Windows.exe "$FAKE_OUT.exe"
    sed -i '' 's/refresh-1/refresh-2/' "$WINEPREFIX/system.reg"
    sleep \${FAKE_PLAY:-3}; exit \${FAKE_CODE:-0};;
esac
`;
// Like xodus-cli: "run" unlocks files into unlinked temporary files and passes the descriptors on.
const FAKE_XODUS = `#!/usr/bin/python3 -I
import os, sys, subprocess, tempfile, time
a = sys.argv[1:]
if a[0] == "login":
    open(os.environ["HOME"] + "/.xodus-keyring.ron", "w").write('"user-tokens" "user-DA"')
elif a[0] == "logout":
    pass
elif a[0] == "streaming":
    mode = os.environ.get("FAKE_STREAM", "")
    if not sys.stdout.isatty(): sys.exit("no terminal")
    if mode == "full": print("error: device group is full", flush=True); time.sleep(60)
    if mode == "hang":
        open(os.environ["FAKE_OUT"] + ".pid", "w").write(str(os.getpid())); time.sleep(60)
    for i in range(1, 5):
        print("\\x1b[2KDownloading   %d.00 MiB/    4.00 MiB  1.00 MiB/s [####>---] %3d%%" % (i, i * 25), end="\\r", flush=True); time.sleep(.1)
    d = a[2]; os.makedirs(d + "/data", exist_ok=True); os.makedirs(d + "/sub", exist_ok=True); os.makedirs(d + "/Installers", exist_ok=True)
    for f, t in {"Minecraft.Windows.exe": "locked", ".xodus-streaming.msixvc": "x", "data/pack.txt": "PACK\\n", "sub/secret.dll": "locked", "sub/plain.txt": "p", "Installers/GameInputRedist.msi": "msi"}.items(): open(d + "/" + f, "w").write(t)
elif a[0] == "run":
    if os.environ.get("FAKE_RUN") == "unowned": sys.exit("The package was not found, is it owned by the user?")
    game = os.path.realpath(a[1]); m = []
    exe = bytearray(400); exe[0:2] = b"MZ"; exe[60:64] = (128).to_bytes(4, "little"); exe[128:132] = b"PE\\0\\0"; exe[152:154] = (0x20b).to_bytes(2, "little"); exe[224:232] = (1 << 20).to_bytes(8, "little")
    fds = []
    for rel, data in (("Minecraft.Windows.exe", bytes(exe)), ("sub\\\\secret.dll", b"UNLOCKED\\n")):
        fd, p = tempfile.mkstemp(); os.write(fd, data); os.unlink(p); os.set_inheritable(fd, True); fds.append(fd)
        m.append("%d:\\\\??\\\\Z:%s\\\\%s" % (fd, game.replace("/", "\\\\"), rel))
    sys.exit(subprocess.run([a[2], "entry"], env=dict(os.environ, WINE_DLL_FILE_MAP="|".join(m)), pass_fds=fds).returncode)
`;

function fakeInstall(f) {
  tools.ensure(f);
  for (const x of [f.wine]) put(x, FAKE_WINE, 0o755);
  put(f.wineserver, FAKE_WINESERVER, 0o755);
  put(path.join(f.renderer, 'x86_64-windows', 'd3d12.dll'), 'x'); put(path.join(f.renderer, 'x86_64-unix', 'winemetal.so'), 'x');
  for (const x of ['gdk-build/xgameruntime.dll', 'gdk-runtime/xgameruntime.dll.threading', 'winrt-build/twinapi.appcore.dll', 'winrt-build/wintypes.dll', 'winrt-build/windows.ui.core.textinput.dll', 'winrt-build/windows.web.dll', 'winrt-build/blockintosh.pickers.dll']) put(path.join(f.engine, 'artifacts', x), 'x');
  put(path.join(f.engine, '.rev'), engine.ENGINE.rev);
  put(f.storeCli, FAKE_XODUS, 0o755); put(path.join(f.store, '.rev'), engine.STORE.rev);
}

/** The stand-ins, with their settings read from <dir>/env (Apsis passes on only the variables it knows). */
function standIns(f, dir, out) {
  fakeInstall(f);
  for (const file of [f.wine, f.storeCli]) {
    const real = `${file}.real`; fs.renameSync(file, real);
    put(file, `#!/bin/sh\n[ -f "${dir}/env" ] && . "${dir}/env"\nexport FAKE_OUT="${out}"\nexec ${file === f.wine ? '/bin/sh' : '/usr/bin/python3 -I'} "${real}" "$@"\n`, 0o755);
  }
}

(async () => {
  // For trying the tab by hand: --stand-ins <an isolated Apsis data folder>
  const at = process.argv.indexOf('--stand-ins');
  if (at > 0) { const d = path.resolve(process.argv[at + 1]); standIns(tools.folders(path.join(d, 'bedrock')), d, path.join(d, 'out.txt')); process.exit(0); }
  // ---- version list
  const list = store.parseIndex({ release: { '1.26.70.3': [link('1.26.70.3')], [V]: [link(V), 'http://evil.example/x.msixvc'], '1.26.71.0': [link('1.26.71.0')], '1.21.120.4': [link('1.21.120.4')], '1.26.80.1': ['http://xboxlive.com.evil.example/' + ID + '/a.msixvc'], bad: [link('1')] } });
  assert.deepEqual(list.map((x) => x.label), ['26.71', '26.70', '1.21.120']); assert.equal(list[0].urls.length, 1);
  assert(!store.official('file:///x')); assert(!store.official(`http://a@assets1.xboxlive.com/${ID}/a.msixvc`));
  ok('version list: newest first, Microsoft servers only');

  // ---- downloads
  const body = crypto.randomBytes(300000);
  let ranges = [], cut = true;
  const server = http.createServer((req, res) => {
    const from = Number(/bytes=(\d+)-/.exec(req.headers.range || '')?.[1] || 0);
    ranges.push(from);
    res.writeHead(from ? 206 : 200, { 'content-length': body.length - from });
    if (cut) { cut = false; res.write(body.subarray(0, 100000)); setTimeout(() => res.destroy(), 100); } else res.end(body.subarray(from));
  });
  await new Promise((r) => server.listen(0, '127.0.0.1', r));
  const url = `http://127.0.0.1:${server.address().port}/f`, file = path.join(tmp, 'f.bin'), good = { sha: sha(body), size: body.length };
  await assert.rejects(tools.download(url, file, good));
  await tools.download(url, file, good);
  assert(ranges[1] > 0); assert(fs.readFileSync(file).equals(body)); ok('download: carries on after a break');
  fs.rmSync(file);
  await assert.rejects(tools.download(url, file, { ...good, sha: sha('other') }), /didn't match/); assert(!fs.existsSync(file) && !fs.existsSync(`${file}.part`)); ok('download: wrong file is deleted');

  // ---- unpacking, from a zip laid out like the real one
  {
    const f = tools.folders(path.join(tmp, 'unpack')); tools.ensure(f);
    const src = tools.folders(path.join(tmp, 'src')); fakeInstall(src);
    const app = path.join(tmp, 'zip', 'Blockintosh.app', 'Contents', 'Resources', 'backend');
    fs.mkdirSync(app, { recursive: true });
    fs.renameSync(path.join(src.engine, 'runtime'), path.join(app, 'runtime')); fs.renameSync(path.join(src.engine, 'artifacts'), path.join(app, 'artifacts'));
    const c = path.join(app, 'runtime', 'wine', 'Blockintosh Wine x86_64.app', 'Contents');
    fs.renameSync(path.join(c, 'bin'), path.join(c, 'MacOS')); fs.symlinkSync('MacOS', path.join(c, 'bin')); // as in the real archive
    put(path.join(app, 'python', 'big'), 'not needed');
    execFileSync('zip', ['-qry', '../e.zip', '.'], { cwd: path.join(tmp, 'zip') });
    execFileSync('tar', ['-czf', path.join(tmp, 's.tgz'), '-C', src.store, 'xodus-cli']);
    const serve = http.createServer((req, res) => fs.createReadStream(path.join(tmp, req.url)).pipe(res));
    await new Promise((r) => serve.listen(0, '127.0.0.1', r));
    const asset = (name, rev) => { const b = fs.readFileSync(path.join(tmp, name)); return { rev, url: `http://127.0.0.1:${serve.address().port}/${name}`, sha: sha(b), size: b.length }; };
    await engine.install(f, { onProgress() {}, engine: asset('e.zip', engine.ENGINE.rev), store: asset('s.tgz', engine.STORE.rev) });
    assert(engine.engineReady(f) && engine.storeReady(f)); assert(!fs.existsSync(path.join(f.engine, 'python'))); assert.deepEqual(fs.readdirSync(f.downloads), []);
    fs.accessSync(f.wine, fs.constants.X_OK);
    serve.close(); ok('setup: unpacks only the needed parts, removes the archives');
  }
  server.close();

  // ---- progress lines
  assert.deepEqual(store.readLine('\x1b[2KDownloading          1.50 GiB/    2.00 GiB    9.1 MiB/s [###>--]  75%'), { done: 1.5 * 2 ** 30, total: 2 ** 31 });
  assert.equal(store.readLine('data/some.pak   1.00 MiB/    2.00 MiB    9.1 MiB/s [###>--]  50%'), null);
  assert.deepEqual(store.readLine('Initializing 1 B/ 2 B 0 B/s [>--]  50%not logged in: x'), { text: 'not logged in: x' });
  ok('download progress and messages');

  // ---- file windows
  {
    const text = (...x) => Buffer.from(`${x.join('\0')}\0\0`, 'utf16le'), u32 = (...x) => { const b = Buffer.alloc(4 * x.length); x.forEach((v, i) => b.writeUInt32LE(v, i * 4)); return b; };
    assert.deepEqual(picker.decode(Buffer.concat([u32(0x324b5042, 2, 0, 2), text('Save', '../../My World', '.mcworld', '.mcworld', '*.zip')])), { save: true, multiple: false, name: 'My World', ext: ['mcworld', 'zip'] });
    assert.deepEqual(picker.decode(Buffer.concat([u32(0), text('.png')])), { save: false, multiple: false, name: '', ext: ['png'] });
    assert.deepEqual(picker.decode(Buffer.concat([u32(1), text('*')])).ext, []);
    const dir = path.join(tmp, 'pick'); fs.mkdirSync(dir);
    const stop = picker.serve(dir, async (r) => (r.ext[0] === 'png' ? ['/Users/me/a skin.png'] : Promise.reject(new Error('x'))));
    const id = crypto.randomUUID(), id2 = crypto.randomUUID();
    fs.writeFileSync(path.join(dir, `${id}.request`), Buffer.concat([u32(0), text('.png')])); fs.writeFileSync(path.join(dir, `${id2}.request`), Buffer.from('zz'));
    await new Promise((r) => setTimeout(r, 400)); stop();
    const res = fs.readFileSync(path.join(dir, `${id}.response`));
    assert.equal(res.readUInt32LE(0), 0); assert.equal(res.toString('utf16le', 4), 'Z:\\Users\\me\\a skin.png\0\0');
    assert.equal(fs.readFileSync(path.join(dir, `${id2}.response`)).readUInt32LE(0), 0x80004005);
    ok('file windows: requests and answers');
  }

  // ---- unlocked files outside the game folder are refused
  assert.throws(() => stage.parseMap('5:\\??\\Z:\\etc\\hosts', '/games/x')); assert.throws(() => stage.parseMap('5:\\??\\Z:\\games\\x\\..\\y', '/games/x'));
  ok('staging: refuses paths outside the game');

  // ---- an emptied copy: the game downloader's nameless file gives its memory back
  {
    const game = path.join(tmp, 'g'), st = path.join(tmp, 'st'), nameless = path.join(tmp, 'nameless'); put(path.join(game, 'a.dll'), 'x'); fs.mkdirSync(st);
    fs.writeFileSync(nameless, 'UNLOCKED'); const fd = fs.openSync(nameless, 'r+'); fs.unlinkSync(nameless);
    const named = fs.openSync(path.join(game, 'a.dll'), 'r+');
    stage.mirror(game, st, [{ fd, rel: 'a.dll' }, { fd: named, rel: 'b.dll' }]);
    assert.equal(fs.readFileSync(path.join(st, 'a.dll'), 'utf8'), 'UNLOCKED'); assert.equal(fs.fstatSync(fd).size, 0); assert.equal(fs.fstatSync(named).size, 1, 'named files are never emptied');
    fs.closeSync(fd); fs.closeSync(named); ok('staging: no second copy left in memory');
  }

  // ---- choices
  {
    assert.equal(custom.clean({ preset: 'constructor', crosshair: 'nope', lowFire: 'yes' }).preset, 'smooth'); assert.equal(custom.clean({ crosshair: 'nope' }).crosshair, false);
    assert.throws(() => custom.change({}, 'nope', true)); assert.throws(() => custom.change({}, 'crosshair', true)); assert.throws(() => custom.change({}, 'lowFire', 'yes'));
    assert.equal(custom.change({ hotbar: 'violet' }, 'lowFire', true).hotbar, 'violet');
    assert.deepEqual(Object.keys(custom.env({ fps: false })), []); assert.equal(custom.env({ fps: true }).MTL_HUD_ALIGNMENT, 'bottomleft'); assert.equal(custom.env({ fps: 'topright' }).MTL_HUD_ALIGNMENT, 'topright');
    const file = 'graphics_mode:2\r\ngfx_viewdistance:448\r\ngfx_msaa:1\r\ngfx_gamma:0.5\r\nname:a:b\r\n', w = (c) => custom.wanted(custom.clean(c));
    const one = custom.editOptions(file, w({ bright: true }));
    assert.equal(one.text, 'graphics_mode:1\r\ngfx_viewdistance:160\r\ngfx_msaa:1\r\ngfx_gamma:1\r\nname:a:b\r\n');
    assert.equal(custom.editOptions(one.text, w({ preset: 'game' }), one.memo).text, file, 'everything goes back');
    const mine = one.text.replace(':160', ':192'); // changed inside the game
    const two = custom.editOptions(mine, w({ bright: true }), one.memo); assert.equal(two.text, mine);
    assert.match(custom.editOptions(two.text, w({ preset: 'game' }), two.memo).text, /viewdistance:192/);
    assert.match(custom.editOptions(two.text, w({ preset: 'fastest' }), two.memo).text, /viewdistance:128/);
    const low = custom.editOptions('gfx_viewdistance:96\n', w({})); assert.equal(low.text, 'gfx_viewdistance:96\n'); // never raised
    const swap = custom.editOptions(one.text, w({ preset: 'balanced' }), one.memo); assert.match(swap.text, /viewdistance:256/);
    ok('settings: changed, put back, and the player keeps the last word');
  }

  // ---- keys
  {
    const keys = require('../src/launcher/bedrock/keys'), N = custom.NAMES;
    assert.equal(keys.check('Shift+Alt+K'), 'Alt+Shift+K'); assert.equal(keys.label('CommandOrControl+Shift+B'), '⇧⌘B');
    for (const bad of ['K', 'Shift+K', '5', 'F3', 'CommandOrControl+Q', 'Alt+Nope', 'Alt+Alt+K', 'Alt+', '', 'Hyper+K']) assert.throws(() => keys.check(bad), undefined, bad);
    let k = keys.set({}, 'lowFire', 'F6', N); assert.deepEqual(k, { open: keys.MENU, lowFire: 'F6' });
    assert.throws(() => keys.set(k, 'clock', 'F6', N), /already used for Low fire/); assert.throws(() => keys.set(k, 'clock', keys.MENU, N), /the mod menu/); assert.throws(() => keys.set(k, 'clock', 'Alt+M', N, { 'Alt+M': 'music' }), /music/); assert.throws(() => keys.set(k, 'nope', 'F7', N));
    k = keys.set(k, 'open', 'F8', N); assert.equal(k.open, 'F8'); assert.equal(keys.set(k, 'open', '', N).open, keys.MENU); assert.deepEqual(keys.set(k, 'lowFire', '', N), { open: 'F8' });
    assert.deepEqual(keys.clean({ clock: 'Q', gone: 'F6', fps: 'F7', lowFire: 'F7' }, N), { open: keys.MENU, fps: 'F7' });
    const v = custom.view({}, { clock: 'Alt+C' }); assert.equal(v.modules.find((m) => m.id === 'clock').key, '⌥C'); assert.equal(v.menuKey, keys.label(keys.MENU)); assert.equal(v.modules.find((m) => m.id === 'menu').key, ''); assert(!Object.hasOwn(N, 'open'));
    let r = custom.flip({ hearts: 'pink' }, 'hearts'); assert.deepEqual([r.on, r.custom.hearts, r.last.hearts], [false, false, 'pink']); r = custom.flip(r.custom, 'hearts', r.last); assert.deepEqual([r.on, r.custom.hearts], [true, 'pink']);
    assert.throws(() => custom.change({}, 'fps', true)); assert.equal(custom.flip({}, 'hotbar').custom.hotbar, 'violet'); assert.equal(custom.flip({}, 'clock').live, true); assert.throws(() => custom.flip({}, 'nope'));
    ok('keys: checked, never used twice, turn mods on and off');
  }

  // ---- pictures and the pack
  {
    const img = png.map(png.blank(5, 3), (r, g, b, a, x, y) => [x * 50, y * 90, 7, 255 - x]), back = png.decode(png.encode(img)); assert(back.data.equals(img.data)); assert.throws(() => png.decode(Buffer.alloc(40)));
    const arc = (files) => { const e = Object.entries(files).map(([n, d]) => [n, Buffer.from(d)]), head = Buffer.alloc(16 + 256 * e.length); Buffer.from('7d2725b1a0527026', 'hex').copy(head); head.writeUInt32LE(e.length, 8); let at = 0; e.forEach(([n, d], i) => { const o = 16 + 256 * i; head[o] = n.length; head.write(n, o + 1); head.writeUInt32LE(at, o + 248); head.writeUInt32LE(d.length, o + 252); at += d.length; }); return Buffer.concat([head, ...e.map((x) => x[1])]); };
    const solid = (w, h, c) => png.encode(png.map(png.blank(w, h), () => c)), fogOf = (end) => JSON.stringify({ format_version: '1.16.100', 'minecraft:fog_settings': { description: { identifier: 'minecraft:fog_default' }, distance: { air: { fog_start: 0.5, fog_end: 1 }, water: { fog_start: 0, fog_end: end, render_distance_type: 'fixed' }, lava: { fog_end: 0.6 } } } });
    const row = (n) => ({ [`${n}@start.stacked_row`]: {} }), label = { controls: [{ label: {} }, { label_background: { alpha: 0.6 } }] };
    const screen = JSON.stringify({ namespace: 'start', main_buttons_panel: { controls: [{ stacked_rows: { controls: [row('play'), row('new_in_this_version'), row('store')] } }] }, copyright: label, version: label });
    const f = tools.folders(path.join(tmp, 'custom')), rp = path.join(f.game(V), 'data', 'resource_packs'); tools.ensure(f);
    put(path.join(rp, 'vanilla', '__brarchive', 'textures', 'ui.brarchive'), arc({ 'dialog_background_opaque.png': solid(16, 16, [198, 198, 198, 255]), 'button_borderless_lighthover.png': solid(4, 4, [30, 120, 20, 255]), 'heart.png': solid(9, 9, [255, 0, 0, 255]), 'heart_half.png': solid(9, 9, [255, 0, 0, 255]), 'heart_flash.png': solid(9, 9, [0, 0, 0, 255]), 'heart_flash_half.png': solid(9, 9, [255, 255, 255, 255]) }));
    put(path.join(rp, 'vanilla', '__brarchive', 'ui.brarchive'), arc({ 'start_screen.json': screen, '_global_variables.json': '{"$title_text_color":[0.3,0.3,0.3],"$book_page_text_color":[0,0,0],"$tab_checked_hover_text_color":[1,1,1]}', 'hud_screen.json': '{"namespace":"hud","vignette_renderer":{"type":"custom","renderer":"vignette_renderer"}}', 'sign_screen.json': '{"namespace":"sign","a@common.b":{"size":[1,2],"controls":[{"t":{"$text_color":[0.3,0.3,0.3]}},{"u":{"alpha":0.5}}]},"c":{"size":[3,3]}}' }));
    put(path.join(rp, 'vanilla_1.9.0', '__brarchive', 'fogs.brarchive'), arc({ 'default.json': fogOf(10) })); put(path.join(rp, 'vanilla_1.21.0', '__brarchive', 'fogs.brarchive'), arc({ 'default.json': fogOf(20), 'bad.json': '{' }));
    const hb = path.join(f.game(V), 'data', 'gui', 'dist', 'hbui'), css = '.menus{--colorsPrimary:#3c8527;--typographySentimentPositiveColor:#7fff1f;--x:rgba(0,0,0,0.4);--u:url(/hbui/assets/pressable_a-1.png)}.gameplay{--panel:light}.gameplay .dark{--panel:dark}';
    put(path.join(hb, 'menus-theme-1a.css'), css); put(path.join(hb, 'assets', 'pressable_a-1.png'), solid(2, 2, [60, 133, 39, 255])); put(path.join(hb, 'assets', 'photo-1.png'), solid(2, 2, [60, 133, 39, 255]));
    put(path.join(hb, 'sheet-1.png'), solid(4, 2, [60, 133, 39, 255])); put(path.join(hb, 'atlas.json'), JSON.stringify([{ name: 'hbui/sheet-1.png', width: 4, height: 2, coordinates: { 'hbui/assets/pressable_b-1.png': { x: 0, y: 0, width: 2, height: 2 }, 'hbui/assets/icon-1.png': { x: 2, y: 0, width: 2, height: 2 } } }]));
    const users = path.join(f.prefix, 'drive_c', 'users', 'me', 'AppData', 'Roaming', 'Minecraft Bedrock', 'Users');
    assert.deepEqual(await custom.apply(f, V, {}), []); // before the game's first start
    const pe = path.join(users, '123', 'games', 'com.mojang', 'minecraftpe'), other = { pack_id: 'other', version: [1, 0, 0] }, list = path.join(pe, 'global_resource_packs.json'), read = () => JSON.parse(fs.readFileSync(list, 'utf8'));
    put(path.join(pe, 'options.txt'), 'graphics_mode:2\ngfx_gamma:0.5\n'); put(list, JSON.stringify([other]));
    const chosen = { hearts: 'blue', clearWater: true, lowFire: true, bright: true }, notes = await custom.apply(f, V, chosen);
    assert.equal(notes.length, 1); assert.match(notes[0], /Low fire/); // this stand-in game has no fire texture
    const packs = path.join(users, 'Shared', 'games', 'com.mojang', 'resource_packs'), at = (id, ...x) => path.join(packs, `Apsis-${id}`, ...x), id = (n) => pack.PACKS.find((p) => p.id === n).uuid, json = (file) => JSON.parse(fs.readFileSync(file));
    const red = (...x) => [...png.decode(fs.readFileSync(at('hearts', ...x, 'textures/ui/heart.png'))).data.subarray(0, 4)];
    assert.deepEqual(red(), [91, 140, 255, 255]); assert.deepEqual(red('subpacks/violet'), [143, 107, 255, 255]);
    const dist = (...x) => json(at('fog', ...x, 'fogs/default.json'))['minecraft:fog_settings'].distance; let d = dist(); assert.equal(d.water.fog_end, 60); assert.equal(d.lava.fog_end, 0.6); assert.equal(d.air.fog_start, 0.5);
    d = dist('subpacks/far'); assert.equal(d.water.fog_end, 20); assert.equal(d.air.fog_start, 0.95);
    assert(fs.existsSync(at('menu', 'textures/ui/panorama_5.png')) && fs.existsSync(at('menu', 'textures/ui/title.png')));
    const ui = json(at('cleanMenu', 'ui/start_screen.json')); assert.deepEqual(ui.main_buttons_panel.controls[0].stacked_rows.controls, [row('play'), row('new_in_this_version')], 'only the shop row goes'); assert.equal(ui.version.controls[1].label_background.alpha, 0);
    assert.equal(new Set(pack.PACKS.map((p) => p.uuid)).size, pack.PACKS.length); assert(!fs.existsSync(at('lowFire')));
    assert.deepEqual(read(), [{ pack_id: id('cleanMenu'), version: [1, 0, 0] }, { pack_id: id('screens'), version: [1, 0, 0] }, { pack_id: id('menu'), version: [1, 0, 0] }, { pack_id: id('hearts'), version: [1, 0, 0], subpack: 'blue' }, { pack_id: id('noVignette'), version: [1, 0, 0] }, { pack_id: id('fog'), version: [1, 0, 0], subpack: 'water' }, other]);
    const opt = path.join(pe, 'options.txt'); assert.equal(fs.readFileSync(opt, 'utf8'), 'graphics_mode:1\ngfx_gamma:1\n'); assert.equal(fs.readFileSync(path.join(pe, 'options.before-apsis.txt'), 'utf8'), 'graphics_mode:2\ngfx_gamma:0.5\n');
    const made = fs.statSync(at('hearts')).ino; await custom.apply(f, V, chosen); assert.equal(fs.statSync(at('hearts')).ino, made); // nothing to do
    ok('packs: one per mod, with colours to pick from, on above other packs');

    assert.deepEqual(json(at('noVignette', 'ui/hud_screen.json')), { namespace: 'hud', vignette_renderer: { ignored: true } });
    // Every screen: dark boxes with light text, violet for green, the rest of each screen as it was.
    const px = (file, x = 0) => [...png.decode(fs.readFileSync(file)).data.subarray(x * 4, x * 4 + 4)], box = px(at('screens', 'textures/ui/dialog_background_opaque.png')), hover = px(at('screens', 'textures/ui/button_borderless_lighthover.png'));
    assert(Math.max(...box.slice(0, 3)) < 100 && box[3] === 255); assert(hover[2] > hover[1] && hover[2] > hover[0]);
    assert.deepEqual(json(at('screens', 'ui/_global_variables.json')), { $title_text_color: [0.9, 0.9, 1] });
    assert.deepEqual(json(at('screens', 'ui/sign_screen.json')), { namespace: 'sign', a: { controls: [{ t: { $text_color: [0.9, 0.9, 1] } }, { u: { alpha: 0.5 } }] } });
    const files = custom.skinFiles(f, chosen), made2 = fs.readFileSync(path.join(files, 'data/gui/dist/hbui/menus-theme-1a.css'), 'utf8');
    assert.doesNotMatch(made2, /#3c8527/); assert.match(made2, /#7fff1f/); assert.match(made2, /rgba\(0,0,0,0\.4\)/); assert.match(made2, /url\(\/hbui\/assets\/pressable_a-1\.png\)/); assert(made2.endsWith('.gameplay{--panel:dark}'));
    assert.notDeepEqual(px(path.join(files, 'data/gui/dist/hbui/assets/pressable_a-1.png')), [60, 133, 39, 255]); assert.deepEqual(px(path.join(files, 'data/gui/dist/hbui/assets/photo-1.png')), [60, 133, 39, 255]);
    assert.notDeepEqual(px(path.join(files, 'data/gui/dist/hbui/sheet-1.png'), 0), [60, 133, 39, 255]); assert.deepEqual(px(path.join(files, 'data/gui/dist/hbui/sheet-1.png'), 2), [60, 133, 39, 255], 'icons keep their colours');
    assert.equal(fs.readFileSync(path.join(hb, 'menus-theme-1a.css'), 'utf8'), css, 'the game itself is not changed'); assert.equal(custom.skinFiles(f, { screens: false }), '');
    { const st = path.join(tmp, 'st2'); fs.mkdirSync(st); stage.mirror(files, st, []); assert(!fs.realpathSync(path.join(st, 'data/gui/dist/hbui/atlas.json')).startsWith(fs.realpathSync(f.game(V))), 'no way back to the original pages'); assert.equal(fs.readFileSync(path.join(st, 'data/gui/dist/hbui/menus-theme-1a.css'), 'utf8'), made2); assert.equal(fs.readFileSync(path.join(st, 'data/gui/dist/hbui/atlas.json'), 'utf8').length > 10, true); assert(fs.existsSync(path.join(st, 'data', 'resource_packs', 'vanilla'))); assert.equal(fs.readFileSync(path.join(hb, 'menus-theme-1a.css'), 'utf8'), css); }
    ok('screens: restyled copies, the game itself untouched');

    assert.deepEqual(custom.pull(f, chosen), custom.clean(chosen), 'nothing changed in the game');
    // In the game: another heart colour, fog off, glint on, gamma lowered. Meanwhile in Apsis: the menu turned off.
    put(list, JSON.stringify([other, { pack_id: id('glint'), version: [1, 0, 0], subpack: 'gold' }, { pack_id: id('cleanMenu'), version: [1, 0, 0] }, { pack_id: id('menu'), version: [1, 0, 0] }, { pack_id: id('hearts'), version: [1, 0, 0], subpack: 'pink' }]));
    put(opt, 'graphics_mode:1\ngfx_gamma:0.7\n');
    const after = custom.pull(f, { ...chosen, menu: false, screens: false, noVignette: false });
    assert.deepEqual([after.hearts, after.clearWater, after.glint, after.bright, after.menu, after.lowFire], ['pink', false, 'gold', false, false, true]);
    await custom.apply(f, V, after); assert.deepEqual(read().map((x) => x.pack_id), [id('cleanMenu'), id('hearts'), other.pack_id]); assert.match(fs.readFileSync(opt, 'utf8'), /gamma:0\.7/);
    ok('changes made inside the game come back to Apsis');

    await custom.apply(f, V, { menu: false, cleanMenu: false, screens: false, noVignette: false, preset: 'game' });
    assert.deepEqual(read(), [other]); assert.match(fs.readFileSync(opt, 'utf8'), /^graphics_mode:2\n/);
    const old = path.join(packs, 'ApsisClient', 'manifest.json'); put(old, '{"header":{"uuid":"6d1b7c0e-52f4-4c0a-9a53-0c1e7ab5d9f1"}}'); await custom.apply(f, V, {}); assert(!fs.existsSync(old));
    put(old, '{"header":{"uuid":"someone else"}}'); assert.match((await custom.apply(f, V, {}))[0], /Another pack/); assert(fs.existsSync(old));
    ok('packs: taken out again, other folders stay');
  }

  // ---- registry file and saved token
  assert.equal(wine.regFile({ K: { a: 1, b: 'C:\\x"' } }).toString('utf16le'), '\ufeffWindows Registry Editor Version 5.00\r\n\r\n[K]\r\n"a"=dword:00000001\r\n"b"="C:\\\\x\\""\r\n\r\n');
  ok('registry file format');

  // ---- signed requests check out against the public key
  {
    const { privateKey, publicKey } = crypto.generateKeyPairSync('ec', { namedCurve: 'P-256' });
    const b = Buffer.from('{}'), s = Buffer.from(xbox.signature(privateKey, '/device/authenticate', b), 'base64'), z = Buffer.alloc(1);
    assert.equal(s.length, 76);
    const signed = Buffer.concat([s.subarray(0, 4), z, s.subarray(4, 12), z, Buffer.from('POST'), z, Buffer.from('/device/authenticate'), z, z, b, z]);
    assert(crypto.verify('sha256', signed, { key: publicKey, dsaEncoding: 'ieee-p1363' }, s.subarray(12)));
    ok('Xbox request signature');
  }

  // ---- the whole thing: set up, sign in, install, play
  let vault = null, config = {}, notices = [];
  const root = path.join(tmp, 'data');
  const make = () => new Bedrock({ root, vault: { get: () => vault, set: (v) => { vault = v; } }, config: { get: () => config, set: (p) => { config = { ...config, ...p }; } }, pickFiles: async () => [], openUrl() {} });
  const b = make(), f = b.f, OUT = path.join(tmp, 'out.txt');
  b.on('notice', (t) => notices.push(t));
  standIns(f, tmp, OUT);
  const fake = (s) => put(path.join(tmp, 'env'), s);
  put(path.join(f.root, 'versions.json'), JSON.stringify({ release: { [V]: ['http://127.0.0.1:1/x'] } }));
  b.list = [{ version: V, label: '26.71', urls: ['http://127.0.0.1:1/x.msixvc'] }];
  assert.equal(b.view().ready, false);
  await b.setup(); assert(b.view().ready); assert.equal(b.view().task, null); ok('setup creates the Windows folder');
  await assert.rejects(b.install(V), /Sign in/);
  await b.storeSignIn(); assert(b.view().store); assert.equal(fs.statSync(path.join(f.storeHome, '.xodus-keyring.ron')).mode & 0o777, 0o600);
  fake('export FAKE_STREAM=full'); await assert.rejects(b.install(V), /ten Store devices/); ok('download: account limits are explained');
  fake('export FAKE_STREAM=hang');
  { const p = b.install(V); while (!fs.existsSync(`${OUT}.pid`)) await new Promise((r) => setTimeout(r, 50)); await assert.rejects(b.install(V), /still being done/); b.cancel(); await p; await new Promise((r) => setTimeout(r, 300)); assert.throws(() => process.kill(Number(fs.readFileSync(`${OUT}.pid`, 'utf8')), 0)); assert.equal(b.view().error, ''); }
  ok('download: cancel really stops it');
  fake(''); const seen = []; b.on('state', (s) => s.task?.total && seen.push(s.task.done)); await b.install(V); assert(seen.length); assert(b.view().versions[0].installed); assert.equal(b.view().selected, V); ok('download installs the game, with progress');

  const soon = new Date(Date.now() + 8 * 3600e3).toISOString();
  const session = { xbl_xuid: '1' }; for (const k of ['device_token', 'user_token', 'xbl_token', 'sisu', 'mp', 'realms']) { session[`${k}_expiry`] = soon; session[`${k}_token`] = 't'; }
  vault = { id: 'i', key: 'k', refresh: 'refresh-1', session, name: 'Tester' };
  const mounts = () => execFileSync('/sbin/mount', { encoding: 'utf8' }).split('\n').filter((l) => l.includes('apsis-bedrock-')).length, before = mounts();
  await b.play(V); assert(b.view().game); assert.equal(mounts(), before + 1);
  await assert.rejects(b.play(V), /already running/); await assert.rejects(b.remove(V), /Close Bedrock/);
  const again = make(); again.resume(); assert(again.view().game, 'a reopened Apsis finds the running game'); again.watch = null;
  while (b.game) await new Promise((r) => setTimeout(r, 200));
  const out = fs.readFileSync(OUT, 'utf8');
  assert.match(out, /apsis-bedrock-/); assert.match(out, /PACK/); assert.match(out, /UNLOCKED/); assert.match(out, /^linked$/m); assert.match(out, /^sublinked$/m); assert.match(out, /preauth=Z:\\.*device\.json/); assert.match(out, new RegExp(`home=${process.env.HOME}`)); assert.doesNotMatch(out, /^(APSIS_|ELECTRON_|WINE_DLL)/m); assert.match(out, /\n1\n?$/);
  assert.equal(fs.readFileSync(`${OUT}.exe`).readBigUInt64LE(224), 16n << 20n);
  ok('play: unlocked files only in the RAM disk, the rest linked');
  assert.equal(vault.refresh, 'refresh-2'); assert(!fs.existsSync(f.session)); assert.equal(wine.readToken(f), null); assert(!fs.readFileSync(path.join(f.prefix, 'system.reg'), 'latin1').includes('refresh-')); assert.equal(mounts(), before);
  assert.equal(fs.readFileSync(path.join(f.game(V), 'Minecraft.Windows.exe'), 'utf8'), 'locked');
  ok('after the game: sign-in taken back, RAM disk gone');
  fake('export FAKE_RUN=unowned'); await assert.rejects(b.play(V), /doesn't own/); assert(!fs.existsSync(f.session)); ok('play: says when the account has no licence');
  fake('export FAKE_CODE=5 FAKE_PLAY=1'); await b.play(V); while (b.game) await new Promise((r) => setTimeout(r, 200)); assert.match(b.view().error, /code 5/); ok('play: a crash is reported');
  fake('export FAKE_PLAY=1'); await b.play(V); { const first = b.game.startedAt; assert.equal(b.reopen(true).again, true); while (!b.game || b.game.startedAt === first) await new Promise((r) => setTimeout(r, 50)); assert.equal(b.view().again, false); while (b.game) await new Promise((r) => setTimeout(r, 100)); await new Promise((r) => setTimeout(r, 500)); assert(!b.game && !b.view().error); }
  ok('reopen after quitting: once');
  await b.remove(V); assert(!b.view().versions[0].installed);
  await b.signOut('xbox'); assert(!b.view().xbox); assert.equal(vault.id, 'i'); await b.signOut('store'); assert(!b.view().store); ok('delete a version, sign out');

  if (process.argv.includes('--net')) {
    const real = await store.versions(tools.folders(path.join(tmp, 'net')));
    assert(real.length > 5); console.log('   newest:', real.slice(0, 4).map((x) => x.label).join(', '));
    ok('public version list');
    const mem = { v: null, get() { return this.v; }, set(v) { this.v = v; } }, d = xbox.device(mem);
    const t = await xbox.deviceToken(crypto.createPrivateKey(d.key), d.id); assert(t.Token && t.NotAfter); ok('Xbox accepts our signature');
    const s = await xbox.begin(mem); assert.match(s.code, /^[A-Z0-9]{6,10}$/); console.log('   code page:', s.url); ok('Microsoft issues a sign-in code');
  }
  fs.rmSync(tmp, { recursive: true, force: true });
  console.log(`${n} passed`);
  process.exit(0);
})().catch((e) => { console.error(e); process.exit(1); });
