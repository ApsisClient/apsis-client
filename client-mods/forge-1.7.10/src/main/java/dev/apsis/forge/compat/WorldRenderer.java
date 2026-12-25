package dev.apsis.forge.compat;

public final class WorldRenderer {
    private final net.minecraft.client.renderer.Tessellator t = net.minecraft.client.renderer.Tessellator.instance;
    private double x, y, z;
    WorldRenderer() {}
    public void begin(int mode, Object format) { t.startDrawing(mode); }
    public WorldRenderer pos(double x, double y, double z) { this.x = x; this.y = y; this.z = z; return this; }
    // 1.7.10 sets color and texture before the vertex itself, so the position is held until endVertex.
    public WorldRenderer color(float r, float g, float b, float a) { t.setColorRGBA_F(r, g, b, a); return this; }
    public WorldRenderer color(int r, int g, int b, int a) { t.setColorRGBA(r, g, b, a); return this; }
    public WorldRenderer tex(double u, double v) { t.setTextureUV(u, v); return this; }
    public void endVertex() { t.addVertex(x, y, z); }
}
