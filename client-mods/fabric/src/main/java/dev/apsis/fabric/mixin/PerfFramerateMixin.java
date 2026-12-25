//#file MC>=12102
package dev.apsis.fabric.mixin;

import com.mojang.blaze3d.platform.FramerateLimitTracker;
import dev.apsis.fabric.Hooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Unfocused FPS Limiter. */
@Mixin(FramerateLimitTracker.class)
abstract class PerfFramerateMixin {
    @Inject(method = "getFramerateLimit", at = @At("RETURN"), cancellable = true)
    private void apsis$cap(CallbackInfoReturnable<Integer> cir) {
        int v = Hooks.frameLimit(cir.getReturnValue());
        if (v != cir.getReturnValue()) cir.setReturnValue(v);
    }
}
