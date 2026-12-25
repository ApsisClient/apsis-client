package dev.apsis.fabric.mixin;

import dev.apsis.core.Apsis;
import dev.apsis.fabric.ApsisConfigScreen;
import dev.apsis.fabric.ApsisFabric;
import dev.apsis.fabric.FabricRender;
//#if MC>=12100
import net.minecraft.client.DeltaTracker;
//#endif
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.world.scores.Objective;

@Mixin(Gui.class)
public abstract class GuiMixin {
    @Unique private final FabricRender apsis$render = new FabricRender();

    @Inject(method = "render", at = @At("TAIL"))
    //#if MC>=12100
    private void apsis$hud(GuiGraphics g, DeltaTracker delta, CallbackInfo ci) {
    //#else
    private void apsis$hud(GuiGraphics g, float delta, CallbackInfo ci) {
    //#endif
        Minecraft mc = Minecraft.getInstance();
        Apsis a = Apsis.get();
        if (a == null || mc.options.hideGui || mc.screen instanceof ApsisConfigScreen) return;
        a.renderHud(apsis$render.with(g), ApsisFabric.GAME);
    }

    @Inject(method = "renderCrosshair", at = @At("HEAD"), cancellable = true)
    //#if MC>=12100
    private void apsis$crosshair(GuiGraphics g, DeltaTracker delta, CallbackInfo ci) {
    //#elseif MC>=12005
    private void apsis$crosshair(GuiGraphics g, float delta, CallbackInfo ci) {
    //#else
    private void apsis$crosshair(GuiGraphics g, CallbackInfo ci) {
    //#endif
        Apsis a = Apsis.get();
        if (a == null || !a.crosshair.enabled) return;
        ci.cancel();
        Minecraft mc = Minecraft.getInstance();
        if (!mc.options.getCameraType().isFirstPerson() || mc.player == null || mc.player.isSpectator()) return;
        //#if MC>=12002
        if (mc.getDebugOverlay().showDebugScreen()) return;
        //#else
        if (mc.options.renderDebug) return;
        //#endif
        a.crosshair.render(apsis$render.with(g));
    }

    @Inject(method = "renderEffects", at = @At("HEAD"), cancellable = true)
    //#if MC>=12100
    private void apsis$effects(GuiGraphics g, DeltaTracker delta, CallbackInfo ci) {
    //#elseif MC>=12005
    private void apsis$effects(GuiGraphics g, float delta, CallbackInfo ci) {
    //#else
    private void apsis$effects(GuiGraphics g, CallbackInfo ci) {
    //#endif
        Apsis a = Apsis.get();
        if (a != null && a.potions.enabled && a.potions.hideVanilla.value) ci.cancel();
    }

    /** Scoreboard module: Apsis draws the sidebar in its HUD instead. */
    @Inject(method = "displayScoreboardSidebar", at = @At("HEAD"), cancellable = true)
    private void apsis$sidebar(GuiGraphics g, Objective objective, CallbackInfo ci) {
        if (dev.apsis.fabric.ExtrasHooks.customSidebar()) ci.cancel();
    }

    //#if MC>=12106
    /** Boss Bar module: moves (or hides) vanilla's boss bars. */
    @Inject(method = "renderBossOverlay", at = @At("HEAD"), cancellable = true)
    private void apsis$bossStart(GuiGraphics g, DeltaTracker delta, CallbackInfo ci) {
        Apsis a = Apsis.get();
        if (a == null || !a.bossBar.enabled) return;
        if (a.bossBar.hide.value) { ci.cancel(); return; }
        a.bossBar.begin(apsis$render.with(g), g.guiWidth() / 2 - 91, 3);
    }

    @Inject(method = "renderBossOverlay", at = @At("TAIL"))
    private void apsis$bossEnd(GuiGraphics g, DeltaTracker delta, CallbackInfo ci) {
        Apsis a = Apsis.get();
        if (a != null) a.bossBar.end(apsis$render.with(g));
    }
    //#endif
}
