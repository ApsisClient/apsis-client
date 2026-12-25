package dev.apsis.forge;

import dev.apsis.core.Apsis;
import dev.apsis.core.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.IProjectile;
//#if MC>=10800
import net.minecraft.entity.item.EntityArmorStand;
//#endif
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.item.EntityXPOrb;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.projectile.EntityFireball;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.Vec3;
import org.lwjgl.opengl.GL11;

/**
 * Hitboxes module on 1.8.9: replaces RenderManager.renderDebugBoundingBox (the F3+B box) with one
 * in the chosen color, and keeps F3+B switched on while the module is on.
 */
public final class HitboxHooks {
    private HitboxHooks() {}

    private static boolean applied;

    /** Each client tick: turn the game's hitbox switch on or off when the module changes. */
    static void tick(Minecraft mc, Apsis a) {
        boolean want = a.hitboxes.enabled;
//#if MC>=10800
        if (mc.getRenderManager() == null) return;
        if (want && !applied) mc.getRenderManager().setDebugBoundingBox(true);
        else if (!want && applied) mc.getRenderManager().setDebugBoundingBox(false);
//#else
        if (want != applied) net.minecraft.client.renderer.entity.RenderManager.debugBoundingBox = want;
//#endif
        applied = want;
    }

    static int kind(Entity e) {
        if (e instanceof EntityPlayer) return Modules.Hitboxes.PLAYER;
        //#if MC>=10800
        if (e instanceof EntityArmorStand) return Modules.Hitboxes.OTHER;
        //#endif
        if (e instanceof EntityLivingBase) return Modules.Hitboxes.MOB;
        if (e instanceof EntityItem || e instanceof IProjectile || e instanceof EntityFireball) return Modules.Hitboxes.ITEM;
        if (e instanceof EntityXPOrb) return Modules.Hitboxes.XP;
        return Modules.Hitboxes.OTHER;
    }

    private static Vec3 look(Entity e, float partial) {
        //#if MC>=10800
        return e.getLook(partial);
        //#else
        if (e instanceof EntityLivingBase) return ((EntityLivingBase) e).getLook(partial);
        double yaw = Math.toRadians(e.rotationYaw), pitch = Math.toRadians(e.rotationPitch);
        return Vec3.createVectorHelper(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
        //#endif
    }

    /** RenderManager.renderDebugBoundingBox: true when handled here (drawn or filtered out). */
    public static boolean draw(Entity e, double x, double y, double z, float partial) {
        Apsis a = Apsis.get();
        if (a == null || !a.hitboxes.enabled || e == null) return false;
        Modules.Hitboxes h = a.hitboxes;
        Minecraft mc = Minecraft.getMinecraft();
        if (!h.shows(kind(e), e == ForgeGame.view(mc))) return true;

        GlStateManager.depthMask(false);
        GlStateManager.disableTexture2D();
        GlStateManager.disableLighting();
        GlStateManager.disableCull();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GL11.glLineWidth((float) h.width.value);

        AxisAlignedBB bb = e.getEntityBoundingBox();
        AxisAlignedBB box = new AxisAlignedBB(bb.minX - e.posX + x, bb.minY - e.posY + y, bb.minZ - e.posZ + z,
            bb.maxX - e.posX + x, bb.maxY - e.posY + y, bb.maxZ - e.posZ + z);
        int c = h.argb();
        RenderGlobal.drawOutlinedBoundingBox(box, (c >> 16) & 255, (c >> 8) & 255, c & 255, (c >>> 24) & 255);
        int alpha = (h.eyeArgb() >>> 24) & 255;
        float eye = e.getEyeHeight();
        //#if MC<10800
        // Here y is the box's own origin, and the local player's sits at eye level already.
        y = box.minY;
        if (e == mc.thePlayer) eye = 1.62f;
        //#endif
        if (h.eyeLine.value && e instanceof EntityLivingBase) {
            RenderGlobal.drawOutlinedBoundingBox(new AxisAlignedBB(box.minX, y + eye - 0.01, box.minZ, box.maxX, y + eye + 0.01, box.maxZ), 255, 0, 0, alpha);
        }
        if (h.lookVector.value) {
            Vec3 look = look(e, partial);
            Tessellator t = Tessellator.getInstance();
            WorldRenderer wr = t.getWorldRenderer();
            wr.begin(GL11.GL_LINE_STRIP, DefaultVertexFormats.POSITION_COLOR);
            wr.pos(x, y + eye, z).color(0, 0, 255, alpha).endVertex();
            wr.pos(x + look.xCoord * 2, y + eye + look.yCoord * 2, z + look.zCoord * 2).color(0, 0, 255, alpha).endVertex();
            t.draw();
        }

        GL11.glLineWidth(1f);
        GlStateManager.enableTexture2D();
        GlStateManager.enableLighting();
        GlStateManager.enableCull();
        GlStateManager.disableBlend();
        GlStateManager.depthMask(true);
        return true;
    }
}
