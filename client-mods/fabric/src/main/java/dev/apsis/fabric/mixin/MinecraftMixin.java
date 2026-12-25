package dev.apsis.fabric.mixin;

import dev.apsis.core.Apsis;
import dev.apsis.fabric.ApsisFabric;
import dev.apsis.fabric.ApsisTitleScreen;
import dev.apsis.fabric.Hooks;
import net.minecraft.client.Minecraft;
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
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    @Inject(method = "tick", at = @At("HEAD"))
    private void apsis$tick(CallbackInfo ci) {
        Hooks.clientTick((Minecraft) (Object) this);
    }

    /** False for the "game paused, no menu" screen (F3+Esc). */
    private static boolean apsis$full(PauseScreen screen) {
        //#if MC>=12002
        return screen.showsPauseMenu();
        //#else
        return ((PauseScreenAccessor) screen).apsis$showsMenu();
        //#endif
    }

    //#if MC<12102
    /** Unfocused FPS Limiter. */
    @Inject(method = "getFramerateLimit", at = @At("RETURN"), cancellable = true)
    private void apsis$cap(org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Integer> cir) {
        int v = Hooks.frameLimit(cir.getReturnValue());
        if (v != cir.getReturnValue()) cir.setReturnValue(v);
    }
    //#endif

    /** Swap the vanilla title screen for the Apsis menu (unless "Classic menu" was chosen). */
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
        if (screen instanceof PauseScreen && apsis$full((PauseScreen) screen) && a.menus.pause()) return new ApsisMenuScreen(new PauseMenu());
        if (screen instanceof JoinMultiplayerScreen && a.menus.servers()) return new ApsisMenuScreen(new ServerMenu());
        if (screen instanceof SelectWorldScreen && a.menus.worlds()) return new ApsisMenuScreen(new WorldMenu());
        return screen;
    }
}
