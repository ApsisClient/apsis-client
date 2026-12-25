//#file MC>=12111
package dev.apsis.fabric.mixin;

import dev.apsis.fabric.HitboxHooks;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.debug.DebugRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hitboxes module: adds Apsis hitboxes to the debug gizmos emitted every frame. */
@Mixin(DebugRenderer.class)
abstract class HitboxMixin {
    @Inject(method = "emitGizmos", at = @At("TAIL"))
    private void apsis$hitboxes(Frustum frustum, double x, double y, double z, float partial, CallbackInfo ci) {
        HitboxHooks.emit(frustum, partial);
        dev.apsis.fabric.ExtrasHooks.emit(partial);
    }
}
