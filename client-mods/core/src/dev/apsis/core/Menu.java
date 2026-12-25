package dev.apsis.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Base for the Apsis full-screen menus (pause, servers, worlds). Immediate-mode like the
 * title screen: each frame draws and records clickable regions; a platform screen forwards input.
 */
public abstract class Menu {
    private static final class Hot {
        final int x, y, w, h; final Runnable run; final boolean body;
        Hot(int x, int y, int w, int h, Runnable run, boolean body) { this.x = x; this.y = y; this.w = w; this.h = h; this.run = run; this.body = body; }
    }

    protected final Apsis a = Apsis.get();
    private final List<Hot> hots = new ArrayList<Hot>();
    protected Game game;
    protected boolean closeRequested;
    protected int scroll, maxScroll;
    protected int bodyX1, bodyY1, bodyX2, bodyY2;
    protected final long openedAt = System.currentTimeMillis();

    public boolean closeRequested() { return closeRequested; }
    /** True for the pause menu: the platform screen should pause singleplayer. */
    public boolean pausesGame() { return false; }

    public final void render(Render r, Game g, int mx, int my) {
        game = g;
        hots.clear();
        draw(r, g, mx, my);
    }

    protected abstract void draw(Render r, Game g, int mx, int my);

    // --------------------------------------------------------------- helpers

    protected void hot(int x, int y, int w, int h, Runnable run) { hots.add(new Hot(x, y, w, h, run, false)); }
    protected void hotBody(int x, int y, int w, int h, Runnable run) { hots.add(new Hot(x, y, w, h, run, true)); }
    protected boolean inBody(int mx, int my) { return mx >= bodyX1 && mx < bodyX2 && my >= bodyY1 && my < bodyY2; }

    protected boolean button(Render r, int x, int y, int w, int h, String label, int mx, int my, boolean primary, Runnable run) {
        boolean hov = Ui.button(r, x, y, w, h, label, mx, my, primary);
        hot(x, y, w, h, run);
        return hov;
    }

    /** Draws the backdrop: the world dimmed when in game, else the Apsis background image. */
    protected void backdrop(Render r, Game g) {
        int w = r.width(), h = r.height();
        if (g.inWorld()) {
            r.gradient(0, 0, w, h, 0x90060810, 0xC0060810);
        } else {
            r.image("background", 0, 0, w, h);
            r.gradient(0, 0, w, h, 0x60000000, 0xC8000000);
        }
    }

    /** Header with logo, title and a Back link; returns the y where content starts. */
    protected int header(Render r, String title, int mx, int my) {
        int w = r.width();
        r.image("logo", 10, 8, 18, 18);
        r.text(title, 34, 13, Ui.TEXT, true);
        String back = "< Back";
        int bw = r.textWidth(back) + 12;
        boolean hov = Ui.inside(mx, my, w - bw - 8, 8, bw, 18);
        Ui.glass(r, w - bw - 8, 8, w - 8, 26, hov ? 0xD0262A3C : 0xA0161925);
        r.text(back, w - bw - 2, 13, hov ? Ui.TEXT : Ui.MUTED, false);
        hot(w - bw - 8, 8, bw, 18, new Runnable() { public void run() { closeRequested = true; } });
        Ui.accentBar(r, 10, 31, w - 10, 32, 120);
        return 38;
    }

    protected void scrollbar(Render r, int contentH) {
        maxScroll = Math.max(0, contentH - (bodyY2 - bodyY1));
        scroll = Math.max(0, Math.min(scroll, maxScroll));
        if (maxScroll <= 0) return;
        int trackH = bodyY2 - bodyY1;
        int thumbH = Math.max(14, trackH * trackH / contentH);
        int thumbY = bodyY1 + (trackH - thumbH) * scroll / maxScroll;
        r.rect(bodyX2 + 3, thumbY, bodyX2 + 5, thumbY + thumbH, 0x60FFFFFF);
    }

    protected static void small(Render r, String s, int x, int y, int color) {
        r.push();
        r.translate(x, y);
        r.scale(0.75f);
        r.text(s, 0, 0, color, false);
        r.pop();
    }

    // ----------------------------------------------------------------- input

    public boolean mouseClicked(int mx, int my, int button) {
        onClickAnywhere();
        for (int i = hots.size() - 1; i >= 0; i--) {
            Hot h = hots.get(i);
            if (h.body && !inBody(mx, my)) continue;
            if (!Ui.inside(mx, my, h.x, h.y, h.w, h.h)) continue;
            if (button == 0 && h.run != null) h.run.run();
            return true;
        }
        return false;
    }

    protected void onClickAnywhere() {}

    public void mouseScrolled(double amount) {
        scroll = Math.max(0, Math.min(maxScroll, scroll - (int) Math.signum(amount) * 20));
    }

    public boolean keyPressed(ConfigScreen.Key k) {
        if (k == ConfigScreen.Key.ESCAPE) { closeRequested = true; return true; }
        return false;
    }

    public boolean charTyped(char c) { return false; }
}
