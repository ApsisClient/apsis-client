package dev.apsis.fabric.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.apsis.fabric.ItemPhysicsHooks;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Item Physics: dropped items lie flat and tumble in the air. */
@Mixin(ItemEntityRenderer.class)
abstract class ItemPhysicsMixin {
    @Shadow @Final private RandomSource random;

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;F)V",
        at = @At("TAIL"))
    private void apsis$state(ItemEntity item, ItemEntityRenderState state, float partial, CallbackInfo ci) {
        ((ItemPhysicsHooks.State) state).apsis$set(item.onGround(), item.getId());
    }

    @Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
        at = @At("HEAD"), cancellable = true)
    private void apsis$submit(ItemEntityRenderState state, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera, CallbackInfo ci) {
        if (ItemPhysicsHooks.submit(state, pose, out, random)) ci.cancel();
    }
}
