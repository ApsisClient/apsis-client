package dev.apsis.fabric.mixin;

import dev.apsis.core.Ui;
import dev.apsis.fabric.FabricRender;
import dev.apsis.fabric.Hooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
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

    //#if MC>=12005
    @Inject(method = "renderPanorama", at = @At("HEAD"), cancellable = true)
    private void apsis$panorama(GuiGraphics g, float delta, CallbackInfo ci) {
        if (!Hooks.restyle()) return;
        Hooks.STYLE.with(g).image("background", 0, 0, width, height);
        ci.cancel();
    }

    @Inject(method = "renderBlurredBackground", at = @At("HEAD"), cancellable = true)
    private void apsis$blur(CallbackInfo ci) {
        if (Hooks.restyle()) ci.cancel();
    }

    @Inject(method = "renderMenuBackground(Lnet/minecraft/client/gui/GuiGraphics;IIII)V", at = @At("HEAD"), cancellable = true)
    private void apsis$menuBackground(GuiGraphics g, int x, int y, int w, int h, CallbackInfo ci) {
        if (!Hooks.restyle()) return;
        boolean inWorld = Minecraft.getInstance().level != null;
        FabricRender r = Hooks.STYLE.with(g);
        r.gradient(x, y, x + w, y + h, inWorld ? 0xA0060810 : 0x88000000, inWorld ? 0xD0060810 : 0xD8000000);
        ci.cancel();
    }
    //#else
    @Inject(method = "renderDirtBackground", at = @At("HEAD"), cancellable = true)
    private void apsis$dirt(GuiGraphics g, CallbackInfo ci) {
        if (!Hooks.restyle()) return;
        FabricRender r = Hooks.STYLE.with(g);
        r.image("background", 0, 0, width, height);
        r.gradient(0, 0, width, height, 0x88000000, 0xD8000000);
        ci.cancel();
    }
    //#endif
}
