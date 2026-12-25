package dev.apsis.fabric.mixin;

import dev.apsis.core.Apsis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(LightmapRenderStateExtractor.class)
public abstract class LightTextureMixin {
    /** Fullbright: feed a boosted gamma to the lightmap without touching the saved option. */
    @Redirect(method = "extract", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/OptionInstance;get()Ljava/lang/Object;"))
    private Object apsis$gamma(OptionInstance<?> option) {
        Apsis a = Apsis.get();
        if (a != null && a.fullbright.enabled && option == Minecraft.getInstance().options.gamma()) return a.fullbright.brightness.value;
        return option.get();
    }
}
