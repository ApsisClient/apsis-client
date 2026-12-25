package dev.apsis.fabric.mixin;

import dev.apsis.core.Apsis;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class EntityMixin {
    /** While freelooking, mouse movement turns the camera instead of the player. */
    @Inject(method = "turn", at = @At("HEAD"), cancellable = true)
    private void apsis$freelook(double dx, double dy, CallbackInfo ci) {
        Apsis a = Apsis.get();
        if (a == null || !a.freelook.active || (Object) this != Minecraft.getInstance().player) return;
        a.freelook.yaw += (float) dx * 0.15f;
        a.freelook.pitch = Math.max(-90f, Math.min(90f, a.freelook.pitch + (float) dy * 0.15f));
        ci.cancel();
    }
}
