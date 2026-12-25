package dev.apsis.fabric.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Self-test only: where the inventory is drawn. */
@Mixin(AbstractContainerScreen.class)
public interface SelfTestContainerAccessor {
    @Accessor("leftPos") int apsis$left();
    @Accessor("topPos") int apsis$top();
}
