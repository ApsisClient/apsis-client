package dev.apsis.fabric;

import dev.apsis.core.ConfigScreen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
//#if MC>=12109
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
//#endif
import net.minecraft.network.chat.Component;

/** Base for the Apsis screens: turns each Minecraft version's input methods into one set. */
abstract class ApsisScreen extends Screen {
    protected final FabricRender render = new FabricRender();

    ApsisScreen() { super(Component.literal("Apsis Client")); }

    protected abstract void draw(int mx, int my);
    protected abstract boolean click(int x, int y, int button);
    protected void drag(int x, int y) { }
    protected void release() { }
    protected void scroll(int x, int y, double amount) { }
    /** @param code Minecraft's name for the key ("key.keyboard.j"), @param raw its GLFW number. */
    protected abstract boolean key(ConfigScreen.Key k, String code, int raw);
    protected abstract boolean typed(char c);

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        render.with(g);
        draw(mx, my);
    }

    //#if MC>=12002
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float delta) { }

    @Override
    public boolean mouseScrolled(double x, double y, double h, double v) {
        scroll((int) x, (int) y, v);
        return true;
    }
    //#else
    @Override public void renderBackground(GuiGraphics g) { }

    @Override
    public boolean mouseScrolled(double x, double y, double v) {
        scroll((int) x, (int) y, v);
        return true;
    }
    //#endif

    //#if MC>=12109
    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        return click((int) e.x(), (int) e.y(), e.button()) || super.mouseClicked(e, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        drag((int) e.x(), (int) e.y());
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {
        release();
        return super.mouseReleased(e);
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        return key(Keys.map(e.key(), e.isPaste()), com.mojang.blaze3d.platform.InputConstants.getKey(e).getName(), e.key()) || super.keyPressed(e);
    }

    @Override
    public boolean charTyped(CharacterEvent e) {
        boolean handled = false;
        for (char c : Character.toChars(e.codepoint())) handled |= typed(c);
        return handled || super.charTyped(e);
    }
    //#else
    @Override
    public boolean mouseClicked(double x, double y, int button) {
        return click((int) x, (int) y, button) || super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        drag((int) x, (int) y);
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        release();
        return super.mouseReleased(x, y, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        return key(Keys.map(key, Screen.isPaste(key)), com.mojang.blaze3d.platform.InputConstants.getKey(key, scan).getName(), key) || super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean charTyped(char c, int mods) {
        return typed(c) || super.charTyped(c, mods);
    }
    //#endif

    /** Self-test: types a character / presses a key through the screen's real input methods. */
    void testType(char c) {
        //#if MC>=12109
        charTyped(new CharacterEvent(c, 0));
        //#else
        charTyped(c, 0);
        //#endif
    }

    void testKey(int glfw) {
        //#if MC>=12109
        keyPressed(new KeyEvent(glfw, 0, 0));
        //#else
        keyPressed(glfw, 0, 0);
        //#endif
    }
}
