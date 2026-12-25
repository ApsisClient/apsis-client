package dev.apsis.fabric.mixin;

import dev.apsis.core.Apsis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
//#if MC>=12109
import net.minecraft.client.input.MouseButtonInfo;
//#endif
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    //#if MC>=12109
    @Inject(method = "onButton", at = @At("HEAD"))
    private void apsis$click(long window, MouseButtonInfo info, int action, CallbackInfo ci) {
        Apsis a = Apsis.get();
        if (a != null && action == 1 && Minecraft.getInstance().screen == null) a.onClick(info.button());
    }
    //#else
    @Inject(method = "onPress", at = @At("HEAD"))
    private void apsis$click(long window, int button, int action, int mods, CallbackInfo ci) {
        Apsis a = Apsis.get();
        if (a != null && action == 1 && Minecraft.getInstance().screen == null) a.onClick(button);
    }
    //#endif

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void apsis$scroll(long window, double h, double v, CallbackInfo ci) {
        Apsis a = Apsis.get();
        if (a != null && Minecraft.getInstance().screen == null && v != 0 && a.zoom.onScroll(v)) ci.cancel();
    }
}
