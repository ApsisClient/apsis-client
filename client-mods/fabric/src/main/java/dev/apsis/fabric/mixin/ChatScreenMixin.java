package dev.apsis.fabric.mixin;

import dev.apsis.fabric.ExtrasHooks;
import net.minecraft.client.gui.screens.ChatScreen;
//#if MC>=12109
import net.minecraft.client.input.MouseButtonEvent;
//#endif
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Chat Tweaks: right-click a chat line to copy it. */
@Mixin(ChatScreen.class)
abstract class ChatScreenMixin {
    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    //#if MC>=12109
    private void apsis$copy(MouseButtonEvent e, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
        if (e.button() == 1 && ExtrasHooks.copyAt(e.x(), e.y())) cir.setReturnValue(true);
    }
    //#else
    private void apsis$copy(double x, double y, int button, CallbackInfoReturnable<Boolean> cir) {
        if (button == 1 && ExtrasHooks.copyAt(x, y)) cir.setReturnValue(true);
    }
    //#endif
}
