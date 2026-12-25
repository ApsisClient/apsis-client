package dev.apsis.core;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Locale;

/** Every built-in Apsis module. Platform code only reads their state; logic lives here. */
public final class Modules {
    private Modules() {}

    // ------------------------------------------------------------------ HUD

    public static final class Fps extends HudModule {
        public Fps() { super("fps", "FPS", true, 0.006f, 0.012f, "Frames per second."); }
        public int[] draw(Render r, Game g, boolean editing) { return textBox(r, g.fps() + " FPS"); }
    }

    public static final class Cps extends HudModule {
        final Setting.Bool showRight;
        public Cps() {
            super("cps", "CPS", true, 0.006f, 0.065f, "Left and right clicks per second.");
            showRight = add(new Setting.Bool("right", "Show right clicks", true));
        }
        public int[] draw(Render r, Game g, boolean editing) {
            Apsis a = Apsis.get();
            return textBox(r, showRight.value ? a.cps(0) + " | " + a.cps(1) + " CPS" : a.cps(0) + " CPS");
        }
    }

    public static final class Keystrokes extends HudModule {
        final Setting.Bool mouse, space, cps;
        final Setting.Color pressed;
        private final float[] fade = new float[8];
        private long lastFrame;

        public Keystrokes() {
            super("keystrokes", "Keystrokes", true, 0.006f, 0.29f, "WASD, mouse buttons and space bar.");
            mouse = add(new Setting.Bool("mouse", "Mouse buttons", true));
            cps = add(new Setting.Bool("cps", "CPS on mouse buttons", true));
            space = add(new Setting.Bool("space", "Space bar", true));
            pressed = add(new Setting.Color("pressed", "Pressed color", 0xFFFFFFFF));
        }

        public int[] draw(Render r, Game g, boolean editing) {
            long now = System.currentTimeMillis();
            float dt = lastFrame == 0 ? 0 : Math.min(0.1f, (now - lastFrame) / 1000f);
            lastFrame = now;
            final int k = 22, gap = 2, w = k * 3 + gap * 2;
            Game.Move[] keys = {Game.Move.FORWARD, Game.Move.LEFT, Game.Move.BACK, Game.Move.RIGHT, Game.Move.ATTACK, Game.Move.USE, Game.Move.JUMP};
            int[][] pos = {{k + gap, 0, k, k}, {0, k + gap, k, k}, {k + gap, k + gap, k, k}, {(k + gap) * 2, k + gap, k, k}};
            int y = (k + gap) * 2;
            for (int i = 0; i < 4; i++) key(r, g, keys[i], i, pos[i][0], pos[i][1], k, k, g.moveKeyName(keys[i]), dt);
            if (mouse.value) {
                int mw = (w - gap) / 2, mh = cps.value ? 18 : 14;
                Apsis a = Apsis.get();
                key(r, g, Game.Move.ATTACK, 4, 0, y, mw, mh, cps.value ? "LMB" : "LMB", dt);
                key(r, g, Game.Move.USE, 5, mw + gap, y, mw, mh, "RMB", dt);
                if (cps.value) {
                    small(r, a.cps(0) + " CPS", 0, y + 10, mw, fade[4]);
                    small(r, a.cps(1) + " CPS", mw + gap, y + 10, mw, fade[5]);
                }
                y += mh + gap;
            }
            if (space.value) {
                key(r, g, Game.Move.JUMP, 6, 0, y, w, 10, "", dt);
                int bar = Ui.lerp(textColor.get(), 0xFF101010, fade[6]);
                r.rect(w / 2 - 10, y + 4, w / 2 + 10, y + 5, bar);
                y += 10;
            }
            return new int[] {w, y};
        }

        private void key(Render r, Game g, Game.Move m, int idx, int x, int y, int w, int h, String label, float dt) {
            boolean down = g.moveDown(m);
            fade[idx] += (down ? 1 : -1) * dt * 12f;
            fade[idx] = Math.max(0, Math.min(1, fade[idx]));
            int bg = Ui.lerp(background.value ? Ui.HUD_BG : 0x00000000, pressed.withAlpha(220), fade[idx]);
            r.rect(x, y, x + w, y + h, bg);
            if (label.length() > 0) {
                int tc = Ui.lerp(textColor.get(), 0xFF101010, fade[idx]);
                int ty = (m == Game.Move.ATTACK || m == Game.Move.USE) && cps.value ? y + 2 : y + (h - r.fontHeight()) / 2 + 1;
                r.text(label, x + (w - r.textWidth(label)) / 2, ty, tc, false);
            }
        }

        private void small(Render r, String s, int x, int y, int w, float f) {
            r.push();
            r.translate(x + w / 2f, y);
            r.scale(0.5f);
            r.text(s, -r.textWidth(s) / 2, 0, Ui.lerp(textColor.get(), 0xFF101010, f), false);
            r.pop();
        }
    }

    public static final class ArmorStatus extends HudModule {
        final Setting.Choice mode, layout;
        final Setting.Bool hand;
        public ArmorStatus() {
            super("armor", "Armor Status", true, 0.94f, 0.58f, "Armor and held item durability.");
            layout = add(new Setting.Choice("layout", "Layout", 0, "Vertical", "Horizontal"));
            mode = add(new Setting.Choice("mode", "Durability", 0, "Value", "Percent", "Bar only"));
            hand = add(new Setting.Bool("hand", "Held item", true));
        }

        public boolean visible(Game g) {
            for (Game.Item i : g.armor()) if (i != null) return true;
            return hand.value && g.mainHand() != null;
        }

        public int[] draw(Render r, Game g, boolean editing) {
            List<Game.Item> items = new java.util.ArrayList<Game.Item>(g.armor());
            if (hand.value) items.add(g.mainHand());
            boolean vertical = layout.index == 0;
            int x = 0, y = 0, maxW = 0;
            for (Game.Item it : items) {
                if (it == null) continue;
                String label = label(it);
                int cellW = 18 + (label.isEmpty() ? 0 : r.textWidth(label) + 2);
                if (background.value) r.rect(x, y, x + cellW + 2, y + 18, Ui.HUD_BG);
                r.item(it.handle, x + 1, y + 1);
                if (it.maxDamage > 0) {
                    float frac = 1f - it.damage / (float) it.maxDamage;
                    r.rect(x + 2, y + 15, x + 16, y + 17, 0xFF000000);
                    r.rect(x + 2, y + 15, x + 2 + Math.round(14 * frac), y + 16, Ui.health(frac));
                }
                if (!label.isEmpty()) r.text(label, x + 19, y + 5, textColorFor(it), true);
                if (vertical) { y += 19; maxW = Math.max(maxW, cellW + 2); }
                else { x += cellW + 4; maxW = x; }
            }
            if (items.isEmpty() || maxW == 0) {
                if (editing) return textBox(r, "Armor Status");
                return new int[] {20, 18};
            }
            return new int[] {Math.max(18, maxW), vertical ? Math.max(18, y - 1) : 18};
        }

        private String label(Game.Item it) {
            if (it.maxDamage <= 0) return it.count > 1 ? String.valueOf(it.count) : "";
            int left = it.maxDamage - it.damage;
            if (mode.index == 0) return String.valueOf(left);
            if (mode.index == 1) return Math.round(100f * left / it.maxDamage) + "%";
            return "";
        }

        private int textColorFor(Game.Item it) {
            if (it.maxDamage <= 0) return textColor.get();
            return Ui.health(1f - it.damage / (float) it.maxDamage);
        }
    }

    public static final class PotionHud extends HudModule {
        public final Setting.Bool hideVanilla;
        final Setting.Bool icons;
        public PotionHud() {
            super("potions", "Potion Effects", true, 0.80f, 0.40f, "Active effects with timers.");
            icons = add(new Setting.Bool("icons", "Icons", true));
            hideVanilla = add(new Setting.Bool("hideVanilla", "Hide vanilla effect icons", true));
        }
        public boolean visible(Game g) { return !g.effects().isEmpty(); }
        public int[] draw(Render r, Game g, boolean editing) {
            List<Game.Effect> list = g.effects();
            if (list.isEmpty()) return textBox(r, "Speed II  1:30");
            int y = 0, w = 0, ix = icons.value ? 20 : 4;
            for (Game.Effect e : list) w = Math.max(w, ix + Math.max(r.textWidth(name(e)), r.textWidth(time(e))) + 4);
            for (Game.Effect e : list) {
                if (background.value) r.rect(0, y, w, y + 20, Ui.HUD_BG);
                if (icons.value) r.effectIcon(e.handle, 2, y + 1);
                r.text(name(e), ix, y + 2, e.beneficial ? textColor.get() : 0xFFFF9C9C, !background.value);
                boolean ending = !e.infinite && e.durationTicks < 200 && (System.currentTimeMillis() / 400) % 2 == 0;
                r.text(time(e), ix, y + 11, ending ? Ui.BAD : Ui.MUTED, !background.value);
                y += 21;
            }
            return new int[] {w, y - 1};
        }
        static String name(Game.Effect e) {
            String[] roman = {"", " II", " III", " IV", " V", " VI", " VII", " VIII", " IX", " X"};
            return e.name + (e.amplifier > 0 && e.amplifier < roman.length ? roman[e.amplifier] : e.amplifier > 0 ? " " + (e.amplifier + 1) : "");
        }
        static String time(Game.Effect e) { return e.infinite ? "**:**" : NowPlaying.time(e.durationTicks * 50L); }
    }

    public static final class Coords extends HudModule {
        final Setting.Bool direction, biome, compact;
        public Coords() {
            super("coords", "Coordinates", true, 0.80f, 0.16f, "Position, facing and biome.");
            direction = add(new Setting.Bool("direction", "Direction", true));
            biome = add(new Setting.Bool("biome", "Biome", false));
            compact = add(new Setting.Bool("compact", "Single line", false));
        }
        public int[] draw(Render r, Game g, boolean editing) {
            String xs = fmt(g.x()), ys = fmt(g.y()), zs = fmt(g.z());
            if (compact.value) return textBox(r, xs + ", " + ys + ", " + zs + (direction.value ? "  " + facing(g.yaw())[0] : ""));
            java.util.ArrayList<String> lines = new java.util.ArrayList<String>();
            String[] f = facing(g.yaw());
            lines.add("X: " + xs);
            lines.add("Y: " + ys);
            lines.add("Z: " + zs);
            if (direction.value) lines.add("Facing: " + f[0] + " (" + f[1] + ")");
            if (biome.value) lines.add("Biome: " + g.biome());
            int w = 0, lh = r.fontHeight() + 1;
            for (String s : lines) w = Math.max(w, r.textWidth(s));
            w += 8;
            int h = lines.size() * lh + 4;
            if (background.value) r.rect(0, 0, w, h, Ui.HUD_BG);
            for (int i = 0; i < lines.size(); i++) r.text(lines.get(i), 4, 3 + i * lh, textColor.get(), !background.value);
            return new int[] {w, h};
        }
        static String fmt(double v) { return String.format(Locale.ROOT, "%.1f", v); }
        /** Minecraft yaw: 0 = south (+Z), 90 = west (-X), 180 = north (-Z), 270 = east (+X). */
        static String[] facing(float yaw) {
            int i = Math.floorMod(Math.round(yaw / 90f), 4);
            String[][] dirs = {{"South", "+Z"}, {"West", "-X"}, {"North", "-Z"}, {"East", "+X"}};
            return dirs[i];
        }
    }

    public static final class Ping extends HudModule {
        public final Setting.Bool tps;
        public Ping() {
            super("ping", "Ping", true, 0.006f, 0.12f, "Latency to the server, and its TPS (ticks per second) if you like.");
            tps = add(new Setting.Bool("tps", "Show server TPS", false));
        }
        public boolean visible(Game g) { return g.ping() >= 0 || (tps.value && g.inWorld()); }
        public int[] draw(Render r, Game g, boolean editing) {
            int p = g.ping();
            String ping = p < 0 ? (tps.value ? null : "-- ms") : p + " ms";
            if (!tps.value) return textBox(r, ping);
            double t = Apsis.get().tps();
            String tpsText = t < 0 ? "-- TPS" : String.format(Locale.ROOT, "%.1f TPS", t);
            return textBox(r, ping == null ? tpsText : ping + "  ·  " + tpsText);
        }
    }

    public static final class Reach extends HudModule {
        public Reach() { super("reach", "Reach Display", false, 0.006f, 0.175f, "Distance of your last hit."); }
        public int[] draw(Render r, Game g, boolean editing) {
            Apsis a = Apsis.get();
            boolean fresh = System.currentTimeMillis() - a.lastHitAt < 3000;
            return textBox(r, fresh ? String.format(Locale.ROOT, "%.2f blocks", a.lastReach) : "Reach: --");
        }
    }

    public static final class Combo extends HudModule {
        final Setting.Bool hideZero;
        public Combo() {
            super("combo", "Combo Counter", false, 0.006f, 0.23f, "Hits landed in a row without being hit.");
            hideZero = add(new Setting.Bool("hideZero", "Hide when 0", true));
        }
        public boolean visible(Game g) { return !hideZero.value || Apsis.get().combo > 0; }
        public int[] draw(Render r, Game g, boolean editing) {
            int c = Apsis.get().combo;
            return textBox(r, c == 1 ? "1 hit" : c + " hits");
        }
    }

    public static final class Spotify extends HudModule {
        final Setting.Bool progress;
        public Spotify() {
            super("spotify", "Spotify Now Playing", true, 0.70f, 0.012f, "Track from the Apsis launcher's Spotify player.");
            progress = add(new Setting.Bool("progress", "Progress bar", true));
        }
        public boolean visible(Game g) { return Apsis.get().nowPlaying.showable(); }
        public int[] draw(Render r, Game g, boolean editing) {
            NowPlaying np = Apsis.get().nowPlaying;
            boolean has = np.showable();
            String title = has ? np.title : "Nothing playing";
            String artist = has ? np.artist : "Spotify";
            int w = 150, h = progress.value ? 30 : 24;
            if (background.value) Ui.glass(r, 0, 0, w, h, 0xB00B0D14);
            r.rect(4, 4, 6, h - 4, has && np.playing ? Ui.SPOTIFY : Ui.FAINT);
            r.text(Ui.trim(r, title, w - 16), 10, 4, textColor.get(), false);
            r.text(Ui.trim(r, artist, w - 16), 10, 14, Ui.MUTED, false);
            if (progress.value && has && np.durationMs > 0) {
                float f = np.progressNow() / (float) np.durationMs;
                r.rect(10, h - 5, w - 6, h - 4, 0x30FFFFFF);
                r.rect(10, h - 5, 10 + Math.round((w - 16) * f), h - 4, Ui.SPOTIFY);
            }
            return new int[] {w, h};
        }
    }

    public static final class ToggleSprint extends HudModule {
        public final Setting.Bool sneak, showText;
        public boolean sprintOn, sneakOn;
        private boolean lastSprintKey, lastSneakKey;

        public ToggleSprint() {
            super("togglesprint", "Toggle Sprint / Sneak", Category.GAMEPLAY, true, 0.006f, 0.595f, "Press sprint (or sneak) once to keep it on.");
            sneak = add(new Setting.Bool("sneak", "Toggle sneak too", false));
            showText = add(new Setting.Bool("text", "Show status text", true));
            vanilla = add(new Setting.Bool("vanilla", "Also show normal sprint / sneak", true));
        }
        public final Setting.Bool vanilla;

        public void tick(Game g) {
            boolean sk = g.moveDown(Game.Move.SPRINT), nk = g.moveDown(Game.Move.SNEAK);
            if (!g.screenOpen()) {
                if (sk && !lastSprintKey) sprintOn = !sprintOn;
                if (sneak.value && nk && !lastSneakKey) sneakOn = !sneakOn;
            }
            if (!sneak.value) sneakOn = false;
            lastSprintKey = sk; lastSneakKey = nk;
        }

        protected void onDisable() { sprintOn = false; sneakOn = false; }

        /** What the status text says right now, or null for nothing. */
        String status(Game g) {
            if (g.flying()) return vanilla.value ? "[Flying]" : null;
            if (sneakOn) return "[Sneaking (Toggled)]";
            if (vanilla.value && g.sneaking()) return "[Sneaking (Key Held)]";
            if (sprintOn) return "[Sprinting (Toggled)]";
            if (vanilla.value && g.sprinting()) return g.moveDown(Game.Move.SPRINT) ? "[Sprinting (Key Held)]" : "[Sprinting (Vanilla)]";
            return null;
        }

        public boolean visible(Game g) { return showText.value && g.inWorld() && status(g) != null; }

        public int[] draw(Render r, Game g, boolean editing) {
            String s = status(g);
            return textBox(r, s != null ? s : "[Sprinting (Toggled)]");
        }
    }

    // ------------------------------------------------------------- Gameplay

    public static final class Crosshair extends Module {
        public final Setting.Choice style;
        public final Setting.Num size, gap, thickness;
        public final Setting.Color color;
        public final Setting.Bool dot, outline;
        public Crosshair() {
            super("crosshair", "Crosshair", Category.HUD, false, "Replace the vanilla crosshair.");
            style = add(new Setting.Choice("style", "Style", 0, "Cross", "Dot", "Circle", "X", "T"));
            size = add(new Setting.Num("size", "Length", 4, 1, 12, 1, ""));
            gap = add(new Setting.Num("gap", "Gap", 2, 0, 8, 1, ""));
            thickness = add(new Setting.Num("thickness", "Thickness", 1, 1, 4, 1, ""));
            color = add(new Setting.Color("color", "Color", 0xFFFFFFFF));
            dot = add(new Setting.Bool("dot", "Center dot", false));
            outline = add(new Setting.Bool("outline", "Outline", true));
        }

        public void render(Render r) {
            int cx = r.width() / 2, cy = r.height() / 2;
            int s = (int) size.value, gp = (int) gap.value, t = (int) thickness.value;
            int c = color.get();
            String st = style.get();
            if (st.equals("Dot")) {
                bar(r, cx - t, cy - t, cx + t, cy + t, c);
            } else if (st.equals("Circle")) {
                int rad = gp + s;
                for (int a = 0; a < 360; a += 10) {
                    double rd = Math.toRadians(a);
                    int px = cx + (int) Math.round(Math.cos(rd) * rad), py = cy + (int) Math.round(Math.sin(rd) * rad);
                    bar(r, px, py, px + t, py + t, c);
                }
            } else if (st.equals("X")) {
                for (int i = gp; i < gp + s; i++) {
                    bar(r, cx + i, cy + i, cx + i + t, cy + i + t, c);
                    bar(r, cx - i - t, cy + i, cx - i, cy + i + t, c);
                    bar(r, cx + i, cy - i - t, cx + i + t, cy - i, c);
                    bar(r, cx - i - t, cy - i - t, cx - i, cy - i, c);
                }
            } else {
                int h0 = t / 2, h1 = t - h0;
                bar(r, cx - gp - s, cy - h0, cx - gp, cy + h1, c);
                bar(r, cx + gp + 1, cy - h0, cx + gp + 1 + s, cy + h1, c);
                bar(r, cx - h0, cy + gp + 1, cx + h1, cy + gp + 1 + s, c);
                if (!st.equals("T")) bar(r, cx - h0, cy - gp - s, cx + h1, cy - gp, c);
            }
            if (dot.value && !st.equals("Dot")) bar(r, cx, cy, cx + 1, cy + 1, c);
        }

        private void bar(Render r, int x1, int y1, int x2, int y2, int c) {
            if (outline.value) r.rect(x1 - 1, y1 - 1, x2 + 1, y2 + 1, 0xB0000000);
            r.rect(x1, y1, x2, y2, c);
        }
    }

    public static final class Fullbright extends Module {
        public final Setting.Num brightness;
        public Fullbright() {
            super("fullbright", "Fullbright", Category.GAMEPLAY, false, "See in the dark without night vision.");
            brightness = add(new Setting.Num("gamma", "Brightness", 10, 1, 15, 0.5, "x"));
        }
    }

    public static final class Freelook extends Module {
        public final Setting.Key key;
        public final Setting.Choice mode;
        public final Setting.Bool multiplayer;
        public boolean active;
        public float yaw, pitch;
        private boolean toggled, lastKey;

        public Freelook() {
            super("freelook", "Freelook", Category.GAMEPLAY, true, "Look around without turning your player.");
            key = add(new Setting.Key("key", "Key", Bind.LEFT_ALT));
            mode = add(new Setting.Choice("mode", "Mode", 0, "Hold", "Toggle"));
            multiplayer = add(new Setting.Bool("multiplayer", "Allow in multiplayer", false));
            multiplayer.note("Some servers (e.g. Hypixel) don't allow freelook. Turn this on at your own risk.");
        }

        public Setting.Key cardKey() { return key; }

        /** Whether freelook may run right now; the platform starts/stops the camera override from this. */
        public boolean wanted(Game g) {
            if (!enabled || !g.inWorld()) { toggled = false; return false; }
            if (g.multiplayer() && !multiplayer.value) { toggled = false; return false; }
            boolean down = !g.screenOpen() && key.down(g);
            if (mode.index == 1) {
                if (down && !lastKey) toggled = !toggled;
                lastKey = down;
                return toggled;
            }
            lastKey = down;
            return down;
        }
    }

    public static final class HitColor extends Module {
        public final Setting.Color color;
        public final Setting.Num opacity;
        public HitColor() {
            super("hitcolor", "Hit Color", Category.GAMEPLAY, false, "Change the red tint on damaged mobs and players.");
            color = add(new Setting.Color("color", "Tint", 0xFF8C9CFF));
            opacity = add(new Setting.Num("opacity", "Opacity", 0.35, 0.05, 1, 0.05, ""));
        }
        public int argb() { return color.withAlpha((int) Math.round(opacity.value * 255)); }
    }

    public static final class TimeChanger extends Module {
        public final Setting.Choice preset;
        public final Setting.Num custom;
        static final long[] TIMES = {0, 1000, 6000, 12000, 13000, 18000};
        public TimeChanger() {
            super("timechanger", "Time Changer", Category.GAMEPLAY, false, "Client-side time of day (only you see it).");
            preset = add(new Setting.Choice("preset", "Time", 3, "Sunrise", "Day", "Noon", "Sunset", "Night", "Midnight", "Custom"));
            custom = add(new Setting.Num("custom", "Custom time", 12500, 0, 23999, 100, " ticks"));
        }
        public long time() { return preset.index < TIMES.length ? TIMES[preset.index] : (long) custom.value; }
    }

    public static final class Zoom extends Module {
        public final Setting.Key key;
        public final Setting.Num factor;
        public final Setting.Bool smooth, scroll;
        private double current = 1, target = 1;
        private long lastFrame;
        public boolean zooming;

        public Zoom() {
            super("zoom", "Zoom", Category.GAMEPLAY, true, "Hold a key to zoom in.");
            key = add(new Setting.Key("key", "Key", Bind.C));
            factor = add(new Setting.Num("factor", "Zoom", 4, 1.5, 12, 0.5, "x"));
            smooth = add(new Setting.Bool("smooth", "Smooth", true));
            scroll = add(new Setting.Bool("scroll", "Scroll to adjust", true));
        }

        public void tick(Game g) { zooming = g.inWorld() && !g.screenOpen() && key.down(g); }

        public Setting.Key cardKey() { return key; }

        /** Called when the mouse wheel moves; returns true if zoom consumed it. */
        public boolean onScroll(double amount) {
            if (!enabled || !zooming || !scroll.value) return false;
            factor.set(factor.value + (amount > 0 ? 0.5 : -0.5));
            return true;
        }

        /** Modified field of view; call every frame. */
        public double fov(double base) {
            target = enabled && zooming ? factor.value : 1;
            long now = System.nanoTime();
            double dt = lastFrame == 0 ? 0.016 : Math.min(0.1, (now - lastFrame) / 1e9);
            lastFrame = now;
            if (smooth.value) current += (target - current) * Math.min(1, dt * 14);
            else current = target;
            if (Math.abs(current - target) < 0.001) current = target;
            return base / current;
        }

        public boolean active() { return current > 1.001; }
    }

    public static final class MainMenu extends Module {
        public final Setting.Bool spotifyPill, quickConnect;
        public MainMenu() {
            super("mainmenu", "Apsis Main Menu", Category.MENU, true, "Replace the title screen with the Apsis menu.");
            spotifyPill = add(new Setting.Bool("spotify", "Spotify pill", true));
            quickConnect = add(new Setting.Bool("quickConnect", "Quick connect", true));
        }
    }

    /**
     * Custom hitboxes: always-on F3+B style boxes with your own color, and per-type filters so
     * PvP can show players only. The vanilla F3+B boxes are left alone while this is off.
     */
    public static final class Hitboxes extends Module {
        public static final int PLAYER = 0, MOB = 1, ITEM = 2, XP = 3, OTHER = 4;
        public final Setting.Color color;
        public final Setting.Num opacity, width;
        public final Setting.Bool eyeLine, lookVector, players, self, mobs, items, xp, other;

        public Hitboxes() {
            super("hitboxes", "Hitboxes", Category.GAMEPLAY, false, "Entity hitboxes without F3+B, in your own color.");
            color = add(new Setting.Color("color", "Box color", 0xFFFFFFFF));
            opacity = add(new Setting.Num("opacity", "Opacity", 1, 0.1, 1, 0.05, ""));
            width = add(new Setting.Num("width", "Line width", 2, 1, 5, 0.5, "px"));
            eyeLine = add(new Setting.Bool("eyeLine", "Eye-level line (red)", true));
            lookVector = add(new Setting.Bool("lookVector", "Look direction (blue)", true));
            players = add(new Setting.Bool("players", "Players", true));
            self = add(new Setting.Bool("self", "Your own (third person)", false));
            mobs = add(new Setting.Bool("mobs", "Mobs and animals", true));
            items = add(new Setting.Bool("items", "Items and projectiles", true));
            xp = add(new Setting.Bool("xp", "XP orbs", true));
            other = add(new Setting.Bool("other", "Other (armor stands, boats, minecarts…)", true));
        }

        /** Whether boxes of this kind ({@link #PLAYER} …) are drawn. */
        public boolean shows(int kind, boolean isSelf) {
            if (!enabled) return false;
            if (isSelf) return self.value;
            switch (kind) {
                case PLAYER: return players.value;
                case MOB: return mobs.value;
                case ITEM: return items.value;
                case XP: return xp.value;
                default: return other.value;
            }
        }

        /** Box color with the opacity applied (chroma cycles). */
        public int argb() { return color.withAlpha((int) Math.round(opacity.value * 255)); }
        public int eyeArgb() { return (((int) Math.round(opacity.value * 255)) << 24) | 0xFF0000; }
        public int lookArgb() { return (((int) Math.round(opacity.value * 255)) << 24) | 0x0000FF; }
    }

    /** A card in the HUD tab whose key opens the layout editor. */
    public static final class HudEditor extends Module {
        public HudEditor() {
            super("hudeditor", "HUD Layout Editor", Category.HUD, true, "Drag HUD elements around. Give it a key to open it straight from the game.");
            action = true;
        }
        public void run(Game g) { g.openHudEditor(); }
    }

    /** Holds the key that opens the Right-Shift menu straight on the Spotify tab. */
    public static final class SpotifyPanel extends Module {
        public SpotifyPanel() {
            super("spotifypanel", "Spotify Controller", Category.SPOTIFY, true, "Opens the Spotify tab of this menu.");
            action = true;
        }
        public void run(Game g) {
            Apsis.get().openOnSpotify = true;
            g.openConfig();
        }
    }

    public static final class DiscordPanel extends Module {
        public DiscordPanel() {
            super("discordpanel", "Discord Panel", Category.DISCORD, true, "Opens the Discord tab of this menu.");
            action = true;
        }
        public void run(Game g) {
            Apsis.get().openOnDiscord = true;
            g.openConfig();
        }
    }

    /** Key for the Friends tab, and whether new messages are announced in game. */
    public static final class FriendsPanel extends Module {
        final Setting.Bool notify;
        public FriendsPanel() {
            super("friendspanel", "Friends", Category.FRIENDS, true, "Opens the Friends tab of this menu: who's online, and direct messages.");
            action = true;
            notify = add(new Setting.Bool("notify", "Announce new messages", true));
        }
        public void run(Game g) {
            Apsis.get().openOnFriends = true;
            g.openConfig();
        }
    }

    /** Who's in your Discord voice channel, with a green ring around whoever is talking. */
    public static final class DiscordVoice extends HudModule {
        final Setting.Bool channelName, speakingOnly, icons;
        final Setting.Num maxRows;
        private static final String[][] SAMPLE = {
            {"1", "You", "0", "0"}, {"2", "Alex", "1", "0"}, {"3", "Sam", "0", "1"}, {"4", "Jordan", "0", "0"},
        };

        public DiscordVoice() {
            super("discordvoice", "Discord Voice", true, 0.006f, 0.64f,
                "Your Discord voice channel. Whoever is talking gets a green ring.");
            channelName = add(new Setting.Bool("channel", "Show channel name", true));
            speakingOnly = add(new Setting.Bool("speakingOnly", "Only show who's talking", false));
            icons = add(new Setting.Bool("icons", "Mute / deafen icons", true));
            maxRows = add(new Setting.Num("rows", "Max people shown", 8, 2, 15, 1, ""));
        }

        public boolean visible(Game g) {
            DiscordState d = Apsis.get().discord;
            return d.inChannel() && (!speakingOnly.value || d.speakingCount() > 0);
        }

        /** False until the layout has a saved spot for this element (then it never moves by itself). */
        private boolean placed;

        public void load(com.google.gson.JsonObject o) {
            super.load(o);
            placed = o.has("x");
        }

        public void render(Render r, Game g, boolean editing) {
            if (!placed && (editing || visible(g))) autoPlace(r, g);
            super.render(r, g, editing);
        }

        /**
         * First time it shows: pick the first of a few spots that doesn't cover another HUD element
         * (imported layouts put things in different places), then keep it there.
         */
        private void autoPlace(Render r, Game g) {
            placed = true;
            int w = Math.max(lastW, 90), h = Math.max(lastH, 16 * Math.min(4, Math.max(1, Apsis.get().discord.members.size())) + 16);
            float[][] spots = {{0.006f, 0.64f}, {0.006f, 0.30f}, {0.80f, 0.30f}, {0.80f, 0.55f}, {0.006f, 0.47f}, {0.006f, 0.80f}}; // never top center: boss bars go there
            for (float[] s : spots) {
                int x = Math.round(s[0] * r.width()), y = Math.round(s[1] * r.height());
                x = Math.min(x, Math.max(0, r.width() - w));
                y = Math.min(y, Math.max(0, r.height() - h));
                boolean free = true;
                for (HudModule m : Apsis.get().hud) {
                    if (m == this || !m.enabled) continue;
                    int mx = m.screenX(r), my = m.screenY(r);
                    int mw = Math.round(m.lastW * m.scale), mh = Math.round(m.lastH * m.scale);
                    if (x < mx + mw + 2 && mx < x + w + 2 && y < my + mh + 2 && my < y + h + 2) { free = false; break; }
                }
                if (free) { fx = s[0]; fy = s[1]; break; }
            }
            Apsis.get().markDirty();
        }

        public int[] draw(Render r, Game g, boolean editing) {
            DiscordState d = Apsis.get().discord;
            boolean sample = editing && !d.inChannel();
            java.util.List<DiscordState.Member> list = new java.util.ArrayList<DiscordState.Member>();
            if (sample) {
                for (String[] m : SAMPLE) {
                    list.add(new DiscordState.Member(m[0], m[1], "1".equals(m[0]), "1".equals(m[2]), "1".equals(m[3]), false, false, 100));
                }
            } else {
                for (DiscordState.Member m : d.members) if (!speakingOnly.value || m.speaking || editing) list.add(m);
            }
            int rows = Math.min(list.size(), (int) maxRows.value);
            int more = list.size() - rows;
            String title = sample ? "General" : d.channel == null ? "Voice" : d.channel;
            int rh = 16, head = channelName.value ? 13 : 3;
            int w = channelName.value ? r.textWidth(title) * 3 / 4 + 22 : 0;
            for (int i = 0; i < rows; i++) w = Math.max(w, r.textWidth(list.get(i).name) + 26 + (icons.value ? 22 : 0));
            w = Math.max(70, Math.min(170, w));
            int h = head + rows * rh + (more > 0 ? 11 : 0) + 3;
            if (background.value) Ui.glass(r, 0, 0, w, h, 0xB00B0D14);
            if (channelName.value) {
                Ui.disc(r, 7, 6, 2.5f, Ui.DISCORD);
                r.push();
                r.translate(13, 3);
                r.scale(0.75f);
                r.text(Ui.trim(r, title, (int) ((w - 17) / 0.75f)), 0, 0, Ui.MUTED, false);
                r.pop();
            }
            for (int i = 0; i < rows; i++) {
                DiscordState.Member m = list.get(i);
                int y = head + i * rh;
                Ui.avatar(r, 10, y + 8, 6, m.name, m.id, m.speaking);
                int nameMax = w - 24 - (icons.value ? 22 : 2);
                r.text(Ui.trim(r, m.name, nameMax), 20, y + 4, m.speaking ? 0xFFFFFFFF : textColor.get(), !background.value);
                if (icons.value) {
                    boolean mute = m.mute || (m.self && d.selfMute && !sample);
                    boolean deaf = m.deaf || (m.self && d.selfDeaf && !sample);
                    int ix = w - 12;
                    if (deaf) { Ui.headphonesIcon(r, ix, y + 3, 0xFFB5BAC1, true); ix -= 11; }
                    if (mute) Ui.micIcon(r, ix, y + 3, 0xFFB5BAC1, true);
                }
            }
            if (more > 0) {
                r.push();
                r.translate(20, head + rows * rh + 1);
                r.scale(0.75f);
                r.text("+" + more + " more", 0, 0, Ui.FAINT, false);
                r.pop();
            }
            return new int[] {w, h};
        }
    }

    /** Rolling click counter used by CPS and Keystrokes. */
    public static final class Menus extends Module {
        public final Setting.Bool pause, servers, worlds, restyle;
        public Menus() {
            super("menus", "Apsis Menus", Category.MENU, true, "Apsis pause menu, server browser, world list and styling for every other screen.");
            pause = add(new Setting.Bool("pause", "Pause menu", true));
            servers = add(new Setting.Bool("servers", "Server browser", true));
            worlds = add(new Setting.Bool("worlds", "World list", true));
            restyle = add(new Setting.Bool("restyle", "Restyle other screens", true)).note(
                "Gives Options, Resource Packs, Controls and mod screens Apsis backgrounds and buttons.");
        }
        public boolean pause() { return enabled && pause.value; }
        public boolean servers() { return enabled && servers.value; }
        public boolean worlds() { return enabled && worlds.value; }
        public boolean restyle() { return enabled && restyle.value; }
    }

    static final class ClickCounter {
        private final ArrayDeque<Long> clicks = new ArrayDeque<Long>();
        synchronized void click() { clicks.addLast(System.currentTimeMillis()); }
        synchronized int get() {
            long cutoff = System.currentTimeMillis() - 1000;
            while (!clicks.isEmpty() && clicks.peekFirst() < cutoff) clicks.removeFirst();
            return clicks.size();
        }
    }
}
