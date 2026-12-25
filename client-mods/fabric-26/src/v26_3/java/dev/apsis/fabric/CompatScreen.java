package dev.apsis.fabric;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** 26.3 screens get the mouse position as arguments. */
abstract class CompatScreen extends Screen {
    protected CompatScreen(Component title) { super(title); }
    protected abstract void draw(GuiGraphicsExtractor g, int mx, int my);

    @Override public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) { draw(g, mx, my); }
    @Override public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) { }
}
