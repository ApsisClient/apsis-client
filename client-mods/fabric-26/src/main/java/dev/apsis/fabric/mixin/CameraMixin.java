package dev.apsis.fabric.mixin;

import dev.apsis.core.Apsis;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Camera.class)
public abstract class CameraMixin {
    @Redirect(method = "alignWithEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewYRot(F)F"))
    private float apsis$yaw(Entity e, float partial) {
        Apsis a = Apsis.get();
        return a != null && a.freelook.active && e == Minecraft.getInstance().player ? a.freelook.yaw : e.getViewYRot(partial);
    }

    @Redirect(method = "alignWithEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewXRot(F)F"))
    private float apsis$pitch(Entity e, float partial) {
        Apsis a = Apsis.get();
        return a != null && a.freelook.active && e == Minecraft.getInstance().player ? a.freelook.pitch : e.getViewXRot(partial);
    }

    /** Zoom: scale the world FOV (the hand/HUD FOV is separate and stays put). */
    @Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
    private void apsis$zoom(float partial, CallbackInfoReturnable<Float> cir) {
        Apsis a = Apsis.get();
        if (a != null) cir.setReturnValue((float) a.zoom.fov(cir.getReturnValue()));
    }
}
