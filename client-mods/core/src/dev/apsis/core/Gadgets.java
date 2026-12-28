package dev.apsis.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Small information HUDs and screen helpers. They only show what the game already tells the
 * player (own stats, own inventory, the block under the crosshair), so they're fair in PvP.
 */
public final class Gadgets {
    private Gadgets() {}

    static String one(double v) { return String.format(Locale.ROOT, "%.1f", v); }

    /** h:mm:ss, or m:ss under an hour. */
    static String clock(long ms) {
        long s = ms / 1000;
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    /** Several text lines in one box. */
    static int[] lines(Render r, List<String> lines, boolean background, int color) {
        int w = 0, lh = r.fontHeight() + 1, h = lines.size() * lh + 4;
        for (String s : lines) w = Math.max(w, r.textWidth(s));
        w += 8;
        if (background) r.rect(0, 0, w, h, Ui.HUD_BG);
        for (int i = 0; i < lines.size(); i++) r.text(lines.get(i), 4, 3 + i * lh, color, !background);
        return new int[] {w, h};
    }

    // ================================================================= Movement

    /** Own movement per tick, shared by Speed and Session Stats. Jumps over 8 blocks count as teleports. */
    static final class Motion {
        private double x, y, z;
        private String where;
        double flat, full;
        void tick(Game g) {
            String w = g.worldKey() + "/" + g.dimension();
            double dx = g.x() - x, dy = g.y() - y, dz = g.z() - z;
            boolean fresh = !w.equals(where);
            where = w; x += dx; y += dy; z += dz;
            flat = Math.sqrt(dx * dx + dz * dz);
            full = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (fresh || full > 8) flat = full = 0;
        }
        void reset() { where = null; flat = full = 0; }
    }

    public static final class Speed extends HudModule {
        final Setting.Bool vertical;
        private final Motion motion = new Motion();
        private final double[] recent = new double[10];
        private int next;
        public Speed() {
            super("speed", "Speed", false, 0.006f, 0.90f, "How fast you're moving, in blocks per second.");
            vertical = add(new Setting.Bool("vertical", "Count falling and climbing", false));
        }
        public void tick(Game g) {
            if (!g.inWorld()) { motion.reset(); java.util.Arrays.fill(recent, 0); return; }
            motion.tick(g);
            recent[next] = vertical.value ? motion.full : motion.flat;
            next = (next + 1) % recent.length;
        }
        /** Blocks per second over the last half second. */
        public double speed() {
            double s = 0;
            for (double d : recent) s += d;
            return s * 20 / recent.length;
        }
        public int[] draw(Render r, Game g, boolean editing) { return textBox(r, one(speed()) + " blocks/s"); }
    }

    public static final class Session extends HudModule {
        final Setting.Bool distance, top;
        private final Motion motion = new Motion();
        private String world;
        private long since;
        private double walked, best;
        public Session() {
            super("session", "Session Stats", false, 0.22f, 0.13f, "Time, distance and top speed since you joined this world or server.");
            distance = add(new Setting.Bool("distance", "Distance", true));
            top = add(new Setting.Bool("top", "Top speed", true));
        }
        public void tick(Game g) {
            if (!g.inWorld()) { world = null; motion.reset(); return; }
            String w = String.valueOf(g.worldKey());
            if (!w.equals(world)) { world = w; since = System.currentTimeMillis(); walked = best = 0; motion.reset(); }
            motion.tick(g);
            walked += motion.full;
            best = Math.max(best, motion.flat * 20);
        }
        protected void onDisable() { world = null; }
        public int[] draw(Render r, Game g, boolean editing) {
            List<String> l = new ArrayList<String>();
            l.add("Session: " + clock(world == null ? 0 : System.currentTimeMillis() - since));
            if (distance.value) l.add("Distance: " + (walked < 1000 ? Math.round(walked) + " m" : String.format(Locale.ROOT, "%.2f km", walked / 1000)));
            if (top.value) l.add("Top speed: " + one(best) + " b/s");
            return lines(r, l, background.value, textColor.get());
        }
    }

    // ================================================================= Compass

    public static final class Compass extends HudModule {
        final Setting.Bool degrees, pitch;
        final Setting.Num width;
        private static final String[] NAMES = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        public Compass() {
            super("compass", "Compass", false, 0.36f, 0.075f, "A strip across the screen showing which way you face.");
            width = add(new Setting.Num("width", "Width", 180, 100, 300, 10, "px"));
            degrees = add(new Setting.Bool("degrees", "Heading in degrees", true));
            pitch = add(new Setting.Bool("pitch", "Up / down angle", false));
        }
        /** 0 = north, 90 = east (Minecraft's yaw is 0 at south). */
        static float heading(float yaw) {
            float h = (yaw + 180f) % 360f;
            return h < 0 ? h + 360f : h;
        }
        public int[] draw(Render r, Game g, boolean editing) {
            int w = (int) width.value, half = w / 2;
            float h = heading(g.yaw());
            if (background.value) r.rect(0, 0, w, 18, Ui.HUD_BG);
            float perDegree = w / 150f;
            for (int d = 0; d < 360; d += 15) {
                float off = d - h;
                if (off > 180) off -= 360;
                if (off < -180) off += 360;
                int x = half + Math.round(off * perDegree);
                float edge = Math.abs(x - half) / (float) half;
                if (edge > 0.93f) continue;
                int c = Ui.withAlpha(textColor.get(), Math.max(30, Math.round(255 * (1 - edge * edge)))); // below ~4, old fonts draw it solid
                if (d % 45 == 0) {
                    String n = NAMES[d / 45];
                    int tw = r.textWidth(n);
                    if (x - tw / 2 < 1 || x + tw / 2 > w - 1) continue;
                    r.text(n, x - tw / 2, 6, d == 0 ? Ui.withAlpha(0xFFFF6B6B, c >>> 24) : c, false);
                } else r.rect(x, 7, x + 1, 12, c);
            }
            r.rect(half, 0, half + 1, 4, Ui.ACCENT);
            String below = degrees.value ? Math.round(h) % 360 + "\u00B0" : "";
            if (pitch.value) below += (below.isEmpty() ? "" : "  ") + "Pitch " + Math.round(-g.pitch()) + "\u00B0";
            if (below.isEmpty()) return new int[] {w, 18};
            r.text(below, half - r.textWidth(below) / 2, 21, textColor.get(), true);
            return new int[] {w, 30};
        }
    }

    // ================================================================= Time

    public static final class Clock extends HudModule {
        final Setting.Bool h24, seconds;
        public Clock() {
            super("clock", "Clock", false, 0.93f, 0.95f, "The real time, so you don't lose track of it.");
            h24 = add(new Setting.Bool("h24", "24-hour clock", false));
            seconds = add(new Setting.Bool("seconds", "Seconds", false));
        }
        public int[] draw(Render r, Game g, boolean editing) {
            String f = (h24.value ? "HH:mm" : "h:mm") + (seconds.value ? ":ss" : "") + (h24.value ? "" : " a");
            return textBox(r, new java.text.SimpleDateFormat(f, Locale.ENGLISH).format(new java.util.Date()));
        }
    }

    public static final class DayCounter extends HudModule {
        final Setting.Bool time;
        public DayCounter() {
            super("daycounter", "Day Counter", false, 0.16f, 0.012f, "Which day it is in this world, and the time there. Hidden while Time Changer is on.");
            time = add(new Setting.Bool("time", "World time", true));
        }
        public boolean visible(Game g) { return g.worldTime() >= 0 && !Apsis.get().timeChanger.enabled; }
        /** Day 1 starts at tick 0, and tick 0 is 6:00. */
        static String text(long ticks, boolean time) {
            long t = Math.floorMod(ticks, 24000L);
            String s = "Day " + (ticks / 24000 + 1);
            return time ? s + String.format(Locale.ROOT, "  %02d:%02d", (t / 1000 + 6) % 24, t % 1000 * 60 / 1000) : s;
        }
        public int[] draw(Render r, Game g, boolean editing) { return textBox(r, text(Math.max(0, g.worldTime()), time.value)); }
    }

    public static final class Stopwatch extends HudModule {
        final Setting.Key start, reset;
        private long total, from;
        private boolean lastStart, lastReset;
        public Stopwatch() {
            super("stopwatch", "Stopwatch", false, 0.46f, 0.27f, "Time a run. One key starts and pauses it, another sets it back to zero.");
            start = add(new Setting.Key("start", "Start / pause", Bind.K));
            reset = add(new Setting.Key("reset", "Reset", Bind.L));
        }
        public Setting.Key cardKey() { return start; }
        public void press() {
            long now = System.currentTimeMillis();
            if (from == 0) from = now; else { total += now - from; from = 0; }
        }
        public void clear() { total = 0; if (from != 0) from = System.currentTimeMillis(); }
        public void tick(Game g) {
            boolean s = start.down(g), c = reset.down(g), free = g.inWorld() && !g.screenOpen();
            if (free && s && !lastStart) press();
            if (free && c && !lastReset) clear();
            lastStart = s; lastReset = c;
        }
        protected void onDisable() { total = from = 0; }
        public long elapsed() { return total + (from == 0 ? 0 : System.currentTimeMillis() - from); }
        public int[] draw(Render r, Game g, boolean editing) {
            long e = elapsed();
            return textBox(r, clock(e) + "." + e / 100 % 10 + (from == 0 && e > 0 ? "  paused" : ""));
        }
    }

    // ================================================================= Inventory and stats

    public static final class ItemCounter extends HudModule {
        final Setting.Bool arrows, pearls, apples, potions, totems;
        final Setting.Choice layout;
        public ItemCounter() {
            super("itemcounter", "Item Counter", false, 0.73f, 0.89f, "How many arrows, pearls, golden apples, splash potions and totems you carry.");
            arrows = add(new Setting.Bool("arrows", "Arrows", true));
            pearls = add(new Setting.Bool("pearls", "Ender pearls", true));
            apples = add(new Setting.Bool("apples", "Golden apples", true));
            potions = add(new Setting.Bool("potions", "Splash potions", true));
            totems = add(new Setting.Bool("totems", "Totems (1.11 and newer)", true));
            layout = add(new Setting.Choice("layout", "Layout", 1, "Vertical", "Horizontal"));
        }
        private List<Game.Item> found(Game g) {
            List<Game.Item> out = new ArrayList<Game.Item>();
            Setting.Bool[] on = {arrows, pearls, apples, potions, totems};
            Game.Kind[] kinds = {Game.Kind.ARROW, Game.Kind.PEARL, Game.Kind.GOLDEN_APPLE, Game.Kind.SPLASH_POTION, Game.Kind.TOTEM};
            for (int i = 0; i < on.length; i++) {
                Game.Item it = on[i].value ? g.count(kinds[i]) : null;
                if (it != null && it.count > 0) out.add(it);
            }
            return out;
        }
        public boolean visible(Game g) { return !found(g).isEmpty(); }
        public int[] draw(Render r, Game g, boolean editing) {
            List<Game.Item> list = found(g);
            if (list.isEmpty()) return textBox(r, "Item Counter");
            boolean vertical = layout.index == 0;
            int cell = 0;
            for (Game.Item it : list) cell = Math.max(cell, 22 + r.textWidth(String.valueOf(it.count)));
            int w = vertical ? cell : cell * list.size(), h = vertical ? 18 * list.size() : 18;
            if (background.value) r.rect(0, 0, w, h, Ui.HUD_BG);
            for (int i = 0; i < list.size(); i++) {
                int x = vertical ? 0 : i * cell, y = vertical ? i * 18 : 0;
                r.item(list.get(i).handle, x + 1, y + 1);
                r.text(String.valueOf(list.get(i).count), x + 19, y + 5, textColor.get(), true);
            }
            return new int[] {w, h};
        }
    }

    public static final class Experience extends HudModule {
        final Setting.Bool percent, left;
        public Experience() {
            super("experience", "Experience Info", false, 0.34f, 0.72f, "Your level, and how much XP the next one needs.");
            percent = add(new Setting.Bool("percent", "Percent to next level", true));
            left = add(new Setting.Bool("left", "XP still needed", true));
        }
        public int[] draw(Render r, Game g, boolean editing) {
            String s = "Level " + g.xpLevel();
            if (percent.value) s += "  " + (int) (g.xpProgress() * 100) + "%";
            if (left.value) s += "  " + Math.max(0, Math.round(g.xpNeeded() * (1 - g.xpProgress()))) + " XP to go";
            return textBox(r, s);
        }
    }

    public static final class BlockInfo extends HudModule {
        final Setting.Bool position;
        public BlockInfo() {
            super("blockinfo", "Block Info", false, 0.45f, 0.21f, "Names the block you're looking at, within reach.");
            position = add(new Setting.Bool("position", "Block position", false));
        }
        public boolean visible(Game g) { return g.lookingAt() != null; }
        public int[] draw(Render r, Game g, boolean editing) {
            String[] b = g.lookingAt();
            if (b == null) b = new String[] {"Grass Block", "0, 64, 0"};
            return textBox(r, position.value ? b[0] + "  (" + b[1] + ")" : b[0]);
        }
    }

    // ================================================================= Warnings

    public static final class DurabilityWarning extends HudModule {
        final Setting.Num percent;
        private static final String[] PART = {"Helmet", "Chestplate", "Leggings", "Boots"};
        public DurabilityWarning() {
            super("durabilitywarning", "Durability Warning", false, 0.36f, 0.65f, "Warns you before your armor or the item in your hand breaks.");
            percent = add(new Setting.Num("percent", "Warn below", 10, 2, 50, 1, "%"));
        }
        private String check(String name, Game.Item it) {
            if (it == null || it.maxDamage <= 0) return null;
            int left = it.maxDamage - it.damage;
            return left * 100.0 / it.maxDamage < percent.value ? name + " is about to break (" + left + " left)" : null;
        }
        List<String> warnings(Game g) {
            List<String> out = new ArrayList<String>();
            List<Game.Item> armor = g.armor();
            for (int i = 0; i < armor.size() && i < PART.length; i++) {
                String s = check(PART[i], armor.get(i));
                if (s != null) out.add(s);
            }
            String hand = check("Held item", g.mainHand());
            if (hand != null) out.add(hand);
            return out;
        }
        public boolean visible(Game g) { return !warnings(g).isEmpty(); }
        public int[] draw(Render r, Game g, boolean editing) {
            List<String> l = warnings(g);
            if (l.isEmpty()) l.add("Boots is about to break (12 left)");
            for (int i = 0; i < l.size(); i++) l.set(i, l.get(i).replaceFirst("^(Leggings|Boots) is", "$1 are"));
            return lines(r, l, background.value, Ui.BAD);
        }
    }

    /** Red screen edges when you're nearly dead. */
    public static final class LowHealth extends Module {
        public final Setting.Num hearts;
        final Setting.Num strength;
        final Setting.Bool pulse;
        final Setting.Color color;
        public LowHealth() {
            super("lowhealth", "Low Health Warning", Category.HUD, false, "The edges of the screen turn red when you're low on hearts.");
            hearts = add(new Setting.Num("hearts", "Start at", 3, 1, 9, 0.5, " hearts"));
            strength = add(new Setting.Num("strength", "Strength", 0.6, 0.2, 1, 0.05, ""));
            pulse = add(new Setting.Bool("pulse", "Pulse", true));
            color = add(new Setting.Color("color", "Color", 0xFFFF2A2A));
        }
        /** 0 = nothing, 1 = full strength. */
        float level(float health) {
            float at = (float) hearts.value * 2;
            return health <= 0 || health > at ? 0 : 0.5f + 0.5f * (1 - health / at);
        }
        void render(Render r, Game g) {
            float f = g.inWorld() ? level(g.health()) : 0;
            if (f <= 0) return;
            f *= (float) strength.value;
            if (pulse.value) f *= 0.8f + 0.2f * (float) Math.sin(System.currentTimeMillis() / 260.0);
            int w = r.width(), h = r.height(), depth = Math.min(w, h) / 5, steps = 14;
            int solid = Ui.withAlpha(color.get(), Math.round(170 * f)), clear = Ui.withAlpha(color.get(), 0);
            r.gradient(0, 0, w, depth, solid, clear);
            r.gradient(0, h - depth, w, h, clear, solid);
            for (int i = 0; i < steps; i++) { // the primitives have no sideways gradient
                int a = depth * i / steps, b = depth * (i + 1) / steps;
                int c = Ui.withAlpha(color.get(), Math.round(170 * f * (1 - (i + 0.5f) / steps)));
                r.rect(a, 0, b, h, c);
                r.rect(w - b, 0, w - a, h, c);
            }
        }
    }

    // ================================================================= Mouse Strokes

    public static final class MouseStrokes extends HudModule {
        final Setting.Num sensitivity;
        final Setting.Bool trail;
        private static final int SIZE = 46, TRAIL = 12;
        private float lastYaw, lastPitch, dx, dy;
        private final float[] tx = new float[TRAIL], ty = new float[TRAIL];
        private long lastFrame;
        public MouseStrokes() {
            super("mousestrokes", "Mouse Strokes", false, 0.24f, 0.29f, "A dot that follows your mouse movement, next to your keystrokes.");
            sensitivity = add(new Setting.Num("sensitivity", "Movement", 1, 0.25, 3, 0.25, "x"));
            trail = add(new Setting.Bool("trail", "Trail", true));
        }
        public int[] draw(Render r, Game g, boolean editing) {
            long now = System.nanoTime();
            float dt = lastFrame == 0 ? 0 : Math.min(0.1f, (now - lastFrame) / 1e9f);
            float yaw = g.yaw(), pitch = g.pitch();
            float my = yaw - lastYaw, mp = pitch - lastPitch;
            if (lastFrame == 0 || Math.abs(my) > 120) my = mp = 0; // teleport or first frame
            lastFrame = now; lastYaw = yaw; lastPitch = pitch;
            float keep = (float) Math.exp(-dt * 9), lim = SIZE / 2f - 4;
            dx = Math.max(-lim, Math.min(lim, dx * keep + my * (float) sensitivity.value));
            dy = Math.max(-lim, Math.min(lim, dy * keep + mp * (float) sensitivity.value));
            int c = SIZE / 2;
            if (background.value) r.rect(0, 0, SIZE, SIZE, Ui.HUD_BG);
            r.rect(c, 4, c + 1, SIZE - 4, 0x20FFFFFF);
            r.rect(4, c, SIZE - 4, c + 1, 0x20FFFFFF);
            for (int i = 0; i < TRAIL; i++) { // each point chases the one before it, at any frame rate
                float px = i == 0 ? dx : tx[i - 1], py = i == 0 ? dy : ty[i - 1], k = 1 - (float) Math.exp(-dt * 45);
                tx[i] += (px - tx[i]) * k; ty[i] += (py - ty[i]) * k;
                if (trail.value) dot(r, c + tx[i], c + ty[i], 1, Ui.withAlpha(textColor.get(), 120 - i * 9));
            }
            dot(r, c + dx, c + dy, 2, textColor.get());
            return new int[] {SIZE, SIZE};
        }
        private static void dot(Render r, float x, float y, int s, int color) {
            int ix = Math.round(x), iy = Math.round(y);
            r.rect(ix - s + 1, iy - s + 1, ix + s, iy + s, color);
        }
    }

    // ================================================================= Snap Look

    /** Hold a key to look back at yourself (or behind you); the camera returns when you let go. */
    public static final class SnapLook extends Module {
        public final Setting.Key key;
        final Setting.Choice view;
        private int before = -1;
        private Game game;
        public SnapLook() {
            super("snaplook", "Snap Look", Category.GAMEPLAY, false, "Hold a key for a third-person view, and let go to return to where you were.");
            key = add(new Setting.Key("key", "Key", Bind.V));
            view = add(new Setting.Choice("view", "View", 0, "Front (see behind you)", "Back"));
        }
        public Setting.Key cardKey() { return key; }
        public void tick(Game g) {
            game = g;
            hold(g, g.inWorld() && !g.screenOpen() && key.down(g));
        }
        public void hold(Game g, boolean down) {
            if (down && before < 0) { before = g.perspective(); g.setPerspective(view.index == 0 ? 2 : 1); }
            else if (!down && before >= 0) { g.setPerspective(before); before = -1; }
        }
        protected void onDisable() { if (game != null) hold(game, false); }
    }

    // ================================================================= Bouncing Logo

    /** Will it hit the corner? */
    public static final class BouncingLogo extends Module {
        final Setting.Num size, speed;
        private float x = 20, y = 20, vx = 1, vy = 1;
        private int hue;
        private long lastFrame;
        private static final int[] COLORS = {0xFF8C9CFF, 0xFF7CFFB2, 0xFFFFC46B, 0xFFFF6B9D, 0xFF6DD6FF};
        public BouncingLogo() {
            super("bouncinglogo", "Bouncing Logo", Category.HUD, false, "The Apsis logo drifts around your screen like an old DVD player. Will it hit the corner?");
            size = add(new Setting.Num("size", "Size", 24, 12, 64, 2, "px"));
            speed = add(new Setting.Num("speed", "Speed", 40, 10, 150, 5, ""));
        }
        void render(Render r) {
            long now = System.nanoTime();
            float dt = lastFrame == 0 ? 0 : Math.min(0.1f, (now - lastFrame) / 1e9f);
            lastFrame = now;
            int s = (int) size.value, w = s + 6 + r.textWidth("APSIS"), maxX = Math.max(1, r.width() - w), maxY = Math.max(1, r.height() - s);
            x += vx * dt * (float) speed.value; y += vy * dt * (float) speed.value;
            if (x <= 0 || x >= maxX) { vx = x <= 0 ? 1 : -1; hue++; }
            if (y <= 0 || y >= maxY) { vy = y <= 0 ? 1 : -1; hue++; }
            x = Math.max(0, Math.min(maxX, x)); y = Math.max(0, Math.min(maxY, y));
            r.image("logo", Math.round(x), Math.round(y), s, s);
            r.text("APSIS", Math.round(x) + s + 5, Math.round(y) + (s - r.fontHeight()) / 2 + 1, COLORS[hue % COLORS.length], true);
        }
    }
}
