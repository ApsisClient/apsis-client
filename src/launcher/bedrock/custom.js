// The player's choices for Bedrock: a performance preset, modules that change the game's own settings, and modules that
// are resource packs (pack.js). Applied right before the game starts, while its files are closed; what the player
// changed inside the game is read back when it ends.
const fs = require('node:fs');
const path = require('node:path');
const pack = require('./pack');
const skin = require('./skin');
const keys = require('./keys');
const { dataFolder } = require('./wine');

const most = (n) => ({ most: n }); // lowers a setting that's higher, never raises it
const names = (o) => Object.keys(o).map((id) => ({ id, name: id === 't' || id === 'x' ? id.toUpperCase() : id[0].toUpperCase() + id.slice(1) }));
const colours = names(pack.COLOURS);

// graphics_mode: 0 simple, 1 fancy, 2 Vibrant Visuals. View distance is in blocks (16 = one chunk).
const PRESETS = {
  smooth: { name: 'Smooth', text: 'Fancy graphics, up to 10 chunks. Best for most Macs.', set: { graphics_mode: most(1), gfx_viewdistance: most(160), gfx_msaa: most(1) } },
  fastest: { name: 'Fastest', text: 'Simple graphics, up to 8 chunks, no clouds.', set: { graphics_mode: 0, gfx_viewdistance: most(128), gfx_msaa: most(1), gfx_transparentleaves: 0, gfx_fancyskies: 0, gfx_toggleclouds: 0 } },
  balanced: { name: 'Pretty', text: 'Fancy graphics, up to 16 chunks and smoother edges.', set: { graphics_mode: most(1), gfx_viewdistance: most(256), gfx_msaa: most(2) } },
  game: { name: "Game's own", text: 'Apsis leaves the graphics settings alone.', set: {} },
};

const MODULES = [
  { id: 'fps', group: 'Performance', name: 'FPS counter', text: "Frames per second, with the Mac's own counter. Pick a corner.", options: [{ id: 'bottomleft', name: 'Bottom left' }, { id: 'bottomright', name: 'Bottom right' }, { id: 'topright', name: 'Top right' }, { id: 'topleft', name: 'Top left' }], was: 'bottomleft', env: (at) => ({ MTL_HUD_ENABLED: '1', MTL_HUD_ELEMENTS: 'FPS', MTL_HUD_ALIGNMENT: at, MTL_HUD_SCALE: '0.1' }) },
  { id: 'clock', group: 'Overlay', name: 'Clock', text: 'The time, in a small box you can drag.', live: true },
  { id: 'playtime', group: 'Overlay', name: 'Play time', text: 'How long you have been playing, in the same box.', live: true },
  { id: 'menu', group: 'Look', name: 'Apsis menu', text: 'Apsis title and a starry sky behind the main menu.', on: true },
  { id: 'cleanMenu', group: 'Look', name: 'Clean menu', text: 'Dark glass buttons, without the shop, event advert and yellow text.', on: true },
  { id: 'screens', group: 'Look', name: 'Apsis screens', text: 'Dark violet look for every screen: worlds, settings, inventory, chests, death screen and more.', on: true },
  { id: 'crosshair', group: 'Look', name: 'Crosshair', text: 'A different crosshair shape.', options: names(pack.CROSSHAIRS) },
  { id: 'hotbar', group: 'Look', name: 'Apsis hotbar', text: 'Dark see-through hotbar with a coloured edge.', options: colours },
  { id: 'hearts', group: 'Look', name: 'Heart colour', text: 'Hearts in another colour.', options: colours },
  { id: 'glint', group: 'Look', name: 'Enchantment glint', text: 'Colour of the shine on enchanted things.', options: colours },
  { id: 'cleanChat', group: 'Look', name: 'Clean chat', text: 'No dark box behind chat and other text.', set: { gfx_chat_background_opacity: 0, gfx_hud_text_background_opacity: 0, gfx_actionbar_text_background_opacity: 0 } },
  { id: 'fadedHud', group: 'Look', name: 'See-through HUD', text: 'Fades the hotbar and other parts of the screen.', set: { gfx_interface_opacity: 0.6 } },
  { id: 'hideDoll', group: 'Look', name: 'Hide paper doll', text: 'Removes the little player in the corner.', set: { gfx_hidepaperdoll: 1 } },
  { id: 'hideHand', group: 'Look', name: 'Hide hand', text: 'Hides your hand and what it holds.', set: { gfx_hidehand: 1 } },
  { id: 'fov', group: 'View', name: 'Field of view', text: 'How much you see at once.', options: [70, 80, 90, 100, 110].map((n) => ({ id: String(n), name: String(n) })), key: 'gfx_field_of_view' },
  { id: 'steady', group: 'View', name: 'Steady camera', text: 'No view bobbing, damage tilt, camera shake or distortion.', set: { gfx_viewbobbing: 0, gfx_damagebobbing: 0, camera_shake: 0, screen_distortion: 0 } },
  { id: 'steadyFov', group: 'View', name: 'Steady FOV', text: "Sprinting and potions don't change the field of view.", set: { gfx_field_of_view_toggle: 0 } },
  { id: 'bright', group: 'View', name: 'Brighter', text: "Turns the game's brightness all the way up.", set: { gfx_gamma: 1 } },
  { id: 'lowFire', group: 'World', name: 'Low fire', text: 'Flames sit lower, so you can see while burning.' },
  { id: 'noVignette', group: 'View', name: 'No dark edges', text: 'Removes the dark ring around the screen.', on: true },
  { id: 'noPumpkin', group: 'World', name: 'Clear pumpkin', text: 'No dark overlay when wearing a pumpkin.' },
  { id: 'clearWater', group: 'World', name: 'Clear water', text: 'See further under water.' },
  { id: 'lessFog', group: 'World', name: 'Less fog', text: 'Pushes fog to the edge of your view distance.' },
  { id: 'lightRain', group: 'World', name: 'Light rain', text: 'Fainter rain and snow.' },
  { id: 'clearGlass', group: 'World', name: 'Clear glass', text: 'Removes the streaks from plain glass.' },
  { id: 'noClouds', group: 'World', name: 'No clouds', text: 'Turns clouds off.', set: { gfx_toggleclouds: 0 } },
];

const NAMES = Object.fromEntries(MODULES.map((m) => [m.id, m.name]));

/** Saved choices -> valid ones. A module's value is false, true, or the id of one of its options. */
function clean(saved = {}) {
  const c = { preset: Object.hasOwn(PRESETS, saved.preset) ? saved.preset : 'smooth' };
  for (const m of MODULES) {
    const v = saved[m.id] === true && m.was ? m.was : saved[m.id]; // `was`: from before it had options
    c[m.id] = m.options ? (m.options.some((o) => o.id === v) ? v : false) : typeof v === 'boolean' ? v : m.on === true;
  }
  return c;
}

function change(saved, id, value) {
  const next = { ...clean(saved), [id]: value };
  if (!Object.hasOwn(clean(), id) || clean(next)[id] !== value) throw new Error('Unknown choice.');
  return clean(next);
}

function view(saved, savedKeys) {
  const c = clean(saved), k = keys.clean(savedKeys, NAMES);
  return {
    menuKey: keys.label(k.open),
    preset: c.preset, presets: Object.entries(PRESETS).map(([id, p]) => ({ id, name: p.name, text: p.text })),
    modules: MODULES.map((m) => ({ id: m.id, group: m.group, name: m.name, text: m.text, options: m.options || null, value: c[m.id], key: keys.label(k[m.id]), live: m.live === true, pack: pack.PACKS.some((p) => Object.hasOwn(p.set(false), m.id)) })),
  };
}

/** What a mod's key does: on and off. Mods with options come back with the one used last. */
function flip(saved, id, last = {}) {
  const c = clean(saved), m = MODULES.find((x) => x.id === id);
  if (!m) throw new Error('Unknown mod.');
  const value = c[id] ? false : !m.options ? true : m.options.some((o) => o.id === last[id]) ? last[id] : m.options[0].id;
  return { custom: { ...c, [id]: value }, last: c[id] && m.options ? { ...last, [id]: c[id] } : last, name: m.name, on: value !== false, live: m.live === true };
}

const env = (saved) => { const c = clean(saved); return Object.assign({}, ...MODULES.filter((m) => m.env && c[m.id]).map((m) => m.env(c[m.id]))); };

/** Every game setting the choices ask for. */
function wanted(c) {
  const w = { ...PRESETS[c.preset].set };
  for (const m of MODULES) if (c[m.id]) Object.assign(w, m.set, m.key ? { [m.key]: Number(c[m.id]) } : {});
  return w;
}

const same = (a, b) => a === b || (a !== '' && b !== '' && Math.abs(Number(a) - Number(b)) < 1e-4);

/**
 * Changes only settings the file already has. `memo` remembers what each was before and what Apsis made it, so that
 * turning a module off puts the old value back, and a value changed later inside the game is left alone.
 */
function editOptions(text, want, memo = {}) {
  const next = {}, lines = text.split('\n');
  const at = new Map(lines.map((l, i) => [l.slice(0, l.indexOf(':')), i]));
  const get = (k) => lines[at.get(k)].slice(k.length + 1).replace(/\r$/, '');
  const put = (k, v) => { const i = at.get(k); lines[i] = `${k}:${v}${lines[i].endsWith('\r') ? '\r' : ''}`; };
  for (const k of new Set([...Object.keys(memo), ...Object.keys(want)])) {
    if (!at.has(k)) continue;
    const old = memo[k], now = get(k), ask = want[k] === undefined ? undefined : JSON.stringify(want[k]);
    if (old && old.ask === ask) { next[k] = old; continue; }
    const was = old && same(now, old.set) ? old.was : now; // before Apsis, or what the player chose since
    if (ask === undefined) { put(k, was); continue; }
    const w = want[k], set = typeof w === 'object' ? (Number(was) <= w.most ? was : String(w.most)) : String(w);
    put(k, set);
    next[k] = { was, set, ask };
  }
  return { text: lines.join('\n'), memo: next };
}

const save = (file, body) => { fs.writeFileSync(`${file}.apsis`, body, { mode: 0o600 }); fs.renameSync(`${file}.apsis`, file); };

const readPacks = (file) => { const l = fs.existsSync(file) ? JSON.parse(fs.readFileSync(file, 'utf8') || '[]') : []; if (!Array.isArray(l)) throw new Error('Unexpected pack list.'); return l; };
const read = (f) => { try { return { options: {}, built: {}, lists: {}, ...JSON.parse(fs.readFileSync(path.join(f.root, 'custom.json'), 'utf8')) }; } catch { return { options: {}, built: {}, lists: {} }; } };
const write = (f, memo) => save(path.join(f.root, 'custom.json'), JSON.stringify({ options: memo.options, built: memo.built, lists: memo.lists }));
/** Every player who has settings on this Mac. */
function players(f) {
  const data = dataFolder(f), users = data && path.join(data, 'Users');
  if (!users || !fs.existsSync(users)) return { users: null, all: [] };
  const all = fs.readdirSync(users).map((id) => { const dir = path.join(users, id, 'games', 'com.mojang', 'minecraftpe'); return { id, dir, options: path.join(dir, 'options.txt'), packs: path.join(dir, 'global_resource_packs.json') }; });
  return { users, all: all.filter((p) => fs.existsSync(p.options)) };
}

const skinDir = (f) => path.join(f.root, 'skin');
/** The restyled clone of the game for stage.js, or ''. */
const skinFiles = (f, saved) => { const d = path.join(skinDir(f), 'game'); return clean(saved).screens && fs.existsSync(path.join(skinDir(f), 'made')) ? d : ''; };

/** Answers with a list of problems to tell the player; the game can start either way. */
async function apply(f, version, saved) {
  const { users, all } = players(f), notes = [];
  if (!users) return notes; // the game's own first start makes these folders
  const c = clean(saved), memo = read(f), dir = path.join(users, 'Shared', 'games', 'com.mojang', 'resource_packs');
  try {
    const failed = (await pack.build(f.game(version), version, dir, c, memo.built)).filter((p) => p.get(c));
    if (failed.length) notes.push(`Not possible with this Bedrock version: ${failed.map((p) => p.name).join(', ')}.`);
  } catch (e) { notes.push(`Couldn't update the Apsis packs: ${e.message}`); }
  // The newer screens: a clone of the game folder with recoloured pages, used by stage.js.
  if (!c.screens) fs.rmSync(skinDir(f), { recursive: true, force: true });
  else { try { if (!skin.web(f.game(version), version, skinDir(f))) notes.push("Some screens keep Minecraft's own look with this Bedrock version."); } catch (e) { fs.rmSync(skinDir(f), { recursive: true, force: true }); notes.push(`Couldn't restyle every screen: ${e.message}`); } }
  for (const p of all) {
    try {
      const text = fs.readFileSync(p.options, 'utf8'), r = editOptions(text, wanted(c), memo.options[p.id]);
      if (r.text !== text) {
        const first = path.join(p.dir, 'options.before-apsis.txt');
        if (!fs.existsSync(first)) fs.writeFileSync(first, text);
        save(p.options, r.text);
      }
      memo.options[p.id] = r.memo;
      const now = readPacks(p.packs), next = pack.writeList(now, c, dir);
      if (JSON.stringify(next) !== JSON.stringify(now)) save(p.packs, JSON.stringify(next));
      memo.lists[p.id] = pack.readList(next);
    } catch (e) { notes.push(`Couldn't change the game's settings: ${e.message}`); }
  }
  write(f, memo);
  return notes;
}

/** After a game: the choices, with what the player changed in the game's own menus. */
function pull(f, saved) {
  const memo = read(f), c = clean(saved);
  // The player who just played is the one whose settings were saved last.
  const p = players(f).all.sort((a, b) => fs.statSync(b.options).mtimeMs - fs.statSync(a.options).mtimeMs)[0];
  if (!p) return c;
  try {
    const old = memo.lists[p.id], now = old && pack.readList(readPacks(p.packs));
    for (const x of now ? pack.PACKS : []) if (now[x.id] !== null && now[x.id] !== old[x.id]) Object.assign(c, x.set(now[x.id]));
    if (now) memo.lists[p.id] = now;
    const lines = new Map(fs.readFileSync(p.options, 'utf8').split(/\r?\n/).map((l) => [l.slice(0, l.indexOf(':')), l.slice(l.indexOf(':') + 1)]));
    const did = memo.options[p.id] || {};
    for (const m of MODULES) {
      if (!c[m.id]) continue;
      const moved = Object.keys(m.set || (m.key ? { [m.key]: 1 } : {})).filter((k) => did[k] && lines.has(k) && did[k].ask === JSON.stringify(wanted(c)[k]) && !same(lines.get(k), did[k].set));
      if (moved.length) c[m.id] = m.key ? m.options.find((o) => same(o.id, lines.get(m.key)))?.id || false : false;
    }
    write(f, memo);
  } catch { /* unreadable: keep what Apsis has */ }
  return clean(c);
}

module.exports = { apply, pull, change, flip, view, env, clean, skinFiles, NAMES, editOptions, wanted, MODULES, PRESETS };
