package dev.apsis.fabric.mixin;

import dev.apsis.fabric.Hooks;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Low Fire: the burning overlay sits lower and is see-through. */
@Mixin(ScreenEffectRenderer.class)
abstract class LowFireMixin {
    @ModifyConstant(method = "renderFire", constant = @Constant(floatValue = -0.3f))
    private static float apsis$lower(float y) { return y - Hooks.fireOffset(); }

    @ModifyConstant(method = "renderFire", constant = @Constant(floatValue = 0.9f))
    private static float apsis$alpha(float alpha) { return Hooks.fireAlpha(alpha); }
}
