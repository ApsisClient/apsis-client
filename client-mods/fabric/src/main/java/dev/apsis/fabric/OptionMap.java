package dev.apsis.fabric;

import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/** Video options the Competitive Max FPS preset touches, read and written as strings. */
final class OptionMap {
    private OptionMap() {}

    static OptionInstance<?> option(Options o, String key) {
        switch (key) {
            //#if MC>=12111
            case "graphicsPreset": return o.graphicsPreset();
            case "cutoutLeaves": return o.cutoutLeaves();
            case "weatherRadius": return o.weatherRadius();
            //#else
            case "graphicsPreset": return o.graphicsMode();
            //#endif
            case "renderDistance": return o.renderDistance();
            case "simulationDistance": return o.simulationDistance();
            case "prioritizeChunkUpdates": return o.prioritizeChunkUpdates();
            case "ambientOcclusion": return o.ambientOcclusion();
            case "cloudStatus": return o.cloudStatus();
            case "particles": return o.particles();
            case "entityShadows": return o.entityShadows();
            case "entityDistanceScaling": return o.entityDistanceScaling();
            case "biomeBlendRadius": return o.biomeBlendRadius();
            case "enableVsync": return o.enableVsync();
            case "framerateLimit": return o.framerateLimit();
            default: return null;
        }
    }

    static Map<String, String> preset(int renderDistance) {
        Options o = Minecraft.getInstance().options;
        Map<String, String> m = new LinkedHashMap<>();
        m.put("renderDistance", String.valueOf(Math.min(o.renderDistance().get(), renderDistance)));
        m.put("simulationDistance", String.valueOf(Math.min(o.simulationDistance().get(), 6)));
        m.put("prioritizeChunkUpdates", "NONE");
        m.put("ambientOcclusion", "false");
        m.put("cloudStatus", "OFF");
        m.put("particles", "DECREASED");
        m.put("entityShadows", "false");
        m.put("entityDistanceScaling", "0.75");
        m.put("biomeBlendRadius", "0");
        m.put("enableVsync", "false");
        m.put("framerateLimit", "260");
        //#if MC>=12111
        m.put("cutoutLeaves", "false");
        m.put("weatherRadius", "5");
        m.put("graphicsPreset", "CUSTOM");
        //#else
        m.put("graphicsPreset", "FAST");
        //#endif
        return m;
    }

    static Map<String, String> read(Collection<String> keys) {
        Options o = Minecraft.getInstance().options;
        Map<String, String> out = new LinkedHashMap<>();
        for (String k : keys) {
            OptionInstance<?> opt = option(o, k);
            if (opt == null) continue;
            Object v = opt.get();
            out.put(k, v instanceof Enum ? ((Enum<?>) v).name() : String.valueOf(v));
        }
        return out;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static void write(Map<String, String> values) {
        Minecraft mc = Minecraft.getInstance();
        Options o = mc.options;
        // The graphics preset goes first: choosing Fast/Fancy/Fabulous rewrites the other
        // options, so the individual values written after it win (and a restore that matches
        // the preset exactly leaves the preset selected).
        Map<String, String> ordered = new LinkedHashMap<>();
        if (values.containsKey("graphicsPreset")) ordered.put("graphicsPreset", values.get("graphicsPreset"));
        ordered.putAll(values);
        for (Map.Entry<String, String> e : ordered.entrySet()) {
            OptionInstance opt = option(o, e.getKey());
            if (opt == null) continue;
            Object cur = opt.get();
            String s = e.getValue();
            try {
                Object v;
                if (cur instanceof Integer) v = Integer.parseInt(s);
                else if (cur instanceof Double) v = Double.parseDouble(s);
                else if (cur instanceof Boolean) v = Boolean.parseBoolean(s);
                else if (cur instanceof Enum) v = Enum.valueOf(((Enum) cur).getDeclaringClass(), s);
                else continue;
                if (!v.equals(cur)) opt.set(v);
            } catch (RuntimeException ex) {
                System.err.println("[Apsis] Option " + e.getKey() + "=" + s + ": " + ex);
            }
        }
        o.save();
    }
}
