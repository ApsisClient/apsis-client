package dev.apsis.core;

import java.util.ArrayList;
import java.util.List;

/** The Apsis main menu, drawn by the platform's replacement title screen. */
public final class TitleMenu {
    private static final class Hot {
        final int x, y, w, h; final Runnable run;
        Hot(int x, int y, int w, int h, Runnable run) { this.x = x; this.y = y; this.w = w; this.h = h; this.run = run; }
    }

    private final Apsis a = Apsis.get();
    private final List<Hot> hots = new ArrayList<Hot>();
    private final TextField address = new TextField(64);
    private Game game;
    private final long openedAt = System.currentTimeMillis();

    public TitleMenu() { address.text = a.lastServer; address.cursor = address.text.length(); }

    public void render(Render r, final Game g, int mx, int my) {
        game = g;
        hots.clear();
        int w = r.width(), h = r.height();
        float intro = Math.min(1f, (System.currentTimeMillis() - openedAt) / 450f);

        r.image("background", 0, 0, w, h);
        r.gradient(0, 0, w, h, 0x40000000, 0xB0000000);

        // Logo block
        int cx = w / 2;
        int top = Math.max(10, h / 2 - 118);
        int logo = 40;
        r.image("logo", cx - logo / 2, top + Math.round((1 - intro) * 8), logo, logo);
        r.push();
        r.translate(cx, top + logo + 6);
        r.scale(2.4f);
        String name = "APSIS";
        r.text(name, -r.textWidth(name) / 2, 0, Ui.withAlpha(Ui.TEXT, (int) (255 * intro)), true);
        r.pop();
        String sub = "C L I E N T";
        r.text(sub, cx - r.textWidth(sub) / 2, top + logo + 30, Ui.withAlpha(Ui.MUTED, (int) (255 * intro)), false);

        // Buttons
        int bw = 200, bh = 20, by = top + logo + 48;
        if (button(r, cx - bw / 2, by, bw, bh, "Singleplayer", mx, my, true)) { }
        hot(cx - bw / 2, by, bw, bh, new Runnable() { public void run() { g.openSingleplayer(); } });
        by += bh + 4;
        button(r, cx - bw / 2, by, bw, bh, "Multiplayer", mx, my, false);
        hot(cx - bw / 2, by, bw, bh, new Runnable() { public void run() { g.openMultiplayer(); } });
        by += bh + 4;
        int half = (bw - 4) / 2;
        button(r, cx - bw / 2, by, half, bh, "Options", mx, my, false);
        hot(cx - bw / 2, by, half, bh, new Runnable() { public void run() { g.openOptions(); } });
        button(r, cx - bw / 2 + half + 4, by, half, bh, g.hasModList() ? "Mods" : "Apsis Mods", mx, my, false);
        hot(cx - bw / 2 + half + 4, by, half, bh, new Runnable() { public void run() { g.openMods(); } });
        by += bh + 4;

        // Quick connect
        if (a.mainMenu.quickConnect.value) {
            by += 6;
            int qh = a.lastServer.length() > 0 ? 50 : 36;
            Ui.glass(r, cx - bw / 2, by, cx + bw / 2, by + qh, 0xB00D0F17);
            r.push();
            r.translate(cx - bw / 2 + 6, by + 5);
            r.scale(0.75f);
            r.text("QUICK CONNECT", 0, 0, Ui.MUTED, false);
            r.pop();
            int fy = by + 14, fw = bw - 12 - 44;
            address.render(r, cx - bw / 2 + 6, fy, fw, 16, "Server address", mx, my);
            hot(cx - bw / 2 + 6, fy, fw, 16, new Runnable() { public void run() { address.focused = true; } });
            Ui.button(r, cx + bw / 2 - 48, fy, 42, 16, "Join", mx, my, true);
            hot(cx + bw / 2 - 48, fy, 42, 16, new Runnable() { public void run() { join(); } });
            if (a.lastServer.length() > 0) {
                String label = "Reconnect: " + a.lastServer;
                label = Ui.trim(r, label, bw - 20);
                boolean hov = Ui.inside(mx, my, cx - bw / 2 + 6, fy + 19, bw - 12, 12);
                r.text(label, cx - bw / 2 + 8, fy + 21, hov ? Ui.ACCENT : Ui.MUTED, false);
                hot(cx - bw / 2 + 6, fy + 19, bw - 12, 12, new Runnable() { public void run() { g.connect(a.lastServer); } });
            }
            by += qh;
        }

        // Quit
        by += 6;
        int qw = 60;
        boolean qh = Ui.inside(mx, my, cx - qw / 2, by, qw, 14);
        String quit = "Quit Game";
        r.text(quit, cx - r.textWidth(quit) / 2, by + 3, qh ? Ui.BAD : Ui.FAINT, false);
        hot(cx - qw / 2, by, qw, 14, new Runnable() { public void run() { g.quit(); } });

        // Footer: version left, classic menu link
        String ver = Apsis.NAME + " " + Apsis.VERSION + "  ·  Minecraft " + g.minecraftVersion();
        r.text(ver, 4, h - 11, 0x90FFFFFF, true);
        String classic = "Classic menu";
        int clx = w - r.textWidth(classic) - 6;
        boolean clh = Ui.inside(mx, my, clx - 2, 2, r.textWidth(classic) + 4, 12);
        r.text(classic, clx, 5, clh ? Ui.TEXT : 0x80FFFFFF, true);
        hot(clx - 2, 2, r.textWidth(classic) + 4, 12, new Runnable() { public void run() { g.openClassicMenu(); } });

        // Spotify pill (bottom right)
        NowPlaying np = a.nowPlaying;
        if (a.mainMenu.spotifyPill.value && np.showable()) {
            String t = Ui.trim(r, np.title, 120), ar = Ui.trim(r, np.artist, 120);
            int pw = Math.max(r.textWidth(t), r.textWidth(ar)) + 26, ph = 26;
            int px = w - pw - 6, py = h - ph - 6;
            Ui.glass(r, px, py, px + pw, py + ph, 0xC00B0D14);
            int dot = np.playing ? Ui.SPOTIFY : Ui.FAINT;
            r.rect(px + 7, py + 9, px + 12, py + 15, dot);
            r.rect(px + 8, py + 8, px + 11, py + 16, dot);
            r.text(t, px + 18, py + 4, Ui.TEXT, false);
            r.text(ar, px + 18, py + 14, Ui.MUTED, false);
            if (np.durationMs > 0) {
                float f = np.progressNow() / (float) np.durationMs;
                r.rect(px + 3, py + ph - 2, px + 3 + Math.round((pw - 6) * f), py + ph - 1, Ui.SPOTIFY);
            }
        }
        a.nowPlaying.pollFromMenu();
    }

    private boolean button(Render r, int x, int y, int w, int h, String label, int mx, int my, boolean primary) {
        return Ui.button(r, x, y, w, h, label, mx, my, primary);
    }

    private void hot(int x, int y, int w, int h, Runnable run) { hots.add(new Hot(x, y, w, h, run)); }

    private void join() {
        String s = address.text.trim();
        if (s.length() > 0 && game != null) game.connect(s);
    }

    public boolean mouseClicked(int mx, int my, int button) {
        address.focused = false;
        for (int i = hots.size() - 1; i >= 0; i--) {
            Hot h = hots.get(i);
            if (Ui.inside(mx, my, h.x, h.y, h.w, h.h)) { h.run.run(); return true; }
        }
        return false;
    }

    public boolean charTyped(char c) { return address.focused && address.type(c); }

    public boolean keyPressed(ConfigScreen.Key k) {
        if (!address.focused) return false;
        if (k == ConfigScreen.Key.ENTER) { join(); return true; }
        if (k == ConfigScreen.Key.PASTE && game != null) {
            String clip = game.clipboard();
            if (clip != null) for (char c : clip.trim().toCharArray()) address.type(c);
            return true;
        }
        return address.key(k);
    }

    private static boolean textFrameFocus;
    /** Platforms call this before drawing a screen... */
    public static void beginTextFrame() { textFrameFocus = false; }
    /** ...and this after: true if a focused text field was drawn (26.x turns on SDL text input). */
    public static boolean textFocused() { return textFrameFocus; }

    /** Minimal single-line text field. */
    static final class TextField {
        String text = "";
        int cursor;
        boolean focused;
        final int max;
        TextField(int max) { this.max = max; }

        boolean type(char c) {
            if (c < 32 || c == 127 || text.length() >= max) return false;
            text = text.substring(0, cursor) + c + text.substring(cursor);
            cursor++;
            return true;
        }

        boolean key(ConfigScreen.Key k) {
            switch (k) {
                case BACKSPACE: if (cursor > 0) { text = text.substring(0, cursor - 1) + text.substring(cursor); cursor--; } return true;
                case DELETE: if (cursor < text.length()) text = text.substring(0, cursor) + text.substring(cursor + 1); return true;
                case LEFT: cursor = Math.max(0, cursor - 1); return true;
                case RIGHT: cursor = Math.min(text.length(), cursor + 1); return true;
                case HOME: cursor = 0; return true;
                case END: cursor = text.length(); return true;
                case ESCAPE: focused = false; return true;
                default: return false;
            }
        }

        void render(Render r, int x, int y, int w, int h, String placeholder, int mx, int my) {
            if (focused) textFrameFocus = true;
            r.rect(x, y, x + w, y + h, 0xFF0A0B11);
            Ui.outline(r, x, y, x + w, y + h, focused ? Ui.withAlpha(Ui.ACCENT, 200) : 0x30FFFFFF);
            int ty = y + (h - r.fontHeight()) / 2 + 1;
            if (text.isEmpty() && !focused) {
                r.text(placeholder, x + 4, ty, Ui.FAINT, false);
                return;
            }
            // Keep the cursor visible by scrolling long text.
            String before = text.substring(0, cursor);
            int shift = Math.max(0, r.textWidth(before) - (w - 10));
            r.scissor(x + 1, y + 1, x + w - 1, y + h - 1);
            r.text(text, x + 4 - shift, ty, Ui.TEXT, false);
            if (focused && (System.currentTimeMillis() / 500) % 2 == 0) {
                int cx = x + 4 - shift + r.textWidth(before);
                r.rect(cx, ty - 1, cx + 1, ty + r.fontHeight() - 1, Ui.TEXT);
            }
            r.endScissor();
        }
    }
}
