package dev.apsis.fabric;

import dev.apsis.core.ConfigScreen;
import dev.apsis.core.Menu;

/** Hosts an Apsis {@link Menu} (pause, servers, worlds). */
public final class ApsisMenuScreen extends ApsisScreen {
    private final Menu menu;

    public ApsisMenuScreen(Menu menu) { this.menu = menu; }

    public Menu menu() { return menu; }

    @Override
    protected void draw(int mx, int my) {
        menu.render(render, ApsisFabric.GAME, mx, my);
        back();
    }

    /** Leaves the menu when it asked to. */
    private void back() {
        if (menu.closeRequested() && minecraft.screen == this) ApsisFabric.GAME.back(menu);
    }

    @Override public boolean isPauseScreen() { return menu.pausesGame(); }
    @Override public boolean shouldCloseOnEsc() { return false; }

    @Override
    protected boolean click(int x, int y, int button) {
        boolean r = menu.mouseClicked(x, y, button);
        back();
        return r;
    }

    @Override protected void scroll(int x, int y, double v) { menu.mouseScrolled(v); }

    @Override
    protected boolean key(ConfigScreen.Key k, String code, int raw) {
        boolean r = menu.keyPressed(k);
        back();
        return r;
    }

    @Override protected boolean typed(char c) { return menu.charTyped(c); }
}
