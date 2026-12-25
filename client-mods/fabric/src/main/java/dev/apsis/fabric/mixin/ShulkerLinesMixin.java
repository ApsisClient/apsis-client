//#file MC>=12105
package dev.apsis.fabric.mixin;

import dev.apsis.fabric.ExtrasHooks;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemContainerContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Consumer;

/** The shulker preview replaces vanilla's list of the first few items. */
@Mixin(ItemContainerContents.class)
abstract class ShulkerLinesMixin {
    @Inject(method = "addToTooltip", at = @At("HEAD"), cancellable = true)
    private void apsis$lines(Item.TooltipContext ctx, Consumer<Component> out, TooltipFlag flag, DataComponentGetter getter, CallbackInfo ci) {
        if (ExtrasHooks.hideShulkerLines()) ci.cancel();
    }

    @Inject(method = "addToTooltip", at = @At("TAIL"))
    private void apsis$hint(Item.TooltipContext ctx, Consumer<Component> out, TooltipFlag flag, DataComponentGetter getter, CallbackInfo ci) {
        Component hint = ExtrasHooks.shulkerHint();
        if (hint != null) out.accept(hint);
    }
}
