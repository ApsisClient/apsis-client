package dev.apsis.fabric.mixin;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Self-test only: places the game's own cursor over a slot (the real mouse is not moved). */
@Mixin(MouseHandler.class)
public interface SelfTestMouseAccessor {
    @Accessor("xpos") void apsis$setX(double x);
    @Accessor("ypos") void apsis$setY(double y);
}
