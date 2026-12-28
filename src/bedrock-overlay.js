// Windows over Bedrock: the mod menu (⌘⇧B) and the clock / play time box. They exist only while the game runs.
const { BrowserWindow, screen } = require('electron');
const path = require('node:path');

const PANEL = {
  frame: false, transparent: true, resizable: false, minimizable: false, maximizable: false, fullscreenable: false, hasShadow: false, skipTaskbar: true,
  type: 'panel', show: false, // a panel takes clicks without making Apsis the active app
};

class BedrockOverlay {
  constructor({ renderer, webPrefs, config }) { Object.assign(this, { renderer, webPrefs, config, menu: null, hud: null }); }

  open(file, bounds) {
    const w = new BrowserWindow({ ...bounds, ...PANEL, webPreferences: this.webPrefs });
    w.setAlwaysOnTop(true, 'screen-saver');
    w.setVisibleOnAllWorkspaces(true, { visibleOnFullScreen: true });
    w.loadFile(path.join(this.renderer, file));
    return w;
  }

  windows() { return [this.menu, this.hud].filter((w) => w && !w.isDestroyed()); }

  /** Follows the game: s is the Bedrock state. */
  update(s) {
    if (!s.game) { for (const w of this.windows()) w.destroy(); this.menu = this.hud = null; return; }
    const on = s.custom.modules.some((m) => m.live && m.value);
    if (on && !this.hud) {
      const { workArea: a } = screen.getPrimaryDisplay(), at = this.config.get().overlay;
      const seen = at && screen.getAllDisplays().some(({ bounds: b }) => at.x >= b.x && at.x < b.x + b.width - 40 && at.y >= b.y && at.y < b.y + b.height - 20);
      const hud = this.hud = this.open('bedhud.html', { width: 260, height: 48, x: seen ? at.x : a.x + 16, y: seen ? at.y : a.y + 44 });
      hud.once('ready-to-show', () => { if (!hud.isDestroyed()) hud.showInactive(); });
      hud.on('moved', () => { const { x, y } = hud.getBounds(); this.config.set({ overlay: { x, y } }); });
    } else if (!on && this.hud) { this.hud.destroy(); this.hud = null; }
  }

  toggleMenu() {
    if (this.menu?.isVisible()) return this.closeMenu();
    const { workArea: a } = screen.getDisplayNearestPoint(screen.getCursorScreenPoint()), width = Math.min(820, a.width - 40), height = Math.min(640, a.height - 40);
    const bounds = { width, height, x: Math.round(a.x + (a.width - width) / 2), y: Math.round(a.y + (a.height - height) / 2) };
    if (this.menu) { this.menu.setBounds(bounds); this.menu.show(); this.menu.focus(); return; }
    const menu = this.menu = this.open('bedmenu.html', bounds);
    menu.once('ready-to-show', () => { if (!menu.isDestroyed()) { menu.show(); menu.focus(); } });
  }

  /** Closed, not hidden: it gives its memory back to the game. */
  closeMenu() { this.menu?.destroy(); this.menu = null; }
}

module.exports = { BedrockOverlay };
