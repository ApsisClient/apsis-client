package dev.apsis.fabric.mixin;

import dev.apsis.core.Ui;
import dev.apsis.fabric.FabricRender;
import dev.apsis.fabric.Hooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Apsis backgrounds for vanilla and mod screens: the Apsis art replaces the panorama, a dark
 * gradient replaces the dirt/menu texture, and the (costly) background blur is skipped.
 */
@Mixin(Screen.class)
abstract class StyleScreenMixin {
    @Shadow public int width;
    @Shadow public int height;

    @Inject(method = "extractPanorama", at = @At("HEAD"), cancellable = true)
    private void apsis$panorama(GuiGraphicsExtractor g, float delta, CallbackInfo ci) {
        if (!Hooks.restyle()) return;
        Hooks.STYLE.with(g).image("background", 0, 0, width, height);
        ci.cancel();
    }

    @Inject(method = "extractBlurredBackground", at = @At("HEAD"), cancellable = true)
    private void apsis$blur(GuiGraphicsExtractor g, CallbackInfo ci) {
        if (Hooks.restyle()) ci.cancel();
    }

    @Inject(method = "extractMenuBackground(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIII)V", at = @At("HEAD"), cancellable = true)
    private void apsis$menuBackground(GuiGraphicsExtractor g, int x, int y, int w, int h, CallbackInfo ci) {
        if (!Hooks.restyle()) return;
        boolean inWorld = Minecraft.getInstance().level != null;
        FabricRender r = Hooks.STYLE.with(g);
        r.gradient(x, y, x + w, y + h, inWorld ? 0xA0060810 : 0x88000000, inWorld ? 0xD0060810 : 0xD8000000);
        ci.cancel();
    }
}
