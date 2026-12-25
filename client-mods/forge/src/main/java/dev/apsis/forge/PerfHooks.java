package dev.apsis.forge;

import dev.apsis.core.Apsis;
import dev.apsis.core.Perf;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
//#if MC>=10800
import net.minecraft.entity.item.EntityArmorStand;
import net.minecraft.util.EnumParticleTypes;
//#endif
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.item.EntityXPOrb;
import net.minecraft.entity.EntityHanging;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.World;
import org.lwjgl.opengl.Display;

/** Performance tab on 1.8.9: called from coremod patches (culling, particles) and the client tick. */
public final class PerfHooks {
    private PerfHooks() {}

    /** Render.shouldRender: true to skip drawing this entity. */
    public static boolean cullEntity(Entity e, double camX, double camY, double camZ) {
        Apsis a = Apsis.get();
        if (a == null || !a.entityCulling.enabled || e == null) return false;
        Minecraft mc = Minecraft.getMinecraft();
        if (e.width > 3f || e == mc.thePlayer || e.riddenByEntity == mc.thePlayer) return false;
        int kind;
        if (e instanceof EntityPlayer) kind = Perf.PLAYER;
//#if MC>=10800
        else if (e instanceof EntityArmorStand || e instanceof EntityHanging) kind = Perf.DECOR;
//#else
        else if (e instanceof EntityHanging) kind = Perf.DECOR;
//#endif
        else if (e instanceof EntityItem || e instanceof EntityXPOrb) kind = Perf.ITEM;
        else kind = Perf.OTHER;
        return a.entityCulling.skip(kind, e.getDistanceSq(camX, camY, camZ));
    }

//#if MC>=10800
    /** EffectRenderer.spawnEffectParticle: true to drop this particle. */
    public static boolean blockParticle(int id) {
        Apsis a = Apsis.get();
        if (a == null || !a.particles.enabled) return false;
        EnumParticleTypes t = EnumParticleTypes.getParticleFromId(id);
        return t != null && a.particles.block(t.getParticleName());
    }
//#else
    /** RenderManager.renderEntityStatic: true to skip drawing this entity. */
    public static boolean cullEntity(Entity e) {
        return e != null && cullEntity(e, net.minecraft.client.renderer.entity.RenderManager.renderPosX,
            net.minecraft.client.renderer.entity.RenderManager.renderPosY, net.minecraft.client.renderer.entity.RenderManager.renderPosZ);
    }

    /** RenderGlobal.doSpawnParticle: true to drop this particle. */
    public static boolean blockParticle(String name) {
        Apsis a = Apsis.get();
        return a != null && a.particles.enabled && name != null && a.particles.block(name);
    }
//#endif

    /** The world's own thunder level (1.7.10 only exposes it multiplied by the rain level). */
    static float thunder(World w) {
        //#if MC>=10800
        return w.getThunderStrength(1f);
        //#else
        return w.thunderingStrength;
        //#endif
    }

    // ---- per-tick: weather and unfocused frame cap

    private static World weatherWorld;
    private static float realRain, realThunder;
    private static boolean hidingWeather;
    private static int savedFps = -1;

    /** Called at the end of each client tick. */
    static void tick(Minecraft mc, Apsis a) {
        World w = mc.theWorld;
        if (w != weatherWorld) { weatherWorld = w; realRain = realThunder = 0; hidingWeather = false; }
        if (w != null) {
            // "Hide rain and snow" (Particle Limiter) wins; otherwise the Weather Changer's pick.
            float wantRain = a.particles.hideWeather() ? 0f : a.weather.rain();
            float wantThunder = a.particles.hideWeather() ? 0f : a.weather.thunder();
            if (wantRain >= 0) {
                // Remember what the server last sent so it can come back when this is switched off.
                float rain = w.getRainStrength(1f), thunder = thunder(w);
                if (!hidingWeather) { realRain = rain; realThunder = thunder; }
                else if (Math.abs(rain - wantRain) > 0.001f || Math.abs(thunder - wantThunder) > 0.001f) {
                    // The server changed the weather since our last tick: that's the new real weather.
                    realRain = rain; realThunder = thunder;
                }
                w.setRainStrength(wantRain);
                w.setThunderStrength(wantThunder);
                hidingWeather = true;
            } else if (hidingWeather) {
                w.setRainStrength(realRain);
                w.setThunderStrength(realThunder);
                hidingWeather = false;
            }
        }

        // Unfocused FPS limiter: lower the frame cap while another app is in front.
        boolean focused = Display.isActive();
        if (!focused && a.unfocused.enabled) {
            if (savedFps < 0) savedFps = mc.gameSettings.limitFramerate;
            mc.gameSettings.limitFramerate = a.unfocused.limit(false, savedFps >= 260 ? 0 : savedFps);
        } else if (savedFps >= 0) {
            mc.gameSettings.limitFramerate = savedFps;
            savedFps = -1;
        }
    }

    /** The user's own frame cap, even while the unfocused limiter has lowered it. */
    static int realFrameLimit(Minecraft mc) { return savedFps >= 0 ? savedFps : mc.gameSettings.limitFramerate; }
}
