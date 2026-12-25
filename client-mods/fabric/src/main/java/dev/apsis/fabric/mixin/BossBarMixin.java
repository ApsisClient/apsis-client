//#file MC<12106
package dev.apsis.fabric.mixin;

import dev.apsis.core.Apsis;
import dev.apsis.fabric.FabricRender;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.BossHealthOverlay;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Boss Bar module: moves (or hides) vanilla's boss bars. */
@Mixin(BossHealthOverlay.class)
abstract class BossBarMixin {
    @Unique private final FabricRender apsis$render = new FabricRender();

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void apsis$start(GuiGraphics g, CallbackInfo ci) {
        Apsis a = Apsis.get();
        if (a == null || !a.bossBar.enabled) return;
        if (a.bossBar.hide.value) { ci.cancel(); return; }
        a.bossBar.begin(apsis$render.with(g), g.guiWidth() / 2 - 91, 3);
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void apsis$end(GuiGraphics g, CallbackInfo ci) {
        Apsis a = Apsis.get();
        if (a != null) a.bossBar.end(apsis$render.with(g));
    }
}
