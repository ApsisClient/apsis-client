package dev.apsis.fabric;

import dev.apsis.core.Render;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.item.ItemStack;

public final class FabricRender implements Render {
    private static final Identifier LOGO = Identifier.fromNamespaceAndPath("apsis", "textures/gui/logo.png");
    private static final Identifier BACKGROUND = Identifier.fromNamespaceAndPath("apsis", "textures/gui/background.png");

    private GuiGraphicsExtractor g;
    private final Font font = Minecraft.getInstance().font;

    public FabricRender with(GuiGraphicsExtractor graphics) { this.g = graphics; return this; }

    public int width() { return g.guiWidth(); }
    public int height() { return g.guiHeight(); }
    public void rect(int x1, int y1, int x2, int y2, int argb) { if (x2 > x1 && y2 > y1) g.fill(x1, y1, x2, y2, argb); }
    public void gradient(int x1, int y1, int x2, int y2, int top, int bottom) { g.fillGradient(x1, y1, x2, y2, top, bottom); }
    public void text(String s, int x, int y, int argb, boolean shadow) { g.text(font, s, x, y, argb, shadow); }
    public int textWidth(String s) { return font.width(s); }
    public int fontHeight() { return font.lineHeight; }
    public void push() { g.pose().pushMatrix(); }
    public void translate(float x, float y) { g.pose().translate(x, y); }
    public void scale(float s) { g.pose().scale(s, s); }
    public void pop() { g.pose().popMatrix(); }
    public void item(Object handle, int x, int y) { if (handle instanceof ItemStack) g.item((ItemStack) handle, x, y); }

    @SuppressWarnings("unchecked")
    public void effectIcon(Object handle, int x, int y) {
        if (handle instanceof Holder) Compat.blitSprite(g, Hud.getMobEffectSprite((Holder<MobEffect>) handle), x, y, 18, 18);
    }

    @Override
    public boolean icon(String kind, int x, int y, int size) {
        Minecraft mc = Minecraft.getInstance();
        Identifier tex = "server".equals(kind) ? Icons.serverIcon(mc) : "pack".equals(kind) ? Icons.packIcon(mc) : null;
        if (tex == null) return false;
        Compat.blit(g, tex, x, y, size, size);
        return true;
    }

    public void image(String id, int x, int y, int w, int h) {
        Identifier tex = "logo".equals(id) ? LOGO : BACKGROUND;
        if (!ensureLoaded(tex)) return;
        Compat.blit(g, tex, x, y, w, h);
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
                Compat.registerTexture(id, in.readAllBytes());
                result = true;
            }
        } catch (Exception e) {
            System.err.println("[Apsis] Could not load " + path + ": " + e);
        }
        LOADED.put(id, result);
        return result;
    }

    public void richText(Object h, int x, int y, boolean shadow) {
        if (h instanceof net.minecraft.network.chat.Component c) g.text(font, c, x, y, 0xFFFFFFFF, shadow);
        else if (h != null) g.text(font, h.toString(), x, y, 0xFFFFFFFF, shadow);
    }

    public int richWidth(Object h) {
        if (h instanceof net.minecraft.network.chat.Component c) return font.width(c);
        return h == null ? 0 : font.width(h.toString());
    }

    public void scissor(int x1, int y1, int x2, int y2) { g.enableScissor(x1, y1, x2, y2); }
    public void endScissor() { g.disableScissor(); }
}
