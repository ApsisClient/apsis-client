// Makes the Apsis resource pack for Bedrock on this Mac. Changed textures start from the player's own copy of the
// game, so nothing from the game is shipped with Apsis.
const fs = require('node:fs');
const path = require('node:path');
const png = require('./png');

const UUID = '6d1b7c0e-52f4-4c0a-9a53-0c1e7ab5d9f1', MODULE = 'b3a9a6de-7c0e-4b5d-8f27-51f3f2c84a60', VERSION = [1, 0, 0];
const REV = 1; // raise when the drawings below change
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

/** What each choice puts in the pack: file name -> contents. */
const MAKERS = {
  async menu(on, game, put) {
    put('textures/ui/title.png', fs.readFileSync(path.join(__dirname, 'title.png')));
    for (let i = 0; i < 6; i++) { put(`textures/ui/panorama_${i}.png`, sky(i, 512)); await new Promise(setImmediate); }
  },
  crosshair: (shape, game, put) => put('textures/ui/cross_hair.png', crosshair(shape)),
  hotbar(colour, game, put) {
    for (const n of [...Array(9).keys()].map((i) => `hotbar_${i}`).concat('hotbar_start_cap', 'hotbar_end_cap')) put(`textures/ui/${n}.png`, slot(game.texture('ui', n), COLOURS[colour]));
    put('textures/ui/selected_hotbar_slot.png', picked(game.texture('ui', 'selected_hotbar_slot'), COLOURS[colour]));
  },
  hearts(colour, game, put) { for (const n of ['heart', 'heart_half', 'heart_flash', 'heart_flash_half']) put(`textures/ui/${n}.png`, heart(game.texture('ui', n), COLOURS[colour])); },
  glint(colour, game, put) { for (const n of ['enchanted_item_glint', 'enchanted_actor_glint']) put(`textures/misc/${n}.png`, tint(game.texture('misc', n), COLOURS[colour])); },
  lowFire(on, game, put) { for (const n of ['fire_0', 'fire_1']) put(`textures/blocks/${n}.png`, lowFire(game.texture('blocks', n))); },
  clearGlass(on, game, put) { put('textures/blocks/glass.png', png.map(game.texture('blocks', 'glass'), (r, g, b, a, x, y) => (x % 15 && y % 15 ? [r, g, b, 0] : [r, g, b, a]))); },
  noPumpkin: (on, game, put) => put('textures/misc/pumpkinblur.png', png.blank(16, 16)),
  lightRain(on, game, put) { put('textures/environment/weather.png', png.map(game.texture('environment', 'weather'), (r, g, b, a) => [r, g, b, a * 0.3])); },
};
const FOG = {
  clearWater(d) { if (d.water) Object.assign(d.water, { fog_start: 0, fog_end: Math.max(60, d.water.render_distance_type === 'fixed' ? d.water.fog_end || 0 : 0), render_distance_type: 'fixed' }); },
  lessFog(d) { if (d.air) Object.assign(d.air, { fog_start: 0.95, fog_end: 1, render_distance_type: 'render' }); },
};
const PARTS = [...Object.keys(MAKERS), ...Object.keys(FOG)];

/** Writes the pack to `dir`. A part that this game version doesn't support is left out and named in the answer. */
async function build(gameDir, dir, choices) {
  const files = new Map(), skipped = [], game = reader(gameDir);
  for (const [id, make] of Object.entries(MAKERS)) {
    if (!choices[id]) continue;
    const mine = new Map();
    try { await make(choices[id], game, (name, x) => mine.set(name, Buffer.isBuffer(x) ? x : png.encode(x))); mine.forEach((v, k) => files.set(k, v)); } catch { skipped.push(id); }
  }
  const fog = Object.keys(FOG).filter((id) => choices[id]);
  if (fog.length) {
    try {
      for (const { name, json } of game.fogs().values()) {
        const d = json['minecraft:fog_settings'].distance;
        if (!d || !/^[\w.-]+\.json$/.test(name)) continue;
        for (const id of fog) FOG[id](d);
        files.set(`fogs/${name}`, Buffer.from(JSON.stringify(json)));
      }
    } catch { skipped.push(...fog); }
  }
  files.set('pack_icon.png', fs.readFileSync(path.join(__dirname, 'pack_icon.png')));
  files.set('manifest.json', Buffer.from(JSON.stringify({
    format_version: 2,
    header: { name: 'Apsis Client', description: 'Made by Apsis from your choices in Mods > Bedrock.', uuid: UUID, version: VERSION, min_engine_version: [1, 21, 0] },
    modules: [{ type: 'resources', uuid: MODULE, version: VERSION }],
  }, null, 2)));
  const next = `${dir}.new`;
  fs.rmSync(next, { recursive: true, force: true });
  for (const [name, body] of files) { const at = path.join(next, name); fs.mkdirSync(path.dirname(at), { recursive: true }); fs.writeFileSync(at, body); }
  drop(dir);
  fs.renameSync(next, dir);
  return skipped;
}

/** Deletes the pack folder, but only if it is ours. */
function drop(dir) {
  if (!fs.existsSync(dir)) return;
  let id = '';
  try { id = JSON.parse(fs.readFileSync(path.join(dir, 'manifest.json'), 'utf8')).header.uuid; } catch { /* not ours */ }
  if (id !== UUID) throw new Error("Another pack is using Apsis's pack folder.");
  fs.rmSync(dir, { recursive: true });
}

module.exports = { build, drop, archive, reader, UUID, VERSION, REV, PARTS, COLOURS, CROSSHAIRS, sky };
