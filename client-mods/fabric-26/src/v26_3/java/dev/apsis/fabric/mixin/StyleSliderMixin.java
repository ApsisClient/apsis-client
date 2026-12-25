package dev.apsis.fabric.mixin;

import dev.apsis.core.Ui;
import dev.apsis.fabric.FabricRender;
import dev.apsis.fabric.Hooks;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Apsis-styled sliders (FOV, render distance, volume...). */
@Mixin(AbstractSliderButton.class)
abstract class StyleSliderMixin {
    @Shadow protected double value;

    @Inject(method = "extractWidgetRenderState", at = @At("HEAD"), cancellable = true)
    private void apsis$slider(GuiGraphicsExtractor g, int mx, int my, float delta, CallbackInfo ci) {
        if (!Hooks.restyle()) return;
        AbstractWidget w = (AbstractWidget) (Object) this;
        FabricRender r = Hooks.STYLE.with(g);
        boolean hov = w.isHovered() || w.isFocused();
        Ui.slider(r, w.getX(), w.getY(), w.getWidth(), w.getHeight(), hov, w.isActive(), value);
        String label = Ui.trim(r, w.getMessage().getString(), w.getWidth() - 8);
        r.text(label, w.getX() + (w.getWidth() - r.textWidth(label)) / 2, w.getY() + (w.getHeight() - 8) / 2, w.isActive() ? 0xFFFFFFFF : 0xFF8A8F9E, true);
        ci.cancel();
    }
}
