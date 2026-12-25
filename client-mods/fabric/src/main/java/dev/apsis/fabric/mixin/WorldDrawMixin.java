//#file MC<12111
package dev.apsis.fabric.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.apsis.fabric.Hooks;
import net.minecraft.client.renderer.MultiBufferSource;
//#if MC>=12102
import net.minecraft.client.renderer.culling.Frustum;
//#endif
import net.minecraft.client.renderer.debug.DebugRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hitboxes, waypoints, TNT timers and the block outline are drawn along with the debug shapes. */
@Mixin(DebugRenderer.class)
abstract class WorldDrawMixin {
    @Inject(method = "render", at = @At("RETURN"))
    //#if MC>=12109
    private void apsis$draw(PoseStack pose, Frustum frustum, MultiBufferSource.BufferSource buffers, double x, double y, double z, boolean late, CallbackInfo ci) {
        if (late) Hooks.drawWorld(pose, buffers, x, y, z);
    }
    //#elseif MC>=12102
    private void apsis$draw(PoseStack pose, Frustum frustum, MultiBufferSource.BufferSource buffers, double x, double y, double z, CallbackInfo ci) {
        Hooks.drawWorld(pose, buffers, x, y, z);
    }
    //#else
    private void apsis$draw(PoseStack pose, MultiBufferSource.BufferSource buffers, double x, double y, double z, CallbackInfo ci) {
        Hooks.drawWorld(pose, buffers, x, y, z);
    }
    //#endif
}
