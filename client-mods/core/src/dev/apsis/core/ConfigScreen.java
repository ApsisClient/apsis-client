package dev.apsis.core;

import java.util.ArrayList;
import java.util.List;

/**
 * The Right-Shift menu: module grid, per-module settings, and a drag-and-drop HUD editor.
 * Immediate-mode: every frame draws and records clickable regions ("hot spots").
 */
public final class ConfigScreen {
    public enum Key { ESCAPE, ENTER, BACKSPACE, DELETE, LEFT, RIGHT, HOME, END, PASTE, OTHER }

    private static final class Hot {
        final int x, y, w, h;
        final Runnable click;
        final Setting.Num slider;
        final boolean body;
        Hot(int x, int y, int w, int h, Runnable click, Setting.Num slider, boolean body) {
            this.x = x; this.y = y; this.w = w; this.h = h; this.click = click; this.slider = slider; this.body = body;
        }
    }

    private final Apsis a = Apsis.get();
    private final List<Hot> hots = new ArrayList<Hot>();
    private Game game;

    // Keybind capture: the key setting waiting for a key press, and the module it belongs to.
    private Setting.Key listening;
    private Module listeningFor;
    private String keyMessage;
    private long keyMessageAt;

    // Spotify tab
    private boolean spotifySearch;
    private final TitleMenu.TextField searchField = new TitleMenu.TextField(80);
    private long searchTypedAt;
    private String lastSearchSent = "";
    private final FriendsTab friends = new FriendsTab(this);
    // Text being edited in a settings page (macro text, a waypoint name).
    private interface Commit { void set(String s); }
    private TitleMenu.TextField editField;
    private Object editKey;
    private Commit editCommit;

    private Module.Category tab = Module.Category.HUD;
    private Module selected;
    private boolean layout;
    private boolean closeRequested;
    int scroll;
    private int maxScroll;
    int bodyX1, bodyY1, bodyX2, bodyY2;

    // Dragging state
    private Hot sliderDrag;
    private HudModule drag;
    private int dragOffX, dragOffY;
    private boolean snapX, snapY;

    public ConfigScreen() {
        if (a.openOnSpotify) { a.openOnSpotify = false; tab = Module.Category.SPOTIFY; }
        if (a.openOnDiscord) { a.openOnDiscord = false; tab = Module.Category.DISCORD; }
        if (a.openOnFriends) { a.openOnFriends = false; tab = Module.Category.FRIENDS; }
    }

    public boolean closeRequested() { return closeRequested; }

    /** True while a keybind box waits for a key: send it every key with {@link #captureKey}. */
    public boolean capturing() { return listening != null; }

    /** A text box has focus (typing goes to it). */
    public boolean wantsText() {
        return (tab == Module.Category.SPOTIFY && searchField.focused) || editField != null || (onFriends() && friends.focused());
    }

    private boolean onFriends() { return tab == Module.Category.FRIENDS && selected == null && !layout; }

    /** Self-test: the Friends tab with this friend's chat open. */
    public void openChatForTest(String id) { setTab(Module.Category.FRIENDS); friends.openChat(id); }

    /** True when keys (Right Shift included) belong to this screen: keybind capture or typing. */
    public boolean wantsKeys() {
        return listening != null || wantsText();
    }

    private void startEdit(Object key, String value, int max, Commit c) {
        editField = new TitleMenu.TextField(max);
        editField.text = value == null ? "" : value;
        editField.cursor = editField.text.length();
        editField.focused = true;
        editKey = key;
        editCommit = c;
    }

    private void commitEdit() {
        if (editField == null) return;
        Commit c = editCommit;
        String t = editField.text;
        editField = null; editKey = null; editCommit = null;
        c.set(t);
        a.markDirty();
    }

    private boolean editing(Object key) { return editField != null && editKey == key; }

    /** Self-test: open a text setting for editing as if its box was clicked. */
    public void editForTest(final Setting.Str st) {
        select(findOwner(st));
        startEdit(st, st.value, st.max, new Commit() { public void set(String v) { st.set(v); } });
    }

    /** Self-test: the text in the box being edited (null when none). */
    public String editText() { return editField == null ? null : editField.text; }

    private Module findOwner(Setting s) {
        for (Module m : a.modules) if (m.settings.contains(s)) return m;
        return null;
    }

    /** Spotify tab search, as if typed (used by the self-test). */
    public void searchFor(String q) {
        tab = Module.Category.SPOTIFY; selected = null; spotifySearch = true;
        searchField.text = q; searchField.cursor = q.length(); searchField.focused = true;
        runSearch();
    }

    /** Starts listening for a key for this module's card key (used by the self-test). */
    public void listen(Module m) { listening = m.cardKey(); listeningFor = m; }

    /**
     * The key pressed while capturing, as a platform key name; null for Escape (clears the bind).
     */
    public void captureKey(String code) {
        if (listening == null) return;
        if (code == null) {
            listening.set("");
            message(listeningFor.name + ": no key");
        } else if (game != null && code.equals(game.bindCode(Bind.RIGHT_SHIFT))) {
            message("Right Shift opens this menu. Pick another key.");
            return; // keep listening
        } else {
            listening.set(code);
            List<Module> clash = a.keyUsers(code, listeningFor, game);
            if (clash.isEmpty()) message(listeningFor.name + ": " + listening.label(game));
            else message(listening.label(game) + " is also used by " + names(clash));
        }
        listening = null;
        listeningFor = null;
        a.markDirty();
    }

    private void message(String m) { keyMessage = m; keyMessageAt = System.currentTimeMillis(); }

    private static String names(List<Module> ms) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < ms.size(); i++) b.append(i == 0 ? "" : i == ms.size() - 1 ? " and " : ", ").append(ms.get(i).name);
        return b.toString();
    }

    /** Typed characters (the Spotify tab's search field). */
    public boolean charTyped(char c) {
        if (editField != null) { editField.type(c); return true; }
        if (onFriends() && friends.focused()) { friends.type(c); return true; }
        if (tab == Module.Category.SPOTIFY && spotifySearch && searchField.focused) {
            if (searchField.type(c)) searchTypedAt = System.currentTimeMillis();
            return true;
        }
        return false;
    }

    public void setLayout(boolean on) { layout = on; }

    public void setTab(Module.Category c) { tab = c; selected = null; scroll = 0; }

    public void select(Module m) { tab = m.category; selected = m; scroll = 0; }

    public void onClose() {
        commitEdit();
        friends.back(); // the chat no longer counts as being read
        a.save();
    }

    // ------------------------------------------------------------------ draw

    public void render(Render r, Game g, int mx, int my) {
        hots.clear();
        game = g;
        if (layout) { renderLayout(r, g, mx, my); return; }

        r.rect(0, 0, r.width(), r.height(), 0x90000000);
        int pw = Math.min(470, r.width() - 16), ph = Math.min(280, r.height() - 16);
        int px = (r.width() - pw) / 2, py = (r.height() - ph) / 2;
        Ui.glass(r, px, py, px + pw, py + ph, 0xEE0D0F17);
        Ui.accentBar(r, px + 1, py, px + pw - 1, py + 1, 200);

        // Header
        r.image("logo", px + 8, py + 7, 16, 16);
        r.text("APSIS", px + 28, py + 8, Ui.TEXT, false);
        r.push();
        r.translate(px + 28, py + 18);
        r.scale(0.5f);
        r.text("v" + Apsis.VERSION + "  ·  " + a.platform, 0, 0, Ui.FAINT, false);
        r.pop();

        String[] tabs = {"HUD", "Gameplay", "Performance", "Menu", "Spotify", "Discord", "Friends"};
        final Module.Category[] cats = {Module.Category.HUD, Module.Category.GAMEPLAY, Module.Category.PERFORMANCE, Module.Category.MENU,
            Module.Category.SPOTIFY, Module.Category.DISCORD, Module.Category.FRIENDS};
        int tx = px + pw - 22;
        // Small windows: shorten the longest tab, then the title.
        int all = 0;
        for (String t : tabs) all += r.textWidth(t) + 10;
        int logoW = 28 + r.textWidth("APSIS CLIENT") + 4;
        if (pw - 22 - all < logoW) { all -= r.textWidth("Performance") - r.textWidth("FPS"); tabs[2] = "FPS"; }
        if (pw - 22 - all >= logoW) r.text("CLIENT", px + 28 + r.textWidth("APSIS "), py + 8, Ui.MUTED, false);
        for (int i = tabs.length - 1; i >= 0; i--) {
            int tw = r.textWidth(tabs[i]) + 8;
            tx -= tw + 2;
            boolean on = tab == cats[i] && selected == null;
            boolean hov = Ui.inside(mx, my, tx, py + 6, tw, 16);
            if (on) Ui.glass(r, tx, py + 6, tx + tw, py + 22, 0xFF242A44);
            else if (hov) r.rect(tx, py + 6, tx + tw, py + 22, 0x18FFFFFF);
            r.text(tabs[i], tx + 4, py + 10, on ? Ui.TEXT : Ui.MUTED, false);
            if (cats[i] == Module.Category.FRIENDS && a.friends.unread() > 0) Ui.disc(r, tx + tw - 1, py + 8, 2.5f, Ui.ACCENT);
            final int idx = i;
            hot(tx, py + 6, tw, 16, new Runnable() { public void run() { tab = cats[idx]; selected = null; scroll = 0; listening = null; } });
        }
        // Close
        boolean ch = Ui.inside(mx, my, px + pw - 18, py + 7, 12, 12);
        r.text("x", px + pw - 15, py + 9, ch ? Ui.TEXT : Ui.MUTED, false);
        hot(px + pw - 18, py + 7, 12, 12, new Runnable() { public void run() { closeRequested = true; } });

        r.rect(px + 8, py + 28, px + pw - 8, py + 29, 0x18FFFFFF);

        // Body
        bodyX1 = px + 8; bodyY1 = py + 33; bodyX2 = px + pw - 8; bodyY2 = py + ph - 30;
        // The Spotify tab keeps its player and search bar fixed; only the song list scrolls.
        if (tab == Module.Category.SPOTIFY && selected == null) bodyY1 += spotifyHeader(r, g, mx, my);
        if (tab == Module.Category.DISCORD && selected == null) bodyY1 += discordHeader(r, g, mx, my);
        if (onFriends()) bodyY1 += friends.header(r, mx, my);
        r.scissor(bodyX1, bodyY1, bodyX2, bodyY2);
        int contentH = tab == Module.Category.SPOTIFY && selected == null ? renderSpotifyList(r, g, mx, my)
            : tab == Module.Category.DISCORD && selected == null ? renderDiscordList(r, g, mx, my)
            : onFriends() ? friends.list(r, mx, my)
            : selected == null ? renderGrid(r, mx, my) : renderSettings(r, g, mx, my);
        r.endScissor();
        maxScroll = Math.max(0, contentH - (bodyY2 - bodyY1));
        scroll = Math.min(scroll, maxScroll);
        if (maxScroll > 0) {
            int trackH = bodyY2 - bodyY1;
            int thumbH = Math.max(12, trackH * trackH / (contentH));
            int thumbY = bodyY1 + (trackH - thumbH) * scroll / maxScroll;
            r.rect(bodyX2 + 3, thumbY, bodyX2 + 5, thumbY + thumbH, 0x50FFFFFF);
        }

        // Footer
        int fy = py + ph - 24;
        r.rect(px + 8, fy - 3, px + pw - 8, fy - 2, 0x18FFFFFF);
        if (Ui.button(r, px + 8, fy + 1, 104, 16, "Edit HUD Layout", mx, my, true)) { /* hover */ }
        hot(px + 8, fy + 1, 104, 16, new Runnable() { public void run() { layout = true; } });
        String hint = "Right Shift opens this menu";
        int hintColor = Ui.FAINT;
        if (listening != null) { hint = "Press a key or mouse button 3-5  ·  ESC clears  ·  click to cancel"; hintColor = Ui.ACCENT; }
        else if (keyMessage != null && System.currentTimeMillis() - keyMessageAt < 4000) {
            hint = keyMessage;
            hintColor = keyMessage.contains("also used") || keyMessage.startsWith("Right Shift") ? 0xFFFFC46B : Ui.GOOD;
        }
        r.push();
        hint = Ui.trim(r, hint, (int) ((pw - 130) / 0.75f));
        r.translate(px + pw - 8 - r.textWidth(hint) * 0.75f, fy + 6);
        r.scale(0.75f);
        r.text(hint, 0, 0, hintColor, false);
        r.pop();
    }

    private int renderGrid(Render r, int mx, int my) {
        List<Module> list = a.byCategory(tab);
        int cols = (bodyX2 - bodyX1) >= 300 ? 3 : 2;
        int gap = 6, cw = ((bodyX2 - bodyX1) - gap * (cols - 1)) / cols, chh = 50;
        int top = bodyY1 - scroll;
        for (int i = 0; i < list.size(); i++) {
            final Module m = list.get(i);
            int x = bodyX1 + (i % cols) * (cw + gap), y = top + (i / cols) * (chh + gap);
            boolean hov = inBody(mx, my) && Ui.inside(mx, my, x, y, cw, chh);
            boolean lit = m.enabled && !m.action;
            Ui.glass(r, x, y, x + cw, y + chh, lit ? (hov ? 0xF0232842 : 0xE01B1F33) : (hov ? 0xE01A1C26 : 0xC0141620));
            if (lit) r.rect(x, y + 4, x + 1, y + chh - 4, Ui.ACCENT);
            r.text(Ui.trim(r, m.name, cw - 12), x + 6, y + 6, lit || m.action ? Ui.TEXT : Ui.MUTED, false);
            r.push();
            r.translate(x + 6, y + 17);
            r.scale(0.5f);
            wrap(r, m.description, (cw - 12) * 2, Ui.FAINT, 2);
            r.pop();
            int by = y + chh - 15;
            hotBody(x, y, cw, chh, new Runnable() { public void run() { if (m.action) m.run(game); else { m.toggle(); a.markDirty(); } } });
            int kx = x + 28;
            if (m.action) {
                boolean oh = inBody(mx, my) && Ui.inside(mx, my, x + 5, by, 28, 12);
                r.rect(x + 5, by, x + 33, by + 12, oh ? 0x60FFFFFF : 0x28FFFFFF);
                tiny(r, "Open", x + 19, by + 3, oh ? Ui.TEXT : Ui.MUTED, true);
                kx = x + 37;
            } else {
                Ui.toggle(r, x + 6, by + 1, m.enabled);
            }
            int kw = (m.settings.isEmpty() ? x + cw - 4 : x + cw - 52) - kx;
            keyBox(r, mx, my, kx, by, kw, 12, m, true);
            if (!m.settings.isEmpty()) {
                boolean gh = inBody(mx, my) && Ui.inside(mx, my, x + cw - 48, by, 44, 12);
                r.rect(x + cw - 48, by, x + cw - 4, by + 12, gh ? 0x40FFFFFF : 0x18FFFFFF);
                tiny(r, "Settings", x + cw - 26, by + 3, gh ? Ui.TEXT : Ui.MUTED, true);
                hotBody(x + cw - 48, by, 44, 12, new Runnable() { public void run() { selected = m; scroll = 0; listening = null; } });
            }
        }
        int rows = (list.size() + cols - 1) / cols;
        return rows * (chh + gap) - gap;
    }

    /** 0.75-scale text; centered on x when {@code center}. */
    void tiny(Render r, String s, float x, float y, int color, boolean center) {
        r.push();
        r.translate(center ? x - r.textWidth(s) * 0.375f : x, y);
        r.scale(0.75f);
        r.text(s, 0, 0, color, false);
        r.pop();
    }

    /**
     * A module's key box: shows its key, flashes "Press a key…" while listening, turns amber when
     * another module uses the same key. Clicking it starts listening.
     */
    void keyBox(Render r, int mx, int my, int x, int y, int w, int h, final Module m, boolean body) {
        keyBox(r, mx, my, x, y, w, h, m.cardKey(), m, body);
    }

    private void keyBox(Render r, int mx, int my, int x, int y, int w, int h, final Setting.Key k, final Module m, boolean body) {
        boolean card = k == m.cardKey();
        boolean on = listening == k;
        boolean hov = (!body || inBody(mx, my)) && Ui.inside(mx, my, x, y, w, h);
        String code = k.code(game);
        boolean clash = card && code.length() > 0 && !a.keyUsers(code, m, game).isEmpty();
        r.rect(x, y, x + w, y + h, on ? 0xFF252B48 : hov ? 0xFF22263A : 0xFF171A26);
        Ui.outline(r, x, y, x + w, y + h, on ? Ui.ACCENT : clash ? 0xC0FFC46B : 0x22FFFFFF);
        String label;
        int color;
        if (on) {
            boolean blink = (System.currentTimeMillis() / 400) % 2 == 0;
            label = blink ? "Press key" : "...";
            color = Ui.ACCENT;
        } else if (code.length() == 0) {
            label = m.action || !card ? "Set key" : "No key";
            color = Ui.FAINT;
        } else {
            label = k.label(game);
            color = clash ? 0xFFFFC46B : Ui.TEXT;
        }
        int maxW = (int) ((w - 4) / 0.75f);
        tiny(r, Ui.trim(r, label, maxW), x + w / 2f, y + (h - 6) / 2f, color, true);
        Runnable click = new Runnable() {
            public void run() {
                if (listening == k) { listening = null; return; }
                listening = k; listeningFor = m;
            }
        };
        if (body) hotBody(x, y, w, h, click); else hot(x, y, w, h, click);
    }

    private int renderSettings(Render r, Game g, int mx, int my) {
        final Module m = selected;
        int y = bodyY1 - scroll, x1 = bodyX1, x2 = bodyX2;
        boolean bh = inBody(mx, my) && Ui.inside(mx, my, x1, y, 40, 14);
        r.text("< Back", x1, y + 3, bh ? Ui.TEXT : Ui.MUTED, false);
        hotBody(x1, y, 40, 14, new Runnable() { public void run() { selected = null; scroll = 0; } });
        r.text(m.name, x1 + 52, y + 3, Ui.TEXT, false);
        if (!m.action) {
            Ui.toggle(r, x2 - 20, y + 2, m.enabled);
            hotBody(x2 - 20, y + 2, 18, 10, new Runnable() { public void run() { m.toggle(); a.markDirty(); } });
        }
        y += 20;
        r.push();
        r.translate(x1, y);
        r.scale(0.75f);
        y += 4 + 11 * wrap(r, m.description, (int) ((x2 - x1) / 0.75f), Ui.MUTED, 3) * 3 / 4;
        r.pop();
        y += 4;

        if (m.cardKey() == m.keybind) {
            row(r, x1, y, x2, m.action ? "Key" : "Toggle key");
            keyBox(r, mx, my, x2 - 110, y + 3, 110, 13, m, true);
            y += 22;
            y = clashNote(r, m, x1, x2, y);
        }

        if (m instanceof Perf.Competitive) {
            final Perf.Competitive c = (Perf.Competitive) m;
            int bw = (x2 - x1 - 6) / 2;
            Ui.button(r, x1, y, bw, 16, c.enabled ? "Re-apply preset" : "Apply preset", mx, my, true);
            hotBody(x1, y, bw, 16, new Runnable() { public void run() { if (c.enabled) { c.setEnabled(false); } c.setEnabled(true); a.markDirty(); } });
            Ui.button(r, x1 + bw + 6, y, bw, 16, "Restore my settings", mx, my, false);
            hotBody(x1 + bw + 6, y, bw, 16, new Runnable() { public void run() { c.setEnabled(false); a.markDirty(); } });
            y += 20;
            if (c.status.length() > 0) {
                r.push();
                r.translate(x1 + 2, y);
                r.scale(0.75f);
                r.text(c.status, 0, 0, Ui.GOOD, false);
                r.pop();
                y += 10;
            }
        }
        if (m.category == Module.Category.PERFORMANCE && m != a.competitive) {
            r.push();
            r.translate(x1 + 2, y);
            r.scale(0.5f);
            int lines = wrap(r, "Chunk building, lighting and texture animation are optimized by Sodium-class mods: use \"Install Max FPS stack\" in the Apsis launcher's profile editor (Fabric).", (x2 - x1 - 4) * 2, Ui.FAINT, 2);
            r.pop();
            y += lines * 5 + 4;
        }

        if (m instanceof HudModule) {
            final HudModule h = (HudModule) m;
            row(r, x1, y, x2, "Size");
            final Setting.Num proxy = new Setting.Num("scale", "Size", h.scale, 0.5, 2.5, 0.05, "x");
            slider(r, mx, my, x2 - 110, y, 110, proxy, new Runnable() { public void run() { h.scale = (float) proxy.value; a.markDirty(); } });
            y += 22;
        }

        for (final Setting s : m.settings) {
            row(r, x1, y, x2, s.label);
            int cy = y;
            if (s instanceof Setting.Bool) {
                final Setting.Bool b = (Setting.Bool) s;
                Ui.toggle(r, x2 - 20, cy + 4, b.value);
                hotBody(x2 - 24, cy, 24, 18, new Runnable() { public void run() { b.value = !b.value; a.markDirty(); } });
            } else if (s instanceof Setting.Num) {
                slider(r, mx, my, x2 - 110, cy, 110, (Setting.Num) s, null);
            } else if (s instanceof Setting.Choice) {
                final Setting.Choice c = (Setting.Choice) s;
                chooser(r, mx, my, x2 - 110, cy, 110, c.get(), new Runnable() { public void run() { c.cycle(-1); a.markDirty(); } },
                    new Runnable() { public void run() { c.cycle(1); a.markDirty(); } });
            } else if (s instanceof Setting.Key) {
                keyBox(r, mx, my, x2 - 110, cy + 3, 110, 13, (Setting.Key) s, m, true);
            } else if (s instanceof Setting.Str) {
                final Setting.Str st = (Setting.Str) s;
                int fw = Math.min(170, (x2 - x1) / 2), fx = x2 - fw;
                if (editing(st)) {
                    editField.render(r, fx, cy + 2, fw, 14, st.placeholder, mx, my);
                } else {
                    boolean hov = inBody(mx, my) && Ui.inside(mx, my, fx, cy + 2, fw, 14);
                    r.rect(fx, cy + 2, fx + fw, cy + 16, hov ? 0xFF14161F : 0xFF0A0B11);
                    Ui.outline(r, fx, cy + 2, fx + fw, cy + 16, hov ? 0x50FFFFFF : 0x30FFFFFF);
                    boolean empty = st.value == null || st.value.length() == 0;
                    r.text(Ui.trim(r, empty ? st.placeholder : st.value, fw - 8), fx + 4, cy + 5, empty ? Ui.FAINT : Ui.TEXT, false);
                }
                hotBody(fx, cy + 2, fw, 14, new Runnable() {
                    public void run() {
                        if (!editing(st)) startEdit(st, st.value, st.max, new Commit() { public void set(String v) { st.set(v); } });
                    }
                });
            } else if (s instanceof Setting.Color) {
                final Setting.Color c = (Setting.Color) s;
                int sx = x2 - (Setting.Color.SWATCHES.length + 1) * 12;
                for (int i = 0; i < Setting.Color.SWATCHES.length; i++) {
                    final int col = Setting.Color.SWATCHES[i];
                    int bx = sx + i * 12;
                    boolean sel = !c.chroma && (c.argb & 0xFFFFFF) == (col & 0xFFFFFF);
                    if (sel) r.rect(bx - 1, cy + 3, bx + 10, cy + 14, Ui.TEXT);
                    r.rect(bx, cy + 4, bx + 9, cy + 13, col);
                    hotBody(bx, cy + 3, 10, 11, new Runnable() { public void run() { c.argb = col; c.chroma = false; a.markDirty(); } });
                }
                int bx = sx + Setting.Color.SWATCHES.length * 12;
                if (c.chroma) r.rect(bx - 1, cy + 3, bx + 10, cy + 14, Ui.TEXT);
                for (int i = 0; i < 9; i++) r.rect(bx + i, cy + 4, bx + i + 1, cy + 13, Ui.hsb(i / 9f, 0.6f, 1f));
                hotBody(bx, cy + 3, 10, 11, new Runnable() { public void run() { c.chroma = !c.chroma; a.markDirty(); } });
            }
            y += 22;
            if (s instanceof Setting.Key && s == m.cardKey()) y = clashNote(r, m, x1, x2, y);
            if (s.note != null) {
                r.push();
                r.translate(x1 + 4, y - 4);
                r.scale(0.5f);
                int lines = wrap(r, s.note, (x2 - x1 - 8) * 2, 0xFFFFC46B, 3);
                r.pop();
                y += lines * 5 + 2;
            }
        }
        if (m instanceof Extras.Waypoints) y = renderWaypoints(r, g, mx, my, (Extras.Waypoints) m, x1, x2, y);
        return y + scroll - bodyY1;
    }

    /** Waypoints settings page: the current world's waypoints with color, name, place and distance. */
    private int renderWaypoints(Render r, final Game g, int mx, int my, final Extras.Waypoints wp, int x1, int x2, int y) {
        y += 2;
        r.rect(x1, y, x2, y + 1, 0x18FFFFFF);
        y += 6;
        List<Extras.Waypoint> list = wp.here(g);
        boolean inWorld = g.worldKey() != null;
        r.text("In this world", x1 + 2, y + 4, Ui.TEXT, false);
        String dim = g.dimension();
        dim = dim.substring(dim.indexOf(':') + 1).replace('_', ' ');
        tiny(r, inWorld ? list.size() + " here  |  " + dim + "  |  " + (wp.points.size() - list.size()) + " in other worlds" : "Join a world to add waypoints.",
            x1 + 4 + r.textWidth("In this world") + 6, y + 5, Ui.FAINT, false);
        if (inWorld) {
            Ui.button(r, x2 - 80, y, 80, 16, "+ Add here", mx, my, true);
            hotBody(x2 - 80, y, 80, 16, new Runnable() {
                public void run() {
                    Extras.Waypoint w = wp.addHere(game);
                    if (w != null) message("Added " + w.name + " at " + w.x + ", " + w.y + ", " + w.z);
                }
            });
        }
        y += 22;
        if (inWorld && list.isEmpty()) {
            tiny(r, "No waypoints here yet. Press " + wp.addKey.label(g) + " in game, or click Add here.", x1 + 4, y + 2, Ui.MUTED, false);
            return y + 14;
        }
        int nameW = Math.max(60, (x2 - x1) * 34 / 100);
        for (final Extras.Waypoint w : list) {
            boolean hov = inBody(mx, my) && Ui.inside(mx, my, x1, y, x2 - x1, 18);
            if (hov) r.rect(x1, y, x2, y + 18, 0x10FFFFFF);
            r.rect(x1 + 3, y + 4, x1 + 13, y + 14, w.color | 0xFF000000);
            Ui.outline(r, x1 + 2, y + 3, x1 + 14, y + 15, 0x40FFFFFF);
            hotBody(x1 + 2, y + 3, 12, 12, new Runnable() { public void run() { w.color = Extras.Waypoints.nextColor(w.color); a.markDirty(); } });
            int nx = x1 + 19;
            if (editing(w)) editField.render(r, nx, y + 2, nameW, 14, "Name", mx, my);
            else r.text(Ui.trim(r, w.name, nameW), nx + 2, y + 5, w.visible ? Ui.TEXT : Ui.FAINT, false);
            hotBody(nx, y + 2, nameW, 14, new Runnable() {
                public void run() {
                    if (!editing(w)) startEdit(w, w.name, 32, new Commit() {
                        public void set(String v) { if (v.trim().length() > 0) w.name = v.trim(); }
                    });
                }
            });
            tiny(r, w.x + ", " + w.y + ", " + w.z, nx + nameW + 8, y + 6, Ui.MUTED, false);
            String dist = Extras.Waypoints.distanceText(w.distance(g.x(), g.y(), g.z()));
            tiny(r, dist, x2 - 46 - r.textWidth(dist) * 0.75f, y + 6, Ui.FAINT, false);
            Ui.toggle(r, x2 - 40, y + 4, w.visible);
            hotBody(x2 - 42, y + 2, 22, 14, new Runnable() { public void run() { w.visible = !w.visible; a.markDirty(); } });
            boolean xh = inBody(mx, my) && Ui.inside(mx, my, x2 - 14, y + 3, 12, 12);
            r.text("x", x2 - 10, y + 5, xh ? Ui.BAD : Ui.MUTED, false);
            hotBody(x2 - 14, y + 3, 12, 12, new Runnable() { public void run() { wp.remove(w); message("Removed " + w.name); } });
            y += 19;
        }
        return y + 4;
    }

    /** "Also used by …" under a key row when another module has the same key. */
    private int clashNote(Render r, Module m, int x1, int x2, int y) {
        List<Module> clash = a.keyUsers(m.cardKey().code(game), m, game);
        if (clash.isEmpty()) return y;
        r.push();
        r.translate(x1 + 4, y - 4);
        r.scale(0.5f);
        r.text("Also used by " + names(clash) + ". Both will react to this key.", 0, 0, 0xFFFFC46B, false);
        r.pop();
        return y + 6;
    }

    private void row(Render r, int x1, int y, int x2, String label) {
        r.rect(x1, y + 19, x2, y + 20, 0x10FFFFFF);
        r.text(label, x1 + 2, y + 5, Ui.TEXT, false);
    }

    private void slider(Render r, int mx, int my, int x, int y, int w, final Setting.Num n, final Runnable after) {
        int tw = w - 34;
        float f = (float) ((n.value - n.min) / (n.max - n.min));
        r.rect(x, y + 8, x + tw, y + 10, 0xFF2A2E3D);
        Ui.accentBar(r, x, y + 8, x + Math.max(1, Math.round(tw * f)), y + 10, 255);
        int kx = x + Math.round(tw * f);
        r.rect(kx - 2, y + 5, kx + 2, y + 13, 0xFFFFFFFF);
        String v = n.display();
        r.text(v, x + w - r.textWidth(v), y + 5, Ui.MUTED, false);
        hots.add(new Hot(x - 3, y + 2, tw + 6, 14, after, n, true));
    }

    private void chooser(Render r, int mx, int my, int x, int y, int w, String value, Runnable prev, Runnable next) {
        r.rect(x, y + 2, x + w, y + 16, 0xFF1B1E2B);
        boolean lh = inBody(mx, my) && Ui.inside(mx, my, x, y + 2, 14, 14);
        boolean rh = inBody(mx, my) && Ui.inside(mx, my, x + w - 14, y + 2, 14, 14);
        r.text("<", x + 4, y + 5, lh ? Ui.TEXT : Ui.MUTED, false);
        r.text(">", x + w - 9, y + 5, rh ? Ui.TEXT : Ui.MUTED, false);
        String v = Ui.trim(r, value, w - 30);
        r.text(v, x + (w - r.textWidth(v)) / 2, y + 5, Ui.TEXT, false);
        hotBody(x, y + 2, 14, 14, prev);
        hotBody(x + 14, y + 2, w - 14, 14, next);
    }

    // --------------------------------------------------------------- Spotify

    /** Player, Liked/Search switch and search bar above the list; returns the height used. */
    private int spotifyHeader(Render r, Game g, int mx, int my) {
        final NowPlaying np = a.nowPlaying;
        np.pollFromMenu();
        int x1 = bodyX1, x2 = bodyX2, y = bodyY1;
        if (!np.canControl()) {
            r.text("Start Minecraft from the Apsis launcher to control Spotify here.", x1, y + 4, Ui.MUTED, false);
            return 18;
        }
        // Now playing
        int h = 44;
        Ui.glass(r, x1, y, x2, y + h, 0xC00A0C12);
        boolean has = np.showable();
        r.rect(x1 + 6, y + 7, x1 + 8, y + 19, has && np.playing ? Ui.SPOTIFY : Ui.FAINT);
        int infoW = x2 - x1 - 150;
        r.text(Ui.trim(r, has ? np.title : "Nothing playing", infoW), x1 + 12, y + 6, Ui.TEXT, false);
        tiny(r, Ui.trim(r, has ? np.artist : "Start Spotify, or pick a song below", (int) (infoW / 0.75f)), x1 + 12, y + 17, Ui.MUTED, false);
        if (has && np.durationMs > 0) {
            float f = np.progressNow() / (float) np.durationMs;
            int bx1 = x1 + 12, bx2 = x2 - 144;
            tiny(r, NowPlaying.time(np.progressNow()) + " / " + NowPlaying.time(np.durationMs), bx1, y + 28, Ui.FAINT, false);
            r.rect(bx1, y + h - 6, bx2, y + h - 5, 0x30FFFFFF);
            r.rect(bx1, y + h - 6, bx1 + Math.round((bx2 - bx1) * f), y + h - 5, Ui.SPOTIFY);
        }
        // Shuffle, previous, play/pause, next, repeat
        final String[] acts = {"shuffle", "previous", "toggle", "next", "repeat"};
        int s = 18, gap = 4, bx = x2 - 5 * (s + gap) - 4, by = y + (h - s) / 2;
        for (int i = 0; i < acts.length; i++) {
            int cx = bx + i * (s + gap);
            boolean hov = Ui.inside(mx, my, cx, by, s, s);
            boolean on = (i == 0 && np.shuffle) || (i == 4 && !"off".equals(np.repeat));
            r.rect(cx, by, cx + s, by + s, i == 2 ? (hov ? 0xFFFFFFFF : 0xE0FFFFFF) : hov ? 0x50FFFFFF : 0x20FFFFFF);
            int c = i == 2 ? 0xFF0A0C12 : on ? Ui.SPOTIFY : hov ? Ui.TEXT : 0xFFD8DBE6;
            String icon = i == 4 && "track".equals(np.repeat) ? "repeatOne" : acts[i];
            Ui.mediaIcon(r, icon, cx + s / 2, by + s / 2, c, np.playing);
            if (on) r.rect(cx + s / 2 - 1, by + s - 3, cx + s / 2 + 1, by + s - 2, Ui.SPOTIFY);
            final String act = acts[i];
            hot(cx, by, s, s, new Runnable() { public void run() { np.control(act); } });
        }
        y += h + 6;

        // Liked Songs | Search, search field, and the key that opens this tab.
        String[] modes = {"Liked Songs", "Search"};
        int tx = x1;
        for (int i = 0; i < 2; i++) {
            final boolean search = i == 1;
            int tw = r.textWidth(modes[i]) + 12;
            boolean on = spotifySearch == search, hov = Ui.inside(mx, my, tx, y, tw, 16);
            if (on) Ui.glass(r, tx, y, tx + tw, y + 16, 0xFF1B3A28);
            else if (hov) r.rect(tx, y, tx + tw, y + 16, 0x18FFFFFF);
            r.text(modes[i], tx + 6, y + 4, on ? Ui.TEXT : Ui.MUTED, false);
            hot(tx, y, tw, 16, new Runnable() {
                public void run() {
                    spotifySearch = search; scroll = 0;
                    searchField.focused = search;
                    if (!search) a.nowPlaying.refreshLiked();
                }
            });
            tx += tw + 2;
        }
        int kw = 74, kx = x2 - kw;
        tiny(r, "Open key", kx - 38, y + 5, Ui.FAINT, false);
        keyBox(r, mx, my, kx, y + 2, kw, 12, a.spotifyPanel, false);
        if (spotifySearch) {
            int fx = tx + 6, fw = kx - 44 - fx;
            searchField.render(r, fx, y, fw, 16, "Search songs, artists, playlists", mx, my);
            hot(fx, y, fw, 16, new Runnable() { public void run() { searchField.focused = true; } });
            // Search 0.45 s after the last keystroke (or at once on Enter).
            if (searchTypedAt > 0 && System.currentTimeMillis() - searchTypedAt > 450) runSearch();
        }
        return y + 20 - bodyY1;
    }

    private void runSearch() {
        searchTypedAt = 0;
        String q = searchField.text.trim();
        if (q.equals(lastSearchSent)) return;
        lastSearchSent = q;
        scroll = 0;
        a.nowPlaying.search(q);
    }

    private int renderSpotifyList(Render r, Game g, int mx, int my) {
        final NowPlaying np = a.nowPlaying;
        if (!np.canControl()) return 0;
        final boolean search = spotifySearch;
        List<NowPlaying.Track> list = search ? np.searchResults() : np.liked();
        String status = null;
        if (search) {
            if (np.searchPending()) status = "Searching...";
            else if (np.searchError() != null) status = np.searchError();
            else if (np.searchQuery().length() == 0) status = "Type to search Spotify.";
            else if (list.isEmpty()) status = "No results.";
        } else {
            if (np.likedError() != null && list.isEmpty()) status = np.likedError();
            else if (list.isEmpty()) status = np.likedLoading() ? "Loading Liked Songs..." : "No Liked Songs yet.";
        }
        int y = bodyY1 - scroll;
        if (status != null) {
            r.text(Ui.trim(r, status, bodyX2 - bodyX1 - 8), bodyX1 + 4, y + 6, Ui.MUTED, false);
            if (list.isEmpty()) return 20;
            y += 18;
        }
        int rh = 20;
        for (int i = 0; i < list.size(); i++) {
            final NowPlaying.Track t = list.get(i);
            int ry = y + i * rh;
            if (ry + rh < bodyY1 || ry > bodyY2) continue; // off screen
            boolean hov = inBody(mx, my) && Ui.inside(mx, my, bodyX1, ry, bodyX2 - bodyX1, rh - 1);
            boolean current = t.uri.equals(np.uri);
            if (hov) r.rect(bodyX1, ry, bodyX2, ry + rh - 1, 0x16FFFFFF);
            tiny(r, String.valueOf(i + 1), bodyX1 + 12, ry + 7, hov ? Ui.SPOTIFY : Ui.FAINT, true);
            int nx = bodyX1 + 24, right = bodyX2 - 34;
            r.text(Ui.trim(r, t.name, (right - nx) * 6 / 10), nx, ry + 2, current ? Ui.SPOTIFY : Ui.TEXT, false);
            tiny(r, Ui.trim(r, t.artists, (int) ((right - nx) / 0.75f)), nx, ry + 12, Ui.MUTED, false);
            if (t.isTrack() && t.durationMs > 0) tiny(r, NowPlaying.time(t.durationMs), bodyX2 - 18, ry + 7, Ui.FAINT, true);
            hotBody(bodyX1, ry, bodyX2 - bodyX1, rh - 1, new Runnable() { public void run() { np.play(t, !search); } });
        }
        return (status != null ? 18 : 0) + list.size() * rh;
    }

    // --------------------------------------------------------------- Discord

    /** Connection card with Mute / Deafen, then the channel line; returns the height used. */
    private int discordHeader(Render r, Game g, int mx, int my) {
        final DiscordState d = a.discord;
        int x1 = bodyX1, x2 = bodyX2, y = bodyY1, h = 38;
        Ui.glass(r, x1, y, x2, y + h, 0xC00A0C12);
        // Discord mark: a blurple disc with a little "controller" face.
        Ui.disc(r, x1 + 15, y + 13, 8, Ui.DISCORD);
        r.rect(x1 + 11, y + 11, x1 + 14, y + 14, 0xFFFFFFFF);
        r.rect(x1 + 16, y + 11, x1 + 19, y + 14, 0xFFFFFFFF);
        int dot = !d.available() ? Ui.FAINT : d.connected() ? Ui.GOOD : "connecting".equals(d.connection) ? 0xFFFFC46B : Ui.BAD;
        Ui.disc(r, x1 + 21, y + 19, 2.5f, dot);
        int infoX = x1 + 30;
        int buttonsW = d.voiceReady() ? 2 * 58 + 6 : d.connected() ? 92 : 0;
        int infoW = x2 - infoX - buttonsW - 8;
        r.text(Ui.trim(r, d.connected() ? d.statusText() : "Discord", infoW), infoX, y + 6, Ui.TEXT, false);
        String sub;
        if (!d.connected()) sub = d.statusText();
        else if (d.presenceEnabled && d.activity != null) sub = "Rich Presence: " + d.activity;
        else if (!d.presenceEnabled) sub = "Rich Presence is off (Apsis launcher > Settings > Discord).";
        else sub = "Rich Presence: updating...";
        tiny(r, Ui.trim(r, sub, (int) (infoW / 0.75f)), infoX, y + 18, Ui.MUTED, false);
        if (d.connected() && d.voiceReady()) {
            tiny(r, d.selfDeaf ? "You're deafened" : d.selfMute ? "You're muted" : "Mic on", infoX, y + 27,
                d.selfDeaf || d.selfMute ? Ui.BAD : Ui.GOOD, false);
        }

        if (d.voiceReady()) {
            int bw = 58, by = y + 10, bx = x2 - 6 - 2 * bw - 6;
            voiceButton(r, mx, my, bx, by, bw, "Mute", d.selfMute, false, new Runnable() { public void run() { d.toggleMute(); } });
            voiceButton(r, mx, my, bx + bw + 6, by, bw, "Deafen", d.selfDeaf, true, new Runnable() { public void run() { d.toggleDeafen(); } });
        } else if (d.connected()) {
            boolean busy = "authorizing".equals(d.voice);
            int bw = 92, bx = x2 - 6 - bw, by = y + 11;
            Ui.button(r, bx, by, bw, 16, busy ? "Check Discord..." : "Connect voice", mx, my, !busy);
            if (!busy) hot(bx, by, bw, 16, new Runnable() { public void run() { d.authorize(); } });
        }
        y += h + 5;

        // The voice channel, and the key that opens this tab.
        int kw = 74, kx = x2 - kw;
        int cx = x1, cw = kx - 44 - cx;
        String ch = d.inChannel() ? d.channel + (d.guild != null && d.guild.length() > 0 ? "  ·  " + d.guild : "") : null;
        if (ch != null) {
            speaker(r, cx, y + 4, Ui.MUTED);
            r.text(Ui.trim(r, ch, cw - 14), cx + 12, y + 4, Ui.TEXT, false);
        } else {
            r.text(Ui.trim(r, "Not in a voice channel", cw), cx, y + 4, Ui.MUTED, false);
        }
        tiny(r, "Open key", kx - 38, y + 5, Ui.FAINT, false);
        keyBox(r, mx, my, kx, y + 2, kw, 12, a.discordPanel, false);
        return y + 18 - bodyY1;
    }

    private void voiceButton(Render r, int mx, int my, int x, int y, int w, String label, boolean on, boolean deafen, Runnable click) {
        boolean hov = Ui.inside(mx, my, x, y, w, 18);
        Ui.glass(r, x, y, x + w, y + 18, on ? (hov ? 0xF0612A33 : 0xE04A1F27) : hov ? 0xD0262A3C : 0xB0161925);
        if (on) Ui.outline(r, x, y, x + w, y + 18, Ui.withAlpha(Ui.BAD, 160));
        int c = on ? 0xFFFF8A95 : Ui.TEXT;
        if (deafen) Ui.headphonesIcon(r, x + 6, y + 4, c, on);
        else Ui.micIcon(r, x + 6, y + 4, c, on);
        r.text(on ? (deafen ? "Undeafen" : "Unmute") : label, x + 18, y + 5, c, false);
        hot(x, y, w, 18, click);
    }

    /** Tiny speaker glyph for the channel line. */
    private static void speaker(Render r, int x, int y, int c) {
        r.rect(x, y + 2, x + 2, y + 5, c);
        r.rect(x + 2, y + 1, x + 3, y + 6, c);
        r.rect(x + 3, y, x + 4, y + 7, c);
        r.rect(x + 6, y + 1, x + 7, y + 6, c);
        r.rect(x + 8, y, x + 9, y + 7, c);
    }

    private int renderDiscordList(Render r, Game g, int mx, int my) {
        final DiscordState d = a.discord;
        int y = bodyY1 - scroll;
        String[] help = null;
        if (!d.available()) help = new String[] {d.statusText()};
        else if (!d.connected()) help = new String[] {
            d.statusText(),
            "Discord runs on this Mac and Apsis talks to it directly: no Discord password needed.",
        };
        else if ("error".equals(d.voice) && d.voiceError != null) help = new String[] {
            d.voiceError,
            "Click Connect voice to try again.",
        };
        else if (!d.voiceReady()) help = new String[] {
            "Voice controls aren't connected yet.",
            "Click Connect voice, then allow Apsis in the window Discord shows.",
            "Discord only allows this for an application you own (or are a tester of),",
            "so use your own application ID in the launcher's Settings > Discord.",
        };
        else if (!d.inChannel()) help = new String[] {
            "You're not in a voice channel.",
            "Join one in Discord and the people in it show up here and on your HUD.",
        };
        if (help != null) {
            for (int i = 0; i < help.length; i++) {
                r.text(Ui.trim(r, help[i], bodyX2 - bodyX1 - 8), bodyX1 + 4, y + 6 + i * 12, i == 0 ? Ui.TEXT : Ui.MUTED, false);
            }
            return help.length * 12 + 10;
        }
        int rh = 22;
        List<DiscordState.Member> list = d.members;
        for (int i = 0; i < list.size(); i++) {
            final DiscordState.Member m = list.get(i);
            int ry = y + i * rh;
            if (ry + rh < bodyY1 || ry > bodyY2) continue;
            boolean hov = inBody(mx, my) && Ui.inside(mx, my, bodyX1, ry, bodyX2 - bodyX1, rh - 1);
            if (hov || m.speaking) r.rect(bodyX1, ry, bodyX2, ry + rh - 1, m.speaking ? 0x1423A55A : 0x10FFFFFF);
            Ui.avatar(r, bodyX1 + 13, ry + 11, 7, m.name, m.id, m.speaking);
            int nx = bodyX1 + 26;
            boolean mute = m.mute || (m.self && d.selfMute), deaf = m.deaf || (m.self && d.selfDeaf);
            int sliderX = bodyX2 - 118;
            String name = m.name + (m.self ? " (you)" : "") + (m.bot ? " [bot]" : "");
            r.text(Ui.trim(r, name, sliderX - nx - 30), nx, ry + 4, m.speaking ? 0xFFFFFFFF : Ui.TEXT, false);
            tiny(r, m.speaking ? "Speaking" : deaf ? "Deafened" : mute ? "Muted" : "", nx, ry + 14, m.speaking ? Ui.SPEAKING : Ui.FAINT, false);
            int ix = sliderX - 14;
            if (deaf) { Ui.headphonesIcon(r, ix, ry + 6, 0xFFB5BAC1, true); ix -= 12; }
            if (mute) Ui.micIcon(r, ix, ry + 6, 0xFFB5BAC1, true);
            if (!m.self) {
                final Setting.Num proxy = new Setting.Num("volume", "Volume", m.volume, 0, 200, 1, "%");
                slider(r, mx, my, sliderX, ry + 1, 112, proxy, new Runnable() { public void run() { d.setVolume(m, (int) Math.round(proxy.value)); } });
            }
        }
        return list.size() * rh;
    }

    /** Word-wraps text at the current scale; returns number of lines. */
    private int wrap(Render r, String text, int width, int color, int maxLines) {
        String[] words = text.split(" ");
        StringBuilder line = new StringBuilder();
        int lines = 0, lh = r.fontHeight() + 2;
        for (String w : words) {
            String t = line.length() == 0 ? w : line + " " + w;
            if (r.textWidth(t) > width && line.length() > 0) {
                if (lines == maxLines - 1) { r.text(Ui.trim(r, t, width), 0, lines * lh, color, false); return lines + 1; }
                r.text(line.toString(), 0, lines * lh, color, false);
                lines++;
                line = new StringBuilder(w);
            } else {
                line = new StringBuilder(t);
            }
        }
        if (line.length() > 0) { r.text(line.toString(), 0, lines * lh, color, false); lines++; }
        return lines;
    }

    private void renderLayout(Render r, Game g, int mx, int my) {
        r.rect(0, 0, r.width(), r.height(), 0x40000000);
        if (drag != null) {
            if (snapX) r.rect(r.width() / 2, 0, r.width() / 2 + 1, r.height(), 0x808C9CFF);
            if (snapY) r.rect(0, r.height() / 2, r.width(), r.height() / 2 + 1, 0x808C9CFF);
        }
        for (HudModule m : a.hud) {
            if (!m.enabled) continue;
            m.render(r, g, true);
            int x = m.screenX(r), y = m.screenY(r);
            int w = Math.round(m.lastW * m.scale), h = Math.round(m.lastH * m.scale);
            boolean hov = drag == m || (drag == null && Ui.inside(mx, my, x, y, w, h));
            Ui.outline(r, x - 1, y - 1, x + w + 1, y + h + 1, hov ? Ui.ACCENT : 0x50FFFFFF);
        }
        if (a.crosshair.enabled) a.crosshair.render(r);

        String hint = "Drag to move  ·  Scroll to resize  ·  Right-click to reset size";
        int bw = r.textWidth(hint) + 70, bx = (r.width() - bw) / 2;
        Ui.glass(r, bx, 6, bx + bw, 26, 0xE00D0F17);
        r.text(hint, bx + 8, 12, Ui.MUTED, false);
        Ui.button(r, bx + bw - 54, 8, 48, 16, "Done", mx, my, true);
        hots.add(new Hot(bx + bw - 54, 8, 48, 16, new Runnable() { public void run() { layout = false; a.markDirty(); } }, null, false));
    }

    // ----------------------------------------------------------------- input

    void hot(int x, int y, int w, int h, Runnable click) { hots.add(new Hot(x, y, w, h, click, null, false)); }
    void hotBody(int x, int y, int w, int h, Runnable click) { hots.add(new Hot(x, y, w, h, click, null, true)); }
    boolean inBody(int mx, int my) { return mx >= bodyX1 && mx < bodyX2 && my >= bodyY1 && my < bodyY2; }

    private Render lastRender;
    public void setRender(Render r) { lastRender = r; }

    public boolean mouseClicked(int mx, int my, int button) {
        if (listening != null) {
            // Mouse 3/4/5 become the key; a left or right click cancels.
            if (button >= 2 && game != null) captureKey(game.mouseCode(button));
            else listening = null;
            return true;
        }
        if (tab == Module.Category.SPOTIFY && button == 0) searchField.focused = false; // a click on the field refocuses it
        if (button == 0) friends.blur();
        commitEdit();
        // Topmost (last drawn) wins.
        for (int i = hots.size() - 1; i >= 0; i--) {
            Hot h = hots.get(i);
            if (h.body && !inBody(mx, my) && !layout) continue;
            if (!Ui.inside(mx, my, h.x, h.y, h.w, h.h)) continue;
            if (button != 0) return true;
            if (h.slider != null) { sliderDrag = h; applySlider(mx); return true; }
            if (h.click != null) h.click.run();
            return true;
        }
        if (layout && lastRender != null) {
            for (int i = a.hud.size() - 1; i >= 0; i--) {
                HudModule m = a.hud.get(i);
                if (!m.enabled) continue;
                int x = m.screenX(lastRender), y = m.screenY(lastRender);
                int w = Math.round(m.lastW * m.scale), h = Math.round(m.lastH * m.scale);
                if (Ui.inside(mx, my, x, y, w, h)) {
                    if (button == 1) { m.scale = 1f; a.markDirty(); return true; }
                    drag = m; dragOffX = mx - x; dragOffY = my - y;
                    return true;
                }
            }
        }
        return false;
    }

    public void mouseDragged(int mx, int my) {
        if (sliderDrag != null) { applySlider(mx); return; }
        if (drag != null && lastRender != null) {
            Render r = lastRender;
            int w = Math.round(drag.lastW * drag.scale), h = Math.round(drag.lastH * drag.scale);
            int x = mx - dragOffX, y = my - dragOffY;
            int cx = r.width() / 2 - w / 2, cy = r.height() / 2 - h / 2;
            snapX = Math.abs(x - cx) < 4; if (snapX) x = cx;
            snapY = Math.abs(y - cy) < 4; if (snapY) y = cy;
            x = Math.max(0, Math.min(r.width() - w, x));
            y = Math.max(0, Math.min(r.height() - h, y));
            drag.fx = x / (float) r.width();
            drag.fy = y / (float) r.height();
        }
    }

    public void mouseReleased() {
        if (drag != null || sliderDrag != null) a.markDirty();
        drag = null; sliderDrag = null; snapX = snapY = false;
    }

    public void mouseScrolled(int mx, int my, double amount) {
        if (layout && lastRender != null) {
            for (HudModule m : a.hud) {
                if (!m.enabled) continue;
                int x = m.screenX(lastRender), y = m.screenY(lastRender);
                if (Ui.inside(mx, my, x, y, Math.round(m.lastW * m.scale), Math.round(m.lastH * m.scale))) {
                    m.scale = Math.max(0.5f, Math.min(2.5f, m.scale + (amount > 0 ? 0.1f : -0.1f)));
                    a.markDirty();
                    return;
                }
            }
            return;
        }
        scroll = Math.max(0, Math.min(maxScroll, scroll - (int) Math.signum(amount) * 16));
    }

    /** Returns true if the key was handled. */
    public boolean keyPressed(Key k) {
        if (listening != null) { if (k == Key.ESCAPE) captureKey(null); return true; }
        if (editField != null) {
            if (k == Key.ENTER) { commitEdit(); return true; }
            if (k == Key.ESCAPE) { editField = null; editKey = null; editCommit = null; return true; }
            if (k == Key.PASTE && game != null) {
                String c = game.clipboard();
                if (c != null) for (char ch : c.toCharArray()) editField.type(ch);
                return true;
            }
            editField.key(k);
            return true;
        }
        if (onFriends() && friends.key(k, game)) return true;
        if (tab == Module.Category.SPOTIFY && spotifySearch && searchField.focused && selected == null) {
            if (k == Key.ENTER) { runSearch(); return true; }
            if (k == Key.PASTE && game != null) {
                String c = game.clipboard();
                if (c != null) for (char ch : c.toCharArray()) searchField.type(ch);
                searchTypedAt = System.currentTimeMillis();
                return true;
            }
            if (searchField.key(k)) {
                if (k == Key.BACKSPACE || k == Key.DELETE) searchTypedAt = System.currentTimeMillis();
                return true;
            }
        }
        if (k == Key.ESCAPE) {
            if (layout) layout = false;
            else if (selected != null) selected = null;
            else closeRequested = true;
            return true;
        }
        return false;
    }

    private void applySlider(int mx) {
        Hot h = sliderDrag;
        int tw = h.w - 6;
        float f = Math.max(0, Math.min(1, (mx - (h.x + 3)) / (float) tw));
        h.slider.set(h.slider.min + (h.slider.max - h.slider.min) * f);
        if (h.click != null) h.click.run();
        a.markDirty();
    }
}
