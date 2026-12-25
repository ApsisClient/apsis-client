package dev.apsis.core;

/** The Apsis pause menu (Esc in game). */
public final class PauseMenu extends Menu {
    @Override public boolean pausesGame() { return true; }

    @Override
    protected void draw(Render r, final Game g, int mx, int my) {
        int w = r.width(), h = r.height();
        float intro = Math.min(1f, (System.currentTimeMillis() - openedAt) / 250f);
        r.gradient(0, 0, w, h, Ui.withAlpha(0x060810, (int) (0x70 * intro)), Ui.withAlpha(0x060810, (int) (0xB8 * intro)));

        NowPlaying np = a.nowPlaying;
        boolean music = a.spotify.enabled && np.showable();
        int pw = 228, bh = 20, gap = 4;
        int rows = 5 + (g.multiplayer() ? 1 : 0);
        int ph = 34 + rows * (bh + gap) + 6 + (music ? 52 : 0);
        int px = (w - pw) / 2, py = Math.max(6, (h - ph) / 2 + Math.round((1 - intro) * 6));
        Ui.glass(r, px, py, px + pw, py + ph, 0xE60D0F17);
        Ui.accentBar(r, px + 1, py, px + pw - 1, py + 1, 220);

        r.image("logo", px + 10, py + 8, 16, 16);
        r.text("Game Paused", px + 32, py + 9, Ui.TEXT, false);
        String where = g.multiplayer() && g.serverAddress() != null ? g.serverAddress() : "Singleplayer";
        small(r, Ui.trim(r, where, (int) ((pw - 44) / 0.75f)), px + 32, py + 19, Ui.FAINT);

        int x = px + 10, bw = pw - 20, half = (bw - gap) / 2, y = py + 34;
        button(r, x, y, bw, bh, "Back to Game", mx, my, true, new Runnable() { public void run() { g.resume(); } });
        y += bh + gap;
        button(r, x, y, half, bh, "Apsis Mods", mx, my, false, new Runnable() { public void run() { g.openConfig(); } });
        button(r, x + half + gap, y, half, bh, "HUD Layout", mx, my, false, new Runnable() { public void run() { g.openHudEditor(); } });
        y += bh + gap;
        button(r, x, y, half, bh, "Options", mx, my, false, new Runnable() { public void run() { g.openOptions(); } });
        button(r, x + half + gap, y, half, bh, "Resource Packs", mx, my, false, new Runnable() { public void run() { g.openResourcePacks(); } });
        y += bh + gap;
        if (g.multiplayer()) {
            button(r, x, y, bw, bh, "Switch Server", mx, my, false, new Runnable() { public void run() { g.openMultiplayer(); } });
            y += bh + gap;
        }
        button(r, x, y, bw, bh, g.hasModList() ? "Mods" : "More Options", mx, my, false, new Runnable() {
            public void run() { if (g.hasModList()) g.openMods(); else g.openClassicPause(); }
        });
        y += bh + gap;
        boolean dh = Ui.inside(mx, my, x, y, bw, bh);
        Ui.glass(r, x, y, x + bw, y + bh, dh ? 0xD03A1A24 : 0xB0161925);
        if (dh) Ui.outline(r, x, y, x + bw, y + bh, Ui.withAlpha(Ui.BAD, 160));
        String dl = g.multiplayer() ? "Disconnect" : "Save and Quit to Title";
        r.text(dl, x + (bw - r.textWidth(dl)) / 2, y + (bh - r.fontHeight()) / 2 + 1, dh ? 0xFFFFB3BB : Ui.TEXT, false);
        hot(x, y, bw, bh, new Runnable() { public void run() { g.disconnect(); } });
        y += bh + gap + 2;

        if (music) spotifyBar(r, x, y, bw, mx, my);

        // Vanilla pause screen (advancements, statistics, LAN) stays one click away.
        String classic = "Classic pause menu";
        int cw = r.textWidth(classic);
        boolean ch = Ui.inside(mx, my, w - cw - 8, h - 14, cw + 4, 12);
        r.text(classic, w - cw - 6, h - 12, ch ? Ui.TEXT : 0x80FFFFFF, true);
        hot(w - cw - 8, h - 14, cw + 4, 12, new Runnable() { public void run() { g.openClassicPause(); } });
        np.pollFromMenu();
    }

    private void spotifyBar(Render r, int x, int y, int w, int mx, int my) {
        final NowPlaying np = a.nowPlaying;
        int h = 46;
        Ui.glass(r, x, y, x + w, y + h, 0xC00A0C12);
        int dot = np.playing ? Ui.SPOTIFY : Ui.FAINT;
        r.rect(x + 7, y + 8, x + 11, y + 14, dot);
        r.rect(x + 6, y + 9, x + 12, y + 13, dot);
        small(r, "NOW PLAYING", x + 16, y + 8, Ui.MUTED);
        r.text(Ui.trim(r, np.title, w - 20), x + 7, y + 18, Ui.TEXT, false);
        small(r, Ui.trim(r, np.artist, (int) ((w - 92) / 0.75f)), x + 7, y + 30, Ui.MUTED);
        if (np.durationMs > 0) {
            float f = np.progressNow() / (float) np.durationMs;
            r.rect(x + 3, y + h - 3, x + w - 3, y + h - 2, 0x30FFFFFF);
            r.rect(x + 3, y + h - 3, x + 3 + Math.round((w - 6) * f), y + h - 2, Ui.SPOTIFY);
        }
        if (!np.canControl()) return;
        // Previous / play-pause / next, drawn as shapes so no font glyphs are needed.
        int by = y + 26, s = 14, bx = x + w - 3 * (s + 3) - 4;
        final String[] actions = {"previous", "toggle", "next"};
        for (int i = 0; i < 3; i++) {
            int cx = bx + i * (s + 3);
            boolean hov = Ui.inside(mx, my, cx, by, s, s);
            r.rect(cx, by, cx + s, by + s, hov ? 0x50FFFFFF : 0x20FFFFFF);
            int c = hov ? Ui.TEXT : 0xFFD8DBE6;
            Ui.mediaIcon(r, actions[i], cx + s / 2, by + s / 2, c, np.playing);
            final String act = actions[i];
            hot(cx, by, s, s, new Runnable() { public void run() { np.control(act); } });
        }
    }

    @Override
    public boolean keyPressed(ConfigScreen.Key k) {
        if (k == ConfigScreen.Key.ESCAPE) { if (game != null) game.resume(); return true; }
        return false;
    }
}
