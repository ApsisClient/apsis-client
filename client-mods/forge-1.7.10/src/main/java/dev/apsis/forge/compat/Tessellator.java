package dev.apsis.forge.compat;

/** 1.8-style buffer calls on top of 1.7.10's Tessellator. */
public final class Tessellator {
    private static final Tessellator INSTANCE = new Tessellator();
    private final WorldRenderer wr = new WorldRenderer();
    private Tessellator() {}
    public static Tessellator getInstance() { return INSTANCE; }
    public WorldRenderer getWorldRenderer() { return wr; }
    public void draw() { net.minecraft.client.renderer.Tessellator.instance.draw(); }
}
