package dev.apsis.fabric.mixin;

import dev.apsis.core.Apsis;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    //#if MC>=12102
    private void apsis$zoom(Camera camera, float partial, boolean useFovSetting, CallbackInfoReturnable<Float> cir) {
        Apsis a = Apsis.get();
        if (a != null && useFovSetting) cir.setReturnValue((float) a.zoom.fov(cir.getReturnValue()));
    }
    //#else
    private void apsis$zoom(Camera camera, float partial, boolean useFovSetting, CallbackInfoReturnable<Double> cir) {
        Apsis a = Apsis.get();
        if (a != null && useFovSetting) cir.setReturnValue(a.zoom.fov(cir.getReturnValue()));
    }
    //#endif
}
