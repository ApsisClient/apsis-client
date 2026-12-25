package dev.apsis.fabric.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.apsis.fabric.ItemPhysicsHooks;
//#if MC>=12109
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.CameraRenderState;
//#else
import net.minecraft.client.renderer.MultiBufferSource;
//#endif
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
//#if MC>=12102
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
//#endif
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Item Physics: dropped items lie flat and tumble in the air. */
@Mixin(ItemEntityRenderer.class)
abstract class ItemPhysicsMixin {
    @Shadow @Final private RandomSource random;
    //#if MC<12104
    @Shadow @Final private net.minecraft.client.renderer.entity.ItemRenderer itemRenderer;
    //#endif

    //#if MC>=12102
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;F)V",
        at = @At("TAIL"))
    private void apsis$state(ItemEntity item, ItemEntityRenderState state, float partial, CallbackInfo ci) {
        ((ItemPhysicsHooks.State) state).apsis$set(item.onGround(), item.getId());
    }
    //#endif

    //#if MC>=12109
    @Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/CameraRenderState;)V",
        at = @At("HEAD"), cancellable = true)
    private void apsis$submit(ItemEntityRenderState state, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera, CallbackInfo ci) {
        if (ItemPhysicsHooks.submit(state, pose, out, random)) ci.cancel();
    }
    //#elseif MC>=12102
    @Inject(method = "render(Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
        at = @At("HEAD"), cancellable = true)
    private void apsis$submit(ItemEntityRenderState state, PoseStack pose, MultiBufferSource out, int light, CallbackInfo ci) {
        //#if MC>=12104
        if (ItemPhysicsHooks.submit(state, pose, out, light, random)) ci.cancel();
        //#else
        ItemPhysicsHooks.State st = (ItemPhysicsHooks.State) state;
        if (ItemPhysicsHooks.draw(itemRenderer, state.item, state.itemModel, st.apsis$onGround(), st.apsis$id(), state.ageInTicks, pose, out, light, random)) ci.cancel();
        //#endif
    }
    //#else
    @Inject(method = "render(Lnet/minecraft/world/entity/item/ItemEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
        at = @At("HEAD"), cancellable = true)
    private void apsis$submit(ItemEntity item, float yaw, float partial, PoseStack pose, MultiBufferSource out, int light, CallbackInfo ci) {
        if (ItemPhysicsHooks.draw(itemRenderer, item.getItem(), itemRenderer.getModel(item.getItem(), item.level(), null, item.getId()),
            item.onGround(), item.getId(), item.getAge() + partial, pose, out, light, random)) ci.cancel();
    }
    //#endif
}
