package dev.apsis.core;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Server Address, Pack Display and Memory HUD elements, plus Clear / Connected Glass, Low Fire
 * and the Weather Changer. Everything here is client-side only: other players and the server see
 * nothing different.
 */
public final class Visuals {
    private Visuals() {}

    // ================================================================= Server Address

    public static final class ServerAddress extends HudModule {
        public final Setting.Bool icon, singleplayer;
        public ServerAddress() {
            super("serverip", "Server Address", false, 0.80f, 0.012f, "The server you're on, with its icon.");
            icon = add(new Setting.Bool("icon", "Server icon", true));
            singleplayer = add(new Setting.Bool("singleplayer", "Show in singleplayer", false));
        }
        public boolean visible(Game g) { return g.inWorld() && (g.multiplayer() || singleplayer.value); }
        public int[] draw(Render r, Game g, boolean editing) {
            String text = g.multiplayer() && g.serverAddress() != null ? g.serverAddress() : editing && !g.inWorld() ? "mc.hypixel.net" : "Singleplayer";
            int h = r.fontHeight() + 5;
            int tx = 4;
            if (icon.value) tx = 4 + h - 2 + 3;
            int w = r.textWidth(text) + tx + 4;
            if (background.value) r.rect(0, 0, w, h, Ui.HUD_BG);
            if (icon.value) {
                int s = h - 4;
                if (!g.multiplayer() || !r.icon("server", 3, 2, s)) serverGlyph(r, 3, 2, s, textColor.get());
            }
            r.text(text, tx, 3, textColor.get(), !background.value);
            return new int[] {w, h};
        }
    }

    /** A little server rack, for singleplayer or a server without an icon. */
    static void serverGlyph(Render r, int x, int y, int s, int color) {
        int row = Math.max(2, (s - 2) / 3);
        for (int i = 0; i < 3; i++) {
            int ry = y + i * (row + 1);
            r.rect(x, ry, x + s, ry + row, Ui.withAlpha(color, 0x90));
            r.rect(x + s - 3, ry + row / 2, x + s - 2, ry + row / 2 + 1, 0xFF7CFFB2);
        }
    }

    // ================================================================= Pack Display

    public static final class PackDisplay extends HudModule {
        public final Setting.Bool icon, hideDefault;
        public PackDisplay() {
            super("packdisplay", "Pack Display", false, 0.80f, 0.068f, "The resource pack you're using, with its icon.");
            icon = add(new Setting.Bool("icon", "Pack icon", true));
            hideDefault = add(new Setting.Bool("hideDefault", "Hide with the default pack", true));
        }
        public boolean visible(Game g) { return !hideDefault.value || g.packName() != null; }
        public int[] draw(Render r, Game g, boolean editing) {
            String name = g.packName();
            String text = name != null ? name : "Default";
            int h = icon.value ? 20 : r.fontHeight() + 5;
            int tx = icon.value ? 23 : 4;
            int w = r.textWidth(text) + tx + 5;
            if (background.value) r.rect(0, 0, w, h, Ui.HUD_BG);
            if (icon.value && (name == null || !r.icon("pack", 2, 2, 16))) {
                r.gradient(2, 2, 18, 18, 0xFF6DB3FF, 0xFF3A55C8);
                r.rect(5, 9, 15, 11, 0xC0FFFFFF);
            }
            r.text(text, tx, (h - r.fontHeight()) / 2 + 1, textColor.get(), !background.value);
            return new int[] {w, h};
        }
    }

    // ================================================================= Memory

    public static final class Memory extends HudModule {
        public final Setting.Choice style;
        public Memory() {
            super("memory", "Memory", false, 0.006f, 0.64f, "How much of Minecraft's memory (RAM) is in use.");
            style = add(new Setting.Choice("style", "Show", 2, "Percent", "Used / Max", "Both"));
        }
        public int[] draw(Render r, Game g, boolean editing) {
            Runtime rt = Runtime.getRuntime();
            long used = rt.totalMemory() - rt.freeMemory(), max = rt.maxMemory();
            int pct = (int) Math.round(100.0 * used / Math.max(1, max));
            String sizes = String.format(Locale.ROOT, "%.1f / %.1f GB", used / 1073741824.0, max / 1073741824.0);
            String text = style.index == 0 ? "RAM " + pct + "%" : style.index == 1 ? "RAM " + sizes : "RAM " + pct + "%  " + sizes;
            return textBox(r, text);
        }
    }

    // ================================================================= Clear / Connected Glass

    public static final class ClearGlass extends Module {
        public final Setting.Choice style;
        public final Setting.Bool stained;
        private String applied;
        private int pendingTicks;

        public ClearGlass() {
            super("clearglass", "Clear Glass", Category.GAMEPLAY, false,
                "Clean: glass without the white streaks. Connected: stained glass loses its borders too, so coloured walls look like one pane.");
            style = add(new Setting.Choice("style", "Style", 0, "Clean", "Connected"));
            stained = add(new Setting.Bool("stained", "Stained glass too", true));
            applied = signature();
        }

        /** What the block textures were built with; a change means they must be reloaded. */
        String signature() { return enabled + "/" + style.index + "/" + stained.value; }

        /** Reloads textures (like F3+T) a moment after the settings stop changing. */
        void watch(Game g) {
            String now = signature();
            if (now.equals(applied)) { pendingTicks = 0; return; }
            if (++pendingTicks < 15) return;
            applied = now;
            pendingTicks = 0;
            g.reloadResources();
        }

        /** True when this texture (path like "block/glass" or "blocks/glass_red") gets edited. */
        public boolean wants(String path) {
            if (!enabled || path == null) return false;
            String n = path.substring(path.lastIndexOf('/') + 1);
            if (n.contains("tinted")) return false;
            // Panes use the block's texture for their faces; their thin edge strip (glass_pane_top) stays.
            if (n.contains("pane")) return false;
            boolean plain = n.equals("glass");
            boolean colored = n.endsWith("_stained_glass") || n.matches("glass_[a-z_]+"); // 1.8.9: glass_red
            return plain || (stained.value && colored);
        }

        /**
         * Edits one texture frame in place (ARGB, row by row). Streaks are the interior pixels that
         * differ from the most common interior colour; "Connected" also paints over the border.
         */
        public void edit(int[] argb, int w, int h) {
            if (w < 4 || h < 4) return;
            int b = Math.max(1, w / 16);
            Map<Integer, Integer> counts = new HashMap<Integer, Integer>();
            int fill = 0, best = -1;
            for (int y = b; y < h - b; y++) {
                for (int x = b; x < w - b; x++) {
                    int c = argb[y * w + x];
                    int n = counts.containsKey(c) ? counts.get(c) + 1 : 1;
                    counts.put(c, n);
                    if (n > best) { best = n; fill = c; }
                }
            }
            // Connected needs a tinted, see-through fill: plain glass is clear inside (and drawn as
            // cutout, which drops faint pixels), so without its frame it would vanish. It stays Clean.
            boolean connected = style.index == 1 && (fill >>> 24) >= 0x10;
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    boolean edge = x < b || y < b || x >= w - b || y >= h - b;
                    if (!edge || connected) argb[y * w + x] = fill;
                }
            }
        }
    }

    // ================================================================= Low Fire

    public static final class LowFire extends Module {
        public final Setting.Num height, opacity;
        public LowFire() {
            super("lowfire", "Low Fire", Category.GAMEPLAY, false, "Lowers the flames on your screen while you're burning, so you can see.");
            height = add(new Setting.Num("height", "Lower by", 0.3, 0, 0.6, 0.05, ""));
            opacity = add(new Setting.Num("opacity", "Opacity", 0.6, 0.1, 1, 0.05, ""));
        }
        /** How far to move the flames down (screen units, vanilla draws them at -0.3). */
        public float offset() { return enabled ? (float) height.value : 0f; }
        public float alpha(float vanilla) { return enabled ? (float) opacity.value : vanilla; }
    }

    // ================================================================= Weather Changer

    public static final class Weather extends Module {
        public final Setting.Choice weather;
        public Weather() {
            super("weather", "Weather Changer", Category.GAMEPLAY, false, "Client-side weather: only you see it. Snow falls in cold biomes when it rains.");
            weather = add(new Setting.Choice("weather", "Weather", 0, "Clear", "Rain", "Thunder"));
        }
        /** Rain strength to show (0..1), or -1 to leave the server's weather alone. */
        public float rain() { return enabled ? (weather.index == 0 ? 0f : 1f) : -1f; }
        public float thunder() { return enabled ? (weather.index == 2 ? 1f : 0f) : -1f; }
    }

    // ================================================================= TPS

    /** Server ticks per second, from how fast the server's clock advances between time packets. */
    public static final class Tps {
        private long lastGameTime = Long.MIN_VALUE, lastNanos;
        private final double[] samples = new double[6];
        private int count, next;

        public synchronized void onServerTime(long gameTime) {
            long now = System.nanoTime();
            if (lastGameTime != Long.MIN_VALUE && gameTime == lastGameTime) return; // same packet seen twice
            if (lastGameTime != Long.MIN_VALUE && gameTime > lastGameTime) {
                double secs = (now - lastNanos) / 1e9;
                if (secs > 0.25 && secs < 30) {
                    samples[next] = Math.min(20.0, (gameTime - lastGameTime) / secs);
                    next = (next + 1) % samples.length;
                    count = Math.min(samples.length, count + 1);
                }
            } else if (gameTime < lastGameTime) {
                reset();
            }
            lastGameTime = gameTime;
            lastNanos = now;
        }

        public synchronized void reset() { lastGameTime = Long.MIN_VALUE; count = 0; next = 0; }

        /** Average of the last few seconds, or -1 before the second time packet. */
        public synchronized double tps() {
            if (count == 0) return -1;
            if ((System.nanoTime() - lastNanos) / 1e9 > 8) return 0; // server stopped sending time
            double s = 0;
            for (int i = 0; i < count; i++) s += samples[i];
            return s / count;
        }
    }
}
