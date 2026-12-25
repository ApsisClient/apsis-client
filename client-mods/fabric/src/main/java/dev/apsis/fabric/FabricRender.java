package dev.apsis.fabric;

import dev.apsis.core.Render;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
//#if MC>=12106
import net.minecraft.client.renderer.RenderPipelines;
//#elseif MC>=12102
import net.minecraft.client.renderer.RenderType;
//#endif
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.item.ItemStack;

public final class FabricRender implements Render {
    private static final Identifier LOGO = Identifier.fromNamespaceAndPath("apsis", "textures/gui/logo.png");
    private static final Identifier BACKGROUND = Identifier.fromNamespaceAndPath("apsis", "textures/gui/background.png");

    private GuiGraphics g;
    private final Font font = Minecraft.getInstance().font;

    public FabricRender with(GuiGraphics graphics) { this.g = graphics; return this; }

    public int width() { return g.guiWidth(); }
    public int height() { return g.guiHeight(); }
    public void rect(int x1, int y1, int x2, int y2, int argb) { if (x2 > x1 && y2 > y1) g.fill(x1, y1, x2, y2, argb); }
    public void gradient(int x1, int y1, int x2, int y2, int top, int bottom) { g.fillGradient(x1, y1, x2, y2, top, bottom); }
    public void text(String s, int x, int y, int argb, boolean shadow) { g.drawString(font, s, x, y, argb, shadow); }
    public int textWidth(String s) { return font.width(s); }
    public int fontHeight() { return font.lineHeight; }
    //#if MC>=12106
    public void push() { g.pose().pushMatrix(); }
    public void translate(float x, float y) { g.pose().translate(x, y); }
    public void scale(float s) { g.pose().scale(s, s); }
    public void pop() { g.pose().popMatrix(); }
    //#else
    public void push() { g.pose().pushPose(); }
    public void translate(float x, float y) { g.pose().translate(x, y, 0f); }
    public void scale(float s) { g.pose().scale(s, s, 1f); }
    public void pop() { g.pose().popPose(); }
    //#endif

    /** Draws a whole texture into the rectangle. */
    static void picture(GuiGraphics g, Identifier tex, int x, int y, int w, int h) {
        //#if MC>=12106
        g.blit(RenderPipelines.GUI_TEXTURED, tex, x, y, 0f, 0f, w, h, w, h);
        //#elseif MC>=12102
        g.blit(RenderType::guiTextured, tex, x, y, 0f, 0f, w, h, w, h);
        //#else
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        g.blit(tex, x, y, 0f, 0f, w, h, w, h);
        //#endif
    }
    public void item(Object handle, int x, int y) { if (handle instanceof ItemStack) g.renderItem((ItemStack) handle, x, y); }

    @SuppressWarnings("unchecked")
    public void effectIcon(Object handle, int x, int y) {
        //#if MC>=12106
        if (handle instanceof Holder) g.blitSprite(RenderPipelines.GUI_TEXTURED, Gui.getMobEffectSprite((Holder<MobEffect>) handle), x, y, 18, 18);
        //#elseif MC>=12102
        if (handle instanceof Holder) g.blitSprite(RenderType::guiTextured, Minecraft.getInstance().getMobEffectTextures().get((Holder<MobEffect>) handle), x, y, 18, 18);
        //#else
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        //#if MC>=12005
        if (handle instanceof Holder) g.blit(x, y, 0, 18, 18, Minecraft.getInstance().getMobEffectTextures().get((Holder<MobEffect>) handle));
        //#else
        if (handle instanceof MobEffect) g.blit(x, y, 0, 18, 18, Minecraft.getInstance().getMobEffectTextures().get((MobEffect) handle));
        //#endif
        //#endif
    }

    @Override
    public boolean icon(String kind, int x, int y, int size) {
        Minecraft mc = Minecraft.getInstance();
        Identifier tex = "server".equals(kind) ? Icons.serverIcon(mc) : "pack".equals(kind) ? Icons.packIcon(mc) : null;
        if (tex == null) return false;
        picture(g, tex, x, y, size, size);
        return true;
    }

    public void image(String id, int x, int y, int w, int h) {
        Identifier tex = "logo".equals(id) ? LOGO : BACKGROUND;
        if (ensureLoaded(tex)) picture(g, tex, x, y, w, h);
    }

    private static final java.util.Map<Identifier, Boolean> LOADED = new java.util.HashMap<>();

    /**
     * Plain Fabric Loader (without Fabric API) doesn't add mod assets to the resource manager,
     * so load our two GUI textures straight from the jar, with smooth (linear) filtering.
     */
    private static boolean ensureLoaded(Identifier id) {
        Boolean ok = LOADED.get(id);
        if (ok != null) return ok;
        boolean result = false;
        String path = "/assets/" + id.getNamespace() + "/" + id.getPath();
        try (java.io.InputStream in = FabricRender.class.getResourceAsStream(path)) {
            if (in != null) {
                com.mojang.blaze3d.platform.NativeImage img = com.mojang.blaze3d.platform.NativeImage.read(in);
                //#if MC>=12111
                net.minecraft.client.renderer.texture.DynamicTexture tex = new net.minecraft.client.renderer.texture.DynamicTexture(() -> "Apsis " + id, img) {
                    {
                        this.sampler = com.mojang.blaze3d.systems.RenderSystem.getSamplerCache().getSampler(
                            com.mojang.blaze3d.textures.AddressMode.CLAMP_TO_EDGE, com.mojang.blaze3d.textures.AddressMode.CLAMP_TO_EDGE,
                            com.mojang.blaze3d.textures.FilterMode.LINEAR, com.mojang.blaze3d.textures.FilterMode.LINEAR, false);
                    }
                };
                //#else
                net.minecraft.client.renderer.texture.DynamicTexture tex = Icons.texture("Apsis " + id, img);
                tex.setFilter(true, false);
                //#endif
                Minecraft.getInstance().getTextureManager().register(id, tex);
                result = true;
            }
        } catch (Exception e) {
            System.err.println("[Apsis] Could not load " + path + ": " + e);
        }
        LOADED.put(id, result);
        return result;
    }

    public void richText(Object h, int x, int y, boolean shadow) {
        if (h instanceof net.minecraft.network.chat.Component c) g.drawString(font, c, x, y, 0xFFFFFFFF, shadow);
        else if (h != null) g.drawString(font, h.toString(), x, y, 0xFFFFFFFF, shadow);
    }

    public int richWidth(Object h) {
        if (h instanceof net.minecraft.network.chat.Component c) return font.width(c);
        return h == null ? 0 : font.width(h.toString());
    }

    public void scissor(int x1, int y1, int x2, int y2) { g.enableScissor(x1, y1, x2, y2); }
    public void endScissor() { g.disableScissor(); }
}
