package dev.apsis.forge;

import dev.apsis.core.Apsis;
import dev.apsis.core.Ui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiOptionSlider;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiSlot;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.ResourceLocation;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** The Apsis look for 1.8.9 screens, called from coremod patches. */
public final class StyleHooks {
    private StyleHooks() {}

    private static final ForgeRender R = new ForgeRender();
    private static final ResourceLocation BUTTONS = new ResourceLocation("textures/gui/widgets.png");

    private static Field field(Class<?> c, String mcp, String srg) {
        for (String n : new String[] {mcp, srg}) {
            try { Field f = c.getDeclaredField(n); f.setAccessible(true); return f; } catch (Exception ignored) { }
        }
        return null;
    }

    private static final Field BTN_HEIGHT = field(GuiButton.class, "height", "field_146121_g");
    private static final Field BTN_HOVERED = field(GuiButton.class, "hovered", "field_146123_n");
    private static final Field SLIDER_VALUE = field(GuiOptionSlider.class, "sliderValue", "field_146134_p");
    private static final Field SLOT_TOP = field(GuiSlot.class, "top", "field_148153_b");
    private static final Field SLOT_BOTTOM = field(GuiSlot.class, "bottom", "field_148154_c");
    private static final Field SLOT_LEFT = field(GuiSlot.class, "left", "field_148152_e");
    private static final Field SLOT_RIGHT = field(GuiSlot.class, "right", "field_148151_d");
    private static final Method BTN_DRAGGED;
    static {
        Method m = null;
        for (String n : new String[] {"mouseDragged", "func_146119_b"}) {
            try { m = GuiButton.class.getDeclaredMethod(n, Minecraft.class, int.class, int.class); m.setAccessible(true); break; } catch (Exception ignored) { }
        }
        BTN_DRAGGED = m;
    }

    static boolean restyle() {
        Apsis a = Apsis.get();
        return a != null && a.menus.restyle();
    }

    private static int intOf(Field f, Object o, int def) {
        try { return f == null ? def : f.getInt(o); } catch (Exception e) { return def; }
    }

    /** GuiButton.drawButton: true when drawn here. Sliders keep their own logic (value, dragging). */
    public static boolean drawButton(GuiButton b, Minecraft mc, int mx, int my) {
        if (!restyle() || BTN_HEIGHT == null || BTN_DRAGGED == null) return false;
        if (!b.visible) return true;
        int x = b.xPosition, y = b.yPosition, w = b.getButtonWidth(), h = intOf(BTN_HEIGHT, b, 20);
        boolean hov = mx >= x && my >= y && mx < x + w && my < y + h;
        try { if (BTN_HOVERED != null) BTN_HOVERED.setBoolean(b, hov); } catch (Exception ignored) { }
        ForgeRender r = R.frame();
        boolean slider = b instanceof GuiOptionSlider && SLIDER_VALUE != null;
        if (slider) {
            float v = 0;
            try { v = SLIDER_VALUE.getFloat(b); } catch (Exception ignored) { }
            Ui.slider(r, x, y, w, h, hov, b.enabled, v);
        } else {
            Ui.widget(r, x, y, w, h, hov, b.enabled);
        }
        // mouseDragged updates sliders and draws their vanilla knob: run it, hiding the knob on
        // sliders we've already drawn.
        mc.getTextureManager().bindTexture(BUTTONS);
        GlStateManager.color(1f, 1f, 1f, 1f);
        if (slider) GlStateManager.colorMask(false, false, false, false);
        try { BTN_DRAGGED.invoke(b, mc, mx, my); } catch (Exception ignored) { }
        if (slider) GlStateManager.colorMask(true, true, true, true);
        String label = Ui.trim(r, b.displayString == null ? "" : b.displayString, w - 6);
        int color = !b.enabled ? 0xFFA0A0A0 : hov ? 0xFFFFFFFF : 0xFFE6E8F0;
        //#if MC>=10800
        mc.fontRendererObj.drawStringWithShadow(label, x + (w - r.textWidth(label)) / 2f, y + (h - 8) / 2f, color);
        //#else
        mc.fontRendererObj.drawStringWithShadow(label, x + (w - r.textWidth(label)) / 2, y + (h - 8) / 2, color);
        //#endif
        return true;
    }

    /** GuiScreen.drawBackground (the dirt): Apsis art, or the dimmed world in game. */
    public static boolean background(GuiScreen s) {
        if (!restyle()) return false;
        Ui.screenBackground(R.frame(), Minecraft.getMinecraft().theWorld != null);
        return true;
    }

    /** GuiSlot list body: dark glass instead of dirt. */
    public static boolean listBackground(GuiSlot s) {
        if (!restyle()) return false;
        Ui.listBackground(R.frame(), intOf(SLOT_LEFT, s, 0), intOf(SLOT_TOP, s, 0), intOf(SLOT_RIGHT, s, 0), intOf(SLOT_BOTTOM, s, 0));
        return true;
    }

    /** GuiSlot header/footer bands (they hide entries scrolled out of the list). */
    public static boolean listOverlay(GuiSlot s, int startY, int endY) {
        if (!restyle()) return false;
        ForgeRender r = R.frame();
        int w = r.width();
        if (Minecraft.getMinecraft().theWorld != null) {
            r.rect(0, startY, w, endY, 0xF00A0C12);
        } else {
            r.scissor(0, startY, w, endY);
            Ui.screenBackground(r, false);
            r.endScissor();
        }
        if (endY < r.height()) Ui.accentBar(r, 0, endY - 1, w, endY, 90);
        else Ui.accentBar(r, 0, startY, w, startY + 1, 90);
        return true;
    }
}
