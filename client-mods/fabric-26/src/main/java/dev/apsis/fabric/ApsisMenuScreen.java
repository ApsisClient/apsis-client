package dev.apsis.fabric;

import dev.apsis.core.Menu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Hosts an Apsis {@link Menu} (pause, servers, worlds). */
public final class ApsisMenuScreen extends CompatScreen {
    private final Menu menu;
    private final FabricRender render = new FabricRender();

    public ApsisMenuScreen(Menu menu) {
        super(Component.literal("Apsis Client"));
        this.menu = menu;
    }

    public Menu menu() { return menu; }

    @Override
    protected void draw(GuiGraphicsExtractor g, int mx, int my) {
        TextInputSync.begin();
        menu.render(render.with(g), ApsisFabric.GAME, mx, my);
        TextInputSync.end(this);
        if (menu.closeRequested()) back();
    }

    private void back() {
        if (minecraft.gui.screen() != this) return;
        ApsisFabric.GAME.back(menu);
    }

    @Override public boolean isPauseScreen() { return menu.pausesGame(); }
    @Override public boolean shouldCloseOnEsc() { return false; }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        boolean r = menu.mouseClicked((int) e.x(), (int) e.y(), Keys.button(e.button()));
        if (menu.closeRequested()) back();
        return r || super.mouseClicked(e, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double h, double v) {
        menu.mouseScrolled(v);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        boolean r = menu.keyPressed(Keys.map(e));
        if (menu.closeRequested()) back();
        return r || super.keyPressed(e);
    }

    @Override
    public boolean charTyped(CharacterEvent e) {
        boolean handled = false;
        for (char c : Character.toChars(e.codepoint())) handled |= menu.charTyped(c);
        return handled || super.charTyped(e);
    }

    @Override
    public void removed() {
        TextInputSync.off(this);
        super.removed();
    }
}
