package dev.apsis.fabric.mixin;

import dev.apsis.core.Apsis;
import net.minecraft.client.ClientClockManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Time Changer for 26.x, where the sun follows world clocks. Only the client's copy of the
 * clock is changed (the day count is kept); the server never sees it.
 */
//#if MC>=260300
@Mixin(ClientClockManager.ClientClockInstance.class)
//#else
@Mixin(ClientClockManager.class)
//#endif
public abstract class ClockInstanceMixin {
    //#if MC>=260300
    @Inject(method = "totalTicks", at = @At("RETURN"), cancellable = true)
    private void apsis$time(CallbackInfoReturnable<Long> cir) {
        Apsis a = Apsis.get();
        if (a != null && a.timeChanger.enabled) cir.setReturnValue(Math.floorDiv(cir.getReturnValue(), 24000L) * 24000L + a.timeChanger.time());
    }
    //#else
    @Inject(method = "getTotalTicks", at = @At("RETURN"), cancellable = true)
    private void apsis$time(CallbackInfoReturnable<Long> cir) {
        Apsis a = Apsis.get();
        if (a != null && a.timeChanger.enabled) cir.setReturnValue(Math.floorDiv(cir.getReturnValue(), 24000L) * 24000L + a.timeChanger.time());
    }
    //#endif

    //#if MC>=260300
    @Inject(method = "partialTick", at = @At("RETURN"), cancellable = true)
    private void apsis$still(CallbackInfoReturnable<Float> cir) {
        Apsis a = Apsis.get();
        if (a != null && a.timeChanger.enabled) cir.setReturnValue(0f);
    }
    //#endif
}
