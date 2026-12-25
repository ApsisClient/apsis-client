package dev.apsis.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

public abstract class Module {
    public enum Category { HUD, GAMEPLAY, PERFORMANCE, MENU, SPOTIFY, DISCORD, FRIENDS }

    public final String id, name, description;
    public final Category category;
    public boolean enabled;
    public final List<Setting> settings = new ArrayList<Setting>();
    /** Key that toggles this module (or runs it, for {@link #action} cards). Unbound by default. */
    public final Setting.Key keybind = new Setting.Key("keybind", "Keybind", null);
    /** True for cards that open something instead of switching on and off (e.g. HUD Layout Editor). */
    public boolean action;
    boolean lastKeyDown;

    protected Module(String id, String name, Category category, boolean enabledByDefault, String description) {
        this.id = id; this.name = name; this.category = category; this.enabled = enabledByDefault; this.description = description;
    }

    protected <T extends Setting> T add(T s) { settings.add(s); return s; }

    /**
     * The key shown on this module's card. Most modules toggle with {@link #keybind}; modules that
     * are used by holding a key (Zoom, Freelook) return that key instead.
     */
    public Setting.Key cardKey() { return keybind; }

    /** For {@link #action} modules: what the card's button and key do. */
    public void run(Game g) {}

    public void toggle() { setEnabled(!enabled); }
    public void setEnabled(boolean on) {
        if (on == enabled) return;
        enabled = on;
        if (on) onEnable(); else onDisable();
    }
    protected void onEnable() {}
    protected void onDisable() {}

    /** Called once per client tick (20/s) while enabled. */
    public void tick(Game g) {}

    public JsonObject save() {
        JsonObject o = new JsonObject();
        o.addProperty("enabled", enabled);
        JsonObject s = new JsonObject();
        for (Setting st : settings) s.add(st.id, st.save());
        o.add("settings", s);
        o.add("keybind", keybind.save());
        return o;
    }

    public void load(JsonObject o) {
        if (o.has("enabled") && !action) enabled = o.get("enabled").getAsBoolean();
        if (o.has("keybind")) {
            try { keybind.load(o.get("keybind")); } catch (RuntimeException ignored) { }
        }
        if (o.has("settings")) {
            JsonObject s = o.getAsJsonObject("settings");
            for (Setting st : settings) {
                JsonElement e = s.get(st.id);
                if (e == null) continue;
                try { st.load(e); } catch (RuntimeException ignored) { /* keep default on bad value */ }
            }
        }
    }
}
