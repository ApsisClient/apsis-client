package dev.apsis.core;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;

/** The Apsis world list. Editing, backups and deletion stay in the classic list. */
public final class WorldMenu extends Menu {
    private final SimpleDateFormat date = new SimpleDateFormat("MMM d, yyyy  HH:mm");

    @Override
    protected void draw(Render r, final Game g, int mx, int my) {
        backdrop(r, g);
        int w = r.width(), h = r.height();
        int top = header(r, "Singleplayer", mx, my);
        int x1 = Math.max(10, w / 2 - 200), x2 = Math.min(w - 10, w / 2 + 200), cw = x2 - x1;

        int half = (cw - 4) / 2;
        button(r, x1, top, half, 20, "Create New World", mx, my, true, new Runnable() { public void run() { g.createWorld(); } });
        button(r, x1 + half + 4, top, half, 20, "Edit or delete (classic list)", mx, my, false, new Runnable() {
            public void run() { g.openClassicSingleplayer(); }
        });

        List<Game.World> worlds = g.worlds();
        bodyX1 = x1; bodyX2 = x2; bodyY1 = top + 28; bodyY2 = h - 8;
        if (worlds == null) {
            r.text("Loading worlds...", x1 + 4, bodyY1 + 6, Ui.MUTED, false);
            return;
        }
        if (worlds.isEmpty()) {
            r.text("No worlds yet. Create one to get started.", x1 + 4, bodyY1 + 6, Ui.MUTED, false);
            return;
        }
        r.scissor(bodyX1, bodyY1, bodyX2, bodyY2);
        int rowH = 34, gap = 4, y = bodyY1 - scroll;
        for (final Game.World wd : worlds) {
            if (y + rowH >= bodyY1 && y <= bodyY2) {
                boolean hov = inBody(mx, my) && Ui.inside(mx, my, x1, y, cw, rowH) && !wd.locked;
                Ui.glass(r, x1, y, x2, y + rowH, hov ? 0xE0232842 : 0xC0141722);
                int tile = Ui.lerp(0xFF57D98A, Ui.ACCENT, (Math.abs(wd.id.hashCode()) % 100) / 100f);
                r.rect(x1 + 5, y + 5, x1 + 29, y + 29, Ui.withAlpha(tile, 60));
                String letter = wd.name.length() > 0 ? wd.name.substring(0, 1).toUpperCase(java.util.Locale.ROOT) : "?";
                r.text(letter, x1 + 17 - r.textWidth(letter) / 2, y + 13, Ui.TEXT, false);
                r.text(Ui.trim(r, wd.name, cw - 160), x1 + 36, y + 6, wd.locked ? Ui.MUTED : Ui.TEXT, false);
                String sub = wd.current ? "You're playing this world" : wd.locked ? "In use by another game" : wd.detail;
                small(r, Ui.trim(r, sub, (int) ((cw - 160) / 0.75f)), x1 + 36, y + 19,
                    wd.current ? Ui.GOOD : wd.locked ? Ui.BAD : Ui.MUTED);
                if (wd.lastPlayed > 0) {
                    String when = date.format(new Date(wd.lastPlayed));
                    small(r, when, x2 - 8 - Math.round(r.textWidth(when) * 0.75f), y + 8, Ui.FAINT);
                }
                if (hov) {
                    String play = "Play";
                    r.text(play, x2 - 10 - r.textWidth(play), y + 19, Ui.ACCENT, false);
                }
                if (!wd.locked) hotBody(x1, y, cw, rowH, new Runnable() { public void run() { g.openWorld(wd.id); } });
            }
            y += rowH + gap;
        }
        r.endScissor();
        scrollbar(r, worlds.size() * (rowH + gap));
    }
}
