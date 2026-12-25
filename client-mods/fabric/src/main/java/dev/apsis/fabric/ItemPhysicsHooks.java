package dev.apsis.fabric;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apsis.core.Apsis;
import dev.apsis.core.Extras;
//#if MC>=12109
import net.minecraft.client.renderer.SubmitNodeCollector;
//#else
import net.minecraft.client.renderer.MultiBufferSource;
//#endif
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
//#if MC>=12102
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
//#endif
import net.minecraft.util.RandomSource;
//#if MC>=12105
import net.minecraft.world.phys.AABB;
//#endif

/** Item Physics: draws dropped items lying flat (or tumbling while they fly). */
public final class ItemPhysicsHooks {
    private ItemPhysicsHooks() {}

    /** Added to the item render state by a mixin. */
    public interface State {
        boolean apsis$onGround();
        int apsis$id();
        void apsis$set(boolean ground, int id);
    }

    private static boolean on() {
        Apsis a = Apsis.get();
        return a != null && a.itemPhysics.enabled;
    }

    /**
     * Turns the pose for a resting or flying item.
     * @param sprite flat item (not a 3D block); the model reaches from minY to maxY and out to maxZ
     */
    private static void place(PoseStack pose, boolean sprite, float minY, float maxY, float maxZ, boolean ground, int id, float age) {
        Extras.ItemPhysics ip = Apsis.get().itemPhysics;
        if (ground) {
            if (sprite || ip.blocks.value) {
                pose.translate(0.0F, maxZ + 0.01F, 0.0F);
                pose.mulPose(Axis.YP.rotationDegrees(Extras.ItemPhysics.restAngle(id)));
                pose.mulPose(Axis.XP.rotationDegrees(90));
            } else {
                pose.translate(0.0F, -minY, 0.0F);
                pose.mulPose(Axis.YP.rotationDegrees(Extras.ItemPhysics.restAngle(id)));
            }
        } else {
            float ang = ip.airAngle(age, id);
            pose.translate(0.0F, 0.25F, 0.0F);
            pose.mulPose(Axis.YP.rotationDegrees(ang));
            pose.mulPose(Axis.XP.rotationDegrees(ang * 0.8F));
            pose.translate(0.0F, -(minY + maxY) / 2, 0.0F);
        }
    }

    // Usual size of a dropped item's model, for versions that can't measure it.
    private static final float[] SPRITE = {-0.125f, 0.375f, 0.016f}, BLOCK = {0.0625f, 0.3125f, 0.125f};

    //#if MC>=12105
    //#if MC>=12109
    public static boolean submit(ItemEntityRenderState state, PoseStack pose, SubmitNodeCollector out, RandomSource random) {
    //#else
    public static boolean submit(ItemEntityRenderState state, PoseStack pose, MultiBufferSource out, int light, RandomSource random) {
    //#endif
        if (!on()) return false;
        if (state.item.isEmpty()) return true;
        State st = (State) state;
        //#if MC>=12106
        AABB box = state.item.getModelBoundingBox();
        //#else
        AABB.Builder extent = new AABB.Builder();
        state.item.visitExtents(extent::include);
        AABB box = extent.build();
        //#endif
        pose.pushPose();
        place(pose, box.getZsize() <= 0.13, (float) box.minY, (float) box.maxY, (float) box.maxZ, st.apsis$onGround(), st.apsis$id(), state.ageInTicks);
        //#if MC>=12109
        ItemEntityRenderer.submitMultipleFromCount(pose, out, state.lightCoords, state, random, box);
        //#else
        ItemEntityRenderer.renderMultipleFromCount(pose, out, light, state, random, box);
        //#endif
        pose.popPose();
        return true;
    }
    //#elseif MC>=12104
    public static boolean submit(ItemEntityRenderState state, PoseStack pose, MultiBufferSource out, int light, RandomSource random) {
        if (!on()) return false;
        if (state.item.isEmpty()) return true;
        State st = (State) state;
        boolean sprite = !state.item.isGui3d();
        float[] b = sprite ? SPRITE : BLOCK;
        pose.pushPose();
        place(pose, sprite, b[0], b[1], b[2], st.apsis$onGround(), st.apsis$id(), state.ageInTicks);
        ItemEntityRenderer.renderMultipleFromCount(pose, out, light, state, random);
        pose.popPose();
        return true;
    }
    //#else
    /** Before 1.21.4 an item is drawn from its stack and baked model. */
    public static boolean draw(net.minecraft.client.renderer.entity.ItemRenderer renderer, net.minecraft.world.item.ItemStack stack,
            net.minecraft.client.resources.model.BakedModel model, boolean ground, int id, float age, PoseStack pose, MultiBufferSource out, int light, RandomSource random) {
        if (!on()) return false;
        if (stack.isEmpty() || model == null) return true;
        boolean sprite = !model.isGui3d();
        float[] b = sprite ? SPRITE : BLOCK;
        pose.pushPose();
        place(pose, sprite, b[0], b[1], b[2], ground, id, age);
        int n = stack.getCount(), copies = n > 48 ? 5 : n > 32 ? 4 : n > 16 ? 3 : n > 1 ? 2 : 1;
        random.setSeed(id);
        for (int i = 0; i < copies; i++) {
            pose.pushPose();
            if (i > 0) {
                float spread = sprite ? 0.075f : 0.15f;
                pose.translate((random.nextFloat() * 2 - 1) * spread, (random.nextFloat() * 2 - 1) * spread, sprite ? -0.035f * i : 0f);
            }
            renderer.render(stack, net.minecraft.world.item.ItemDisplayContext.GROUND, false, pose, out, light,
                net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, model);
            pose.popPose();
        }
        pose.popPose();
        return true;
    }
    //#endif
}
