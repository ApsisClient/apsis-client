package dev.apsis.core;

/** Apsis look: dark glass panels, periwinkle-to-violet accents. */
public final class Ui {
    private Ui() {}

    public static final int ACCENT = 0xFF8C9CFF;
    public static final int ACCENT_2 = 0xFFB98CFF;
    public static final int TEXT = 0xFFF2F3F8;
    public static final int MUTED = 0xFF9AA0B4;
    public static final int FAINT = 0xFF5D6274;
    public static final int GLASS = 0xC80E1018;
    public static final int GLASS_HI = 0xE0151827;
    public static final int STROKE = 0x30FFFFFF;
    public static final int HUD_BG = 0x6A000000;
    public static final int GOOD = 0xFF57D98A;
    public static final int BAD = 0xFFFF5C6C;
    public static final int SPOTIFY = 0xFF1ED760;

    /** Rect with 1px rounded corners, a hairline border and a faint top highlight. */
    public static void glass(Render r, int x1, int y1, int x2, int y2, int fill) {
        r.rect(x1 + 1, y1, x2 - 1, y2, fill);
        r.rect(x1, y1 + 1, x1 + 1, y2 - 1, fill);
        r.rect(x2 - 1, y1 + 1, x2, y2 - 1, fill);
        outline(r, x1, y1, x2, y2, STROKE);
        r.rect(x1 + 2, y1 + 1, x2 - 2, y1 + 2, 0x14FFFFFF);
    }

    public static void outline(Render r, int x1, int y1, int x2, int y2, int c) {
        r.rect(x1 + 1, y1, x2 - 1, y1 + 1, c);
        r.rect(x1 + 1, y2 - 1, x2 - 1, y2, c);
        r.rect(x1, y1 + 1, x1 + 1, y2 - 1, c);
        r.rect(x2 - 1, y1 + 1, x2, y2 - 1, c);
    }

    /** Horizontal accent gradient approximated with vertical strips. */
    public static void accentBar(Render r, int x1, int y1, int x2, int y2, int alpha) {
        int w = x2 - x1;
        int steps = Math.max(1, Math.min(24, w / 4));
        for (int i = 0; i < steps; i++) {
            int a = x1 + w * i / steps, b = x1 + w * (i + 1) / steps;
            r.rect(a, y1, b, y2, withAlpha(lerp(ACCENT, ACCENT_2, i / (float) Math.max(1, steps - 1)), alpha));
        }
    }

    public static boolean button(Render r, int x, int y, int w, int h, String label, int mx, int my, boolean primary) {
        boolean hover = inside(mx, my, x, y, w, h);
        if (primary) {
            accentBar(r, x + 1, y + 1, x + w - 1, y + h - 1, hover ? 255 : 220);
            outline(r, x, y, x + w, y + h, 0x40FFFFFF);
        } else {
            glass(r, x, y, x + w, y + h, hover ? 0xD0262A3C : 0xB0161925);
            if (hover) outline(r, x, y, x + w, y + h, withAlpha(ACCENT, 140));
        }
        int tw = r.textWidth(label);
        r.text(label, x + (w - tw) / 2, y + (h - r.fontHeight()) / 2 + 1, primary ? 0xFF0B0D14 : TEXT, false);
        return hover;
    }

    // ---- Restyled vanilla widgets (Options, Resource Packs, Controls, mod screens) ----

    /** Background of a vanilla button; the platform draws the label on top. */
    public static void widget(Render r, int x, int y, int w, int h, boolean hovered, boolean active) {
        if (!active) {
            glass(r, x, y, x + w, y + h, 0x900F1118);
            return;
        }
        glass(r, x, y, x + w, y + h, hovered ? 0xE0262A3C : 0xC8161925);
        if (hovered) {
            outline(r, x, y, x + w, y + h, withAlpha(ACCENT, 170));
            accentBar(r, x + 2, y + h - 2, x + w - 2, y + h - 1, 200);
        }
    }

    /** Slider track and handle; value is 0..1. */
    public static void slider(Render r, int x, int y, int w, int h, boolean hovered, boolean active, double value) {
        widget(r, x, y, w, h, hovered, active);
        int kx = x + 2 + (int) Math.round((w - 10) * Math.max(0, Math.min(1, value)));
        accentBar(r, x + 2, y + h - 3, Math.max(x + 3, kx + 3), y + h - 2, active ? 230 : 90);
        r.rect(kx, y + 2, kx + 6, y + h - 2, active ? (hovered ? 0xFFFFFFFF : 0xFFD8DBE6) : 0xFF5D6274);
    }

    /** Full-screen background for vanilla menus: dimmed world in game, Apsis art on the title side. */
    public static void screenBackground(Render r, boolean inWorld) {
        int w = r.width(), h = r.height();
        if (inWorld) {
            r.gradient(0, 0, w, h, 0xA0060810, 0xD0060810);
        } else {
            r.image("background", 0, 0, w, h);
            r.gradient(0, 0, w, h, 0x90000000, 0xD8000000);
        }
    }

    /** Darker band behind scrolling lists, replacing the dirt/menu texture. */
    public static void listBackground(Render r, int x1, int y1, int x2, int y2) {
        r.rect(x1, y1, x2, y2, 0x700A0C12);
    }

    public static void toggle(Render r, int x, int y, boolean on) {
        int w = 18, h = 10;
        r.rect(x + 1, y, x + w - 1, y + h, on ? ACCENT : 0xFF2A2E3D);
        r.rect(x, y + 1, x + w, y + h - 1, on ? ACCENT : 0xFF2A2E3D);
        int kx = on ? x + w - 9 : x + 1;
        r.rect(kx + 1, y + 1, kx + 7, y + h - 1, 0xFFFFFFFF);
        r.rect(kx, y + 2, kx + 8, y + h - 2, 0xFFFFFFFF);
    }

    public static String trim(Render r, String s, int maxW) {
        if (r.textWidth(s) <= maxW) return s;
        String dots = "...";
        int end = s.length();
        while (end > 0 && r.textWidth(s.substring(0, end) + dots) > maxW) end--;
        return s.substring(0, end) + dots;
    }

    public static boolean inside(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && my >= y && mx < x + w && my < y + h;
    }

    public static int withAlpha(int argb, int a) { return (argb & 0xFFFFFF) | (Math.max(0, Math.min(255, a)) << 24); }

    public static int lerp(int c1, int c2, float t) {
        t = Math.max(0, Math.min(1, t));
        int a = (int) (((c1 >>> 24) & 255) + (((c2 >>> 24) & 255) - ((c1 >>> 24) & 255)) * t);
        int rr = (int) (((c1 >> 16) & 255) + (((c2 >> 16) & 255) - ((c1 >> 16) & 255)) * t);
        int gg = (int) (((c1 >> 8) & 255) + (((c2 >> 8) & 255) - ((c1 >> 8) & 255)) * t);
        int bb = (int) ((c1 & 255) + ((c2 & 255) - (c1 & 255)) * t);
        return (a << 24) | (rr << 16) | (gg << 8) | bb;
    }

    /** HSB to opaque RGB without java.awt (AWT and GLFW don't mix on macOS). */
    public static int hsb(float h, float s, float v) {
        h = (h - (float) Math.floor(h)) * 6f;
        int i = (int) h;
        float f = h - i, p = v * (1 - s), q = v * (1 - s * f), t = v * (1 - s * (1 - f));
        float r, g, b;
        switch (i) {
            case 0: r = v; g = t; b = p; break;
            case 1: r = q; g = v; b = p; break;
            case 2: r = p; g = v; b = t; break;
            case 3: r = p; g = q; b = v; break;
            case 4: r = t; g = p; b = v; break;
            default: r = v; g = p; b = q; break;
        }
        return 0xFF000000 | ((int) (r * 255) << 16) | ((int) (g * 255) << 8) | (int) (b * 255);
    }

    /** Durability color: green when full, through amber, to red. */
    public static int health(float frac) {
        frac = Math.max(0, Math.min(1, frac));
        return frac > 0.5f ? lerp(0xFFFFD166, GOOD, (frac - 0.5f) * 2) : lerp(BAD, 0xFFFFD166, frac * 2);
    }

    /**
     * Media icon centered on (cx, cy), drawn from rectangles so no font glyphs are needed.
     * kind: previous, toggle, next, shuffle, repeat, repeatOne.
     */
    public static void mediaIcon(Render r, String kind, int cx, int cy, int c, boolean playing) {
        if ("toggle".equals(kind)) {
            if (playing) { r.rect(cx - 3, cy - 3, cx - 1, cy + 4, c); r.rect(cx + 1, cy - 3, cx + 3, cy + 4, c); }
            else triangle(r, cx - 2, cy, 5, c, true);
        } else if ("next".equals(kind) || "previous".equals(kind)) {
            boolean right = "next".equals(kind);
            triangle(r, right ? cx - 3 : cx + 2, cy, 4, c, right);
            r.rect(right ? cx + 2 : cx - 3, cy - 3, right ? cx + 3 : cx - 2, cy + 4, c);
        } else if ("shuffle".equals(kind)) {
            // Two crossing diagonals with arrow tips on the right.
            for (int i = 0; i < 7; i++) {
                r.rect(cx - 4 + i, cy - 3 + i, cx - 3 + i, cy - 2 + i, c);
                r.rect(cx - 4 + i, cy + 3 - i, cx - 3 + i, cy + 4 - i, c);
            }
            r.rect(cx + 1, cy - 4, cx + 4, cy - 3, c); r.rect(cx + 3, cy - 4, cx + 4, cy - 1, c);
            r.rect(cx + 1, cy + 4, cx + 4, cy + 5, c); r.rect(cx + 3, cy + 2, cx + 4, cy + 5, c);
        } else if ("repeat".equals(kind) || "repeatOne".equals(kind)) {
            r.rect(cx - 4, cy - 3, cx + 4, cy - 2, c);   // top
            r.rect(cx - 4, cy + 3, cx + 4, cy + 4, c);   // bottom
            r.rect(cx - 5, cy - 3, cx - 4, cy + 1, c);   // left
            r.rect(cx + 4, cy, cx + 5, cy + 4, c);       // right
            r.rect(cx + 2, cy - 5, cx + 3, cy, c);       // arrow head on the top line
            if ("repeatOne".equals(kind)) r.rect(cx, cy - 1, cx + 1, cy + 3, c);
        }
    }

    /** Small solid triangle pointing right (or left) with its flat side at x. */
    public static void triangle(Render r, int x, int cy, int size, int c, boolean right) {
        for (int i = 0; i < size; i++) {
            int half = size - 1 - i;
            if (right) r.rect(x + i, cy - half, x + i + 1, cy + half + 1, c);
            else r.rect(x - i, cy - half, x - i + 1, cy + half + 1, c);
        }
    }

    // ---- Discord ----

    public static final int DISCORD = 0xFF5865F2;
    public static final int SPEAKING = 0xFF23A55A;

    /** Filled circle centered on (cx, cy), built from one-pixel rows. */
    public static void disc(Render r, int cx, int cy, float rad, int c) {
        int r0 = (int) Math.ceil(rad);
        for (int dy = -r0; dy < r0; dy++) {
            float yy = dy + 0.5f;
            float half = (float) Math.sqrt(Math.max(0, rad * rad - yy * yy));
            if (half < 0.5f) continue;
            r.rect(Math.round(cx - half), cy + dy, Math.round(cx + half), cy + dy + 1, c);
        }
    }

    /** Ring between two radii (also from rows, so translucent colors don't double up). */
    public static void ring(Render r, int cx, int cy, float inner, float outer, int c) {
        int r0 = (int) Math.ceil(outer);
        for (int dy = -r0; dy < r0; dy++) {
            float yy = dy + 0.5f;
            float ho = (float) Math.sqrt(Math.max(0, outer * outer - yy * yy));
            if (ho < 0.5f) continue;
            float hi = inner * inner - yy * yy > 0 ? (float) Math.sqrt(inner * inner - yy * yy) : 0;
            int xo1 = Math.round(cx - ho), xo2 = Math.round(cx + ho);
            if (hi < 0.5f) { r.rect(xo1, cy + dy, xo2, cy + dy + 1, c); continue; }
            int xi1 = Math.round(cx - hi), xi2 = Math.round(cx + hi);
            if (xi1 > xo1) r.rect(xo1, cy + dy, xi1, cy + dy + 1, c);
            if (xo2 > xi2) r.rect(xi2, cy + dy, xo2, cy + dy + 1, c);
        }
    }

    /** Stable avatar color for a Discord user id. */
    public static int avatarColor(String id) {
        int h = (id == null ? 0 : id.hashCode()) * 0x9E3779B9;
        h ^= h >>> 15;
        return hsb(((h & 0x7FFFFFFF) % 360) / 360f, 0.45f, 0.62f);
    }

    /**
     * Round avatar with the person's initial. Speaking adds a soft glow and a green ring
     * (pulsing slightly); quiet people get a faint outline.
     */
    public static void avatar(Render r, int cx, int cy, int rad, String name, String id, boolean speaking) {
        if (speaking) {
            float pulse = (float) (0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 160.0));
            ring(r, cx, cy, rad + 1.5f, rad + 3.5f + pulse, withAlpha(SPEAKING, 60 + (int) (40 * pulse)));
            ring(r, cx, cy, rad - 0.5f, rad + 1.5f, SPEAKING);
        } else {
            ring(r, cx, cy, rad, rad + 1f, 0x30FFFFFF);
        }
        disc(r, cx, cy, speaking ? rad - 0.5f : rad, avatarColor(id));
        String letter = name == null || name.length() == 0 ? "?" : name.substring(0, 1).toUpperCase(java.util.Locale.ROOT);
        r.text(letter, cx - (r.textWidth(letter) - 1) / 2, cy - r.fontHeight() / 2 + 1, 0xFFFFFFFF, false);
    }

    /** 8x10 microphone (crossed out when muted). */
    public static void micIcon(Render r, int x, int y, int c, boolean crossed) {
        r.rect(x + 3, y, x + 6, y + 6, c);
        r.rect(x + 1, y + 3, x + 2, y + 6, c);
        r.rect(x + 7, y + 3, x + 8, y + 6, c);
        r.rect(x + 2, y + 6, x + 7, y + 7, c);
        r.rect(x + 4, y + 7, x + 5, y + 9, c);
        r.rect(x + 2, y + 9, x + 7, y + 10, c);
        if (crossed) slash(r, x, y, 9, 10);
    }

    /** 9x10 headphones (crossed out when deafened). */
    public static void headphonesIcon(Render r, int x, int y, int c, boolean crossed) {
        r.rect(x + 2, y, x + 7, y + 1, c);
        r.rect(x + 1, y + 1, x + 2, y + 2, c);
        r.rect(x + 7, y + 1, x + 8, y + 2, c);
        r.rect(x, y + 2, x + 1, y + 6, c);
        r.rect(x + 8, y + 2, x + 9, y + 6, c);
        r.rect(x, y + 5, x + 3, y + 10, c);
        r.rect(x + 6, y + 5, x + 9, y + 10, c);
        if (crossed) slash(r, x, y, 9, 10);
    }

    private static void slash(Render r, int x, int y, int w, int h) {
        for (int i = 0; i < h; i++) {
            int sx = x + w - 1 - i * w / h;
            r.rect(sx - 1, y + i, sx + 1, y + i + 1, BAD);
        }
    }
}
