package dev.apsis.fabric.mixin;

import dev.apsis.core.Ui;
import dev.apsis.fabric.FabricRender;
import dev.apsis.fabric.Hooks;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.components.AbstractWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lists (resource packs, controls, mod lists): dark glass instead of the menu texture. */
@Mixin(AbstractSelectionList.class)
abstract class StyleListMixin {
    @Inject(method = "extractListBackground", at = @At("HEAD"), cancellable = true)
    private void apsis$background(GuiGraphicsExtractor g, CallbackInfo ci) {
        if (!Hooks.restyle()) return;
        AbstractWidget w = (AbstractWidget) (Object) this;
        Ui.listBackground(Hooks.STYLE.with(g), w.getX(), w.getY(), w.getRight(), w.getBottom());
        ci.cancel();
    }

    @Inject(method = "extractListSeparators", at = @At("HEAD"), cancellable = true)
    private void apsis$separators(GuiGraphicsExtractor g, CallbackInfo ci) {
        if (!Hooks.restyle()) return;
        AbstractWidget w = (AbstractWidget) (Object) this;
        FabricRender r = Hooks.STYLE.with(g);
        Ui.accentBar(r, w.getX(), w.getY() - 1, w.getRight(), w.getY(), 110);
        Ui.accentBar(r, w.getX(), w.getBottom(), w.getRight(), w.getBottom() + 1, 110);
        ci.cancel();
    }
}
