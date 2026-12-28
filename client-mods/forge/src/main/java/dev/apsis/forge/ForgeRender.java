package dev.apsis.forge;

import dev.apsis.core.Render;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

public final class ForgeRender extends Gui implements Render {
    private static final ResourceLocation LOGO = new ResourceLocation("apsis", "textures/gui/logo.png");
    private static final ResourceLocation BACKGROUND = new ResourceLocation("apsis", "textures/gui/background.png");
    private static final ResourceLocation INVENTORY = new ResourceLocation("textures/gui/container/inventory.png");

    private final Minecraft mc = Minecraft.getMinecraft();
    private ScaledResolution sr;
    //#if MC<10800
    private static final net.minecraft.client.renderer.entity.RenderItem ITEMS = new net.minecraft.client.renderer.entity.RenderItem();
    //#endif

    public ForgeRender frame() { sr = new ScaledResolution(mc); return this; }

    public int width() { return sr.getScaledWidth(); }
    public int height() { return sr.getScaledHeight(); }

    public void rect(int x1, int y1, int x2, int y2, int argb) {
        if (x2 > x1 && y2 > y1) drawRect(x1, y1, x2, y2, argb);
    }

    public void gradient(int x1, int y1, int x2, int y2, int top, int bottom) { drawGradientRect(x1, y1, x2, y2, top, bottom); }

    public void text(String s, int x, int y, int argb, boolean shadow) {
        GlStateManager.enableBlend();
        mc.fontRendererObj.drawString(s, x, y, argb, shadow);
    }

    public int textWidth(String s) { return mc.fontRendererObj.getStringWidth(s); }
    public int fontHeight() { return mc.fontRendererObj.FONT_HEIGHT; }
    public void push() { GlStateManager.pushMatrix(); }
    public void translate(float x, float y) { GlStateManager.translate(x, y, 0); }
    public void scale(float s) { GlStateManager.scale(s, s, 1); }
    public void pop() { GlStateManager.popMatrix(); }

    public void item(Object handle, int x, int y) {
        if (!(handle instanceof ItemStack)) return;
        GlStateManager.pushMatrix();
        GlStateManager.enableDepth(); // the enchantment glint only covers the item when depth is tested
        RenderHelper.enableGUIStandardItemLighting();
        mc.getRenderItem().renderItemAndEffectIntoGUI((ItemStack) handle, x, y);
        RenderHelper.disableStandardItemLighting();
        GlStateManager.disableLighting();
        GlStateManager.disableDepth();
        GlStateManager.enableBlend();
        GlStateManager.popMatrix();
    }

    public void effectIcon(Object handle, int x, int y) {
        if (!(handle instanceof PotionEffect)) return;
        int id = ((PotionEffect) handle).getPotionID();
        if (id < 0 || id >= Potion.potionTypes.length || Potion.potionTypes[id] == null) return;
        Potion p = Potion.potionTypes[id];
        if (!p.hasStatusIcon()) return;
        int idx = p.getStatusIconIndex();
        GlStateManager.color(1f, 1f, 1f, 1f);
        GlStateManager.enableBlend();
        mc.getTextureManager().bindTexture(INVENTORY);
        drawTexturedModalRect(x, y, idx % 8 * 18, 198 + idx / 8 * 18, 18, 18);
    }

    @Override
    public boolean icon(String kind, int x, int y, int size) {
        if (!VisualsForge.bindIcon(mc, kind)) return false;
        GlStateManager.color(1f, 1f, 1f, 1f);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        drawModalRectWithCustomSizedTexture(x, y, 0, 0, size, size, size, size);
        return true;
    }

    public void image(String id, int x, int y, int w, int h) {
        GlStateManager.color(1f, 1f, 1f, 1f);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        mc.getTextureManager().bindTexture("logo".equals(id) ? LOGO : BACKGROUND);
        drawModalRectWithCustomSizedTexture(x, y, 0, 0, w, h, w, h);
    }

    /** Nested scissors intersect, and ending one restores the outer one (like modern GuiGraphics). */
    private final java.util.ArrayDeque<int[]> scissors = new java.util.ArrayDeque<int[]>();

    public void scissor(int x1, int y1, int x2, int y2) {
        int[] outer = scissors.peek();
        if (outer != null) {
            x1 = Math.max(x1, outer[0]); y1 = Math.max(y1, outer[1]);
            x2 = Math.min(x2, outer[2]); y2 = Math.min(y2, outer[3]);
        }
        int[] box = {x1, y1, Math.max(x1, x2), Math.max(y1, y2)};
        scissors.push(box);
        apply(box);
    }

    private void apply(int[] b) {
        int f = sr.getScaleFactor();
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(b[0] * f, mc.displayHeight - b[3] * f, Math.max(0, (b[2] - b[0]) * f), Math.max(0, (b[3] - b[1]) * f));
    }

    public void endScissor() {
        scissors.poll();
        int[] outer = scissors.peek();
        if (outer != null) apply(outer); else GL11.glDisable(GL11.GL_SCISSOR_TEST);
    }

    public void richText(Object h, int x, int y, boolean shadow) {
        if (h != null) mc.fontRendererObj.drawString(h.toString(), x, y, 0xFFFFFFFF, shadow);
    }

    public int richWidth(Object h) { return h == null ? 0 : mc.fontRendererObj.getStringWidth(h.toString()); }
}
