package dev.apsis.fabric;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
//#if MC>=12111
import net.minecraft.client.gui.Font;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
//#else
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;
//#endif

/**
 * Boxes, lines and floating text in the world, in world coordinates. From 1.21.11 the game has
 * "gizmos" for this; before that, lines are drawn here as thin quads facing the camera, so
 * their width is right on every graphics driver.
 */
final class Draw3D {
    private Draw3D() {}

    static final float TEXT_SCALE = 0.32f;

    //#if MC>=12111
    static void box(AABB b, int argb, float width) { Gizmos.cuboid(b, GizmoStyle.stroke(argb, width)); }
    static void fill(AABB b, int argb) { Gizmos.cuboid(b, GizmoStyle.fill(argb)); }
    static void line(Vec3 a, Vec3 b, int argb, float width) { Gizmos.line(a, b, argb, width); }
    static void arrow(Vec3 a, Vec3 b, int argb, float width) { Gizmos.arrow(a, b, argb, width); }

    static void text(String s, Vec3 at, int argb, float scale, boolean throughWalls) {
        var p = Gizmos.billboardText(s, at, TextGizmo.Style.forColorAndCentered(argb).withScale(scale));
        if (throughWalls) p.setAlwaysOnTop();
    }
    //#else
    private static PoseStack pose;
    private static MultiBufferSource.BufferSource buffers;
    private static Vec3 cam;
    /** World size of one screen pixel at distance 1. */
    private static double pixel;

    /** Set up by the debug renderer hook; everything drawn until end() goes to these buffers. */
    static void begin(PoseStack p, MultiBufferSource.BufferSource b, double x, double y, double z) {
        pose = p;
        buffers = b;
        cam = new Vec3(x, y, z);
        Minecraft mc = Minecraft.getInstance();
        double fov = Math.toRadians(Math.max(5, mc.options.fov().get()));
        pixel = 2 * Math.tan(fov / 2) / Math.max(1, mc.getWindow().getHeight());
    }

    static void end() {
        if (buffers != null) buffers.endBatch();
        pose = null;
        buffers = null;
    }

    private static void vertex(VertexConsumer c, Matrix4f m, Vec3 v, int argb) {
        //#if MC>=12100
        c.addVertex(m, (float) v.x, (float) v.y, (float) v.z).setColor(argb);
        //#else
        c.vertex(m, (float) v.x, (float) v.y, (float) v.z).color(argb).endVertex();
        //#endif
    }

    private static void quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int argb) {
        VertexConsumer v = buffers.getBuffer(RenderType.debugQuads());
        Matrix4f m = pose.last().pose();
        vertex(v, m, a, argb); vertex(v, m, b, argb); vertex(v, m, c, argb); vertex(v, m, d, argb);
    }

    static void line(Vec3 a, Vec3 b, int argb, float width) {
        if (buffers == null) return;
        Vec3 from = a.subtract(cam), d = b.subtract(a);
        double len = d.length();
        if (len < 1e-6) return;
        // Long lines go in pieces: how thick a pixel is changes along them.
        int parts = (int) Math.min(48, Math.max(1, Math.ceil(len / 6)));
        for (int i = 0; i < parts; i++) segment(from.add(d.scale((double) i / parts)), from.add(d.scale((double) (i + 1) / parts)), argb, width);
    }

    private static void segment(Vec3 a, Vec3 b, int argb, float width) {
        Vec3 dir = b.subtract(a);
        Vec3 side = dir.cross(a.add(b).scale(0.5));
        double l = side.length();
        if (l < 1e-9) return; // seen exactly end-on
        side = side.scale(1 / l);
        Vec3 sa = side.scale(a.length() * pixel * width / 2), sb = side.scale(b.length() * pixel * width / 2);
        quad(a.subtract(sa), a.add(sa), b.add(sb), b.subtract(sb), argb);
    }

    static void box(AABB b, int argb, float width) {
        double[] xs = {b.minX, b.maxX}, ys = {b.minY, b.maxY}, zs = {b.minZ, b.maxZ};
        for (double y : ys) for (double z : zs) line(new Vec3(b.minX, y, z), new Vec3(b.maxX, y, z), argb, width);
        for (double x : xs) for (double z : zs) line(new Vec3(x, b.minY, z), new Vec3(x, b.maxY, z), argb, width);
        for (double x : xs) for (double y : ys) line(new Vec3(x, y, b.minZ), new Vec3(x, y, b.maxZ), argb, width);
    }

    static void fill(AABB w, int argb) {
        if (buffers == null) return;
        AABB b = w.move(-cam.x, -cam.y, -cam.z);
        Vec3 a = new Vec3(b.minX, b.minY, b.minZ), c = new Vec3(b.maxX, b.minY, b.minZ), d = new Vec3(b.maxX, b.minY, b.maxZ), e = new Vec3(b.minX, b.minY, b.maxZ);
        Vec3 up = new Vec3(0, b.maxY - b.minY, 0);
        Vec3 a2 = a.add(up), c2 = c.add(up), d2 = d.add(up), e2 = e.add(up);
        quad(a, c, d, e, argb); quad(a2, c2, d2, e2, argb);
        quad(a, c, c2, a2, argb); quad(e, d, d2, e2, argb);
        quad(a, e, e2, a2, argb); quad(c, d, d2, c2, argb);
    }

    static void arrow(Vec3 a, Vec3 b, int argb, float width) {
        line(a, b, argb, width);
        Vec3 d = b.subtract(a);
        double len = d.length();
        if (len < 1e-6) return;
        d = d.scale(1 / len);
        Vec3 s = d.cross(Math.abs(d.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize(), u = d.cross(s);
        double h = Math.min(0.25, len * 0.2);
        Vec3 back = b.subtract(d.scale(h));
        line(b, back.add(s.scale(h * 0.6)), argb, width); line(b, back.subtract(s.scale(h * 0.6)), argb, width);
        line(b, back.add(u.scale(h * 0.6)), argb, width); line(b, back.subtract(u.scale(h * 0.6)), argb, width);
    }

    static void text(String s, Vec3 at, int argb, float scale, boolean throughWalls) {
        if (buffers == null) return;
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        pose.pushPose();
        pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
        pose.mulPose(mc.gameRenderer.getMainCamera().rotation());
        float k = scale / 16f;
        //#if MC>=12100
        pose.scale(k, -k, k);
        //#else
        pose.scale(-k, -k, k); // the camera's rotation faced the other way before 1.21
        //#endif
        float x = -font.width(s) / 2f;
        Matrix4f m = pose.last().pose();
        int light = LightTexture.FULL_BRIGHT;
        if (throughWalls) font.drawInBatch(s, x, 0, argb, false, m, buffers, Font.DisplayMode.SEE_THROUGH, 0, light);
        font.drawInBatch(s, x, 0, argb, false, m, buffers, Font.DisplayMode.NORMAL, 0, light);
        pose.popPose();
    }
    //#endif
}
