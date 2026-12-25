package dev.apsis.fabric.mixin;

import dev.apsis.fabric.ExtrasHooks;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Turns the Apsis tooltip data into something that draws. */
@Mixin(ClientTooltipComponent.class)
interface TooltipClientMixin {
    @Inject(method = "create(Lnet/minecraft/world/inventory/tooltip/TooltipComponent;)Lnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipComponent;",
        at = @At("HEAD"), cancellable = true)
    private static void apsis$create(TooltipComponent c, CallbackInfoReturnable<ClientTooltipComponent> cir) {
        ClientTooltipComponent out = ExtrasHooks.clientTooltip(c);
        if (out != null) cir.setReturnValue(out);
    }
}
