//#file MC<12105
package dev.apsis.fabric.mixin;

import dev.apsis.fabric.ExtrasHooks;
import java.util.List;
import net.minecraft.network.chat.Component;
//#if MC>=12005
import net.minecraft.world.item.Item;
//#endif
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The shulker preview replaces vanilla's list of the first few items. */
@Mixin(ShulkerBoxBlock.class)
abstract class ShulkerLinesOldMixin {
    @Inject(method = "appendHoverText", at = @At("HEAD"), cancellable = true)
    //#if MC>=12005
    private void apsis$lines(ItemStack stack, Item.TooltipContext ctx, List<Component> out, TooltipFlag flag, CallbackInfo ci) {
    //#else
    private void apsis$lines(ItemStack stack, net.minecraft.world.level.BlockGetter level, List<Component> out, TooltipFlag flag, CallbackInfo ci) {
    //#endif
        if (ExtrasHooks.hideShulkerLines()) ci.cancel();
    }

    @Inject(method = "appendHoverText", at = @At("TAIL"))
    //#if MC>=12005
    private void apsis$hint(ItemStack stack, Item.TooltipContext ctx, List<Component> out, TooltipFlag flag, CallbackInfo ci) {
    //#else
    private void apsis$hint(ItemStack stack, net.minecraft.world.level.BlockGetter level, List<Component> out, TooltipFlag flag, CallbackInfo ci) {
    //#endif
        Component hint = ExtrasHooks.shulkerHint(stack);
        if (hint != null) out.add(hint);
    }
}
