// The Apsis look for Bedrock's own screens. The game draws them in two ways: older ones from resource packs (the
// "Apsis screens" pack below) and newer ones from web pages in data/gui. For those, the game runs from a clone of its folder in which the pages are
// recoloured. macOS clones share their contents with the original, so this takes hardly any space, and the downloaded
// game stays as it is. (Swapping single files isn't enough: the game follows links back to the real folder.)
const { execFileSync } = require('node:child_process');
const fs = require('node:fs');
const path = require('node:path');
const png = require('./png');

const REV = 2; // raise when the colours or lists below change
const WEB = path.join('data', 'gui', 'dist', 'hbui');

// ---- colours, 0 to 255
const spread = (r, g, b) => Math.max(r, g, b) - Math.min(r, g, b);
const isGrey = (r, g, b) => spread(r, g, b) < 16;
const isGreen = (r, g, b) => g > r * 1.12 && g > b * 1.12 && !isGrey(r, g, b);
/** Greys lean to violet, the darker the more; white stays white. */
const lean = (v) => { const k = 1 - v / 255; return [v * (1 - 0.12 * k), v * (1 - 0.2 * k), v * (1 + 0.4 * k)]; };
/** Greens become violet and never lighter than they were, so white text on them stays readable. */
const violet = (r, g, b) => { const v = Math.max(r, g, b) / 255, s = Math.min(1, spread(r, g, b) / Math.max(1, Math.max(r, g, b)) / 0.7), mix = (c) => 255 * v * (1 - s + s * c); return [mix(0.72), mix(0.55), Math.min(255, mix(1.45))]; };
const tint = (r, g, b) => (isGrey(r, g, b) ? lean((r + g + b) / 3) : isGreen(r, g, b) ? violet(r, g, b) : [r, g, b]);
/** Light boxes and buttons turn dark; their lighter and darker edges stay in order. */
const dark = (r, g, b) => (isGrey(r, g, b) ? lean(18 + ((r + g + b) / 3) * 0.2) : tint(r, g, b));
/** Slots sit deeper than the box around them, buttons stand out from it. */
const deep = (r, g, b) => (isGrey(r, g, b) ? lean(6 + ((r + g + b) / 3) * 0.15) : tint(r, g, b));
const raised = (r, g, b) => (isGrey(r, g, b) ? lean(34 + ((r + g + b) / 3) * 0.24) : tint(r, g, b));
/** Dark symbols on boxes that are now dark. */
const light = (r, g, b) => (isGrey(r, g, b) ? lean(230 - ((r + g + b) / 3) * 0.6) : tint(r, g, b));
const paint = (img, how) => png.map(img, (r, g, b, a) => [...how(r, g, b), a]);

// ---- the web pages
const PARTS = /^(realms_)?pressable|^button(Default|Disabled|Hovered|Pressed)-|^(baseTextField|text_field|text_box|listItem|tabBar|detailed-card|container_|item_slot|output_slot|recipe_slot|recipe_book_(tab|button|toggle)|scroll|progress_bar|bubble_|calloutBanner|filterBar|label_bg|tooltip-|viewport_bg|neutral-elevated|image-tab-pane|pack-list-stripe|bundle_(panel|item_slot)_default|keyboard_button_fill|outline_sharp)/;
/** Coloured boxes, copper and the like say which block it is. */
const KEEP = /shulker_box_(?!default)|copper_chest/;
const isPart = (n) => PARTS.test(n) && !KEEP.test(n);
const hex = (c) => `#${c.map((v) => Math.max(0, Math.min(255, Math.round(v))).toString(16).padStart(2, '0')).join('')}`;

function css(text) {
  // "Good news" green keeps its meaning, so those settings are left out.
  const out = text.replace(/(--[\w-]*Sentiment[\w-]*:[^;}]*)|#([0-9a-fA-F]{8}|[0-9a-fA-F]{6}|[0-9a-fA-F]{3})(?![0-9a-zA-Z_-])|rgba?\((\d+),\s*(\d+),\s*(\d+)/g, (all, keep, h, r, g, b) => {
    if (keep) return all;
    if (h) { const f = h.length === 3 ? [...h].map((x) => x + x).join('') : h; return hex(tint(...[0, 2, 4].map((i) => parseInt(f.slice(i, i + 2), 16)))) + f.slice(6); }
    return `${all.slice(0, all.indexOf('('))}(${tint(+r, +g, +b).map((v) => Math.min(255, Math.round(v))).join(',')}`;
  });
  // The game has its own dark boxes for some screens. Make them the usual ones.
  const own = /\.gameplay \.dark\{([^{}]*)\}/.exec(out);
  return own ? `${out}.gameplay{${own[1]}}` : out;
}

/** Makes `out`/game, the restyled clone of the game folder. Answers false if this version has other pages. */
function web(gameDir, version, out) {
  const from = path.join(gameDir, WEB), mark = path.join(out, 'made'), want = JSON.stringify([REV, version]);
  try { if (fs.readFileSync(mark, 'utf8') === want) return true; } catch { /* not made yet */ }
  fs.rmSync(out, { recursive: true, force: true });
  const game = path.join(out, 'game');
  const names = fs.existsSync(from) ? fs.readdirSync(from) : [], themes = names.filter((n) => /^[\w.-]+\.css$/.test(n) && !n.startsWith('editor'));
  if (!themes.some((n) => n.startsWith('menus-theme'))) return false;
  // -c clones. Both folders are in Apsis's own data folder, so on the same disk.
  fs.mkdirSync(out, { recursive: true });
  execFileSync('/bin/cp', ['-c', '-R', `${fs.realpathSync(gameDir)}`, game], { stdio: 'ignore' });
  for (const n of fs.readdirSync(game)) if (n.startsWith('.xodus')) fs.rmSync(path.join(game, n), { recursive: true, force: true });
  const put = (rel, body) => { const f = path.join(game, WEB, rel); fs.rmSync(f, { force: true }); fs.writeFileSync(f, body); };
  for (const n of themes) put(n, css(fs.readFileSync(path.join(from, n), 'utf8')));
  for (const n of fs.readdirSync(path.join(from, 'assets'))) if (n.endsWith('.png') && isPart(n)) { try { put(`assets/${n}`, png.encode(paint(png.decode(fs.readFileSync(path.join(from, 'assets', n))), tint))); } catch { /* stays as it is */ } }
  for (const sheet of names.includes('atlas.json') ? JSON.parse(fs.readFileSync(path.join(from, 'atlas.json'), 'utf8')) : []) {
    const file = path.basename(sheet.name), img = png.decode(fs.readFileSync(path.join(from, file)));
    for (const [name, at] of Object.entries(sheet.coordinates)) {
      if (!isPart(path.basename(name))) continue;
      for (let y = at.y; y < Math.min(img.h, at.y + at.height); y++) for (let x = at.x; x < Math.min(img.w, at.x + at.width); x++) {
        const p = (y * img.w + x) * 4;
        tint(img.data[p], img.data[p + 1], img.data[p + 2]).forEach((v, k) => { img.data[p + k] = Math.max(0, Math.min(255, Math.round(v))); });
      }
    }
    put(file, png.encode(img));
  }
  fs.writeFileSync(mark, want);
  return true;
}

// ---- the older screens
const BOXES = /^(dialog_background_|background_panel$|background_image$|recipe_back_panel$|cell_image_(normal|invert|darkgrey|lock)$|item_cell$|button_borderless_(light|lightpressednohover|imagelesshoverbg)$|button_border_light|NormalButton|pocket_button_|pocket_tab_|Tab(Left|Right|Top)(Front|Back)|recipe_book_(button_borderless_light|button_borderless_lightpressednohover|light_button|light_button_pressed|group_bg|item_bg|pane_bg)$|Scroll(Box|GutterWithBG)$|beacon_(button_default|button_pressed|default_button_pocket|selected_button_pocket)$|header_bar|dialog_(divider|indent_horiz)$|disabledButtonNoBorder$|horizontal_divider$|mob_effect_background$|hollowbanner$|player_preview_border$|crafter_item_border$)/;
const SYMBOLS = /^((close|how_to_play|back)_button_default(_compact)?|legacy_pocket_close_button_default|chevron_(new_)?grey_\w+|empty_(armor|horse|llama|nautilus)_slot_\w+)$/;
const SLOTS = /^(cell_image_|item_cell$|crafter_item_border$|recipe_book_item_bg$)/;
const BUTTONS = /^(button_borderless_light$|button_border_light|NormalButton|pocket_button_|recipe_book_(button_borderless_)?light|beacon_(button_default|default_button)|Tab\w*Front)/;
const TINTED = /^(Banners|BannersLight|DarkBannerNoBorder|MainBannersHover|HowToPlayDivider|ScrollHandle|ScrollRail|XTab|banners_no_border|banners_no_border_dark_hover|button_borderless_(dark|darkhover|darkpressed|darkpressednohover|lighthover|lightpressed)|button_border_dark|button_inside_dark|beacon_button_(hover|locked)|recipe_book_\w+|disabledButton|dropDownHoverBG|dropdown_background|dressing_room_banner|edit_box_indent|edit_box_indent_hover|effect_background|gameTipBorder|greyBorder|highlight_slot|legacybanner|normal_\w+|normal_stroke_button|progress_bar_\w+|radio_\w+|radiobox_\w+|checkbox_\w+|checkboxUnFilled|toggle_(on|off)\w*|common-classic_\w+|default_indent|control_gray|menubackground|tooltip_\w+|slider_\w+|screen_background|text_label_box|toolbar_background|underline_focus|world_screenshot_focus_border|experience(barfull|barempty|nub)|craft_toggle_\w+|furnace_toggle_\w+)$/;
/** Text and symbol colours that sat on light boxes. */
const TEXT = /^\$(light_(button|toggle)_\w*text_color|(pocket_)?title_text_color|tab_checked_\w*text_color|tab_\w*glyph_color|dark_body_text_color|light_glyph_\w*color|smithing_table_cost_fail_text_color)$/;
const LOCAL = /(^|[_$])(text|glyph|default)_color(\|default)?$|^color$/;
const INK = [0.9, 0.9, 1];
const isDark = (v) => Array.isArray(v) && v.length >= 3 && v.every((x) => typeof x === 'number') && Math.max(...v.slice(0, 3)) < 0.45;
const isInk = (v) => isDark(v) && v[0] === 0.3 && v[1] === 0.3 && v[2] === 0.3;
/** The same screen part with its dark grey text made light, or null when it has none. */
function relight(o) {
  if (Array.isArray(o)) { const l = o.map(relight); return l.some(Boolean) ? o.map((x, i) => l[i] || x) : null; }
  if (!o || typeof o !== 'object') return null;
  let any = null;
  for (const [k, v] of Object.entries(o)) { const n = LOCAL.test(k) && isInk(v) ? INK : relight(v); if (n) (any ||= { ...o })[k] = n; }
  return any;
}

function screens(on, game, put) {
  let n = 0;
  for (const [name, read] of game.textures('ui')) {
    const how = SYMBOLS.test(name) ? light : BOXES.test(name) ? (SLOTS.test(name) ? deep : BUTTONS.test(name) ? raised : dark) : TINTED.test(name) ? tint : null;
    if (!how) continue;
    try { put(`textures/ui/${name}.png`, paint(read(), how)); n++; } catch { /* another kind of picture: stays as it is */ }
  }
  const all = game.uis(), vars = all.get('_global_variables.json');
  if (!n || !vars) throw new Error('Different screens.');
  put('ui/_global_variables.json', Buffer.from(JSON.stringify(Object.fromEntries(Object.entries(vars).filter(([k, v]) => TEXT.test(k) && isDark(v)).map(([k]) => [k, INK])))));
  for (const [file, screen] of all) {
    if (file.startsWith('_') || !screen.namespace) continue;
    const parts = {};
    for (const [part, body] of Object.entries(screen)) {
      const next = relight(body);
      if (next) parts[part.split('@')[0]] = Object.fromEntries(Object.entries(next).filter(([k, v]) => v !== body[k]));
    }
    if (Object.keys(parts).length) put(`ui/${file}`, Buffer.from(JSON.stringify({ namespace: screen.namespace, ...parts })));
  }
}

module.exports = { web, css, screens, tint, dark, light, relight, REV, PARTS };
