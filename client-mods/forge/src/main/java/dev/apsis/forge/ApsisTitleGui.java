package dev.apsis.forge;

import dev.apsis.core.ConfigScreen;
import dev.apsis.core.TitleMenu;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;

/** Replaces GuiMainMenu (see Events#onGuiOpen). */
public final class ApsisTitleGui extends GuiScreen {
    private final TitleMenu menu = new TitleMenu();
    private final ForgeRender render = new ForgeRender();

    @Override
    public void initGui() { Keyboard.enableRepeatEvents(true); }

    @Override
    public void onGuiClosed() { Keyboard.enableRepeatEvents(false); }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        menu.render(render.frame(), ApsisForge.GAME, mx, my);
    }

    @Override
    protected void mouseClicked(int mx, int my, int button) {
        menu.mouseClicked(mx, my, button);
    }

    @Override
    protected void keyTyped(char c, int keyCode) {
        ConfigScreen.Key k = Keys.map(keyCode);
        if (k != ConfigScreen.Key.OTHER) { menu.keyPressed(k); return; }
        if (!GuiScreen.isCtrlKeyDown()) menu.charTyped(c);
    }

    @Override
    public boolean doesGuiPauseGame() { return false; }
}
