package dev.apsis.fabric;

import dev.apsis.core.TitleMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Replaces the vanilla title screen (see MinecraftMixin). */
public final class ApsisTitleScreen extends CompatScreen {
    private final TitleMenu menu = new TitleMenu();
    private final FabricRender render = new FabricRender();

    public ApsisTitleScreen() { super(Component.literal("Apsis Client")); }

    @Override
    protected void draw(GuiGraphicsExtractor g, int mx, int my) {
        TextInputSync.begin();
        menu.render(render.with(g), ApsisFabric.GAME, mx, my);
        TextInputSync.end(this);
    }

    @Override public boolean shouldCloseOnEsc() { return false; }
    @Override public boolean isPauseScreen() { return false; }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        return menu.mouseClicked((int) e.x(), (int) e.y(), Keys.button(e.button())) || super.mouseClicked(e, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        return menu.keyPressed(Keys.map(e)) || super.keyPressed(e);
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
