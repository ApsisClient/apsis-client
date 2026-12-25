package dev.apsis.fabric.mixin;

import dev.apsis.fabric.Hooks;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * "Hide rain and snow" and the Weather Changer: the client world reports the weather you picked
 * (the server and other players are unaffected).
 */
@Mixin(Level.class)
abstract class PerfWeatherMixin {
    @Inject(method = "getRainLevel", at = @At("HEAD"), cancellable = true)
    private void apsis$rain(float delta, CallbackInfoReturnable<Float> cir) {
        if (!((Level) (Object) this).isClientSide()) return;
        float v = Hooks.weather(false);
        if (v >= 0) cir.setReturnValue(v);
    }

    @Inject(method = "getThunderLevel", at = @At("HEAD"), cancellable = true)
    private void apsis$thunder(float delta, CallbackInfoReturnable<Float> cir) {
        if (!((Level) (Object) this).isClientSide()) return;
        float v = Hooks.weather(true);
        if (v >= 0) cir.setReturnValue(v);
    }
}
