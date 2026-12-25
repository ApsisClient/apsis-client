package dev.apsis.fabric;

import com.mojang.blaze3d.platform.NativeImage;
import dev.apsis.core.Apsis;
import dev.apsis.core.Game;
import dev.apsis.fabric.mixin.OverlayTextureAccessor;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;

/** Per-tick glue between the shared modules and Minecraft state. */
public final class Hooks {
    private Hooks() {}

    /** Shared renderer for restyled vanilla widgets (render thread only). */
    public static final FabricRender STYLE = new FabricRender();

    public static boolean restyle() {
        Apsis a = Apsis.get();
        return a != null && a.menus.restyle();
    }

    /** Entity Distance Culling: true to skip drawing this entity this frame. */
    public static boolean cullEntity(net.minecraft.world.entity.Entity e, double camX, double camY, double camZ) {
        Apsis a = Apsis.get();
        if (a == null || !a.entityCulling.enabled) return false;
        // Never hide big entities (bosses), glowing ones (minigame highlights) or anything we ride.
        if (e.getBbWidth() > 3f || e.isCurrentlyGlowing() || e.hasIndirectPassenger(Minecraft.getInstance().player)) return false;
        int kind;
        if (e instanceof net.minecraft.world.entity.player.Player) kind = dev.apsis.core.Perf.PLAYER;
        else if (e instanceof net.minecraft.world.entity.decoration.ArmorStand || isDecoration(e)) kind = dev.apsis.core.Perf.DECOR;
        else if (e instanceof net.minecraft.world.entity.item.ItemEntity || e instanceof net.minecraft.world.entity.ExperienceOrb) kind = dev.apsis.core.Perf.ITEM;
        else kind = dev.apsis.core.Perf.OTHER;
        return a.entityCulling.skip(kind, e.distanceToSqr(camX, camY, camZ));
    }

    //#if MC<12111
    /** Called with the world's pose (camera at the origin) after entities are drawn. */
    public static void drawWorld(com.mojang.blaze3d.vertex.PoseStack pose, net.minecraft.client.renderer.MultiBufferSource.BufferSource buffers, double x, double y, double z) {
        Minecraft mc = Minecraft.getInstance();
        //#if MC>=12102
        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        //#elseif MC>=12100
        float partial = mc.getTimer().getGameTimeDeltaPartialTick(true);
        //#else
        float partial = mc.getFrameTime();
        //#endif
        Draw3D.begin(pose, buffers, x, y, z);
        try {
            HitboxHooks.emit(null, partial);
            ExtrasHooks.emit(partial);
        } finally {
            Draw3D.end();
        }
    }
    //#endif

    private static boolean isDecoration(net.minecraft.world.entity.Entity e) {
        //#if MC>=12100
        return e instanceof net.minecraft.world.entity.decoration.BlockAttachedEntity;
        //#else
        return e instanceof net.minecraft.world.entity.decoration.HangingEntity;
        //#endif
    }

    // Images hold ARGB pixels from 1.21.2 and ABGR before; these always speak ARGB.
    //#if MC>=12102
    static int pixel(NativeImage img, int x, int y) { return img.getPixel(x, y); }
    static void pixel(NativeImage img, int x, int y, int argb) { img.setPixel(x, y, argb); }
    //#else
    static int pixel(NativeImage img, int x, int y) { return swap(img.getPixelRGBA(x, y)); }
    static void pixel(NativeImage img, int x, int y, int argb) { img.setPixelRGBA(x, y, swap(argb)); }
    private static int swap(int c) { return (c & 0xFF00FF00) | ((c >> 16) & 0xFF) | ((c & 0xFF) << 16); }
    //#endif

    /** Particle Limiter: true to drop this particle. */
    public static boolean blockParticle(net.minecraft.core.particles.ParticleOptions options) {
        Apsis a = Apsis.get();
        if (a == null || !a.particles.enabled) return false;
        net.minecraft.resources.Identifier id = net.minecraft.core.registries.BuiltInRegistries.PARTICLE_TYPE.getKey(options.getType());
        return id != null && a.particles.block(id.getPath());
    }

    public static boolean hideWeather() {
        Apsis a = Apsis.get();
        return a != null && a.particles.hideWeather();
    }

    /** Rain (or thunder) level to show, or -1 for the server's own weather. */
    public static float weather(boolean thunder) {
        Apsis a = Apsis.get();
        if (a == null) return -1;
        if (a.particles.hideWeather()) return 0;
        return thunder ? a.weather.thunder() : a.weather.rain();
    }

    /** Fire overlay draws seen (self-test). */
    public static int fireFrames;
    public static float fireOffset() { fireFrames++; Apsis a = Apsis.get(); return a == null ? 0 : a.lowFire.offset(); }
    public static float fireAlpha(float vanilla) { Apsis a = Apsis.get(); return a == null ? vanilla : a.lowFire.alpha(vanilla); }
    /** Packed ARGB fire colour with the Low Fire opacity. */
    public static int fireColor(int vanilla) {
        Apsis a = Apsis.get();
        if (a == null || !a.lowFire.enabled) return vanilla;
        return (vanilla & 0xFFFFFF) | (Math.round(a.lowFire.alpha(0.9f) * 255) << 24);
    }

    public static void serverTime(long gameTime) { Apsis a = Apsis.get(); if (a != null) a.onServerTime(gameTime); }

    /** How many glass textures Clear Glass has rewritten (self-test). */
    public static int glassEdits;

    /** Clear Glass: rewrites a glass texture (each animation frame) as it loads. */
    public static void editGlass(String path, NativeImage img) {
        Apsis a = Apsis.get();
        if (a == null || !a.clearGlass.wants(path)) return;
        int w = img.getWidth(), h = img.getHeight();
        if (w <= 0 || h % w != 0) return;
        glassEdits++;
        int[] px = new int[w * w];
        for (int f = 0; f < h / w; f++) {
            for (int y = 0; y < w; y++) for (int x = 0; x < w; x++) px[y * w + x] = pixel(img, x, f * w + y);
            a.clearGlass.edit(px, w, w);
            for (int y = 0; y < w; y++) for (int x = 0; x < w; x++) pixel(img, x, f * w + y, px[y * w + x]);
        }
    }

    public static int frameLimit(int normal) {
        Apsis a = Apsis.get();
        return a == null ? normal : a.unfocused.limit(Minecraft.getInstance().isWindowActive(), normal);
    }

    private static CameraType cameraBeforeFreelook;
    private static int appliedHitColor = Integer.MIN_VALUE;
    private static final int VANILLA_HIT = 0xB2FF0000;

    public static void clientTick(Minecraft mc) {
        Apsis a = Apsis.get();
        if (a == null) return;
        FabricGame g = ApsisFabric.GAME;
        a.tick(g);
        SelfTest.tick(mc);

        if (mc.player != null) {
            // Toggle sprint / sneak: hold the key mapping down while toggled on.
            boolean ts = a.toggleSprint.enabled;
            if (ts && !mc.options.toggleSprint().get())
                mc.options.keySprint.setDown(g.moveDown(Game.Move.SPRINT) || a.toggleSprint.sprintOn);
            if (ts && a.toggleSprint.sneak.value && !mc.options.toggleCrouch().get())
                mc.options.keyShift.setDown(g.moveDown(Game.Move.SNEAK) || a.toggleSprint.sneakOn);

            // Freelook: switch to third person while active, restore afterwards.
            boolean want = a.freelook.wanted(g);
            if (want && !a.freelook.active) {
                a.freelook.active = true;
                a.freelook.yaw = mc.player.getYRot();
                a.freelook.pitch = mc.player.getXRot();
                cameraBeforeFreelook = mc.options.getCameraType();
                if (cameraBeforeFreelook.isFirstPerson()) mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            } else if (!want && a.freelook.active) {
                stopFreelook(mc);
            }
        } else if (a.freelook.active) {
            stopFreelook(mc);
        }

        updateHitColor(mc, a.hitColor.enabled ? a.hitColor.argb() : VANILLA_HIT);
    }

    private static void stopFreelook(Minecraft mc) {
        Apsis.get().freelook.active = false;
        if (cameraBeforeFreelook != null) mc.options.setCameraType(cameraBeforeFreelook);
        cameraBeforeFreelook = null;
    }

    /** Rewrites the red half of the entity overlay texture. Alpha there is "how much of the original color stays". */
    private static void updateHitColor(Minecraft mc, int argb) {
        if (argb == appliedHitColor || mc.gameRenderer == null) return;
        appliedHitColor = argb;
        int pixel = argb == VANILLA_HIT ? VANILLA_HIT : ((255 - ((argb >>> 24) & 255)) << 24) | (argb & 0xFFFFFF);
        DynamicTexture tex = ((OverlayTextureAccessor) mc.gameRenderer.overlayTexture()).apsis$texture();
        NativeImage img = tex.getPixels();
        if (img == null) return;
        for (int y = 0; y < 8; y++) for (int x = 0; x < 16; x++) pixel(img, x, y, pixel);
        tex.upload();
    }
}
