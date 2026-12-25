package dev.apsis.fabric;

import dev.apsis.core.ConfigScreen;
import net.minecraft.client.gui.screens.Screen;

/** Right-Shift menu. All layout and logic is in the shared {@link ConfigScreen}. */
public final class ApsisConfigScreen extends ApsisScreen {
    private final Screen parent;
    private final ConfigScreen ui = new ConfigScreen();

    public ApsisConfigScreen(Screen parent) { this.parent = parent; }

    public ConfigScreen ui() { return ui; }

    @Override
    protected void draw(int mx, int my) {
        ui.setRender(render);
        ui.render(render, ApsisFabric.GAME, mx, my);
        if (ui.closeRequested()) onClose();
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override protected boolean click(int x, int y, int button) { return ui.mouseClicked(x, y, button); }
    @Override protected void drag(int x, int y) { ui.mouseDragged(x, y); }
    @Override protected void release() { ui.mouseReleased(); }
    @Override protected void scroll(int x, int y, double v) { ui.mouseScrolled(x, y, v); }
    @Override protected boolean typed(char c) { return ui.charTyped(c); }

    @Override
    protected boolean key(ConfigScreen.Key k, String code, int raw) {
        if (ui.capturing()) {
            // Keybind box waiting for a key: Escape clears, anything else becomes the key.
            ui.captureKey(k == ConfigScreen.Key.ESCAPE ? null : code);
            return true;
        }
        if (ui.keyPressed(k)) {
            if (ui.closeRequested()) onClose();
            return true;
        }
        if (!ui.wantsKeys() && raw == org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_SHIFT) { onClose(); return true; }
        return false;
    }

    @Override
    public void onClose() {
        ui.onClose();
        minecraft.setScreen(parent);
    }
}
