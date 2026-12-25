package dev.apsis.fabric.mixin;

import dev.apsis.core.Ui;
import dev.apsis.fabric.Hooks;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Apsis-styled buttons everywhere (the label is still drawn by the button itself). */
@Mixin(AbstractButton.class)
abstract class StyleButtonMixin {
    @Inject(method = "extractDefaultSprite", at = @At("HEAD"), cancellable = true)
    private void apsis$sprite(GuiGraphicsExtractor g, CallbackInfo ci) {
        if (!Hooks.restyle()) return;
        AbstractWidget w = (AbstractWidget) (Object) this;
        Ui.widget(Hooks.STYLE.with(g), w.getX(), w.getY(), w.getWidth(), w.getHeight(), w.isHovered() || w.isFocused(), w.isActive());
        ci.cancel();
    }
}
