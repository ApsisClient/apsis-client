package dev.apsis.fabric.mixin;

import dev.apsis.fabric.ExtrasHooks;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Block Outline: Apsis draws its own outline, so vanilla's is skipped. */
@Mixin(LevelRenderer.class)
abstract class BlockOutlineMixin {
    //#if MC>=12102
    @Inject(method = "renderBlockOutline", at = @At("HEAD"), cancellable = true)
    //#else
    @Inject(method = "renderHitOutline", at = @At("HEAD"), cancellable = true)
    //#endif
    private void apsis$outline(CallbackInfo ci) {
        if (ExtrasHooks.customOutline()) ci.cancel();
    }
}
