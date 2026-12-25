package dev.apsis.forge;

import dev.apsis.core.ConfigScreen;
import dev.apsis.core.Menu;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.io.IOException;

/** Hosts an Apsis {@link Menu} (pause, servers, worlds) on 1.8.9. */
public final class ApsisMenuGui extends GuiScreen {
    private final Menu menu;
    private final ForgeRender render = new ForgeRender();

    public ApsisMenuGui(Menu menu) { this.menu = menu; }

    public Menu menu() { return menu; }

    @Override public void initGui() { Keyboard.enableRepeatEvents(true); }
    @Override public void onGuiClosed() { Keyboard.enableRepeatEvents(false); }
    @Override public boolean doesGuiPauseGame() { return menu.pausesGame(); }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        menu.render(render.frame(), ApsisForge.GAME, mx, my);
        back();
    }

    private void back() {
        if (menu.closeRequested() && mc.currentScreen == this) ApsisForge.GAME.back(menu);
    }

    @Override
    protected void mouseClicked(int mx, int my, int button) throws IOException {
        menu.mouseClicked(mx, my, button);
        back();
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int d = Mouse.getEventDWheel();
        if (d != 0) menu.mouseScrolled(d);
    }

    @Override
    protected void keyTyped(char c, int keyCode) {
        ConfigScreen.Key k = Keys.map(keyCode);
        if (k != ConfigScreen.Key.OTHER) menu.keyPressed(k);
        else if (!GuiScreen.isCtrlKeyDown()) menu.charTyped(c);
        back();
    }
}
