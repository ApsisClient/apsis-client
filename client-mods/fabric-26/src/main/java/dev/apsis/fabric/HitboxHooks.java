package dev.apsis.fabric;

import dev.apsis.core.Apsis;
import dev.apsis.core.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Hitboxes module: draws entity boxes through the game's gizmo renderer (the same one F3+B
 * uses), in the chosen color and only for the chosen entity types.
 */
public final class HitboxHooks {
    private HitboxHooks() {}

    /** True while Apsis draws the boxes (the vanilla F3+B pass is skipped then). */
    public static boolean active() {
        Apsis a = Apsis.get();
        return a != null && a.hitboxes.enabled;
    }

    static int kind(Entity e) {
        if (e instanceof Player) return Modules.Hitboxes.PLAYER;
        if (e instanceof ArmorStand) return Modules.Hitboxes.OTHER;
        if (e instanceof LivingEntity) return Modules.Hitboxes.MOB;
        if (e instanceof ItemEntity || e instanceof Projectile) return Modules.Hitboxes.ITEM;
        if (e instanceof ExperienceOrb) return Modules.Hitboxes.XP;
        return Modules.Hitboxes.OTHER;
    }

    /** Called after the debug renderer emits its gizmos each frame. */
    public static void emit(Frustum frustum, float partial) {
        if (!active()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Modules.Hitboxes h = Apsis.get().hitboxes;
        int box = h.argb();
        float width = (float) h.width.value;
        Entity camera = mc.getCameraEntity();
        boolean firstPerson = mc.options.getCameraType().isFirstPerson();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e.isInvisible()) continue;
            boolean self = e == camera;
            if (self && firstPerson) continue;
            if (!h.shows(kind(e), self)) continue;
            if (!frustum.isVisible(e.getBoundingBox())) continue;
            Vec3 lerped = e.getPosition(partial);
            Vec3 offset = lerped.subtract(e.position());
            AABB bb = e.getBoundingBox().move(offset);
            Gizmos.cuboid(bb, GizmoStyle.stroke(box, width));
            double eye = e.getEyeHeight();
            if (h.eyeLine.value && e instanceof LivingEntity) {
                Gizmos.cuboid(new AABB(bb.minX, bb.minY + eye - 0.01, bb.minZ, bb.maxX, bb.minY + eye + 0.01, bb.maxZ),
                    GizmoStyle.stroke(h.eyeArgb(), width));
            }
            if (h.lookVector.value) {
                Vec3 from = lerped.add(0, eye, 0);
                Gizmos.arrow(from, from.add(e.getViewVector(partial).scale(2.0)), h.lookArgb(), width);
            }
        }
    }
}
