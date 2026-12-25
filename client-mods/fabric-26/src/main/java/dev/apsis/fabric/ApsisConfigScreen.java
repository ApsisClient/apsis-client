package dev.apsis.fabric;

import dev.apsis.core.ConfigScreen;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Right-Shift menu. All layout and logic is in the shared {@link ConfigScreen}. */
public final class ApsisConfigScreen extends CompatScreen {
    private final Screen parent;
    private final ConfigScreen ui = new ConfigScreen();
    private final FabricRender render = new FabricRender();

    public ApsisConfigScreen(Screen parent) {
        super(Component.literal("Apsis Client"));
        this.parent = parent;
    }

    public ConfigScreen ui() { return ui; }

    @Override
    protected void draw(GuiGraphicsExtractor g, int mx, int my) {
        ui.setRender(render.with(g));
        TextInputSync.begin();
        ui.render(render, ApsisFabric.GAME, mx, my);
        TextInputSync.end(this);
        if (ui.closeRequested()) onClose();
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        return ui.mouseClicked((int) e.x(), (int) e.y(), Keys.button(e.button())) || super.mouseClicked(e, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        ui.mouseDragged((int) e.x(), (int) e.y());
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {
        ui.mouseReleased();
        return super.mouseReleased(e);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double h, double v) {
        ui.mouseScrolled((int) x, (int) y, v);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        if (ui.capturing()) {
            // Keybind box waiting for a key: Escape clears, anything else becomes the key.
            ui.captureKey(e.key() == com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE ? null : com.mojang.blaze3d.platform.InputConstants.getKey(e).getName());
            return true;
        }
        ConfigScreen.Key k = Keys.map(e);
        if (ui.keyPressed(k)) {
            if (ui.closeRequested()) onClose();
            return true;
        }
        if (!ui.wantsKeys() && e.key() == com.mojang.blaze3d.platform.InputConstants.KEY_RSHIFT) { onClose(); return true; }
        return super.keyPressed(e);
    }

    @Override
    public boolean charTyped(net.minecraft.client.input.CharacterEvent e) {
        boolean handled = false;
        for (char c : Character.toChars(e.codepoint())) handled |= ui.charTyped(c);
        return handled || super.charTyped(e);
    }

    @Override
    public void onClose() {
        ui.onClose();
        minecraft.gui.setScreen(parent);
    }

    @Override
    public void removed() {
        TextInputSync.off(this);
        super.removed();
    }
}
