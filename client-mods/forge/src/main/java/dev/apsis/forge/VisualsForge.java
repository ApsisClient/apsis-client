package dev.apsis.forge;

import dev.apsis.core.Apsis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.resources.ResourcePackRepository;
import net.minecraft.network.play.server.S03PacketTimeUpdate;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.ResourceLocation;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.List;

/** Forge 1.8.9 side of Server Address, Pack Display, server TPS, Clear Glass and Low Fire. */
public final class VisualsForge {
    private VisualsForge() {}

    // ---------------------------------------------------------------- TPS (coremod hook)

    /** NetHandlerPlayClient.handleTimeUpdate, first line. Always lets vanilla carry on. */
    public static boolean timePacket(S03PacketTimeUpdate packet) {
        Apsis a = Apsis.get();
        if (a != null && packet != null) a.onServerTime(packet.getTotalWorldTime());
        return false;
    }

    // ---------------------------------------------------------------- Low Fire (coremod hook)

    /** ItemRenderer.renderFireInFirstPerson, first line: draws lower, see-through flames instead. */
    /** Fire overlay draws seen (self-test). */
    public static int fireFrames;

    public static boolean lowFire(float partialTicks) {
        fireFrames++;
        Apsis a = Apsis.get();
        if (a == null || !a.lowFire.enabled) return false;
        Minecraft mc = Minecraft.getMinecraft();
        Tessellator t = Tessellator.getInstance();
        WorldRenderer wr = t.getWorldRenderer();
        GlStateManager.color(1f, 1f, 1f, a.lowFire.alpha(0.9f));
        GlStateManager.depthFunc(519);
        GlStateManager.depthMask(false);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
//#if MC>=10800
        TextureAtlasSprite sprite = mc.getTextureMapBlocks().getAtlasSprite("minecraft:blocks/fire_layer_1");
//#else
        net.minecraft.util.IIcon sprite = net.minecraft.init.Blocks.fire.getFireIcon(1);
//#endif
        mc.getTextureManager().bindTexture(TextureMap.locationBlocksTexture);
        float u0 = sprite.getMinU(), u1 = sprite.getMaxU(), v0 = sprite.getMinV(), v1 = sprite.getMaxV();
        for (int i = 0; i < 2; i++) {
            GlStateManager.pushMatrix();
            GlStateManager.translate(-(i * 2 - 1) * 0.24f, -0.3f - a.lowFire.offset(), 0f);
            GlStateManager.rotate((i * 2 - 1) * 10f, 0f, 1f, 0f);
            wr.begin(7, DefaultVertexFormats.POSITION_TEX);
            wr.pos(-0.5, -0.5, -0.5).tex(u1, v1).endVertex();
            wr.pos(0.5, -0.5, -0.5).tex(u0, v1).endVertex();
            wr.pos(0.5, 0.5, -0.5).tex(u0, v0).endVertex();
            wr.pos(-0.5, 0.5, -0.5).tex(u1, v0).endVertex();
            t.draw();
            GlStateManager.popMatrix();
        }
        GlStateManager.color(1f, 1f, 1f, 1f);
        GlStateManager.disableBlend();
        GlStateManager.depthMask(true);
        GlStateManager.depthFunc(515);
        return true;
    }

    // ---------------------------------------------------------------- Clear Glass

    static final String[] COLORS = {"white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
        "silver", "cyan", "purple", "blue", "brown", "green", "red", "black"};

    /** After the block atlas is built: rewrite the glass sprites and upload them again. */
    static void editGlass(TextureMap map) {
        Apsis a = Apsis.get();
        if (a == null || !a.clearGlass.enabled || map != Minecraft.getMinecraft().getTextureMapBlocks()) return;
        int mips = Minecraft.getMinecraft().gameSettings.mipmapLevels;
        GlStateManager.bindTexture(map.getGlTextureId());
        java.util.List<String> names = new java.util.ArrayList<String>();
        names.add("blocks/glass");
        for (String c : COLORS) names.add("blocks/glass_" + c);
        for (String n : names) {
            if (!a.clearGlass.wants(n)) continue;
//#if MC>=10800
            TextureAtlasSprite s = map.getAtlasSprite("minecraft:" + n);
//#else
            TextureAtlasSprite s = map.getAtlasSprite(n.substring("blocks/".length()));
//#endif
            if (s == null || s.getFrameCount() < 1 || s.getIconName().contains("missingno")) continue;
            int w = s.getIconWidth(), h = s.getIconHeight();
            int[][] levels = s.getFrameTextureData(0);
            if (levels == null || levels.length == 0 || levels[0] == null || levels[0].length < w * h) continue;
            a.clearGlass.edit(levels[0], w, h);
            // Rebuild the smaller mipmap levels from the edited full-size image, then upload.
            int[][] src = new int[mips + 1][]; // generateMipmapData reads one slot per level
            src[0] = levels[0];
            int[][] full = TextureUtil.generateMipmapData(mips, w, src);
            for (int i = 0; i < levels.length && i < full.length; i++) levels[i] = full[i];
            TextureUtil.uploadTextureMipmap(levels, w, h, s.getOriginX(), s.getOriginY(), false, false);
        }
    }

    // ---------------------------------------------------------------- icons and names

    static ResourcePackRepository.Entry topPack(Minecraft mc) {
        List<ResourcePackRepository.Entry> list = mc.getResourcePackRepository().getRepositoryEntries();
        return list == null || list.isEmpty() ? null : list.get(list.size() - 1);
    }

    static String packName(Minecraft mc) {
        ResourcePackRepository.Entry e = topPack(mc);
        if (e == null) return null;
        String n = EnumChatFormatting.getTextWithoutFormattingCodes(e.getResourcePackName());
        return n == null ? null : n.replaceAll("(?i)\\.zip$", "").trim();
    }

    private static String serverKey;
    private static ResourceLocation serverTex;

    /** Binds the icon texture; false when there isn't one. */
    static boolean bindIcon(Minecraft mc, String kind) {
        if ("pack".equals(kind)) {
            ResourcePackRepository.Entry e = topPack(mc);
            if (e == null) return false;
            e.bindTexturePackIcon(mc.getTextureManager());
            return true;
        }
        if (!"server".equals(kind)) return false;
        ServerData d = mc.getCurrentServerData();
        String b64 = d == null ? null : d.getBase64EncodedIconData();
        if (b64 == null || b64.isEmpty()) return false;
        String key = d.serverIP + "#" + b64.hashCode();
        if (!key.equals(serverKey)) {
            serverKey = key;
            if (serverTex != null) mc.getTextureManager().deleteTexture(serverTex);
            serverTex = null;
            try {
                BufferedImage img = ImageIO.read(new ByteArrayInputStream(java.util.Base64.getMimeDecoder().decode(b64)));
                if (img != null) serverTex = mc.getTextureManager().getDynamicTextureLocation("apsis_server_icon", new DynamicTexture(img));
            } catch (Exception ignored) { /* bad icon */ }
        }
        if (serverTex == null) return false;
        mc.getTextureManager().bindTexture(serverTex);
        return true;
    }
}
