package dev.apsis.forge;

import dev.apsis.core.Apsis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiMultiplayer;
import net.minecraft.client.gui.GuiSelectWorld;
import dev.apsis.core.PauseMenu;
import dev.apsis.core.ServerMenu;
import dev.apsis.core.WorldMenu;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraftforge.client.event.EntityViewRenderEvent;
import net.minecraftforge.client.event.GuiOpenEvent;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

/** Forge event glue: every hook the shared Apsis modules need on 1.8.9. */
public final class Events {
    private final Minecraft mc = Minecraft.getMinecraft();
    private final ForgeRender render = new ForgeRender();

    // Freelook: the player's real (server-side) rotation is held at lockYaw/lockPitch during ticks.
    private float lockYaw, lockPitch;
    private int viewBeforeFreelook = -1;

    // Fullbright: restore the user's gamma when switched off.
    private float savedGamma = -1;
    //#if MC<10800
    private float realFov = -1;
    //#endif

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent e) {
        Apsis a = Apsis.get();
        if (a == null) return;
        ForgeGame g = ApsisForge.GAME;
        if (e.phase == TickEvent.Phase.START) {
            a.tick(g);
            SelfTest.tick(mc);
            HitColorHook.update(a);
            if (mc.thePlayer != null) {
                applyToggles(a, g);
                freelookTickStart(a, g);
            } else if (a.freelook.active) {
                stopFreelook(a);
            }
            applyFullbright(a);
            applyTime(a);
        } else {
            PerfHooks.tick(mc, a);
            HitboxHooks.tick(mc, a);
        }
        if (e.phase == TickEvent.Phase.END && mc.thePlayer != null && a.freelook.active) {
            // After the tick: give the camera its free rotation back for rendering.
            mc.thePlayer.rotationYaw = mc.thePlayer.prevRotationYaw = a.freelook.yaw;
            mc.thePlayer.rotationPitch = mc.thePlayer.prevRotationPitch = a.freelook.pitch;
        }
    }

    @SubscribeEvent
    public void onRenderTick(TickEvent.RenderTickEvent e) {
        Apsis a = Apsis.get();
        if (a != null && e.phase == TickEvent.Phase.START) applyTime(a);
        //#if MC<10800
        // 1.7.10 has no field-of-view event: change the setting for the length of one frame.
        if (e.phase == TickEvent.Phase.START && a != null && mc.theWorld != null) {
            realFov = mc.gameSettings.fovSetting;
            mc.gameSettings.fovSetting = (float) a.zoom.fov(realFov);
        } else if (e.phase == TickEvent.Phase.END && realFov >= 0) {
            mc.gameSettings.fovSetting = realFov;
            realFov = -1;
        }
        //#endif
    }

    private void applyToggles(Apsis a, ForgeGame g) {
        if (!a.toggleSprint.enabled || mc.currentScreen != null) return;
        int sprint = mc.gameSettings.keyBindSprint.getKeyCode();
        KeyBinding.setKeyBindState(sprint, ForgeGame.physical(sprint) || a.toggleSprint.sprintOn);
        if (a.toggleSprint.sneak.value) {
            int sneak = mc.gameSettings.keyBindSneak.getKeyCode();
            KeyBinding.setKeyBindState(sneak, ForgeGame.physical(sneak) || a.toggleSprint.sneakOn);
        }
    }

    private void freelookTickStart(Apsis a, ForgeGame g) {
        boolean want = a.freelook.wanted(g);
        if (want && !a.freelook.active) {
            a.freelook.active = true;
            lockYaw = mc.thePlayer.rotationYaw;
            lockPitch = mc.thePlayer.rotationPitch;
            a.freelook.yaw = lockYaw;
            a.freelook.pitch = lockPitch;
            viewBeforeFreelook = mc.gameSettings.thirdPersonView;
            if (viewBeforeFreelook == 0) mc.gameSettings.thirdPersonView = 1;
        } else if (!want && a.freelook.active) {
            stopFreelook(a);
            return;
        }
        if (a.freelook.active) {
            // Mouse movement since the last tick went into rotationYaw: that's the camera.
            a.freelook.yaw = mc.thePlayer.rotationYaw;
            a.freelook.pitch = mc.thePlayer.rotationPitch;
            // During the tick (movement, packets) the player keeps facing where it was.
            mc.thePlayer.rotationYaw = mc.thePlayer.prevRotationYaw = lockYaw;
            mc.thePlayer.rotationPitch = mc.thePlayer.prevRotationPitch = lockPitch;
        }
    }

    private void stopFreelook(Apsis a) {
        a.freelook.active = false;
        if (mc.thePlayer != null) {
            mc.thePlayer.rotationYaw = mc.thePlayer.prevRotationYaw = lockYaw;
            mc.thePlayer.rotationPitch = mc.thePlayer.prevRotationPitch = lockPitch;
        }
        if (viewBeforeFreelook >= 0) mc.gameSettings.thirdPersonView = viewBeforeFreelook;
        viewBeforeFreelook = -1;
    }

    private void applyFullbright(Apsis a) {
        if (a.fullbright.enabled) {
            if (savedGamma < 0) savedGamma = mc.gameSettings.gammaSetting;
            mc.gameSettings.gammaSetting = (float) a.fullbright.brightness.value * 10f;
        } else if (savedGamma >= 0) {
            mc.gameSettings.gammaSetting = savedGamma;
            savedGamma = -1;
        }
    }

    private void applyTime(Apsis a) {
        if (a.timeChanger.enabled && mc.theWorld != null) mc.theWorld.setWorldTime(a.timeChanger.time());
    }

    /** Clear Glass: edit the glass sprites once the block atlas is built. */
    @SubscribeEvent
    public void onStitched(net.minecraftforge.client.event.TextureStitchEvent.Post e) {
        try { VisualsForge.editGlass(e.map); } catch (RuntimeException ex) { System.err.println("[Apsis] Clear Glass: " + ex); }
    }

    @SubscribeEvent
    public void onGuiOpen(GuiOpenEvent e) {
        Apsis a = Apsis.get();
        if (a == null) return;
        if (e.gui instanceof GuiMainMenu && a.mainMenu.enabled && !ApsisForge.classicMenu) { e.gui = new ApsisTitleGui(); return; }
        if (ApsisForge.classicOnce) {
            // "Classic" links open the vanilla screen once.
            if (e.gui instanceof GuiIngameMenu || e.gui instanceof GuiMultiplayer || e.gui instanceof GuiSelectWorld) ApsisForge.classicOnce = false;
            return;
        }
        if (e.gui instanceof GuiIngameMenu && a.menus.pause()) e.gui = new ApsisMenuGui(new PauseMenu());
        else if (e.gui instanceof GuiMultiplayer && a.menus.servers()) e.gui = new ApsisMenuGui(new ServerMenu());
        else if (e.gui instanceof GuiSelectWorld && a.menus.worlds()) e.gui = new ApsisMenuGui(new WorldMenu());
    }

    @SubscribeEvent
    public void onOverlayPost(RenderGameOverlayEvent.Post e) {
        Apsis a = Apsis.get();
        if (a == null || e.type != RenderGameOverlayEvent.ElementType.ALL) return;
        if (mc.gameSettings.showDebugInfo || mc.currentScreen instanceof ApsisConfigGui) return;
        a.renderHud(render.frame(), ApsisForge.GAME);
    }

    @SubscribeEvent
    public void onOverlayPre(RenderGameOverlayEvent.Pre e) {
        Apsis a = Apsis.get();
        if (a == null || e.type != RenderGameOverlayEvent.ElementType.CROSSHAIRS || !a.crosshair.enabled) return;
        e.setCanceled(true);
        if (mc.gameSettings.thirdPersonView != 0 || mc.gameSettings.showDebugInfo) return;
        a.crosshair.render(render.frame());
    }

    @SubscribeEvent
    public void onMouse(MouseEvent e) {
        Apsis a = Apsis.get();
        if (a == null || mc.currentScreen != null) return;
        if (e.buttonstate && e.button >= 0) a.onClick(e.button);
        if (e.dwheel != 0 && a.zoom.onScroll(e.dwheel)) e.setCanceled(true);
    }

//#if MC>=10800
    @SubscribeEvent
    public void onFov(EntityViewRenderEvent.FOVModifier e) {
        Apsis a = Apsis.get();
        if (a != null) e.setFOV((float) a.zoom.fov(e.getFOV()));
    }
//#else
    // Zoom: see onRenderTick.
//#endif

    @SubscribeEvent
    public void onAttack(AttackEntityEvent e) {
        Apsis a = Apsis.get();
        if (a == null || e.entityPlayer != mc.thePlayer || e.target == null) return;
//#if MC>=10800
        Vec3 eye = mc.thePlayer.getPositionEyes(1f);
        MovingObjectPosition hit = mc.objectMouseOver;
        double dist = hit != null && hit.entityHit == e.target && hit.hitVec != null
            ? eye.distanceTo(hit.hitVec) : eye.distanceTo(new Vec3(e.target.posX, e.target.posY + e.target.height / 2, e.target.posZ));
//#else
        Vec3 eye = mc.thePlayer.getPosition(1f);
        MovingObjectPosition hit = mc.objectMouseOver;
        double dist = hit != null && hit.entityHit == e.target && hit.hitVec != null
            ? eye.distanceTo(hit.hitVec) : eye.distanceTo(Vec3.createVectorHelper(e.target.posX, e.target.posY + e.target.height / 2, e.target.posZ));
//#endif
        boolean fresh = !(e.target instanceof EntityLivingBase) || ((EntityLivingBase) e.target).hurtTime == 0;
        a.onAttack(dist, fresh);
    }
}
