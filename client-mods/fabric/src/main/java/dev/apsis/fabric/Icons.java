package dev.apsis.fabric;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.renderer.texture.DynamicTexture;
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
            try (PackResources r = p.open()) {
                IoSupplier<InputStream> s = r.getRootResource("pack.png");
                if (s != null) try (InputStream in = s.get()) { png = in.readAllBytes(); }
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
            NativeImage img = NativeImage.read(new java.io.ByteArrayInputStream(png));
            Identifier id = Identifier.fromNamespaceAndPath("apsis", "icon/" + kind + "_" + (serial++));
            Minecraft.getInstance().getTextureManager().register(id, texture("Apsis " + kind + " icon", img));
            return id;
        } catch (Exception e) {
            return null;
        }
    }

    static DynamicTexture texture(String name, NativeImage img) {
        //#if MC>=12105
        return new DynamicTexture(() -> name, img);
        //#else
        return new DynamicTexture(img);
        //#endif
    }

    private static void release(Identifier id) {
        if (id != null) Minecraft.getInstance().getTextureManager().release(id);
    }
}
