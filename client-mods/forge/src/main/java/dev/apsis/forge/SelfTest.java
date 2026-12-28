package dev.apsis.forge;

import dev.apsis.core.Apsis;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;

/** Developer self-test, only with -Dapsis.selftest: screenshots of menus and HUD, then quit. */
final class SelfTest {
    private SelfTest() {}
    static final boolean ON = System.getProperty("apsis.selftest") != null;
    private static int step, wait;

    private static void shot(Minecraft mc, String name) {
        System.out.println("[Apsis selftest] " + ScreenShotHelper.saveScreenshot(mc.mcDataDir, "selftest-" + name + ".png",
            mc.displayWidth, mc.displayHeight, mc.getFramebuffer()).getUnformattedText());
    }

    private static String before = "";
    private static void log(String s) { System.out.println("[Apsis selftest] " + s); }
    private static String name(Minecraft mc) { return mc.currentScreen == null ? "none" : mc.currentScreen.getClass().getSimpleName(); }

    // Steps wait until the test world's server has caught up.
    private static boolean asked;
    private static volatile boolean answered;
    static boolean ready() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.getIntegratedServer() == null || !mc.isIntegratedServerRunning() || mc.thePlayer == null) return true;
        if (mc.isGamePaused()) return true; // a paused world has nothing to catch up on, and runs no jobs
        if (!asked) { asked = true; answered = false; onServer(mc, new Runnable() { public void run() { answered = true; } }); }
        return answered;
    }
    static void next() { asked = false; }
    private static boolean after(int ticks) {
        if (!ready() || ++wait < ticks) return false;
        wait = 0;
        next();
        return true;
    }

    /** Runs a job on the integrated server's own thread. */
    static void onServer(Minecraft mc, Runnable job) {
        //#if MC>=10800
        mc.getIntegratedServer().addScheduledTask(job);
        //#else
        JOBS.add(job);
        //#endif
    }
    //#if MC<10800
    private static final java.util.Queue<Runnable> JOBS = new java.util.concurrent.ConcurrentLinkedQueue<Runnable>();
    public static final class ServerJobs {
        @net.minecraftforge.fml.common.eventhandler.SubscribeEvent
        public void onServerTick(net.minecraftforge.fml.common.gameevent.TickEvent.ServerTickEvent e) {
            for (Runnable r = JOBS.poll(); r != null; r = JOBS.poll()) r.run();
        }
    }
    //#endif
    static EntityPlayerMP player(net.minecraft.server.MinecraftServer s) {
        //#if MC>=10800
        return s.getConfigurationManager().getPlayerList().get(0);
        //#else
        return (EntityPlayerMP) s.getConfigurationManager().playerEntityList.get(0);
        //#endif
    }
    static void noPickup(net.minecraft.entity.item.EntityItem it) {
        //#if MC>=10800
        it.setInfinitePickupDelay();
        //#else
        it.delayBeforeCanPickup = 32000;
        //#endif
    }
    private static void still(net.minecraft.entity.EntityLiving e) {
        //#if MC>=10800
        e.setNoAI(true);
        //#else
        e.addPotionEffect(new PotionEffect(Potion.moveSlowdown.id, 100000, 100));
        //#endif
    }
    private static boolean hitboxSwitch(Minecraft mc) {
        //#if MC>=10800
        return mc.getRenderManager().isDebugBoundingBox();
        //#else
        return net.minecraft.client.renderer.entity.RenderManager.debugBoundingBox;
        //#endif
    }

    static void tick(final Minecraft mc) {
        if (!ON) return;
        Apsis a = Apsis.get();
        switch (step) {
            case 0: if (mc.currentScreen instanceof ApsisTitleGui && after(60)) { shot(mc, "1-title"); step++; } break;
            case 1: if (after(5)) { mc.displayGuiScreen(new ApsisConfigGui(mc.currentScreen)); step++; } break;
            case 2:
                if (after(20)) {
                    shot(mc, "2-menu");
                    mc.displayGuiScreen(null);
                    mc.launchIntegratedServer("apsis-selftest", "Apsis Self-test",
                        new WorldSettings(4242L, WorldSettings.GameType.SURVIVAL, true, false, WorldType.DEFAULT));
                    step++;
                }
                break;
            case 3:
                if (mc.thePlayer != null && mc.currentScreen == null && mc.getIntegratedServer() != null && after(60)) {
                    onServer(mc, new Runnable() {
                        public void run() {
                            EntityPlayerMP p = player(mc.getIntegratedServer());
                            p.setCurrentItemOrArmor(4, new ItemStack(Items.diamond_helmet));
                            ItemStack chest = new ItemStack(Items.iron_chestplate);
                            chest.setItemDamage(120);
                            p.setCurrentItemOrArmor(3, chest);
                            p.setCurrentItemOrArmor(1, new ItemStack(Items.diamond_boots));
                            p.setCurrentItemOrArmor(0, new ItemStack(Items.diamond_sword));
                            p.addPotionEffect(new PotionEffect(Potion.moveSpeed.id, 2400, 1));
                            p.addPotionEffect(new PotionEffect(Potion.damageBoost.id, 900, 0));
                        }
                    });
                    a.reach.setEnabled(true); a.comboHud.setEnabled(true); a.crosshair.setEnabled(true);
                    step++;
                }
                break;
            case 4: if (after(60)) { shot(mc, "3-hud"); a.onClick(0); mc.displayGuiScreen(new ApsisConfigGui(null)); step++; } break;
            case 5: if (after(20)) { shot(mc, "4-ingame-menu"); ((ApsisConfigGui) mc.currentScreen).ui().setLayout(true); step++; } break;
            case 6: if (after(20)) { shot(mc, "5-layout"); mc.displayGuiScreen(new net.minecraft.client.gui.GuiIngameMenu()); step++; } break;
            case 7: if (after(20)) { log("pause screen = " + name(mc)); shot(mc, "6-pause"); mc.displayGuiScreen(new ApsisMenuGui(new dev.apsis.core.ServerMenu())); step++; } break;
            case 8: if (after(80)) { shot(mc, "7-servers"); mc.displayGuiScreen(new ApsisMenuGui(new dev.apsis.core.WorldMenu())); step++; } break;
            case 9: if (after(30)) { log("worlds listed: " + ApsisForge.GAME.worlds().size()); shot(mc, "8-worlds"); ApsisForge.GAME.openOptions(); step++; } break;
            case 10: if (after(20)) { shot(mc, "9-options"); mc.displayGuiScreen(new net.minecraft.client.gui.GuiVideoSettings(mc.currentScreen, mc.gameSettings)); step++; } break;
            case 11: if (after(20)) { shot(mc, "10-video"); ApsisForge.GAME.openResourcePacks(); step++; } break;
            case 12: if (after(20)) { shot(mc, "11-packs"); ApsisConfigGui c = new ApsisConfigGui(null); c.ui().setTab(dev.apsis.core.Module.Category.PERFORMANCE); mc.displayGuiScreen(c); step++; } break;
            case 13:
                if (after(20)) {
                    shot(mc, "12-performance");
                    before = ApsisForge.GAME.readOptions(ApsisForge.GAME.competitivePreset(8).keySet()).toString();
                    a.competitive.setEnabled(true);
                    step++;
                }
                break;
            case 14:
                if (after(10)) {
                    log("competitive on: " + ApsisForge.GAME.readOptions(ApsisForge.GAME.competitivePreset(8).keySet()) + " status=" + a.competitive.status);
                    ((ApsisConfigGui) mc.currentScreen).ui().select(a.competitive);
                    step++;
                }
                break;
            case 15: if (after(10)) { shot(mc, "13-competitive"); a.competitive.setEnabled(false); step++; } break;
            case 16:
                if (after(10)) {
                    String now = ApsisForge.GAME.readOptions(ApsisForge.GAME.competitivePreset(8).keySet()).toString();
                    log("competitive restored: " + (now.equals(before) ? "yes" : "NO before=" + before + " after=" + now));
                    step++;
                }
                break;
            case 17:
                if (after(10)) {
                    mc.displayGuiScreen(null);
                    onServer(mc, new Runnable() {
                        public void run() {
                            EntityPlayerMP p = player(mc.getIntegratedServer());
                            net.minecraft.world.World w = p.worldObj;
                            p.playerNetServerHandler.setPlayerLocation(p.posX, p.posY, p.posZ, 0, 15);
                            double x = p.posX, y = p.posY, z = p.posZ;
                            net.minecraft.entity.passive.EntityPig pig = new net.minecraft.entity.passive.EntityPig(w);
                            pig.setPosition(x - 1.6, y, z + 4.5); still(pig); w.spawnEntityInWorld(pig);
                            //#if MC>=10800
                            w.spawnEntityInWorld(new net.minecraft.entity.item.EntityArmorStand(w, x + 1.6, y, z + 4.5));
                            //#endif
                            net.minecraft.entity.item.EntityItem it = new net.minecraft.entity.item.EntityItem(w, x, y + 0.2, z + 3, new ItemStack(Items.diamond));
                            noPickup(it); it.motionX = it.motionY = it.motionZ = 0; w.spawnEntityInWorld(it);
                            w.spawnEntityInWorld(new net.minecraft.entity.item.EntityXPOrb(w, x - 0.7, y + 0.3, z + 2.5, 7));
                            net.minecraft.entity.projectile.EntityArrow ar = new net.minecraft.entity.projectile.EntityArrow(w, x + 0.7, y + 1.2, z + 2.5);
                            w.spawnEntityInWorld(ar);
                        }
                    });
                    a.hitboxes.setEnabled(true);
                    a.hitboxes.color.argb = 0xFFFFC46B; a.hitboxes.color.chroma = false;
                    step++;
                }
                break;
            case 18: if (after(40)) { log("hitbox switch = " + hitboxSwitch(mc)); shot(mc, "14-hitboxes"); a.hitboxes.mobs.value = false; a.hitboxes.other.value = false; step++; } break;
            case 19: if (after(10)) { shot(mc, "15-hitboxes-filtered"); a.hitboxes.mobs.value = true; a.hitboxes.other.value = true; step++; } break;
            case 20:
                if (after(10)) {
                    ApsisConfigGui c = new ApsisConfigGui(null);
                    c.ui().setTab(dev.apsis.core.Module.Category.GAMEPLAY);
                    c.ui().listen(a.hitboxes);
                    mc.displayGuiScreen(c);
                    step++;
                }
                break;
            case 21:
                if (after(15)) {
                    shot(mc, "16-keybind-listen");
                    ApsisConfigGui c = (ApsisConfigGui) mc.currentScreen;
                    c.ui().captureKey(ApsisForge.GAME.bindCode(dev.apsis.core.Bind.C));
                    log("hitboxes key = " + a.hitboxes.keybind.label(ApsisForge.GAME) + ", shared with " + a.keyUsers(a.hitboxes.keybind.code(ApsisForge.GAME), a.hitboxes, ApsisForge.GAME).size() + " other module(s)");
                    c.ui().listen(a.zoom);
                    c.ui().captureKey(ApsisForge.GAME.mouseCode(3));
                    log("zoom key = " + a.zoom.key.label(ApsisForge.GAME) + " (" + a.zoom.key.code(ApsisForge.GAME) + ")");
                    step++;
                }
                break;
            case 22: if (after(10)) { shot(mc, "17-keybinds"); a.openOnSpotify = true; mc.displayGuiScreen(new ApsisConfigGui(null)); step++; } break;
            case 23: if (after(30)) { shot(mc, "18-spotify-liked"); ((ApsisConfigGui) mc.currentScreen).ui().searchFor("daft punk"); step++; } break;
            case 24: if (after(40)) { log("search results: " + a.nowPlaying.searchResults().size()); shot(mc, "19-spotify-search"); ((ApsisConfigGui) mc.currentScreen).ui().setTab(dev.apsis.core.Module.Category.FRIENDS); step = 60; } break;
            case 60: if (after(20)) { log("friends listed: " + a.friends.friends.size()); shot(mc, "19a-friends"); ((ApsisConfigGui) mc.currentScreen).ui().openChatForTest("demo-1"); step++; } break;
            case 61: if (after(20)) { log("messages shown: " + a.friends.messages.size()); shot(mc, "19b-friends-chat"); mc.displayGuiScreen(null); step = 300; } break;
            // Gadgets: everything on, low hearts and worn boots; then Snap Look from the front.
            case 300: if (after(20)) {
                    onServer(mc, new Runnable() { public void run() {
                        EntityPlayerMP p = player(mc.getIntegratedServer());
                        p.inventory.addItemStackToInventory(new ItemStack(Items.arrow, 37));
                        p.inventory.addItemStackToInventory(new ItemStack(Items.ender_pearl, 5));
                        p.inventory.addItemStackToInventory(new ItemStack(Items.golden_apple, 3));
                        p.inventory.addItemStackToInventory(new ItemStack(Items.potionitem, 1, 16421));
                        p.addExperience(500);
                        p.playerNetServerHandler.setPlayerLocation(p.posX, p.posY, p.posZ, 200, 60);
                        p.setHealth(4f);
                        ItemStack b = p.inventory.armorItemInSlot(0);
                        if (b != null) b.setItemDamage(b.getMaxDamage() - 12);
                    } });
                    a.hitboxes.setEnabled(false);
                    for (dev.apsis.core.Module m : new dev.apsis.core.Module[] {a.compass, a.speed, a.session, a.clock, a.dayCounter, a.stopwatch, a.itemCounter, a.experience, a.blockInfo, a.durability, a.mouseStrokes, a.lowHealth, a.bouncingLogo, a.snapLook}) m.setEnabled(true);
                    a.stopwatch.press();
                    a.timeChanger.setEnabled(false); a.lowHealth.hearts.value = 9; // hearts grow back during the test
                    step++; } break;
            case 301: if (after(60)) {
                    dev.apsis.core.Game g = ApsisForge.GAME;
                    dev.apsis.core.Game.Item ar = g.count(dev.apsis.core.Game.Kind.ARROW), pe = g.count(dev.apsis.core.Game.Kind.PEARL), po = g.count(dev.apsis.core.Game.Kind.SPLASH_POTION);
                    log("gadgets: health=" + g.health() + " xp=" + g.xpLevel() + "/" + g.xpProgress() + "/" + g.xpNeeded() + " time=" + g.worldTime() + " pitch=" + g.pitch()
                        + " arrows=" + (ar == null ? 0 : ar.count) + " pearls=" + (pe == null ? 0 : pe.count) + " splash=" + (po == null ? 0 : po.count) + " block=" + java.util.Arrays.toString(g.lookingAt()) + " stopwatch=" + a.stopwatch.elapsed());
                    shot(mc, "19c-gadgets");
                    a.snapLook.enabled = false; a.snapLook.hold(g, true); step++; } break;
            case 302: if (after(10)) {
                    log("snap look: perspective=" + ApsisForge.GAME.perspective());
                    shot(mc, "19d-snaplook"); a.snapLook.hold(ApsisForge.GAME, false);
                    log("snap look released: perspective=" + ApsisForge.GAME.perspective());
                    for (dev.apsis.core.Module m : new dev.apsis.core.Module[] {a.compass, a.speed, a.session, a.clock, a.dayCounter, a.stopwatch, a.itemCounter, a.experience, a.blockInfo, a.durability, a.mouseStrokes, a.lowHealth, a.bouncingLogo}) m.setEnabled(false); a.lowHealth.hearts.value = 3;
                    onServer(mc, new Runnable() { public void run() {
                        EntityPlayerMP p = player(mc.getIntegratedServer());
                        p.setHealth(20f);
                        p.playerNetServerHandler.setPlayerLocation(p.posX, p.posY, p.posZ, 0, 15);
                    } });
                    step = 100; } break;
            case 25:
                if (after(10)) {
                    a.hitboxes.setEnabled(false);
                    a.hitboxes.keybind.code = null;
                    a.zoom.key.code = null;
                    step++;
                }
                break;
            case 26:
                if (after(10)) {
                    a.reach.setEnabled(false); a.comboHud.setEnabled(false); a.crosshair.setEnabled(false);
                    a.save();
                    System.out.println("[Apsis selftest] done");
                    mc.shutdown();
                    step++;
                }
                break;
            // Discord: Voice HUD in game, the Discord tab, then mute + a volume change through the launcher.
            case 100: if (after(60)) {
                    dev.apsis.core.DiscordState d = a.discord;
                    log("discord: connection=" + d.connection + " voice=" + d.voice + " channel=" + d.channel + " members=" + d.members.size() + " speaking=" + d.speakingCount());
                    shot(mc, "20-discord-hud"); a.openOnDiscord = true; mc.displayGuiScreen(new ApsisConfigGui(null)); step++; } break;
            case 101: if (after(30)) {
                    shot(mc, "21-discord-tab");
                    a.discord.toggleMute();
                    for (dev.apsis.core.DiscordState.Member m : a.discord.members) if (!m.self) { a.discord.setVolume(m, 150); break; }
                    step++; } break;
            case 102: if (after(50)) {
                    dev.apsis.core.DiscordState d = a.discord;
                    String vol = "";
                    for (dev.apsis.core.DiscordState.Member m : d.members) if (!m.self) { vol = m.name + "=" + m.volume; break; }
                    log("discord after mute: selfMute=" + d.selfMute + " volume " + vol);
                    shot(mc, "22-discord-muted"); mc.displayGuiScreen(null); step = 200; } break;
            case 200: if (ExtrasSelfTest.tick(mc)) step = 25; break;
            default: break;
        }
    }
}
