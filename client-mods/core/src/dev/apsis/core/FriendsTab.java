package dev.apsis.core;

import java.util.ArrayList;
import java.util.List;

/** The Right-Shift menu's Friends tab: who's online, requests, and direct messages. */
final class FriendsTab {
    private static final int ROW = 24;
    private final ConfigScreen s;
    private final FriendsState f = Apsis.get().friends;
    private final TitleMenu.TextField add = new TitleMenu.TextField(40), chat = new TitleMenu.TextField(FriendsState.MAX_MESSAGE);
    /** The friend whose chat is open, or null for the list. */
    private String open;
    private int lastCount = -1;

    FriendsTab(ConfigScreen s) { this.s = s; }

    private TitleMenu.TextField field() { return open != null ? chat : add; }
    boolean focused() { return f.ready() && field().focused; }
    void blur() { add.focused = false; chat.focused = false; }
    void type(char c) { field().type(c); }

    void openChat(String id) {
        open = id; lastCount = -1;
        chat.text = ""; chat.cursor = 0; chat.focused = true; add.focused = false;
        f.open(id);
    }

    void back() { if (open != null) { open = null; blur(); f.close(); } }

    /** Returns true if the key was handled. */
    boolean key(ConfigScreen.Key k, Game g) {
        if (!focused()) {
            if (k == ConfigScreen.Key.ESCAPE && open != null) { back(); return true; }
            return false;
        }
        if (k == ConfigScreen.Key.ENTER) { submit(); return true; }
        if (k == ConfigScreen.Key.PASTE && g != null) {
            String c = g.clipboard();
            if (c != null) for (char ch : c.toCharArray()) field().type(ch);
            return true;
        }
        return field().key(k);
    }

    private void submit() {
        TitleMenu.TextField t = field();
        String v = t.text.trim();
        if (v.length() == 0) return;
        if (open == null) f.add(v);
        else { f.message(open, v); lastCount = -1; }
        t.text = ""; t.cursor = 0;
    }

    /** Fixed part above the list; returns its height. */
    int header(Render r, final int mx, final int my) {
        int x1 = s.bodyX1, x2 = s.bodyX2, y = s.bodyY1;
        if (!f.ready()) return 0;
        FriendsState.Friend c = open == null ? null : f.find(open);
        if (open != null && (c == null || !c.isFriend())) { open = null; c = null; blur(); }
        if (c != null) {
            Ui.button(r, x1, y, 34, 16, "Back", mx, my, false);
            s.hot(x1, y, 34, 16, new Runnable() { public void run() { back(); } });
            dot(r, x1 + 44, y + 8, c);
            r.text(c.name, x1 + 52, y + 4, Ui.TEXT, false);
            int nx = x1 + 58 + r.textWidth(c.name);
            s.tiny(r, Ui.trim(r, c.statusText(), (int) ((x2 - nx) / 0.75f)), nx, y + 5, Ui.MUTED, false);
            // The message box sits under the scrolling messages.
            s.bodyY2 -= 21;
            int by = s.bodyY2 + 4, bw = x2 - x1 - 46;
            chat.render(r, x1, by, bw, 16, "Message " + c.name, mx, my);
            s.hot(x1, by, bw, 16, new Runnable() { public void run() { chat.focused = true; } });
            Ui.button(r, x2 - 42, by, 42, 16, "Send", mx, my, true);
            s.hot(x2 - 42, by, 42, 16, new Runnable() { public void run() { submit(); chat.focused = true; } });
            return 21;
        }
        int kx = x2 - 74, fw = kx - 44 - 40 - x1;
        add.render(r, x1, y, fw, 16, "Add: username or friend code", mx, my);
        s.hot(x1, y, fw, 16, new Runnable() { public void run() { add.focused = true; } });
        Ui.button(r, x1 + fw + 4, y, 32, 16, "Add", mx, my, true);
        s.hot(x1 + fw + 4, y, 32, 16, new Runnable() { public void run() { submit(); } });
        s.tiny(r, "Open key", kx - 38, y + 5, Ui.FAINT, false);
        s.keyBox(r, mx, my, kx, y + 2, 74, 12, Apsis.get().friendsPanel, false);
        boolean say = f.notice.length() > 0 && System.currentTimeMillis() - f.noticeAt < 6000;
        String line = say ? f.notice : (f.demo ? "Offline demo: these friends aren't real.  " : "") + "You: " + f.me + "  |  Friend code: " + f.code;
        s.tiny(r, Ui.trim(r, line, (int) ((x2 - x1 - 90) / 0.75f)), x1 + 2, y + 21, say ? (f.noticeBad ? Ui.BAD : Ui.GOOD) : Ui.MUTED, false);
        final Setting.Bool n = Apsis.get().friendsPanel.notify;
        String t = n.value ? "Message alerts: on" : "Message alerts: off";
        int nw = (int) (r.textWidth(t) * 0.75f) + 2;
        s.tiny(r, t, x2 - nw, y + 21, Ui.inside(mx, my, x2 - nw, y + 18, nw, 11) ? Ui.TEXT : n.value ? Ui.MUTED : Ui.FAINT, false);
        s.hot(x2 - nw, y + 18, nw, 11, new Runnable() { public void run() { n.value = !n.value; Apsis.get().markDirty(); } });
        return 31;
    }

    /** The scrolling part; returns its full height. */
    int list(Render r, int mx, int my) {
        int x1 = s.bodyX1, x2 = s.bodyX2, y = s.bodyY1 - s.scroll;
        String[] help = null;
        if (!f.available()) help = new String[] {"Start the game from the Apsis launcher to use Friends."};
        else if ("needs-name".equals(f.status)) help = new String[] {"Pick a username first.", "Open Friends in the Apsis launcher to choose one."};
        else if ("error".equals(f.status)) help = new String[] {f.error};
        else if (!f.ready()) help = new String[] {"Connecting..."};
        else if (open == null && f.friends.isEmpty()) help = new String[] {"No friends yet.", "Add someone above, or give them your friend code."};
        if (help != null) {
            for (int i = 0; i < help.length; i++) r.text(Ui.trim(r, help[i], x2 - x1 - 8), x1 + 4, y + 6 + i * 12, i == 0 ? Ui.TEXT : Ui.MUTED, false);
            return help.length * 12 + 10;
        }
        if (open != null) return messages(r, x1, x2, y);
        for (int i = 0; i < f.friends.size(); i++) row(r, f.friends.get(i), x1, x2, y + i * ROW, mx, my);
        return f.friends.size() * ROW;
    }

    private void row(Render r, final FriendsState.Friend p, int x1, int x2, int y, int mx, int my) {
        if (y + ROW < s.bodyY1 || y > s.bodyY2) return;
        boolean hov = s.inBody(mx, my) && Ui.inside(mx, my, x1, y, x2 - x1, ROW - 1);
        if (hov && p.isFriend()) r.rect(x1, y, x2, y + ROW - 1, 0x16FFFFFF);
        Ui.avatar(r, x1 + 13, y + 11, 7, p.name, p.id, false);
        dot(r, x1 + 19, y + 17, p);
        int right = p.isFriend() ? x2 - 28 : p.received() ? x2 - 112 : x2 - 56;
        r.text(p.name, x1 + 27, y + 3, p.online() || p.received() ? Ui.TEXT : Ui.MUTED, false);
        s.tiny(r, Ui.trim(r, p.statusText(), (int) ((right - x1 - 27) / 0.75f)), x1 + 27, y + 14, "ingame".equals(p.status) && p.isFriend() ? Ui.GOOD : Ui.FAINT, false);
        if (p.isFriend()) {
            s.hotBody(x1, y, x2 - x1, ROW - 1, new Runnable() { public void run() { openChat(p.id); s.scroll = 0; } });
            if (p.unread > 0) {
                String n = p.unread > 99 ? "99+" : String.valueOf(p.unread);
                int w = r.textWidth(n) + 8;
                r.rect(x2 - w - 6, y + 5, x2 - 6, y + 18, Ui.ACCENT);
                r.text(n, x2 - w - 2, y + 8, 0xFF0A0C12, false);
            }
            return;
        }
        int bx = x2 - 52;
        Ui.button(r, bx, y + 3, 50, 16, p.received() ? "Decline" : "Cancel", mx, my, false);
        s.hotBody(bx, y + 3, 50, 16, new Runnable() { public void run() { f.decline(p.id); } });
        if (p.received()) {
            Ui.button(r, bx - 54, y + 3, 50, 16, "Accept", mx, my, true);
            s.hotBody(bx - 54, y + 3, 50, 16, new Runnable() { public void run() { f.accept(p.id); } });
        }
    }

    private int messages(Render r, int x1, int x2, int y) {
        if (!open.equals(f.chatId) && f.messages.isEmpty()) { r.text("Loading...", x1 + 4, y + 6, Ui.MUTED, false); return 20; }
        if (f.messages.isEmpty()) { r.text("No messages yet. Say hi!", x1 + 4, y + 6, Ui.MUTED, false); return 20; }
        int max = (x2 - x1) * 7 / 10, lh = r.fontHeight() + 1, view = s.bodyY2 - s.bodyY1;
        List<List<String>> lines = new ArrayList<List<String>>();
        int total = 0;
        for (FriendsState.Message m : f.messages) { List<String> l = wrap(r, m.body, max - 10); lines.add(l); total += l.size() * lh + 9; }
        // A new message (or a chat just opened) scrolls to the end.
        if (f.messages.size() != lastCount) { lastCount = f.messages.size(); s.scroll = Math.max(0, total - view); y = s.bodyY1 - s.scroll; }
        if (total < view) y = s.bodyY2 - total;
        for (int i = 0; i < lines.size(); i++) {
            List<String> l = lines.get(i);
            boolean mine = f.messages.get(i).mine;
            int h = l.size() * lh + 6, w = 0;
            for (String t : l) w = Math.max(w, r.textWidth(t));
            int bx = mine ? x2 - w - 14 : x1;
            if (y + h >= s.bodyY1 && y <= s.bodyY2) {
                r.rect(bx, y, bx + w + 10, y + h, mine ? 0xFF2B3360 : 0xFF1B1E2A);
                for (int j = 0; j < l.size(); j++) r.text(l.get(j), bx + 5, y + 4 + j * lh, Ui.TEXT, false);
            }
            y += h + 3;
        }
        return total;
    }

    private static void dot(Render r, int x, int y, FriendsState.Friend p) {
        Ui.disc(r, x, y, 2.5f, !p.online() ? Ui.FAINT : "ingame".equals(p.status) ? Ui.GOOD : Ui.ACCENT);
    }

    /** Lines that fit {@code width}; words longer than a line are split. */
    private static List<String> wrap(Render r, String text, int width) {
        List<String> out = new ArrayList<String>();
        String line = "";
        for (String w : text.split(" ")) {
            String t = line.length() == 0 ? w : line + " " + w;
            if (r.textWidth(t) <= width) { line = t; continue; }
            if (line.length() > 0) out.add(line);
            while (r.textWidth(w) > width) {
                int n = w.length() - 1;
                while (n > 1 && r.textWidth(w.substring(0, n)) > width) n--;
                out.add(w.substring(0, n));
                w = w.substring(n);
            }
            line = w;
        }
        out.add(line);
        return out;
    }
}
