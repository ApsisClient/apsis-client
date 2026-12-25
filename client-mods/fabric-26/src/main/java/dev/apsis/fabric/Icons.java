package dev.apsis.fabric;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.resources.IoSupplier;

import java.io.InputStream;

/** Server favicon and top resource pack (name and pack.png) for the Server Address / Pack Display HUD. */
final class Icons {
    private Icons() {}

    private static String packId, serverKey;
    private static Identifier packTex, serverTex;
    private static int serial;

    /** The resource pack you picked that sits on top (folders, zips, server packs, Programmer Art). */
    static Pack topPack(Minecraft mc) {
        Pack top = null;
        for (Pack p : mc.getResourcePackRepository().getSelectedPacks()) {
            String id = p.getId();
            if (id.startsWith("file/") || id.startsWith("server") || id.startsWith("download") || id.equals("programmer_art") || id.equals("high_contrast")) top = p;
        }
        return top;
    }

    private static java.util.stream.Stream<PackResources> open(Pack p) {
        //#if MC>=260300
        return p.open();
        //#else
        return java.util.stream.Stream.of(p.open());
        //#endif
    }

    static String packName(Minecraft mc) {
        Pack p = topPack(mc);
        if (p == null) return null;
        String n = ChatFormatting.stripFormatting(p.getTitle().getString());
        return n == null ? null : n.replaceAll("(?i)\\.zip$", "").trim();
    }

    static Identifier packIcon(Minecraft mc) {
        Pack p = topPack(mc);
        if (p == null) return null;
        if (!p.getId().equals(packId)) {
            packId = p.getId();
            release(packTex);
            packTex = null;
            byte[] png = null;
            try (java.util.stream.Stream<PackResources> all = open(p)) {
                for (PackResources r : (Iterable<PackResources>) all::iterator) {
                    try (r) {
                        IoSupplier<InputStream> s = png == null ? r.getRootResource("pack.png") : null;
                        if (s != null) try (InputStream in = s.get()) { png = in.readAllBytes(); }
                    }
                }
            } catch (Exception ignored) { /* no icon */ }
            if (png != null) packTex = register("pack", png);
        }
        return packTex;
    }

    static Identifier serverIcon(Minecraft mc) {
        ServerData d = mc.getCurrentServer();
        byte[] png = d == null ? null : d.getIconBytes();
        if (png == null) return null;
        String key = d.ip + "#" + java.util.Arrays.hashCode(png);
        if (!key.equals(serverKey)) {
            serverKey = key;
            release(serverTex);
            serverTex = register("server", png);
        }
        return serverTex;
    }

    private static Identifier register(String kind, byte[] png) {
        try {
            Identifier id = Identifier.fromNamespaceAndPath("apsis", "icon/" + kind + "_" + (serial++));
            Compat.registerTexture(id, png);
            return id;
        } catch (Exception e) {
            return null;
        }
    }

    private static void release(Identifier id) {
        if (id != null) Minecraft.getInstance().getTextureManager().release(id);
    }
}
