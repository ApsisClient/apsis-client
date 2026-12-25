package dev.apsis.fabric;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apsis.core.Apsis;
import dev.apsis.core.Extras;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.AABB;

/** Item Physics: draws dropped items lying flat (or tumbling while they fly). */
public final class ItemPhysicsHooks {
    private ItemPhysicsHooks() {}

    /** Added to the item render state by a mixin. */
    public interface State {
        boolean apsis$onGround();
        int apsis$id();
        void apsis$set(boolean ground, int id);
    }

    private static void turn(PoseStack pose, Axis axis, float degrees) {
        //#if MC>=260300
        pose.rotateDegrees(axis, degrees);
        //#else
        pose.mulPose(axis.rotationDegrees(degrees));
        //#endif
    }

    /** Returns true when it drew the item (vanilla's floating, spinning item is skipped). */
    public static boolean submit(ItemEntityRenderState state, PoseStack pose, SubmitNodeCollector out, RandomSource random) {
        Apsis a = Apsis.get();
        if (a == null || !a.itemPhysics.enabled) return false;
        if (state.item.isEmpty()) return true;
        Extras.ItemPhysics ip = a.itemPhysics;
        State st = (State) state;
        AABB box = state.item.getModelBoundingBox();
        boolean sprite = box.getZsize() <= 0.13; // flat items (not 3D blocks)
        pose.pushPose();
        if (st.apsis$onGround()) {
            if (sprite || ip.blocks.value) {
                pose.translate(0.0F, (float) box.maxZ + 0.01F, 0.0F);
                turn(pose, Axis.YP, Extras.ItemPhysics.restAngle(st.apsis$id()));
                turn(pose, Axis.XP, 90);
            } else {
                pose.translate(0.0F, (float) -box.minY, 0.0F);
                turn(pose, Axis.YP, Extras.ItemPhysics.restAngle(st.apsis$id()));
            }
        } else {
            float ang = ip.airAngle(state.ageInTicks, st.apsis$id());
            float cy = (float) ((box.minY + box.maxY) / 2);
            pose.translate(0.0F, 0.25F, 0.0F);
            turn(pose, Axis.YP, ang);
            turn(pose, Axis.XP, ang * 0.8F);
            pose.translate(0.0F, -cy, 0.0F);
        }
        ItemEntityRenderer.submitMultipleFromCount(pose, out, state.lightCoords, state, random, box);
        pose.popPose();
        return true;
    }
}
