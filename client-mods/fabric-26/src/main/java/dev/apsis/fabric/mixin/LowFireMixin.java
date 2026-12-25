package dev.apsis.fabric.mixin;

import dev.apsis.fabric.Hooks;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Low Fire: the burning overlay sits lower and is see-through. */
@Mixin(ScreenEffectRenderer.class)
abstract class LowFireMixin {
    //#if MC>=260200
    /** The flames' vertical offset, inside the deferred fire geometry. */
    @ModifyConstant(method = "lambda$submitFire$0", constant = @Constant(floatValue = -0.3f))
    private static float apsis$lower(float y) { return y - Hooks.fireOffset(); }

    /** Vanilla draws the flames at 90% white (0xE5FFFFFF). */
    @ModifyConstant(method = "buildFireQuad", constant = @Constant(intValue = 0xE5FFFFFF))
    private static int apsis$color(int color) { return Hooks.fireColor(color); }
    //#else
    @ModifyConstant(method = "renderFire", constant = @Constant(floatValue = -0.3f))
    private static float apsis$lower(float y) { return y - Hooks.fireOffset(); }

    @ModifyConstant(method = "renderFire", constant = @Constant(floatValue = 0.9f))
    private static float apsis$alpha(float alpha) { return Hooks.fireAlpha(alpha); }
    //#endif
}
