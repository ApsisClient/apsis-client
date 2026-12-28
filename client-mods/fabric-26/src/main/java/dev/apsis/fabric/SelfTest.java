package dev.apsis.fabric;

import dev.apsis.core.Apsis;
import dev.apsis.fabric.mixin.CreateWorldScreenInvoker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Developer self-test, only active with -Dapsis.selftest: walks through the menus and a fresh
 * world, saving screenshots named selftest-*.png, then quits. Never runs in normal play.
 */
public final class SelfTest {
    private SelfTest() {}
    public static final boolean ON = System.getProperty("apsis.selftest") != null;
    private static int step, wait;

    private static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, "selftest-" + name + ".png", mc.gameRenderer.mainRenderTarget(), 1,
            c -> System.out.println("[Apsis selftest] " + c.getString()));
    }

    private static String before = "";
    private static void log(String s) { System.out.println("[Apsis selftest] " + s); }
    private static String name(Minecraft mc) { return mc.gui.screen() == null ? "none" : mc.gui.screen().getClass().getSimpleName(); }

    // Steps wait for a quiet moment: no loading overlay, and the test world's server has caught up.
    private static boolean asked;
    private static volatile boolean answered;
    static boolean ready() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.overlay() != null) return false;
        if (mc.getSingleplayerServer() == null) return true;
        if (!asked) { asked = true; answered = false; mc.getSingleplayerServer().execute(() -> answered = true); }
        return answered;
    }
    static void next() { asked = false; }

    private static boolean after(int ticks) {
        if (!ready() || ++wait < ticks) return false;
        wait = 0;
        next();
        return true;
    }

    public static void tick(Minecraft mc) {
        if (!ON) return;
        Apsis a = Apsis.get();
        switch (step) {
            case 0: if (mc.gui.screen() instanceof ApsisTitleScreen && after(60)) { shot(mc, "1-title"); step++; } break;
            case 1: if (after(5)) { mc.gui.setScreen(new ApsisConfigScreen(mc.gui.screen())); step++; } break;
            case 2: if (after(20)) { shot(mc, "2-menu"); mc.gui.setScreen(new ApsisTitleScreen()); step++; } break;
            case 3: if (after(10)) { CreateWorldScreen.openFresh(mc, () -> mc.gui.setScreen(new ApsisTitleScreen())); step++; } break;
            case 4:
                if (mc.gui.screen() instanceof CreateWorldScreen && after(20)) { ((CreateWorldScreenInvoker) mc.gui.screen()).apsis$create(); step++; }
                break;
            case 5:
                if (mc.player != null && mc.gui.screen() == null && mc.getSingleplayerServer() != null && after(60)) {
                    mc.getSingleplayerServer().execute(() -> {
                        ServerPlayer p = mc.getSingleplayerServer().getPlayerList().getPlayers().get(0);
                        p.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
                        ItemStack chest = new ItemStack(Items.IRON_CHESTPLATE);
                        chest.setDamageValue(120);
                        p.setItemSlot(EquipmentSlot.CHEST, chest);
                        p.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
                        p.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
                        p.addEffect(new MobEffectInstance(MobEffects.SPEED, 2400, 1, false, false, true));
                        p.addEffect(new MobEffectInstance(MobEffects.STRENGTH, 900, 0, false, false, true));
                    });
                    a.reach.setEnabled(true); a.hitColor.setEnabled(true);
                    a.comboHud.setEnabled(true);
                    a.crosshair.setEnabled(true);
                    a.timeChanger.setEnabled(true);
                    step++;
                }
                break;
            case 6: if (after(60)) { shot(mc, "3-hud"); a.onClick(0); mc.gui.setScreen(new ApsisConfigScreen(null)); step++; } break;
            case 7: if (after(20)) { shot(mc, "4-ingame-menu"); ((ApsisConfigScreen) mc.gui.screen()).ui().setLayout(true); step++; } break;
            case 8: if (after(20)) { shot(mc, "5-layout"); mc.gui.setScreen(new net.minecraft.client.gui.screens.PauseScreen(true)); step++; } break;
            case 9: if (after(20)) { log("pause screen = " + name(mc)); shot(mc, "6-pause"); mc.gui.setScreen(new ApsisMenuScreen(new dev.apsis.core.ServerMenu())); step++; } break;
            case 10: if (after(80)) { shot(mc, "7-servers"); mc.getSingleplayerServer().execute(() -> mc.getSingleplayerServer().saveEverything(true, true, true)); /* a new world has no level.dat until saved */ mc.gui.setScreen(new ApsisMenuScreen(new dev.apsis.core.WorldMenu())); step++; } break;
            case 11: if (after(30)) { log("worlds listed: " + (ApsisFabric.GAME.worlds() == null ? "loading" : ApsisFabric.GAME.worlds().size())); shot(mc, "8-worlds"); ApsisFabric.GAME.openOptions(); step++; } break;
            case 12: if (after(20)) { shot(mc, "9-options"); mc.gui.setScreen(new net.minecraft.client.gui.screens.options.VideoSettingsScreen(mc.gui.screen(), mc, mc.options)); step++; } break;
            case 13: if (after(20)) { shot(mc, "10-video"); ApsisFabric.GAME.openResourcePacks(); step++; } break;
            case 14: if (after(20)) { shot(mc, "11-packs"); ApsisConfigScreen c = new ApsisConfigScreen(null); c.ui().setTab(dev.apsis.core.Module.Category.PERFORMANCE); mc.gui.setScreen(c); step++; } break;
            case 15:
                if (after(20)) {
                    shot(mc, "12-performance");
                    before = OptionMap.read(OptionMap.preset(8).keySet()).toString();
                    a.competitive.setEnabled(true);
                    step++;
                }
                break;
            case 16:
                if (after(10)) {
                    log("competitive on: " + OptionMap.read(OptionMap.preset(8).keySet()) + " status=" + a.competitive.status);
                    ((ApsisConfigScreen) mc.gui.screen()).ui().select(a.competitive);
                    step++;
                }
                break;
            case 17: if (after(10)) { shot(mc, "13-competitive"); a.competitive.setEnabled(false); step++; } break;
            case 18:
                if (after(10)) {
                    String now = OptionMap.read(OptionMap.preset(8).keySet()).toString();
                    log("competitive restored: " + (now.equals(before) ? "yes" : "NO before=" + before + " after=" + now));
                    step++;
                }
                break;
            case 19:
                if (after(10)) {
                    // Hitboxes: a pig, an armor stand, a dropped item, an XP orb and a snowball in view.
                    mc.gui.setScreen(null);
                    mc.getSingleplayerServer().execute(() -> {
                        ServerPlayer p = mc.getSingleplayerServer().getPlayerList().getPlayers().get(0);
                        net.minecraft.server.level.ServerLevel lv = mc.getSingleplayerServer().overworld();
                        p.setYRot(0); p.setXRot(15);
                        p.connection.teleport(p.getX(), p.getY(), p.getZ(), 0, 15);
                        double x = p.getX(), y = p.getY(), z = p.getZ();
                        net.minecraft.world.entity.Mob pig = (net.minecraft.world.entity.Mob) net.minecraft.world.entity.EntityTypes.PIG.create(lv, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                        pig.setPos(x - 1.6, y, z + 4.5); pig.setNoAi(true); lv.addFreshEntity(pig);
                        net.minecraft.world.entity.decoration.ArmorStand st = net.minecraft.world.entity.EntityTypes.ARMOR_STAND.create(lv, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                        st.setPos(x + 1.6, y, z + 4.5); lv.addFreshEntity(st);
                        net.minecraft.world.entity.item.ItemEntity it = new net.minecraft.world.entity.item.ItemEntity(lv, x, y + 0.2, z + 3, new ItemStack(Items.DIAMOND));
                        it.setNoGravity(true); it.setDeltaMovement(0, 0, 0); it.setPickUpDelay(32767); lv.addFreshEntity(it);
                        net.minecraft.world.entity.ExperienceOrb xp = new net.minecraft.world.entity.ExperienceOrb(lv, x - 0.7, y + 0.3, z + 2.5, 7);
                        xp.setNoGravity(true); xp.setDeltaMovement(0, 0, 0); lv.addFreshEntity(xp);
                        net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball sb = new net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball(lv, x + 0.7, y + 1.2, z + 2.5, new ItemStack(Items.SNOWBALL));
                        sb.setNoGravity(true); sb.setDeltaMovement(0, 0, 0); lv.addFreshEntity(sb);
                    });
                    a.hitboxes.setEnabled(true);
                    a.hitboxes.color.argb = 0xFFFFC46B; a.hitboxes.color.chroma = false;
                    step++;
                }
                break;
            case 20: if (after(40)) { shot(mc, "14-hitboxes"); a.hitboxes.mobs.value = false; a.hitboxes.other.value = false; step++; } break;
            case 21: if (after(10)) { shot(mc, "15-hitboxes-filtered"); a.hitboxes.mobs.value = true; a.hitboxes.other.value = true; step++; } break;
            case 22:
                if (after(10)) {
                    ApsisConfigScreen c = new ApsisConfigScreen(null);
                    c.ui().setTab(dev.apsis.core.Module.Category.GAMEPLAY);
                    c.ui().listen(a.hitboxes);
                    mc.gui.setScreen(c);
                    step++;
                }
                break;
            case 23:
                if (after(15)) {
                    shot(mc, "16-keybind-listen");
                    ApsisConfigScreen c = (ApsisConfigScreen) mc.gui.screen();
                    // C is Zoom's key: the box should report the clash.
                    c.ui().captureKey(ApsisFabric.GAME.bindCode(dev.apsis.core.Bind.C));
                    log("hitboxes key = " + a.hitboxes.keybind.label(ApsisFabric.GAME) + ", shared with " + a.keyUsers(a.hitboxes.keybind.code(ApsisFabric.GAME), a.hitboxes, ApsisFabric.GAME).size() + " other module(s)");
                    c.ui().listen(a.zoom);
                    c.ui().captureKey(ApsisFabric.GAME.mouseCode(3));
                    log("zoom key = " + a.zoom.key.label(ApsisFabric.GAME) + " (" + a.zoom.key.code(ApsisFabric.GAME) + ")");
                    step++;
                }
                break;
            case 24: if (after(10)) { shot(mc, "17-keybinds"); a.openOnSpotify = true; mc.gui.setScreen(new ApsisConfigScreen(null)); step++; } break;
            case 25: if (after(30)) { shot(mc, "18-spotify-liked"); ((ApsisConfigScreen) mc.gui.screen()).ui().searchFor("daft punk"); step++; } break;
            case 26: if (after(40)) { log("search results: " + a.nowPlaying.searchResults().size()); shot(mc, "19-spotify-search"); ((ApsisConfigScreen) mc.gui.screen()).ui().setTab(dev.apsis.core.Module.Category.FRIENDS); step = 60; } break;
            case 60: if (after(20)) { log("friends listed: " + a.friends.friends.size()); shot(mc, "19a-friends"); ((ApsisConfigScreen) mc.gui.screen()).ui().openChatForTest("demo-1"); step++; } break;
            case 61: if (after(20)) { log("messages shown: " + a.friends.messages.size()); shot(mc, "19b-friends-chat"); mc.gui.setScreen(null); step = 300; } break;
            // Gadgets: everything on, low hearts and worn boots; then Snap Look from the front.
            case 300: if (after(20)) {
                    mc.getSingleplayerServer().execute(() -> {
                        net.minecraft.server.MinecraftServer sv = mc.getSingleplayerServer();
                        for (String c : new String[] {"give @a arrow 37", "give @a ender_pearl 5", "give @a golden_apple 3", "give @a splash_potion 2", "xp add @a 500 points", "execute as @a at @s run tp @s ~ ~ ~ 200 60"}) ExtrasSelfTest.cmd(sv, c);
                        sv.getPlayerList().getPlayers().forEach(p -> { p.setHealth(4f); net.minecraft.world.item.ItemStack b = p.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.FEET); b.setDamageValue(b.getMaxDamage() - 12); });
                    });
                    a.hitboxes.setEnabled(false);
                    for (dev.apsis.core.Module m : new dev.apsis.core.Module[] {a.compass, a.speed, a.session, a.clock, a.dayCounter, a.stopwatch, a.itemCounter, a.experience, a.blockInfo, a.durability, a.mouseStrokes, a.lowHealth, a.bouncingLogo, a.snapLook}) m.setEnabled(true);
                    a.stopwatch.press();
                    a.timeChanger.setEnabled(false); a.lowHealth.hearts.value = 9; // hearts grow back during the test
                    step++; } break;
            case 301: if (after(60)) {
                    dev.apsis.core.Game g = ApsisFabric.GAME;
                    dev.apsis.core.Game.Item ar = g.count(dev.apsis.core.Game.Kind.ARROW), pe = g.count(dev.apsis.core.Game.Kind.PEARL), po = g.count(dev.apsis.core.Game.Kind.SPLASH_POTION);
                    log("gadgets: health=" + g.health() + " xp=" + g.xpLevel() + "/" + g.xpProgress() + "/" + g.xpNeeded() + " time=" + g.worldTime() + " pitch=" + g.pitch()
                        + " arrows=" + (ar == null ? 0 : ar.count) + " pearls=" + (pe == null ? 0 : pe.count) + " splash=" + (po == null ? 0 : po.count) + " block=" + java.util.Arrays.toString(g.lookingAt()) + " stopwatch=" + a.stopwatch.elapsed());
                    shot(mc, "19c-gadgets");
                    a.snapLook.enabled = false; a.snapLook.hold(g, true); step++; } break;
            case 302: if (after(10)) {
                    log("snap look: perspective=" + ApsisFabric.GAME.perspective());
                    shot(mc, "19d-snaplook"); a.snapLook.hold(ApsisFabric.GAME, false);
                    log("snap look released: perspective=" + ApsisFabric.GAME.perspective());
                    for (dev.apsis.core.Module m : new dev.apsis.core.Module[] {a.compass, a.speed, a.session, a.clock, a.dayCounter, a.stopwatch, a.itemCounter, a.experience, a.blockInfo, a.durability, a.mouseStrokes, a.lowHealth, a.bouncingLogo}) m.setEnabled(false); a.lowHealth.hearts.value = 3; a.timeChanger.setEnabled(true);
                    mc.getSingleplayerServer().execute(() -> { ExtrasSelfTest.cmd(mc.getSingleplayerServer(), "execute as @a at @s run tp @s ~ ~ ~ 0 15"); mc.getSingleplayerServer().getPlayerList().getPlayers().forEach(p -> p.setHealth(20f)); });
                    step = 100; } break;
            case 27:
                if (after(10)) {
                    a.hitboxes.setEnabled(false);
                    a.hitboxes.keybind.code = null;
                    a.zoom.key.code = null;
                    step++;
                }
                break;
            case 28:
                if (after(20)) {
                    a.reach.setEnabled(false); a.hitColor.setEnabled(false); a.comboHud.setEnabled(false); a.crosshair.setEnabled(false); a.timeChanger.setEnabled(false);
                    a.save();
                    System.out.println("[Apsis selftest] done");
                    mc.stop();
                    step++;
                }
                break;
            // Discord: Voice HUD in game, the Discord tab, then mute + a volume change through the launcher.
            case 100: if (after(60)) {
                    dev.apsis.core.DiscordState d = a.discord;
                    log("discord: connection=" + d.connection + " voice=" + d.voice + " channel=" + d.channel + " members=" + d.members.size() + " speaking=" + d.speakingCount());
                    shot(mc, "20-discord-hud"); a.openOnDiscord = true; mc.gui.setScreen(new ApsisConfigScreen(null)); step++; } break;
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
                    shot(mc, "22-discord-muted"); mc.gui.setScreen(null); step = 200; } break;
            case 200: if (ExtrasSelfTest.tick(mc, SelfTest::shot)) step = 27; break;
            default: break;
        }
    }
}
