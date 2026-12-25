package dev.apsis.core;

import java.util.ArrayList;
import java.util.List;

/** The Apsis server browser: direct connect, quick-join cards and saved servers with live ping. */
public final class ServerMenu extends Menu {
    private final TitleMenu.TextField address = new TitleMenu.TextField(64);
    private List<Game.Server> servers;
    private String message = "";

    public ServerMenu() { address.text = a.lastServer; address.cursor = address.text.length(); }

    @Override
    protected void draw(Render r, final Game g, int mx, int my) {
        if (servers == null) servers = g.servers();
        backdrop(r, g);
        int w = r.width(), h = r.height();
        int top = header(r, "Multiplayer", mx, my);
        int x1 = Math.max(10, w / 2 - 230), x2 = Math.min(w - 10, w / 2 + 230), cw = x2 - x1;

        // Direct connect
        Ui.glass(r, x1, top, x2, top + 30, 0xC00D0F17);
        small(r, "DIRECT CONNECT", x1 + 7, top + 4, Ui.MUTED);
        int fw = cw - 14 - 100;
        address.render(r, x1 + 7, top + 12, fw, 14, "Server address, e.g. play.example.net", mx, my);
        hot(x1 + 7, top + 12, fw, 14, new Runnable() { public void run() { address.focused = true; } });
        button(r, x2 - 95, top + 11, 44, 16, "Join", mx, my, true, new Runnable() { public void run() { join(); } });
        button(r, x2 - 48, top + 11, 41, 16, "Save", mx, my, false, new Runnable() { public void run() { save(); } });
        int y = top + 36;
        if (message.length() > 0) { small(r, message, x1 + 2, y, Ui.GOOD); y += 9; }

        // Quick join: the last server plus the first saved ones.
        List<String[]> quick = new ArrayList<String[]>();
        if (a.lastServer.length() > 0) quick.add(new String[] {"Last played", a.lastServer});
        for (Game.Server s : servers) {
            if (quick.size() >= 3) break;
            if (!s.address.equalsIgnoreCase(a.lastServer)) quick.add(new String[] {s.name, s.address});
        }
        if (!quick.isEmpty()) {
            small(r, "QUICK JOIN", x1 + 2, y + 2, Ui.MUTED);
            y += 11;
            int qw = (cw - 8) / 3;
            for (int i = 0; i < quick.size(); i++) {
                final String[] q = quick.get(i);
                int qx = x1 + i * (qw + 4);
                boolean hov = Ui.inside(mx, my, qx, y, qw, 30);
                Ui.glass(r, qx, y, qx + qw, y + 30, hov ? 0xE0232842 : 0xC0141722);
                if (i == 0 && a.lastServer.length() > 0) r.rect(qx, y + 4, qx + 1, y + 26, Ui.ACCENT);
                r.text(Ui.trim(r, q[0], qw - 40), qx + 6, y + 5, Ui.TEXT, false);
                small(r, Ui.trim(r, q[1], (int) ((qw - 12) / 0.75f)), qx + 6, y + 18, Ui.FAINT);
                pingBars(r, qx + qw - 22, y + 5, ServerPinger.get(q[1]));
                hot(qx, y, qw, 30, new Runnable() { public void run() { g.connect(q[1]); } });
            }
            y += 36;
        }

        // Saved servers
        small(r, "YOUR SERVERS (" + servers.size() + ")", x1 + 2, y + 2, Ui.MUTED);
        y += 11;
        bodyX1 = x1; bodyX2 = x2; bodyY1 = y; bodyY2 = h - 30;
        r.scissor(bodyX1, bodyY1, bodyX2, bodyY2);
        int cols = cw >= 380 ? 2 : 1, gap = 4, colW = (cw - gap * (cols - 1)) / cols, rowH = 40;
        int cy = bodyY1 - scroll;
        for (int i = 0; i < servers.size(); i++) {
            final Game.Server s = servers.get(i);
            int sx = x1 + (i % cols) * (colW + gap), sy = cy + (i / cols) * (rowH + gap);
            if (sy + rowH < bodyY1 || sy > bodyY2) continue;
            boolean hov = inBody(mx, my) && Ui.inside(mx, my, sx, sy, colW, rowH);
            ServerPinger.Status st = ServerPinger.get(s.address);
            Ui.glass(r, sx, sy, sx + colW, sy + rowH, hov ? 0xE0232842 : 0xC0141722);
            // Letter tile
            int tile = Ui.lerp(Ui.ACCENT, Ui.ACCENT_2, (Math.abs(s.name.hashCode()) % 100) / 100f);
            r.rect(sx + 5, sy + 5, sx + 35, sy + 35, Ui.withAlpha(tile, 70));
            String letter = s.name.length() > 0 ? s.name.substring(0, 1).toUpperCase(java.util.Locale.ROOT) : "?";
            r.text(letter, sx + 20 - r.textWidth(letter) / 2, sy + 16, Ui.TEXT, false);
            int tx = sx + 41, tw = colW - 41 - 46;
            r.text(Ui.trim(r, s.name, tw), tx, sy + 5, Ui.TEXT, false);
            String motd = st.done ? (st.online ? st.motd : "Can't reach server") : "Pinging...";
            small(r, Ui.trim(r, motd, (int) (tw / 0.75f)), tx, sy + 16, st.done && !st.online ? Ui.BAD : Ui.MUTED);
            small(r, Ui.trim(r, s.address, (int) (tw / 0.75f)), tx, sy + 27, Ui.FAINT);
            pingBars(r, sx + colW - 22, sy + 5, st);
            if (st.online && st.players >= 0) {
                String pl = st.players + "/" + st.maxPlayers;
                small(r, pl, sx + colW - 6 - Math.round(r.textWidth(pl) * 0.75f), sy + 27, Ui.MUTED);
            }
            hotBody(sx, sy, colW, rowH, new Runnable() { public void run() { g.connect(s.address); } });
        }
        if (servers.isEmpty()) r.text("No saved servers yet. Type an address above and press Save.", x1 + 4, bodyY1 + 6, Ui.MUTED, false);
        r.endScissor();
        int rowsN = (servers.size() + cols - 1) / cols;
        scrollbar(r, rowsN * (rowH + gap));

        // Footer
        int fy = h - 24;
        button(r, x1, fy, 90, 18, "Refresh", mx, my, false, new Runnable() {
            public void run() { ServerPinger.refreshAll(); servers = null; message = ""; }
        });
        button(r, x1 + 94, fy, 150, 18, "Edit servers (classic list)", mx, my, false, new Runnable() { public void run() { g.openClassicMultiplayer(); } });
    }

    /** Five signal bars: green when fast, red cross when unreachable, pulsing while pinging. */
    static void pingBars(Render r, int x, int y, ServerPinger.Status st) {
        int bars, color;
        if (!st.done) {
            bars = (int) ((System.currentTimeMillis() / 150) % 5) + 1;
            color = 0xFF6B7186;
        } else if (!st.online) {
            r.text("x", x + 8, y - 1, Ui.BAD, false);
            return;
        } else {
            int p = st.ping;
            bars = p < 150 ? 5 : p < 300 ? 4 : p < 600 ? 3 : p < 1000 ? 2 : 1;
            color = p < 150 ? Ui.GOOD : p < 300 ? 0xFFB5E36B : p < 600 ? 0xFFFFD166 : 0xFFFF8A5B;
        }
        for (int i = 0; i < 5; i++) {
            int bh = 2 + i * 2;
            r.rect(x + i * 3, y + 10 - bh, x + i * 3 + 2, y + 10, i < bars ? color : 0x30FFFFFF);
        }
        if (st.done && st.online) {
            String ms = st.ping + "ms";
            small(r, ms, x + 15 - Math.round(r.textWidth(ms) * 0.75f), y + 13, Ui.FAINT);
        }
    }

    private void join() {
        String s = address.text.trim();
        if (s.length() > 0 && game != null) game.connect(s);
    }

    private void save() {
        String s = address.text.trim();
        if (s.length() == 0 || game == null) return;
        for (Game.Server x : servers) if (x.address.equalsIgnoreCase(s)) { message = "Already in your list."; return; }
        game.addServer(s, s);
        servers = null;
        message = "Saved " + s + ".";
    }

    @Override protected void onClickAnywhere() { address.focused = false; }

    @Override public boolean charTyped(char c) { return address.focused && address.type(c); }

    @Override
    public boolean keyPressed(ConfigScreen.Key k) {
        if (address.focused) {
            if (k == ConfigScreen.Key.ENTER) { join(); return true; }
            if (k == ConfigScreen.Key.PASTE && game != null) {
                String clip = game.clipboard();
                if (clip != null) for (char c : clip.trim().toCharArray()) address.type(c);
                return true;
            }
            if (k != ConfigScreen.Key.ESCAPE) return address.key(k);
            address.focused = false;
            return true;
        }
        return super.keyPressed(k);
    }
}
