//#file MC>=12111
package dev.apsis.fabric.mixin;

import dev.apsis.fabric.HitboxHooks;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.debug.EntityHitboxDebugRenderer;
import net.minecraft.util.debug.DebugValueAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While the Hitboxes module is on, F3+B's white boxes would double up with ours: skip them. */
@Mixin(EntityHitboxDebugRenderer.class)
abstract class HitboxVanillaMixin {
    @Inject(method = "emitGizmos", at = @At("HEAD"), cancellable = true)
    private void apsis$hideVanilla(double x, double y, double z, DebugValueAccess access, Frustum frustum, float partial, CallbackInfo ci) {
        if (HitboxHooks.active()) ci.cancel();
    }
}
