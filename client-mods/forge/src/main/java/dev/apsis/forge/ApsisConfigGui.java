package dev.apsis.forge;

import dev.apsis.core.ConfigScreen;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.io.IOException;

/** Right-Shift menu. All layout and logic is in the shared {@link ConfigScreen}. */
public final class ApsisConfigGui extends GuiScreen {
    private final GuiScreen parent;
    private final ConfigScreen ui = new ConfigScreen();
    private final ForgeRender render = new ForgeRender();

    public ApsisConfigGui(GuiScreen parent) { this.parent = parent; }

    public ConfigScreen ui() { return ui; }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        ui.setRender(render.frame());
        ui.render(render, ApsisForge.GAME, mx, my);
        if (ui.closeRequested()) close();
    }

    @Override
    protected void mouseClicked(int mx, int my, int button) throws IOException {
        ui.mouseClicked(mx, my, button);
    }

    @Override
    protected void mouseClickMove(int mx, int my, int button, long time) {
        ui.mouseDragged(mx, my);
    }

    @Override
    protected void mouseReleased(int mx, int my, int state) {
        ui.mouseReleased();
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            int mx = Mouse.getEventX() * width / mc.displayWidth;
            int my = height - Mouse.getEventY() * height / mc.displayHeight - 1;
            ui.mouseScrolled(mx, my, wheel);
        }
    }

    @Override
    protected void keyTyped(char c, int keyCode) {
        if (ui.capturing()) {
            // Keybind box waiting for a key: Escape clears, anything else becomes the key.
            if (keyCode == Keyboard.KEY_ESCAPE) ui.captureKey(null);
            else if (keyCode != Keyboard.KEY_NONE) ui.captureKey("kb:" + Keyboard.getKeyName(keyCode));
            return;
        }
        ConfigScreen.Key k = Keys.map(keyCode);
        // 1.8.9 delivers the key and its character together: while a text box is focused, printable
        // characters (letters, space, '/', ...) are typed instead of being treated as keys.
        if (ui.wantsText() && k == ConfigScreen.Key.OTHER && c >= 32 && c != 127 && !GuiScreen.isCtrlKeyDown()) {
            ui.charTyped(c);
            return;
        }
        if (ui.keyPressed(k)) {
            if (ui.closeRequested()) close();
            return;
        }
        if (!ui.wantsKeys() && keyCode == Keyboard.KEY_RSHIFT) { close(); return; }
        if (c >= 32) ui.charTyped(c);
    }

    private void close() { mc.displayGuiScreen(parent); }

    @Override
    public void onGuiClosed() { ui.onClose(); }

    @Override
    public boolean doesGuiPauseGame() { return false; }
}
