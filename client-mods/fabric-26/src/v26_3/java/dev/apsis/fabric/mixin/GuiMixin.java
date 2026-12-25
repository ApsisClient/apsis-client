package dev.apsis.fabric.mixin;

import dev.apsis.core.Apsis;
import dev.apsis.fabric.ApsisConfigScreen;
import dev.apsis.fabric.ApsisFabric;
import dev.apsis.fabric.FabricRender;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 26.x: the in-game HUD is {@link Hud} and draws through extractRenderState. */
@Mixin(Hud.class)
public abstract class GuiMixin {
    @Unique private final FabricRender apsis$render = new FabricRender();

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void apsis$hud(GuiGraphicsExtractor g, DeltaTracker delta, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        Apsis a = Apsis.get();
        if (a == null || mc.player == null || mc.gui.hud.isHidden() || mc.gui.screen() instanceof ApsisConfigScreen) return;
        a.renderHud(apsis$render.with(g), ApsisFabric.GAME);
    }

    @Inject(method = "extractCrosshair", at = @At("HEAD"), cancellable = true)
    private void apsis$crosshair(GuiGraphicsExtractor g, DeltaTracker delta, CallbackInfo ci) {
        Apsis a = Apsis.get();
        if (a == null || !a.crosshair.enabled) return;
        ci.cancel();
        Minecraft mc = Minecraft.getInstance();
        if (!mc.options.getCameraType().isFirstPerson() || mc.player == null || mc.player.isSpectator()) return;
        if (mc.getDebugOverlay().showDebugScreen()) return;
        a.crosshair.render(apsis$render.with(g));
    }

    @Inject(method = "extractEffects", at = @At("HEAD"), cancellable = true)
    private void apsis$effects(GuiGraphicsExtractor g, DeltaTracker delta, CallbackInfo ci) {
        Apsis a = Apsis.get();
        if (a != null && a.potions.enabled && a.potions.hideVanilla.value) ci.cancel();
    }

    /** Boss Bar module: moves (or hides) vanilla's boss bars. */
    @Inject(method = "extractBossOverlay", at = @At("HEAD"), cancellable = true)
    private void apsis$bossStart(GuiGraphicsExtractor g, DeltaTracker delta, CallbackInfo ci) {
        Apsis a = Apsis.get();
        if (a == null || !a.bossBar.enabled) return;
        if (a.bossBar.hide.value) { ci.cancel(); return; }
        a.bossBar.begin(apsis$render.with(g), g.guiWidth() / 2 - 91, 3);
    }

    @Inject(method = "extractBossOverlay", at = @At("TAIL"))
    private void apsis$bossEnd(GuiGraphicsExtractor g, DeltaTracker delta, CallbackInfo ci) {
        Apsis a = Apsis.get();
        if (a != null) a.bossBar.end(apsis$render.with(g));
    }
}
