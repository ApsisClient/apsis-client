package dev.apsis.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

/** A single module setting. Kept deliberately small: bool, number, color, choice. */
public abstract class Setting {
    public final String id, label;
    /** Optional note shown under the control (e.g. server-rule warnings). */
    public String note;

    protected Setting(String id, String label) { this.id = id; this.label = label; }

    public abstract JsonElement save();
    public abstract void load(JsonElement e);

    @SuppressWarnings("unchecked")
    public <T extends Setting> T note(String n) { this.note = n; return (T) this; }

    public static final class Bool extends Setting {
        public boolean value;
        public Bool(String id, String label, boolean def) { super(id, label); value = def; }
        public JsonElement save() { return new JsonPrimitive(value); }
        public void load(JsonElement e) { value = e.getAsBoolean(); }
    }

    public static final class Num extends Setting {
        public double value;
        public final double min, max, step;
        public final String suffix;
        public Num(String id, String label, double def, double min, double max, double step, String suffix) {
            super(id, label); this.value = def; this.min = min; this.max = max; this.step = step; this.suffix = suffix;
        }
        public void set(double v) {
            v = Math.max(min, Math.min(max, v));
            value = Math.round(v / step) * step;
        }
        public String display() {
            boolean whole = step >= 1;
            return (whole ? String.valueOf((long) Math.round(value)) : String.format(java.util.Locale.ROOT, "%.2f", value)) + suffix;
        }
        public JsonElement save() { return new JsonPrimitive(value); }
        public void load(JsonElement e) { set(e.getAsDouble()); }
    }

    public static final class Color extends Setting {
        public static final int[] SWATCHES = {
            0xFFFFFFFF, 0xFF8C9CFF, 0xFFB98CFF, 0xFF5CE1E6, 0xFF57D98A, 0xFFFFD166, 0xFFFF8A5B, 0xFFFF4D6D, 0xFF000000,
        };
        public int argb;
        /** When true the color cycles through the spectrum ("chroma"). */
        public boolean chroma;
        public Color(String id, String label, int def) { super(id, label); argb = def; }
        public int get() {
            if (!chroma) return argb;
            float h = (System.currentTimeMillis() % 4000L) / 4000f;
            return (argb & 0xFF000000) | (Ui.hsb(h, 0.55f, 1f) & 0xFFFFFF);
        }
        public int withAlpha(int alpha) { return (get() & 0xFFFFFF) | (alpha << 24); }
        public JsonElement save() { return new JsonPrimitive((chroma ? "chroma:" : "") + Integer.toHexString(argb)); }
        public void load(JsonElement e) {
            String s = e.getAsString();
            chroma = s.startsWith("chroma:");
            if (chroma) s = s.substring(7);
            argb = (int) Long.parseLong(s, 16);
        }
    }

    public static final class Choice extends Setting {
        public final String[] options;
        public int index;
        public Choice(String id, String label, int def, String... options) { super(id, label); this.options = options; index = def; }
        public String get() { return options[index]; }
        public void cycle(int dir) { index = (index + dir + options.length) % options.length; }
        public JsonElement save() { return new JsonPrimitive(options[index]); }
        public void load(JsonElement e) {
            String s = e.getAsString();
            for (int i = 0; i < options.length; i++) if (options[i].equals(s)) index = i;
        }
    }

    /** A line of text the player types in the settings page (chat macros, waypoint names). */
    public static final class Str extends Setting {
        public String value;
        public final int max;
        public final String placeholder;
        public Str(String id, String label, String def, int max, String placeholder) {
            super(id, label); this.value = def; this.max = max; this.placeholder = placeholder;
        }
        public void set(String v) {
            if (v == null) v = "";
            v = v.replace('\n', ' ').replace('\r', ' ');
            value = v.length() > max ? v.substring(0, max) : v;
        }
        public JsonElement save() { return new JsonPrimitive(value); }
        public void load(JsonElement e) { set(e.getAsString()); }
    }

    /**
     * A key or mouse button. {@code code} is the platform's own key name (e.g. "key.keyboard.j" or
     * "key.mouse.4" on modern versions, "kb:J" / "mouse:3" on 1.8.9), captured from a real key press
     * in the Right-Shift menu. Until one is captured the {@link Bind} default applies; "" means
     * no key.
     */
    public static final class Key extends Setting {
        public Bind bind;
        public String code;

        public Key(String id, String label, Bind def) { super(id, label); bind = def; }

        /** The key to listen for on this platform ("" = none). */
        public String code(Game g) {
            if (code != null) return code;
            return bind == null || g == null ? "" : g.bindCode(bind);
        }
        public boolean bound(Game g) { return code(g).length() > 0; }
        public boolean down(Game g) {
            String c = code(g);
            return c.length() > 0 && g.keyDown(c);
        }
        public String label(Game g) {
            String c = code(g);
            if (c.length() == 0) return "None";
            String l = g == null ? null : g.keyLabel(c);
            return l == null || l.length() == 0 ? c : l;
        }
        public void set(String c) { code = c == null ? "" : c; }

        public JsonElement save() {
            if (code != null) return new JsonPrimitive("code:" + code);
            return new JsonPrimitive(bind == null ? "" : bind.name());
        }
        public void load(JsonElement e) {
            String s = e.getAsString();
            if (s.startsWith("code:")) { code = s.substring(5); return; }
            if (s.length() == 0) { code = ""; return; }
            // Older configs (and the Lunar import) store a Bind name.
            code = null;
            bind = Bind.byName(s, bind);
        }
    }
}
