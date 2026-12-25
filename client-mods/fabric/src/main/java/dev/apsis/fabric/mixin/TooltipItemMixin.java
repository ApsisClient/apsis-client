package dev.apsis.fabric.mixin;

import dev.apsis.fabric.ExtrasHooks;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

/** Tooltip Previews: shulker boxes and filled maps get a picture in their tooltip. */
@Mixin(ItemStack.class)
abstract class TooltipItemMixin {
    @Inject(method = "getTooltipImage", at = @At("RETURN"), cancellable = true)
    private void apsis$image(CallbackInfoReturnable<Optional<TooltipComponent>> cir) {
        Optional<TooltipComponent> out = ExtrasHooks.tooltipImage((ItemStack) (Object) this, cir.getReturnValue());
        if (out != cir.getReturnValue()) cir.setReturnValue(out);
    }
}
