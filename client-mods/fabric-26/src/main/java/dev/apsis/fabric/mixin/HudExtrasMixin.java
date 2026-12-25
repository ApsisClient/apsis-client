package dev.apsis.fabric.mixin;

import dev.apsis.fabric.ExtrasHooks;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.world.scores.Objective;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Scoreboard module: Apsis draws the sidebar in its HUD instead. */
@Mixin(Hud.class)
abstract class HudExtrasMixin {
    @Inject(method = "displayScoreboardSidebar", at = @At("HEAD"), cancellable = true)
    private void apsis$sidebar(GuiGraphicsExtractor g, Objective objective, CallbackInfo ci) {
        if (ExtrasHooks.customSidebar()) ci.cancel();
    }
}
