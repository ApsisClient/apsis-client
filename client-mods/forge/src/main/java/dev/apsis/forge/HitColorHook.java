package dev.apsis.forge;

import dev.apsis.core.Apsis;

/**
 * Read by the patched RendererLivingEntity.setBrightness (see asm/HitColorTransformer):
 * it pushes r, g, b, a into the hurt-tint buffer instead of the hard-coded 1, 0, 0, 0.3.
 */
public final class HitColorHook {
    private HitColorHook() {}
    private static volatile float r = 1f, g = 0f, b = 0f, a = 0.3f;

    static void update(Apsis apsis) {
        if (apsis.hitColor.enabled) {
            int c = apsis.hitColor.color.get();
            r = ((c >> 16) & 255) / 255f;
            g = ((c >> 8) & 255) / 255f;
            b = (c & 255) / 255f;
            a = (float) apsis.hitColor.opacity.value;
        } else {
            r = 1f; g = 0f; b = 0f; a = 0.3f;
        }
    }

    //#if MC<10800
    /** RendererLivingEntity's glColor4f(brightness, 0, 0, 0.4) for the hurt overlay. */
    public static void tint(float bright, float g0, float b0, float a0) {
        org.lwjgl.opengl.GL11.glColor4f(bright * r, bright * g, bright * b, a == 0.3f ? a0 : a);
    }
    //#endif
    public static float r() { return r; }
    public static float g() { return g; }
    public static float b() { return b; }
    public static float a() { return a; }
}
