package dev.apsis.forge.compat;

import net.minecraft.client.renderer.OpenGlHelper;
import org.lwjgl.opengl.GL11;

/** The parts of 1.8's GlStateManager that Apsis uses, as plain GL calls (1.7.10 doesn't have the class). */
public final class GlStateManager {
    private GlStateManager() {}
    public static void pushMatrix() { GL11.glPushMatrix(); }
    public static void popMatrix() { GL11.glPopMatrix(); }
    public static void translate(float x, float y, float z) { GL11.glTranslatef(x, y, z); }
    public static void rotate(float a, float x, float y, float z) { GL11.glRotatef(a, x, y, z); }
    public static void scale(float x, float y, float z) { GL11.glScalef(x, y, z); }
    public static void color(float r, float g, float b, float a) { GL11.glColor4f(r, g, b, a); }
    public static void colorMask(boolean r, boolean g, boolean b, boolean a) { GL11.glColorMask(r, g, b, a); }
    public static void depthMask(boolean on) { GL11.glDepthMask(on); }
    public static void depthFunc(int f) { GL11.glDepthFunc(f); }
    public static void tryBlendFuncSeparate(int a, int b, int c, int d) { OpenGlHelper.glBlendFunc(a, b, c, d); }
    public static void bindTexture(int id) { GL11.glBindTexture(GL11.GL_TEXTURE_2D, id); }
    public static void enableBlend() { GL11.glEnable(GL11.GL_BLEND); }
    public static void disableBlend() { GL11.glDisable(GL11.GL_BLEND); }
    public static void enableDepth() { GL11.glEnable(GL11.GL_DEPTH_TEST); }
    public static void disableDepth() { GL11.glDisable(GL11.GL_DEPTH_TEST); }
    public static void enableLighting() { GL11.glEnable(GL11.GL_LIGHTING); }
    public static void disableLighting() { GL11.glDisable(GL11.GL_LIGHTING); }
    public static void enableCull() { GL11.glEnable(GL11.GL_CULL_FACE); }
    public static void disableCull() { GL11.glDisable(GL11.GL_CULL_FACE); }
    public static void enableTexture2D() { GL11.glEnable(GL11.GL_TEXTURE_2D); }
    public static void disableTexture2D() { GL11.glDisable(GL11.GL_TEXTURE_2D); }
}
