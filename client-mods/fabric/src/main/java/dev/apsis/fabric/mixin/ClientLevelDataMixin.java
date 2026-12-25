package dev.apsis.fabric.mixin;

import dev.apsis.core.Apsis;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientLevel.ClientLevelData.class)
public abstract class ClientLevelDataMixin {
    /** Time Changer: the client's own copy of the day time; the server never sees this. */
    @Inject(method = "getDayTime", at = @At("HEAD"), cancellable = true)
    private void apsis$time(CallbackInfoReturnable<Long> cir) {
        Apsis a = Apsis.get();
        if (a != null && a.timeChanger.enabled) cir.setReturnValue(a.timeChanger.time());
    }
}
