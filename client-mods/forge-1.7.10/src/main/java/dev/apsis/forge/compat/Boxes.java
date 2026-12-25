package dev.apsis.forge.compat;

import net.minecraft.client.renderer.Tessellator;
import net.minecraft.util.AxisAlignedBB;
import org.lwjgl.opengl.GL11;

/** Outlined box with a see-through color (1.7.10's own version ignores alpha). */
public final class Boxes {
    private Boxes() {}
    public static void outline(AxisAlignedBB b, int r, int g, int bl, int a) {
        Tessellator t = Tessellator.instance;
        t.startDrawing(GL11.GL_LINES);
        t.setColorRGBA(r, g, bl, a);
        double[] x = {b.minX, b.maxX, b.maxX, b.minX}, z = {b.minZ, b.minZ, b.maxZ, b.maxZ};
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            t.addVertex(x[i], b.minY, z[i]); t.addVertex(x[j], b.minY, z[j]);
            t.addVertex(x[i], b.maxY, z[i]); t.addVertex(x[j], b.maxY, z[j]);
            t.addVertex(x[i], b.minY, z[i]); t.addVertex(x[i], b.maxY, z[i]);
        }
        t.draw();
    }
}
