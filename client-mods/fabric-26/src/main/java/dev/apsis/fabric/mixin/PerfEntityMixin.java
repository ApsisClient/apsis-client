package dev.apsis.fabric.mixin;

import dev.apsis.fabric.Hooks;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Entity Distance Culling. */
@Mixin(EntityRenderer.class)
abstract class PerfEntityMixin {
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    //#if MC>=260300
    private void apsis$cull(Entity e, Frustum frustum, double x, double y, double z, float delta, CallbackInfoReturnable<Boolean> cir) {
    //#else
    private void apsis$cull(Entity e, Frustum frustum, double x, double y, double z, CallbackInfoReturnable<Boolean> cir) {
    //#endif
        if (Hooks.cullEntity(e, x, y, z)) cir.setReturnValue(false);
    }
}
