package dev.apsis.fabric.mixin;

import dev.apsis.core.Apsis;
import dev.apsis.fabric.ApsisFabric;
import dev.apsis.fabric.ApsisTitleScreen;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import dev.apsis.core.PauseMenu;
import dev.apsis.core.ServerMenu;
import dev.apsis.core.WorldMenu;
import dev.apsis.fabric.ApsisMenuScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** 26.x: screens are owned by {@link Gui}. Swap the vanilla title screen for the Apsis menu. */
//#if MC>=260200
@Mixin(Gui.class)
//#else
@Mixin(net.minecraft.client.Minecraft.class)
//#endif
public abstract class GuiScreenMixin {
    @ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
    private Screen apsis$replaceTitle(Screen screen) {
        Apsis a = Apsis.get();
        if (a == null) return screen;
        if (screen instanceof TitleScreen && a.mainMenu.enabled && !ApsisFabric.classicMenu) return new ApsisTitleScreen();
        if (ApsisFabric.classicOnce) {
            // "Classic" links open the vanilla screen once.
            if (screen instanceof PauseScreen || screen instanceof JoinMultiplayerScreen || screen instanceof SelectWorldScreen) ApsisFabric.classicOnce = false;
            return screen;
        }
        if (screen instanceof PauseScreen && ((PauseScreen) screen).showsPauseMenu() && a.menus.pause()) return new ApsisMenuScreen(new PauseMenu());
        if (screen instanceof JoinMultiplayerScreen && a.menus.servers()) return new ApsisMenuScreen(new ServerMenu());
        if (screen instanceof SelectWorldScreen && a.menus.worlds()) return new ApsisMenuScreen(new WorldMenu());
        return screen;
    }
}
