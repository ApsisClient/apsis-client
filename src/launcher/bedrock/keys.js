// Keys the player sets for Bedrock mods. They work while the game runs. A key is written the way Electron names it,
// for example "F6" or "Alt+Shift+K". `open` opens the mod menu.
const MENU = 'CommandOrControl+Shift+B';
const MODS = ['CommandOrControl', 'Control', 'Alt', 'Shift'];
const KEY = /^(F([1-9]|1\d|20)|[A-Z0-9]|Up|Down|Left|Right|Space|Home|End|PageUp|PageDown|Insert|Delete|[-=[\]\\;',./`])$/;
// The Mac's own, or needed in the game: quit, hide, close, switch window, copy, paste, undo, screenshots...
const TAKEN = new Set([...'QHWMCVXZA,`'].map((k) => `CommandOrControl+${k}`).concat(['CommandOrControl+Space', 'CommandOrControl+Shift+3', 'CommandOrControl+Shift+4', 'CommandOrControl+Shift+5', 'CommandOrControl+Alt+Escape', 'CommandOrControl+Shift+Q', 'Control+Up', 'Control+Down', 'Control+Left', 'Control+Right', 'Control+Space']));
// Bedrock and Minecraft use these F keys themselves.
const GAME = new Set(['F1', 'F2', 'F3', 'F5', 'F11']);

/** In a fixed order, or an error that says what's wrong. */
function check(text) {
  const parts = String(text).split('+'), key = parts.pop(), mods = MODS.filter((m) => parts.includes(m));
  if (!KEY.test(key) || mods.length !== parts.length) throw new Error("That key can't be used. Try F6 to F10, or ⌥ with a letter.");
  if (!/^F\d/.test(key) && !mods.some((m) => m !== 'Shift')) throw new Error('Add ⌘, ⌃ or ⌥, or use F6 to F10. A plain key would also go off while you move or chat.');
  const out = [...mods, key].join('+');
  if (TAKEN.has(out)) throw new Error(`${label(out)} is used by your Mac. Pick another.`);
  if (!mods.length && GAME.has(key)) throw new Error(`${key} is used by Minecraft. Pick another.`);
  return out;
}

const SIGNS = { Control: '⌃', Alt: '⌥', Shift: '⇧', CommandOrControl: '⌘' };
const NAMES = { Up: '↑', Down: '↓', Left: '←', Right: '→' };
const label = (text) => { if (!text) return ''; const p = text.split('+'), k = p.pop(); return Object.keys(SIGNS).filter((m) => p.includes(m)).map((m) => SIGNS[m]).join('') + (NAMES[k] || k); };

/** Saved keys -> valid ones, for mods that exist. `names`: id -> name. */
function clean(saved, names) {
  const out = {}, used = new Set();
  for (const [id, v] of Object.entries({ open: MENU, ...saved })) {
    if (id !== 'open' && !Object.hasOwn(names, id)) continue;
    try { const k = check(v); if (!used.has(k)) { used.add(k); out[id] = k; } } catch { /* dropped */ }
  }
  out.open ||= MENU;
  return out;
}

/** `reserved`: keys Apsis itself uses, text -> what for. An empty key takes it away; the menu then gets its first one back. */
function set(saved, id, text, names, reserved = {}) {
  if (id !== 'open' && !Object.hasOwn(names, id)) throw new Error('Unknown mod.');
  const now = clean(saved, names), next = { ...now };
  delete next[id];
  if (!text && id !== 'open') return next;
  const key = text ? check(text) : MENU, other = Object.keys(next).find((x) => next[x] === key);
  if (other) throw new Error(`${label(key)} is already used for ${other === 'open' ? 'the mod menu' : names[other]}.`);
  if (reserved[key]) throw new Error(`${label(key)} is already used for ${reserved[key]}.`);
  return { ...next, [id]: key };
}

module.exports = { set, clean, check, label, MENU };
