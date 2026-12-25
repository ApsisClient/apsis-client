package dev.apsis.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Tooltip previews, world modules (Waypoints, Item Physics, TNT Timer, Block Outline), chat
 * modules (Chat Tweaks, AutoText) and the Scoreboard / Boss Bar HUD elements. The
 * platform hooks ask these for their settings; the drawing that only needs {@link Render} is here.
 */
public final class Extras {
    private Extras() {}

    // ================================================================ Tooltips

    public static final class Tooltips extends Module {
        public final Setting.Bool shulker, tint, map;
        public final Setting.Choice shulkerMode;
        public final Setting.Num mapScale;

        public Tooltips() {
            super("tooltips", "Tooltip Previews", Category.GAMEPLAY, true,
                "Hover a shulker box to see what's inside in a glass grid, and a filled map to see the map itself.");
            shulker = add(new Setting.Bool("shulker", "Shulker box preview", true));
            shulkerMode = add(new Setting.Choice("shulkerMode", "Shulker preview shows", 0, "Hold Shift", "Always"));
            tint = add(new Setting.Bool("tint", "Tint grid with the box color", true));
            map = add(new Setting.Bool("map", "Map preview", true));
            mapScale = add(new Setting.Num("mapScale", "Map preview size", 1.0, 0.5, 2.0, 0.25, "x"));
        }

        public boolean showShulker(boolean shiftDown) {
            return enabled && shulker.value && (shulkerMode.index == 1 || shiftDown);
        }
        public boolean showMap() { return enabled && map.value; }
        /** Map preview edge in GUI pixels. */
        public int mapSize() { return (int) Math.round(64 * mapScale.value); }

        /** Vanilla dye colors by dye id (white, orange, ... black), for the shulker tint. */
        public static final int[] DYE = {
            0xF9FFFE, 0xF9801D, 0xC74EBD, 0x3AB3DA, 0xFED83D, 0x80C71F, 0xF38BAA, 0x474F52,
            0x9D9D97, 0x169C9C, 0x8932B8, 0x3C44AA, 0x835432, 0x5E7C16, 0xB02E26, 0x1D1D21,
        };
        public static int dye(int id) { return 0xFF000000 | (id >= 0 && id < 16 ? DYE[id] : 0x8E6CA8); }

        /** Size of the shulker grid for this many slots, including its frame. */
        public static int[] gridSize(int slots) {
            int rows = Math.max(1, (slots + 8) / 9);
            return new int[] {9 * 18 + 4, rows * 18 + 4};
        }

        /**
         * Glass slot grid with item icons and stack counts. {@code items} holds platform item
         * handles for {@link Render#item} (null = empty slot), {@code counts} the stack sizes.
         */
        public static void drawGrid(Render r, List<Object> items, List<Integer> counts, int x, int y, int tint) {
            int slots = Math.max(27, items.size());
            int[] size = gridSize(slots);
            int base = tint == 0 ? 0xFF8C9CFF : tint;
            r.rect(x, y, x + size[0], y + size[1], Ui.withAlpha(Ui.lerp(0xFF0B0D14, base, 0.18f), 0xE6));
            Ui.outline(r, x, y, x + size[0], y + size[1], Ui.withAlpha(base, 0x90));
            for (int i = 0; i < slots; i++) {
                int sx = x + 2 + (i % 9) * 18, sy = y + 2 + (i / 9) * 18;
                r.rect(sx + 1, sy + 1, sx + 17, sy + 17, 0x40FFFFFF);
                r.rect(sx + 1, sy + 1, sx + 17, sy + 2, 0x30FFFFFF);
            }
            for (int i = 0; i < items.size(); i++) {
                Object h = items.get(i);
                if (h == null) continue;
                int sx = x + 2 + (i % 9) * 18, sy = y + 2 + (i / 9) * 18;
                r.item(h, sx + 1, sy + 1);
            }
            // Counts after every icon so no icon covers a number.
            for (int i = 0; i < items.size(); i++) {
                if (items.get(i) == null) continue;
                int c = i < counts.size() ? counts.get(i) : 1;
                if (c <= 1) continue;
                String s = String.valueOf(c);
                int sx = x + 2 + (i % 9) * 18, sy = y + 2 + (i / 9) * 18;
                r.text(s, sx + 18 - r.textWidth(s), sy + 10, 0xFFFFFFFF, true);
            }
        }

        /** Frame drawn around the map preview. */
        public static void mapFrame(Render r, int x, int y, int size) {
            r.rect(x - 2, y - 2, x + size + 2, y + size + 2, 0xE60B0D14);
            Ui.outline(r, x - 2, y - 2, x + size + 2, y + size + 2, 0x90C9B48A);
        }
    }

    // =============================================================== Waypoints

    public static final class Waypoint {
        public String name, world, dim;
        public int x, y, z, color;
        public boolean visible = true;

        public JsonObject save() {
            JsonObject o = new JsonObject();
            o.addProperty("name", name);
            o.addProperty("world", world);
            o.addProperty("dim", dim);
            o.addProperty("x", x);
            o.addProperty("y", y);
            o.addProperty("z", z);
            o.addProperty("color", Integer.toHexString(color));
            o.addProperty("visible", visible);
            return o;
        }

        static Waypoint load(JsonObject o) {
            Waypoint w = new Waypoint();
            w.name = o.get("name").getAsString();
            w.world = o.get("world").getAsString();
            w.dim = o.has("dim") ? o.get("dim").getAsString() : "minecraft:overworld";
            w.x = o.get("x").getAsInt();
            w.y = o.get("y").getAsInt();
            w.z = o.get("z").getAsInt();
            w.color = o.has("color") ? (int) Long.parseLong(o.get("color").getAsString(), 16) : 0xFF5CE1E6;
            w.visible = !o.has("visible") || o.get("visible").getAsBoolean();
            return w;
        }

        public double distance(double px, double py, double pz) {
            double dx = x + 0.5 - px, dy = y + 0.5 - py, dz = z + 0.5 - pz;
            return Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
    }

    public static final class Waypoints extends Module {
        public static final int[] COLORS = {0xFF5CE1E6, 0xFF57D98A, 0xFFFFD166, 0xFFFF8A5B, 0xFFFF4D6D, 0xFFB98CFF, 0xFF8C9CFF, 0xFFFFFFFF};
        public final List<Waypoint> points = new ArrayList<Waypoint>();
        public final Setting.Key addKey;
        public final Setting.Bool beam, distance, throughWalls;
        public final Setting.Num labelScale, maxDistance;
        private boolean addDown;

        public Waypoints() {
            super("waypoints", "Waypoints", Category.GAMEPLAY, true,
                "Named markers saved per world and server, with distance labels and an optional light beam.");
            addKey = add(new Setting.Key("addKey", "Add waypoint here", Bind.B));
            beam = add(new Setting.Bool("beam", "Light beam", true));
            distance = add(new Setting.Bool("distance", "Show distance", true));
            throughWalls = add(new Setting.Bool("throughWalls", "Visible through walls", true));
            labelScale = add(new Setting.Num("labelScale", "Label size", 1.0, 0.5, 2.0, 0.1, "x"));
            maxDistance = add(new Setting.Num("maxDistance", "Hide beyond (0 = never)", 0, 0, 5000, 50, " m"));
        }

        public void tick(Game g) {
            boolean down = addKey.down(g);
            if (down && !addDown && g.inWorld() && !g.screenOpen()) {
                Waypoint w = addHere(g);
                if (w != null) g.actionBar("Waypoint added: " + w.name);
            }
            addDown = down;
        }

        /** Adds a waypoint at the player's block position. */
        public Waypoint addHere(Game g) {
            String world = g.worldKey();
            if (world == null) return null;
            Waypoint w = new Waypoint();
            w.world = world;
            w.dim = g.dimension();
            w.x = (int) Math.floor(g.x());
            w.y = (int) Math.floor(g.y());
            w.z = (int) Math.floor(g.z());
            int n = here(g).size();
            w.name = "Waypoint " + (n + 1);
            w.color = COLORS[n % COLORS.length];
            points.add(w);
            Apsis.get().markDirty();
            return w;
        }

        /** Waypoints of the current world and dimension, in the order they were added. */
        public List<Waypoint> here(Game g) {
            List<Waypoint> out = new ArrayList<Waypoint>();
            String world = g == null ? null : g.worldKey();
            if (world == null) return out;
            String dim = g.dimension();
            for (Waypoint w : points) if (world.equals(w.world) && dim.equals(w.dim)) out.add(w);
            return out;
        }

        /** The ones to draw this frame. */
        public List<Waypoint> visible(Game g) {
            List<Waypoint> out = new ArrayList<Waypoint>();
            if (!enabled) return out;
            for (Waypoint w : here(g)) {
                if (!w.visible) continue;
                if (maxDistance.value > 0 && w.distance(g.x(), g.y(), g.z()) > maxDistance.value) continue;
                out.add(w);
            }
            return out;
        }

        public String label(Waypoint w, double dist) {
            return distance.value ? w.name + " [" + distanceText(dist) + "]" : w.name;
        }

        public static String distanceText(double d) {
            if (d >= 10000) return String.format(Locale.ROOT, "%.1fkm", d / 1000);
            return Math.round(d) + "m";
        }

        public void remove(Waypoint w) { points.remove(w); Apsis.get().markDirty(); }

        public static int nextColor(int c) {
            for (int i = 0; i < COLORS.length; i++) if ((COLORS[i] & 0xFFFFFF) == (c & 0xFFFFFF)) return COLORS[(i + 1) % COLORS.length];
            return COLORS[0];
        }

        public JsonObject save() {
            JsonObject o = super.save();
            JsonArray arr = new JsonArray();
            for (Waypoint w : points) arr.add(w.save());
            o.add("points", arr);
            return o;
        }

        public void load(JsonObject o) {
            super.load(o);
            points.clear();
            JsonElement e = o.get("points");
            if (e == null || !e.isJsonArray()) return;
            for (JsonElement p : e.getAsJsonArray()) {
                try { points.add(Waypoint.load(p.getAsJsonObject())); } catch (RuntimeException ignored) { }
            }
        }
    }

    // ============================================================ Item Physics

    public static final class ItemPhysics extends Module {
        public final Setting.Num speed;
        public final Setting.Bool blocks;

        public ItemPhysics() {
            super("itemphysics", "Item Physics", Category.GAMEPLAY, false,
                "Dropped items lie flat on the ground instead of floating, and tumble while they fly.");
            speed = add(new Setting.Num("speed", "Spin while thrown", 1.0, 0, 3, 0.25, "x"));
            blocks = add(new Setting.Bool("blocks", "Lay blocks on their side too", false));
        }

        /** Stable resting angle (degrees) per item. */
        public static float restAngle(int seed) { return (seed * 37 % 360 + 360) % 360; }

        /** Tumble angle while in the air (degrees). */
        public float airAngle(float ageTicks, int seed) { return (float) ((ageTicks * 18 * speed.value + seed) % 360); }
    }

    // ================================================================ TNT Timer

    public static final class TntTimer extends Module {
        public final Setting.Num scale;
        public final Setting.Bool hundredths, throughWalls;

        public TntTimer() {
            super("tnttimer", "TNT Timer", Category.GAMEPLAY, true,
                "A countdown over lit TNT, from green at 4.00 s to red as it is about to blow.");
            scale = add(new Setting.Num("scale", "Size", 1.0, 0.5, 2.5, 0.1, "x"));
            hundredths = add(new Setting.Bool("hundredths", "Show hundredths (4.00)", true));
            throughWalls = add(new Setting.Bool("throughWalls", "Visible through walls", false));
        }

        public String text(double seconds) {
            seconds = Math.max(0, seconds);
            return String.format(Locale.ROOT, hundredths.value ? "%.2f" : "%.1f", seconds);
        }

        /** Green above 3 s, amber around 2 s, red under 1 s (smooth). */
        public static int color(double seconds) {
            float t = (float) Math.max(0, Math.min(1, seconds / 4.0));
            return Ui.hsb(t * 0.33f, 0.8f, 1f);
        }
    }

    // ============================================================ Block Outline

    public static final class BlockOutline extends Module {
        public final Setting.Color color, fillColor;
        public final Setting.Num thickness, opacity, fillOpacity;
        public final Setting.Bool fill;

        public BlockOutline() {
            super("blockoutline", "Block Outline", Category.GAMEPLAY, false,
                "Recolor the outline around the block you're looking at, make it thicker, or fill it in.");
            color = add(new Setting.Color("color", "Outline color", 0xFF8C9CFF));
            opacity = add(new Setting.Num("opacity", "Outline opacity", 90, 10, 100, 5, "%"));
            thickness = add(new Setting.Num("thickness", "Thickness", 3, 1, 8, 0.5, "px"));
            fill = add(new Setting.Bool("fill", "Fill the block", false));
            fillColor = add(new Setting.Color("fillColor", "Fill color", 0xFF8C9CFF));
            fillOpacity = add(new Setting.Num("fillOpacity", "Fill opacity", 20, 5, 80, 5, "%"));
        }

        public int lineArgb() { return color.withAlpha((int) Math.round(opacity.value * 2.55)); }
        public int fillArgb() { return fillColor.withAlpha((int) Math.round(fillOpacity.value * 2.55)); }
    }

    // ============================================================== Chat Tweaks

    public static final class ChatTweaks extends Module {
        public final Setting.Bool stack, timestamps, seconds, transparent, copy;
        public final Setting.Choice clock;
        public final Setting.Num background;
        private String lastText;
        private int lastCount;
        private long lastAt;

        public ChatTweaks() {
            super("chattweaks", "Chat Tweaks", Category.GAMEPLAY, true,
                "Stack repeated messages as [x2], add timestamps, see-through chat, and right-click a line to copy it.");
            stack = add(new Setting.Bool("stack", "Stack repeats [x2]", true));
            timestamps = add(new Setting.Bool("timestamps", "Timestamps", false));
            clock = add(new Setting.Choice("clock", "Time format", 0, "24-hour", "12-hour"));
            seconds = add(new Setting.Bool("seconds", "Include seconds", false));
            transparent = add(new Setting.Bool("transparent", "Transparent background", true));
            background = add(new Setting.Num("background", "Background strength", 0, 0, 100, 5, "%"));
            copy = add(new Setting.Bool("copy", "Right-click a line to copy it", true));
        }

        /** "[14:05] " (or "" when timestamps are off). */
        public String timestamp() {
            if (!enabled || !timestamps.value) return "";
            String p = clock.index == 0 ? (seconds.value ? "HH:mm:ss" : "HH:mm") : (seconds.value ? "h:mm:ss a" : "h:mm a");
            return "[" + new SimpleDateFormat(p, Locale.ROOT).format(new Date()) + "] ";
        }

        /** Multiplier for the chat background's opacity (1 = vanilla). */
        public float backgroundFactor() {
            return enabled && transparent.value ? (float) (background.value / 100.0) : 1f;
        }

        /**
         * Call for each incoming line (plain text). Returns how many times in a row it has now
         * arrived (1 = new; 2+ = replace the previous line with "[xN]").
         */
        public int stackCount(String plain) {
            if (!enabled || !stack.value || plain == null || plain.trim().length() == 0) { lastText = null; return 1; }
            long now = System.currentTimeMillis();
            if (plain.equals(lastText) && now - lastAt < 60000) lastCount++;
            else { lastText = plain; lastCount = 1; }
            lastAt = now;
            return lastCount;
        }

        /** Forget the stack (e.g. another line was printed in between). */
        public void breakStack() { lastText = null; }

        public static String suffix(int count) { return count > 1 ? " [x" + count + "]" : ""; }

        /** Text to copy for a chat line: without our timestamp and [xN] marker. */
        public static String forCopy(String line) {
            if (line == null) return "";
            String s = line.replaceAll("\u00A7.", "");
            s = s.replaceFirst("^\\[\\d{1,2}:\\d{2}(:\\d{2})?( [AP]M)?\\] ", "");
            s = s.replaceFirst(" \\[x\\d+\\]$", "");
            return s;
        }
    }

    // ================================================================= AutoText

    public static final class AutoText extends Module {
        public static final int SLOTS = 6;
        public final Setting.Key[] keys = new Setting.Key[SLOTS];
        public final Setting.Str[] texts = new Setting.Str[SLOTS];
        private final boolean[] down = new boolean[SLOTS];
        private long lastSent;

        public AutoText() {
            super("autotext", "AutoText", Category.GAMEPLAY, true,
                "Quick-chat macros: press a key to send a message or command. At most one per second.");
            String[] defs = {"gg", "Good luck, have fun!", "/lobby", "", "", ""};
            for (int i = 0; i < SLOTS; i++) {
                keys[i] = add(new Setting.Key("key" + (i + 1), "Macro " + (i + 1) + " key", null));
                texts[i] = add(new Setting.Str("text" + (i + 1), "Macro " + (i + 1) + " text", defs[i], 256, "Message or /command"));
            }
        }

        public void tick(Game g) {
            boolean free = g.inWorld() && !g.screenOpen();
            for (int i = 0; i < SLOTS; i++) {
                boolean d = keys[i].bound(g) && keys[i].down(g);
                if (d && !down[i] && free) fire(g, i);
                down[i] = d;
            }
        }

        /** Sends macro {@code i}; false when empty or rate-limited. */
        public boolean fire(Game g, int i) {
            String t = texts[i].value == null ? "" : texts[i].value.trim();
            long now = System.currentTimeMillis();
            if (t.length() == 0 || now - lastSent < 1000) return false;
            lastSent = now;
            g.sendChat(t);
            return true;
        }
    }

    // ============================================================== Scoreboard

    public static final class Scoreboard extends HudModule {
        public final Setting.Bool hideNumbers, shadow;
        public final Setting.Num opacity;
        private boolean placed;
        private float autoFx = -1, autoFy = -1;

        public Scoreboard() {
            super("scoreboard", "Scoreboard", false, 0.8f, 0.4f,
                "Move and resize the sidebar scoreboard in Edit HUD Layout, hide the red numbers and set its background.");
            settings.remove(background);
            settings.remove(textColor);
            hideNumbers = add(new Setting.Bool("hideNumbers", "Hide red numbers", true));
            opacity = add(new Setting.Num("opacity", "Background opacity", 30, 0, 100, 5, "%"));
            shadow = add(new Setting.Bool("shadow", "Text shadow", false));
        }

        public void load(JsonObject o) { super.load(o); placed = o.has("x"); }

        public boolean visible(Game g) { return g.sidebar() != null; }

        public void render(Render r, Game g, boolean editing) {
            if (placed || (autoFx >= 0 && (fx != autoFx || fy != autoFy))) placed = true;
            else {
                // Until it's dragged, sit where vanilla puts it: right edge, a little below the middle.
                fx = Math.max(0, (r.width() - lastW * scale - 1) / r.width());
                fy = Math.max(0, (r.height() / 2f - lastH * scale / 3f) / r.height());
                autoFx = fx; autoFy = fy;
            }
            super.render(r, g, editing);
        }

        public int[] draw(Render r, Game g, boolean editing) {
            Game.Sidebar sb = g.sidebar();
            if (sb == null) {
                List<Object> names = new ArrayList<Object>(), scores = new ArrayList<Object>();
                String[] sample = {"Kills: 7", "Wins: 2", "", "Map: Lighthouse", "Mode: Doubles", "", "play.example.net"};
                for (int i = 0; i < sample.length; i++) { names.add(sample[i]); scores.add("\u00A7c" + (sample.length - i)); }
                sb = new Game.Sidebar("\u00A7e\u00A7lAPSIS", names, scores);
            }
            int lh = 9, n = sb.names.size();
            int width = r.richWidth(sb.title);
            boolean nums = !hideNumbers.value;
            for (int i = 0; i < n; i++) {
                int w = r.richWidth(sb.names.get(i)) + (nums ? 9 + r.richWidth(sb.scores.get(i)) : 0);
                width = Math.max(width, w);
            }
            width += 4;
            int h = lh + 1 + n * lh + 1;
            int a = (int) Math.round(opacity.value * 2.55);
            r.rect(0, 0, width, lh + 1, Ui.withAlpha(0, Math.min(255, a + 26)));
            r.rect(0, lh + 1, width, h, Ui.withAlpha(0, a));
            r.richText(sb.title, (width - r.richWidth(sb.title)) / 2, 1, shadow.value);
            for (int i = 0; i < n; i++) {
                int y = lh + 1 + i * lh + 1;
                r.richText(sb.names.get(i), 2, y, shadow.value);
                if (nums) r.richText(sb.scores.get(i), width - 2 - r.richWidth(sb.scores.get(i)), y, shadow.value);
            }
            return new int[] {width, h};
        }
    }

    // ================================================================ Boss Bar

    public static final class BossBar extends HudModule {
        public final Setting.Bool hide;
        private boolean placed, pushed;
        private float autoFx = -1, autoFy = -1;

        public BossBar() {
            super("bossbar", "Boss Bar", false, 0.36f, 0.01f,
                "Move and resize the boss health bar (Ender Dragon, Wither, minigame timers) in Edit HUD Layout.");
            settings.remove(background);
            settings.remove(textColor);
            hide = add(new Setting.Bool("hide", "Hide boss bars", false));
        }

        public void load(JsonObject o) { super.load(o); placed = o.has("x"); }

        public void render(Render r, Game g, boolean editing) {
            if (placed || (autoFx >= 0 && (fx != autoFx || fy != autoFy))) placed = true;
            else {
                fx = Math.max(0, (r.width() / 2f - 91 * scale) / r.width());
                fy = 3f / r.height();
                autoFx = fx; autoFy = fy;
            }
            super.render(r, g, editing);
        }

        public boolean visible(Game g) { return g.bossBars() > 0; }

        public int[] draw(Render r, Game g, boolean editing) {
            int n = Math.max(1, g.bossBars());
            if (editing && g.bossBars() == 0) {
                String name = "Boss Bar";
                r.text(name, 91 - r.textWidth(name) / 2, 0, 0xFFFFFFFF, true);
                r.rect(0, 9, 182, 14, 0xFF3A1730);
                r.rect(0, 9, 120, 14, 0xFFE84BC4);
            }
            return new int[] {182, n * 19 - 5};
        }

        /**
         * Call right before vanilla draws its boss bars: moves them to this element's place.
         * {@code left}/{@code top} are where vanilla draws the first bar's name.
         */
        public void begin(Render r, int left, int top) {
            pushed = enabled;
            if (!pushed) return;
            r.push();
            r.translate(screenX(r), screenY(r));
            r.scale(scale);
            r.translate(-left, -top);
        }

        public void end(Render r) {
            if (pushed) r.pop();
            pushed = false;
        }
    }
}
