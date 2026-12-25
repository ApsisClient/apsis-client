//#file MC<12111
package dev.apsis.fabric.mixin;

import dev.apsis.core.Ui;
import dev.apsis.fabric.Hooks;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Apsis-styled buttons everywhere (the label is still drawn by the button itself). */
@Mixin(AbstractButton.class)
abstract class StyleButtonOldMixin {
    @Unique
    private boolean apsis$draw(GuiGraphics g) {
        if (!Hooks.restyle()) return false;
        AbstractWidget w = (AbstractWidget) (Object) this;
        Ui.widget(Hooks.STYLE.with(g), w.getX(), w.getY(), w.getWidth(), w.getHeight(), w.isHovered() || w.isFocused(), w.isActive());
        return true;
    }

    //#if MC>=12106
    @Redirect(method = "renderWidget", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;blitSprite(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIIII)V"))
    private void apsis$sprite(GuiGraphics g, com.mojang.blaze3d.pipeline.RenderPipeline p, Identifier tex, int x, int y, int w, int h, int color) {
        if (!apsis$draw(g)) g.blitSprite(p, tex, x, y, w, h, color);
    }
    //#elseif MC>=12102
    @Redirect(method = "renderWidget", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;blitSprite(Ljava/util/function/Function;Lnet/minecraft/resources/Identifier;IIIII)V"))
    private void apsis$sprite(GuiGraphics g, java.util.function.Function<Identifier, net.minecraft.client.renderer.RenderType> p, Identifier tex, int x, int y, int w, int h, int color) {
        if (!apsis$draw(g)) g.blitSprite(p, tex, x, y, w, h, color);
    }
    //#elseif MC>=12002
    @Redirect(method = "renderWidget", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;blitSprite(Lnet/minecraft/resources/Identifier;IIII)V"))
    private void apsis$sprite(GuiGraphics g, Identifier tex, int x, int y, int w, int h) {
        if (!apsis$draw(g)) g.blitSprite(tex, x, y, w, h);
    }
    //#else
    @Redirect(method = "renderWidget", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;blitNineSliced(Lnet/minecraft/resources/Identifier;IIIIIIIIII)V"))
    private void apsis$sprite(GuiGraphics g, Identifier tex, int x, int y, int w, int h, int a, int b, int c, int d, int e, int f) {
        if (!apsis$draw(g)) g.blitNineSliced(tex, x, y, w, h, a, b, c, d, e, f);
    }
    //#endif
}
