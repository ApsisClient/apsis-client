package dev.apsis.fabric.mixin;

import dev.apsis.core.Apsis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    @Inject(method = "onButton", at = @At("HEAD"))
    private void apsis$click(long window, MouseButtonInfo info, int action, CallbackInfo ci) {
        Apsis a = Apsis.get();
        if (a != null && action == 1 && Minecraft.getInstance().gui.screen() == null) a.onClick(dev.apsis.fabric.Keys.button(info.button()));
    }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void apsis$scroll(long window, double h, double v, CallbackInfo ci) {
        Apsis a = Apsis.get();
        if (a != null && Minecraft.getInstance().gui.screen() == null && v != 0 && a.zoom.onScroll(v)) ci.cancel();
    }
}
