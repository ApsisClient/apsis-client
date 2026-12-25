package dev.apsis.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Performance tab. These run inside the hot render paths, so every check is a couple of
 * comparisons with no allocation. Chunk meshing, lighting and off-screen texture animation
 * are left to Sodium-class mods (the launcher's Max FPS stack); reimplementing them in a
 * client mod would conflict with those mods.
 */
public final class Perf {
    private Perf() {}

    public static final int PLAYER = 0, DECOR = 1, ITEM = 2, OTHER = 3;

    /** Skips drawing entities that are far from the camera; their logic is untouched. */
    public static final class EntityCulling extends Module {
        public final Setting.Num mobs, decor, items;
        public final Setting.Bool players;

        public EntityCulling() {
            super("entitycull", "Entity Distance Culling", Category.PERFORMANCE, true,
                "Stop drawing far-away mobs, item frames, armor stands and dropped items.");
            mobs = add(new Setting.Num("mobs", "Mobs and others", 64, 16, 128, 4, " blocks"));
            decor = add(new Setting.Num("decor", "Item frames, armor stands, paintings", 24, 8, 96, 4, " blocks"));
            items = add(new Setting.Num("items", "Dropped items and XP", 32, 8, 96, 4, " blocks"));
            players = add(new Setting.Bool("players", "Always draw players", true)).note(
                "Players stay visible at any distance so you never lose an opponent.");
        }

        /** True if an entity of this kind at this squared camera distance should not be drawn. */
        public boolean skip(int kind, double distSq) {
            if (!enabled) return false;
            double max;
            switch (kind) {
                case PLAYER: if (players.value) return false; max = mobs.value; break;
                case DECOR: max = decor.value; break;
                case ITEM: max = items.value; break;
                default: max = mobs.value; break;
            }
            return distSq > max * max;
        }
    }

    /** Drops chosen particle types before they're created, and can hide rain and snow. */
    public static final class Particles extends Module {
        public final Setting.Bool weather, explosions, portal, ambient, hideRain;

        public Particles() {
            super("particles", "Particle Limiter", Category.PERFORMANCE, false,
                "Skip weather, explosion, portal and ambient particles. Crits and hit effects stay.");
            weather = add(new Setting.Bool("weather", "Rain splashes and drips", true));
            explosions = add(new Setting.Bool("explosions", "Explosions and fireworks", true));
            portal = add(new Setting.Bool("portal", "Portal particles", true));
            ambient = add(new Setting.Bool("ambient", "Biome ambience (ash, spores, leaves)", true));
            hideRain = add(new Setting.Bool("hideRain", "Hide rain and snow", false)).note(
                "Client-side only: the sky stays clear for you, the server still has weather.");
        }

        /**
         * Particle ids from both eras: modern registry paths ("explosion_emitter") and
         * 1.8.9 names ("hugeexplosion").
         */
        public boolean block(String id) {
            if (!enabled || id == null) return false;
            if (weather.value && (id.equals("rain") || id.equals("splash") || id.equals("droplet") || id.startsWith("dripping_")
                || id.startsWith("falling_water") || id.equals("dripWater") || id.equals("dripLava") || id.startsWith("falling_lava"))) return true;
            if (explosions.value && (id.startsWith("explosion") || id.equals("explode") || id.equals("largeexplode")
                || id.equals("hugeexplosion") || id.startsWith("firework") || id.equals("flash"))) return true;
            if (portal.value && (id.equals("portal") || id.equals("reverse_portal"))) return true;
            if (ambient.value && (id.equals("ash") || id.equals("white_ash") || id.endsWith("_spore") || id.contains("spore_blossom")
                || id.equals("mycelium") || id.equals("townaura") || id.equals("underwater") || id.equals("suspended")
                || id.equals("depthsuspend") || id.endsWith("_leaves") || id.equals("firefly") || id.equals("dust_plume"))) return true;
            return false;
        }

        public boolean hideWeather() { return enabled && hideRain.value; }
    }

    /** Caps the frame rate while the game window isn't focused, to save power and heat. */
    public static final class UnfocusedFps extends Module {
        public final Setting.Num fps;

        public UnfocusedFps() {
            super("unfocused", "Unfocused FPS Limiter", Category.PERFORMANCE, true,
                "Lower the frame rate while you're in another app.");
            fps = add(new Setting.Num("fps", "Frame rate when unfocused", 20, 5, 60, 5, " FPS"));
        }

        /** The frame cap to use given the game's own cap (0 or >= 260 means unlimited). */
        public int limit(boolean focused, int normal) {
            if (!enabled || focused) return normal;
            int cap = (int) fps.value;
            return normal <= 0 || normal > cap ? cap : normal;
        }
    }

    /**
     * One-click competitive video settings. Turning it on remembers the current values and
     * applies the preset; turning it off puts the remembered values back.
     */
    public static final class Competitive extends Module {
        public final Setting.Num renderDistance;
        private final Map<String, String> saved = new LinkedHashMap<String, String>();
        /** Set by the menu; applied on the next client tick, where the platform can touch options. */
        private Boolean pending;
        public String status = "";

        public Competitive() {
            super("competitive", "Competitive Max FPS", Category.PERFORMANCE, false,
                "Fast graphics, minimal smooth lighting, no clouds or shadows, VSync off, unlimited FPS. Off restores your settings.");
            renderDistance = add(new Setting.Num("renderDistance", "Render distance cap", 8, 2, 16, 1, " chunks"));
        }

        @Override protected void onEnable() { pending = Boolean.TRUE; }
        @Override protected void onDisable() { pending = Boolean.FALSE; }

        public boolean hasSaved() { return !saved.isEmpty(); }

        void process(Game g) {
            if (pending == null) return;
            boolean on = pending;
            pending = null;
            try {
                if (on) {
                    Map<String, String> target = g.competitivePreset((int) renderDistance.value);
                    if (saved.isEmpty()) saved.putAll(g.readOptions(target.keySet()));
                    g.writeOptions(target);
                    status = "Applied. Turn off to restore your previous settings.";
                } else if (!saved.isEmpty()) {
                    g.writeOptions(saved);
                    saved.clear();
                    status = "Your previous video settings are back.";
                }
            } catch (RuntimeException e) {
                status = "Couldn't change settings: " + e.getMessage();
                System.err.println("[Apsis] Competitive preset: " + e);
            }
            Apsis.get().markDirty();
        }

        @Override
        public JsonObject save() {
            JsonObject o = super.save();
            JsonObject s = new JsonObject();
            for (Map.Entry<String, String> e : saved.entrySet()) s.addProperty(e.getKey(), e.getValue());
            o.add("restore", s);
            return o;
        }

        @Override
        public void load(JsonObject o) {
            super.load(o);
            saved.clear();
            if (o.has("restore") && o.get("restore").isJsonObject()) {
                for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("restore").entrySet()) {
                    if (e.getValue().isJsonPrimitive()) saved.put(e.getKey(), e.getValue().getAsString());
                }
            }
        }
    }
}
