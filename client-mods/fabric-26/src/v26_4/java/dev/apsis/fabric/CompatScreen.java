package dev.apsis.fabric;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** 26.4 screens read the mouse position from the graphics extractor. */
abstract class CompatScreen extends Screen {
    protected CompatScreen(Component title) { super(title); }
    protected abstract void draw(GuiGraphicsExtractor g, int mx, int my);

    @Override public void extractRenderState(GuiGraphicsExtractor g) { draw(g, g.mouseX(), g.mouseY()); }
    @Override public void extractBackground(GuiGraphicsExtractor g) { }
}
