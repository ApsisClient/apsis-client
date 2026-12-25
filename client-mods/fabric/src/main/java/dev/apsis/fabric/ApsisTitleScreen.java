package dev.apsis.fabric;

import dev.apsis.core.ConfigScreen;
import dev.apsis.core.TitleMenu;

/** Replaces the vanilla title screen (see MinecraftMixin). */
public final class ApsisTitleScreen extends ApsisScreen {
    private final TitleMenu menu = new TitleMenu();

    @Override protected void draw(int mx, int my) { menu.render(render, ApsisFabric.GAME, mx, my); }
    @Override public boolean shouldCloseOnEsc() { return false; }
    @Override public boolean isPauseScreen() { return false; }
    @Override protected boolean click(int x, int y, int button) { return menu.mouseClicked(x, y, button); }
    @Override protected boolean key(ConfigScreen.Key k, String code, int raw) { return menu.keyPressed(k); }
    @Override protected boolean typed(char c) { return menu.charTyped(c); }
}
