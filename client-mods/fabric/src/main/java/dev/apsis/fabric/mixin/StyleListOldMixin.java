//#file MC<12005
package dev.apsis.fabric.mixin;

import dev.apsis.core.Ui;
import dev.apsis.fabric.FabricRender;
import dev.apsis.fabric.Hooks;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSelectionList;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lists (resource packs, controls, mod lists): dark glass instead of the dirt texture. */
@Mixin(AbstractSelectionList.class)
abstract class StyleListOldMixin {
    @Shadow private boolean renderBackground;
    //#if MC<12002
    @Shadow private boolean renderTopAndBottom;
    //#endif
    //#if MC<12003
    @Shadow protected int x0;
    @Shadow protected int x1;
    @Shadow protected int y0;
    @Shadow protected int y1;
    //#endif
    @Unique private boolean apsis$dark;

    //#if MC>=12003
    @Inject(method = "renderWidget", at = @At("HEAD"))
    //#else
    @Inject(method = "render", at = @At("HEAD"))
    //#endif
    private void apsis$background(GuiGraphics g, int mx, int my, float delta, CallbackInfo ci) {
        boolean on = Hooks.restyle();
        if (on && renderBackground) { renderBackground = false; apsis$dark = true; }
        else if (!on && apsis$dark) { renderBackground = true; apsis$dark = false; }
        if (!apsis$dark) return;
        //#if MC<12002
        renderTopAndBottom = false;
        //#endif
        //#if MC>=12003
        net.minecraft.client.gui.components.AbstractWidget w = (net.minecraft.client.gui.components.AbstractWidget) (Object) this;
        int x0 = w.getX(), y0 = w.getY(), x1 = w.getX() + w.getWidth(), y1 = w.getY() + w.getHeight();
        //#endif
        FabricRender r = Hooks.STYLE.with(g);
        Ui.listBackground(r, x0, y0, x1, y1);
        Ui.accentBar(r, x0, y0 - 1, x1, y0, 110);
        Ui.accentBar(r, x0, y1, x1, y1 + 1, 110);
    }
}
