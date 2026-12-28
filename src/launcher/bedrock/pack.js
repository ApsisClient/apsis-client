// Makes the Apsis resource packs for Bedrock on this Mac: one per mod, so each can be switched inside the game too
// (Settings > Global Resources). Colours and shapes are the pack's own options there. Changed textures start from the
// player's own copy of the game, so nothing from the game is shipped with Apsis.
const crypto = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const png = require('./png');
const skin = require('./skin');

const VERSION = [1, 0, 0];
const REV = 1; // raise when the drawings below change
const OLD = '6d1b7c0e-52f4-4c0a-9a53-0c1e7ab5d9f1'; // the single pack Apsis made before
/** The same id on every Mac, made from a name. */
const uuid = (name) => { const h = crypto.createHash('sha1').update(`apsis-bedrock:${name}`).digest(); h[6] = (h[6] & 15) | 80; h[8] = (h[8] & 63) | 128; return h.toString('hex', 0, 16).replace(/^(.{8})(.{4})(.{4})(.{4})(.{12})$/, '$1-$2-$3-$4-$5'); };
const COLOURS = { violet: [143, 107, 255], blue: [91, 140, 255], cyan: [70, 210, 230], green: [80, 210, 120], gold: [246, 180, 60], pink: [255, 110, 190], white: [235, 235, 245] };

// ---- reading the game's files. An archive is: 8 magic bytes, count, version, then 256-byte entries
// (name length, name, offset at 248, size at 252) and the files after them.
const MAGIC = Buffer.from('7d2725b1a0527026', 'hex');
function archive(file) {
  const d = fs.readFileSync(file), out = new Map();
  if (d.length < 16 || !d.subarray(0, 8).equals(MAGIC)) throw new Error('Unknown archive.');
  const count = d.readUInt32LE(8), start = 16 + count * 256;
  if (start > d.length) throw new Error('Damaged archive.');
  for (let at = 16; at < start; at += 256) {
    const from = start + d.readUInt32LE(at + 248), to = from + d.readUInt32LE(at + 252);
    if (d[at] > 247 || to > d.length) throw new Error('Damaged archive.');
    out.set(d.toString('utf8', at + 1, at + 1 + d[at]), d.subarray(from, to));
  }
  return out;
}

/** The game's built-in packs, the one that wins first: newest version, then the base ones. */
function layers(gameDir) {
  const root = path.join(gameDir, 'data', 'resource_packs');
  const num = (n) => n.slice(8).split('.').map(Number);
  const vers = fs.readdirSync(root).filter((n) => /^vanilla_\d+(\.\d+)+$/.test(n)).sort((a, b) => { const x = num(a), y = num(b); for (let i = 0; i < 3; i++) if ((x[i] || 0) !== (y[i] || 0)) return (y[i] || 0) - (x[i] || 0); return 0; });
  return [...vers, 'vanilla', 'vanilla_base'].map((n) => path.join(root, n, '__brarchive'));
}

function reader(gameDir) {
  const all = layers(gameDir), open = new Map();
  const load = (file) => { if (!open.has(file)) open.set(file, fs.existsSync(file) ? archive(file) : null); return open.get(file); };
  return {
    texture(dir, name) {
      for (const l of all) { const b = load(path.join(l, 'textures', `${dir}.brarchive`))?.get(`${name}.png`); if (b) return png.decode(b); }
      throw new Error(`The game has no texture ${dir}/${name}.`);
    },
    ui(name) {
      for (const l of all) { const b = load(path.join(l, 'ui.brarchive'))?.get(name); if (b) return JSON.parse(b); }
      throw new Error(`The game has no screen ${name}.`);
    },
    /** Every texture in a folder: name -> a function that reads it. */
    textures(dir) {
      const out = new Map();
      for (const l of all) for (const [n, b] of load(path.join(l, 'textures', `${dir}.brarchive`)) || []) if (/^[\w-]+\.png$/.test(n) && !out.has(n.slice(0, -4))) out.set(n.slice(0, -4), () => png.decode(b));
      return out;
    },
    /** Every older screen: file name -> its contents. */
    uis() {
      const out = new Map();
      for (const l of all) {
        const more = path.join(l, 'ui'), sets = [['', path.join(l, 'ui.brarchive')], ...(fs.existsSync(more) ? fs.readdirSync(more).filter((n) => /^\w+\.brarchive$/.test(n)).map((n) => [`${n.slice(0, -10)}/`, path.join(more, n)]) : [])];
        for (const [at, file] of sets) for (const [n, b] of load(file) || []) if (/^\w+\.json$/.test(n) && !out.has(at + n)) { try { out.set(at + n, JSON.parse(b)); } catch { /* with comments: left alone */ } }
      }
      return out;
    },
    fogs() {
      const out = new Map();
      for (const l of all) {
        for (const [name, body] of load(path.join(l, 'fogs.brarchive')) || []) {
          let j; try { j = JSON.parse(body); } catch { continue; }
          const id = j['minecraft:fog_settings']?.description?.identifier;
          if (id && !out.has(id)) out.set(id, { name, json: j });
        }
      }
      return out;
    },
  };
}

// ---- drawings
const CROSSHAIRS = {
  dot: (x, y) => (x === 7 || x === 8) && (y === 7 || y === 8),
  small: (x, y) => (x === 7 && y > 4 && y < 10) || (y === 7 && x > 4 && x < 10),
  gap: (x, y) => (x === 7 && y > 1 && y < 13 && Math.abs(y - 7) > 2) || (y === 7 && x > 1 && x < 13 && Math.abs(x - 7) > 2),
  circle: (x, y) => Math.abs(Math.hypot(x - 7, y - 7) - 4.5) < 0.55 || (x === 7 && y === 7),
  t: (x, y) => (y === 7 && x > 2 && x < 12) || (x === 7 && y >= 7 && y < 12),
  x: (x, y) => (x === y || x + y === 14) && x > 3 && x < 11 && x !== 7,
};
const crosshair = (shape) => png.map(png.blank(16, 16), (r, g, b, a, x, y) => (CROSSHAIRS[shape](x, y) ? [255, 255, 255, 255] : [0, 0, 0, 0]));

/** Every frame of the flame moved down, so it covers less of the screen. */
function lowFire(img) {
  const size = img.w, drop = Math.round(size * 0.45), out = png.blank(img.w, img.h);
  for (let y = 0; y < img.h; y++) if (y % size >= drop) img.data.copy(out.data, y * size * 4, (y - drop) * size * 4, (y - drop + 1) * size * 4);
  return out;
}

const bright = (r, g, b) => Math.max(r, g, b) / 255;
const tint = (img, [cr, cg, cb]) => png.map(img, (r, g, b, a) => { const v = bright(r, g, b); return [cr * v, cg * v, cb * v, a]; });
/** Red parts take the colour; black outlines and white shine stay. */
const heart = (img, [cr, cg, cb]) => png.map(img, (r, g, b, a) => { const low = Math.min(g, b), red = r - low; return red < 25 ? [r, g, b, a] : [low + (cr * red) / 255, low + (cg * red) / 255, low + (cb * red) / 255, a]; });

const slot = (img, [cr, cg, cb]) => png.map(img, (r, g, b, a, x, y) => (y === 0 || y === img.h - 1 || img.w === 1 ? [cr, cg, cb, 200] : x === img.w - 1 ? [cr, cg, cb, 70] : [12, 13, 20, 150]));
const picked = (img, [cr, cg, cb]) => png.map(img, (r, g, b, a, x, y) => { const e = Math.min(x, y, img.w - 1 - x, img.h - 1 - y); return e === 1 ? [cr, cg, cb, 255] : e === 0 || e === 2 ? [cr, cg, cb, 110] : [cr, cg, cb, 28]; });

/** A starry violet sky for the main menu, computed by direction so the four sides join without a seam. */
function sky(face, size) {
  const hash = (x, y, z) => { let h = Math.imul(x, 374761393) ^ Math.imul(y, 668265263) ^ Math.imul(z, 1274126177); h = Math.imul(h ^ (h >>> 13), 1103515245); return ((h ^ (h >>> 16)) >>> 0) / 4294967296; };
  const smooth = (t) => t * t * (3 - 2 * t), mix = (a, b, t) => a + (b - a) * t;
  const noise = (x, y, z) => {
    const X = Math.floor(x), Y = Math.floor(y), Z = Math.floor(z), u = smooth(x - X), v = smooth(y - Y), w = smooth(z - Z);
    const e = (dy, dz) => mix(hash(X, Y + dy, Z + dz), hash(X + 1, Y + dy, Z + dz), u);
    return mix(mix(e(0, 0), e(1, 0), v), mix(e(0, 1), e(1, 1), v), w);
  };
  return png.map(png.blank(size, size), (r, g, b, a, px, py) => {
    const s = (2 * (px + 0.5)) / size - 1, t = 1 - (2 * (py + 0.5)) / size;
    const [x, y, z] = [[s, t, 1], [1, t, -s], [-s, t, -1], [-1, t, s], [s, 1, -t], [s, -1, t]][face], l = Math.hypot(x, y, z), d = [x / l, y / l, z / l];
    const cloud = noise(d[0] * 2.2 + 9, d[1] * 2.2 + 5, d[2] * 2.2 + 7) * 0.6 + noise(d[0] * 5 + 30, d[1] * 5 + 30, d[2] * 5 + 30) * 0.3 + noise(d[0] * 11 + 50, d[1] * 11 + 50, d[2] * 11 + 50) * 0.1;
    const glow = Math.max(0, cloud - 0.42) * 2.6 * (1 - Math.abs(d[1]) * 0.7), k = 90, c = d.map((v) => Math.floor(v * k));
    const h = hash(c[0] + 200, c[1] + 200, c[2] + 200), off = Math.hypot(...d.map((v, i) => v * k - c[i] - 0.5));
    const star = h > 0.988 && off < 0.42 ? ((h - 0.988) / 0.012) * 210 * (1 - off / 0.42) + 40 : 0;
    return [9 + glow * 105 + star, 9 + glow * 62 + star, 18 + glow * 200 + star, 255];
  });
}

// ---- the cleaner main menu: same buttons and actions, fewer adverts, dark see-through buttons
const box = (fill, line) => png.map(png.blank(4, 4), (r, g, b, a, x, y) => (y === 0 ? line : fill));
const BUTTONS = {
  apsis_button: box([22, 20, 38, 190], [120, 112, 170, 150]), apsis_button_hover: box([104, 80, 214, 225], [190, 176, 255, 230]), apsis_button_press: box([74, 54, 168, 235], [140, 122, 230, 220]),
  apsis_play: box([112, 84, 232, 235], [196, 180, 255, 240]), apsis_play_hover: box([134, 106, 250, 245], [220, 208, 255, 250]),
};
const look = (plain, hover) => ({ $default_button_texture: `textures/ui/${plain}`, $hover_button_texture: `textures/ui/${hover}`, $pressed_button_texture: 'textures/ui/apsis_button_press' });
const white = [1, 1, 1], edge = [0.16, 0.14, 0.28];
/** Set on a whole screen; every button in it takes these. */
const STYLE = {
  ...look('apsis_button', 'apsis_button_hover'), $light_button_default_text_color: [0.92, 0.92, 1], $light_button_hover_text_color: white, $light_button_pressed_text_color: white,
  $light_glyph_default_color: [0.92, 0.92, 1], $light_glyph_hover_color: white, $light_border_default_color: edge, $light_border_hover_color: [0.75, 0.68, 1], $light_border_pressed_color: [0.75, 0.68, 1],
  $dark_border_default_color: edge, $dark_border_hover_color: [0.75, 0.68, 1],
};
const nameOf = (control) => Object.keys(control)[0];
function cleanMenu(on, game, put) {
  const start = game.ui('start_screen.json');
  for (const [n, img] of Object.entries(BUTTONS)) { put(`textures/ui/${n}.png`, img); put(`textures/ui/${n}.json`, Buffer.from('{"nineslice_size":1,"base_size":[4,4]}')); }
  // Take the shop row out of the game's own list of rows, whatever else this version has in it.
  const main = start.main_buttons_panel, rows = main.controls[0].stacked_rows.controls, shop = rows.filter((c) => nameOf(c).startsWith('store@'));
  if (!shop.length || !rows.some((c) => nameOf(c).startsWith('play@'))) throw new Error('Different menu.');
  main.controls[0].stacked_rows.controls = rows.filter((c) => !shop.includes(c));
  const plain = (n) => { for (const c of start[n].controls) if (c.label_background) c.label_background.alpha = 0; return { controls: start[n].controls }; };
  put('ui/start_screen.json', Buffer.from(JSON.stringify({
    namespace: 'start', start_screen_content: STYLE, main_buttons_panel: { controls: main.controls },
    play_button: look('apsis_play', 'apsis_play_hover'), realms_button: look('apsis_button', 'apsis_button_hover'),
    gathering_panel: { ignored: true }, copyright: plain('copyright'), version: plain('version'),
  })));
  put('ui/ui_art_assets_common.json', Buffer.from(JSON.stringify({ namespace: 'common_art', splash_text: { ignored: true, visible: false } })));
  put('ui/pause_screen.json', Buffer.from(JSON.stringify({ namespace: 'pause', pause_screen_content: STYLE, return_to_game_button: look('apsis_play', 'apsis_play_hover') })));
}

function fog(kind, game, put) {
  for (const { name, json } of game.fogs().values()) {
    const d = json['minecraft:fog_settings'].distance;
    if (!d || !/^[\w.-]+\.json$/.test(name)) continue;
    if (kind !== 'far' && d.water) Object.assign(d.water, { fog_start: 0, fog_end: Math.max(60, d.water.render_distance_type === 'fixed' ? d.water.fog_end || 0 : 0), render_distance_type: 'fixed' });
    if (kind !== 'water' && d.air) Object.assign(d.air, { fog_start: 0.95, fog_end: 1, render_distance_type: 'render' });
    put(`fogs/${name}`, Buffer.from(JSON.stringify(json)));
  }
}

const cap = (id) => (id.length === 1 ? id.toUpperCase() : id[0].toUpperCase() + id.slice(1));
const list = (o) => Object.fromEntries(Object.keys(o).map((id) => [id, cap(id)]));
const heartNames = ['heart', 'heart_half', 'heart_flash', 'heart_flash_half'];
/** make(value, game, put): put(file name, picture or bytes). `options` are the values a player can pick between. */
const PACKS = [
  { id: 'cleanMenu', name: 'Clean menu', make: cleanMenu },
  { id: 'screens', name: 'Apsis screens', rev: skin.REV, make: skin.screens },
  { id: 'menu', name: 'Apsis menu', async make(on, game, put) {
    put('textures/ui/title.png', fs.readFileSync(path.join(__dirname, 'title.png')));
    for (let i = 0; i < 6; i++) { put(`textures/ui/panorama_${i}.png`, sky(i, 512)); await new Promise(setImmediate); }
  } },
  { id: 'crosshair', name: 'Crosshair', options: list(CROSSHAIRS), make: (shape, game, put) => put('textures/ui/cross_hair.png', crosshair(shape)) },
  { id: 'hotbar', name: 'Hotbar', options: list(COLOURS), make(colour, game, put) {
    for (const n of [...Array(9).keys()].map((i) => `hotbar_${i}`).concat('hotbar_start_cap', 'hotbar_end_cap')) put(`textures/ui/${n}.png`, slot(game.texture('ui', n), COLOURS[colour]));
    put('textures/ui/selected_hotbar_slot.png', picked(game.texture('ui', 'selected_hotbar_slot'), COLOURS[colour]));
  } },
  { id: 'hearts', name: 'Hearts', options: list(COLOURS), make(colour, game, put) { for (const n of heartNames) put(`textures/ui/${n}.png`, heart(game.texture('ui', n), COLOURS[colour])); } },
  { id: 'glint', name: 'Enchantment glint', options: list(COLOURS), make(colour, game, put) { for (const n of ['enchanted_item_glint', 'enchanted_actor_glint']) put(`textures/misc/${n}.png`, tint(game.texture('misc', n), COLOURS[colour])); } },
  { id: 'lowFire', name: 'Low fire', make(on, game, put) { for (const n of ['fire_0', 'fire_1']) put(`textures/blocks/${n}.png`, lowFire(game.texture('blocks', n))); } },
  { id: 'noVignette', name: 'No dark edges', make(on, game, put) {
    const hud = game.ui('hud_screen.json');
    if (!hud.vignette_renderer) throw new Error('Different screen.');
    put('ui/hud_screen.json', Buffer.from(JSON.stringify({ namespace: hud.namespace, vignette_renderer: { ignored: true } })));
  } },
  { id: 'noPumpkin', name: 'Clear pumpkin', make: (on, game, put) => put('textures/misc/pumpkinblur.png', png.blank(16, 16)) },
  { id: 'fog', name: 'Water and fog', options: { water: 'Clear water', far: 'Less fog', both: 'Clear water and less fog' }, make: fog,
    get: (c) => (c.clearWater ? (c.lessFog ? 'both' : 'water') : c.lessFog ? 'far' : false), set: (v) => ({ clearWater: v === 'water' || v === 'both', lessFog: v === 'far' || v === 'both' }) },
  { id: 'lightRain', name: 'Light rain', make(on, game, put) { put('textures/environment/weather.png', png.map(game.texture('environment', 'weather'), (r, g, b, a) => [r, g, b, a * 0.3])); } },
  { id: 'clearGlass', name: 'Clear glass', make(on, game, put) { put('textures/blocks/glass.png', png.map(game.texture('blocks', 'glass'), (r, g, b, a, x, y) => (x % 15 && y % 15 ? [r, g, b, 0] : [r, g, b, a]))); } },
];
for (const p of PACKS) { p.uuid = uuid(p.id); p.get ||= (c) => c[p.id]; p.set ||= (v) => ({ [p.id]: v }); }

const folder = (dir, p) => path.join(dir, `Apsis-${p.id}`);
/** Which pack a folder holds, or ''. */
function owner(dir) { try { return JSON.parse(fs.readFileSync(path.join(dir, 'manifest.json'), 'utf8')).header.uuid; } catch { return ''; } }
/** Deletes a pack folder, but only if it is ours. */
function drop(dir, id) {
  if (!fs.existsSync(dir)) return;
  if (owner(dir) !== id) throw new Error(`Another pack is using the folder ${path.basename(dir)}.`);
  fs.rmSync(dir, { recursive: true });
}

/**
 * Makes every pack that is missing or out of date in `dir`; `built` remembers what is there. All of them are installed,
 * also the ones that are off, so they can be turned on inside the game.
 */
async function build(gameDir, version, dir, choices, built) {
  const game = reader(gameDir), failed = [];
  drop(path.join(dir, 'ApsisClient'), OLD);
  for (const p of PACKS) {
    const at = folder(dir, p), chosen = p.options ? p.get(choices) || Object.keys(p.options)[0] : true, want = JSON.stringify([REV, version, chosen, ...(p.rev ? [p.rev] : [])]);
    if (built[p.id] === want && owner(at) === p.uuid) continue;
    const files = new Map(), fill = (prefix) => (name, x) => files.set(prefix + name, Buffer.isBuffer(x) ? x : png.encode(x));
    try {
      await p.make(chosen, game, fill(''));
      for (const v of Object.keys(p.options || {})) await p.make(v, game, fill(`subpacks/${v}/`));
      files.set('pack_icon.png', fs.readFileSync(path.join(__dirname, 'pack_icon.png')));
      files.set('manifest.json', Buffer.from(JSON.stringify({
        format_version: 2,
        header: { name: `Apsis: ${p.name}`, description: p.options ? 'Pick one with the gear.' : 'From Apsis Client.', uuid: p.uuid, version: VERSION, min_engine_version: [1, 21, 0] },
        modules: [{ type: 'resources', uuid: uuid(`${p.id}/module`), version: VERSION }],
        ...(p.options && { subpacks: Object.entries(p.options).map(([folder_name, name]) => ({ folder_name, name, memory_tier: 1 })) }),
      }, null, 2)));
      const next = path.join(path.dirname(dir), `.apsis-new-${p.id}`);
      fs.rmSync(next, { recursive: true, force: true });
      for (const [name, body] of files) { const f = path.join(next, name); fs.mkdirSync(path.dirname(f), { recursive: true }); fs.writeFileSync(f, body); }
      drop(at, p.uuid);
      fs.mkdirSync(dir, { recursive: true });
      fs.renameSync(next, at);
      built[p.id] = want;
    } catch { failed.push(p); delete built[p.id]; }
  }
  return failed;
}

/** The list of packs that are on for every world -> what each of ours is set to. */
function readList(entries) {
  return Object.fromEntries(PACKS.map((p) => { const e = entries.find((x) => x?.pack_id === p.uuid); return [p.id, !e ? false : !p.options ? true : Object.hasOwn(p.options, e.subpack) ? e.subpack : null]; }));
}
/** Ours first, then the player's other packs as they were. */
function writeList(entries, choices, dir) {
  const ours = new Set([OLD, ...PACKS.map((p) => p.uuid)]);
  const on = PACKS.filter((p) => p.get(choices) && owner(folder(dir, p)) === p.uuid);
  return [...on.map((p) => ({ pack_id: p.uuid, version: VERSION, ...(p.options && { subpack: p.get(choices) }) })), ...entries.filter((x) => !ours.has(x?.pack_id))];
}

module.exports = { build, readList, writeList, archive, reader, folder, PACKS, COLOURS, CROSSHAIRS, sky };
