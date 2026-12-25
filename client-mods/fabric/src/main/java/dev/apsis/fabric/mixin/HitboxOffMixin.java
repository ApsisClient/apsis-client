//#file MC<12111
package dev.apsis.fabric.mixin;

import dev.apsis.fabric.HitboxHooks;
//#if MC>=12109
import net.minecraft.client.renderer.feature.HitboxFeatureRenderer;
//#else
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
//#endif
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While the Hitboxes module is on, F3+B's white boxes would double up with ours: skip them. */
//#if MC>=12109
@Mixin(HitboxFeatureRenderer.class)
//#else
@Mixin(EntityRenderDispatcher.class)
//#endif
abstract class HitboxOffMixin {
    //#if MC>=12109
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void apsis$hideVanilla(CallbackInfo ci) {
    //#elseif MC>=12105
    @Inject(method = "renderHitboxes", at = @At("HEAD"), cancellable = true)
    private void apsis$hideVanilla(CallbackInfo ci) {
    //#else
    @Inject(method = "renderHitbox", at = @At("HEAD"), cancellable = true)
    private static void apsis$hideVanilla(CallbackInfo ci) {
    //#endif
        if (HitboxHooks.active()) ci.cancel();
    }
}
