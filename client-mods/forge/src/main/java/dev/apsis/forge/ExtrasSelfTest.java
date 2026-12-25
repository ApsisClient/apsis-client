package dev.apsis.forge;

import dev.apsis.core.Apsis;
import dev.apsis.core.Extras;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChatComponentText;
import net.minecraft.world.World;
import net.minecraft.world.storage.MapData;

/** Self-test steps for the map preview, world modules, chat tweaks and Discord chat (1.8.9). */
final class ExtrasSelfTest {
    private ExtrasSelfTest() {}
    private static int step, wait;
    private static ItemStack map;
    private static boolean after(int t) {
        if (!SelfTest.ready() || ++wait < t) return false;
        wait = 0;
        SelfTest.next();
        return true;
    }
    private static void log(String s) { System.out.println("[Apsis selftest] " + s); }

    private static void shot(Minecraft mc, String name) {
        System.out.println("[Apsis selftest] " + net.minecraft.util.ScreenShotHelper.saveScreenshot(mc.mcDataDir, "selftest-" + name + ".png",
            mc.displayWidth, mc.displayHeight, mc.getFramebuffer()).getUnformattedText());
    }

    private static void cmd(MinecraftServer s, String c) { s.getCommandManager().executeCommand(s, c); }

    private static void server(final Minecraft mc, final java.util.function.Consumer<EntityPlayerMP> job) {
        final MinecraftServer s = mc.getIntegratedServer();
        SelfTest.onServer(mc, new Runnable() { public void run() { job.accept(SelfTest.player(s)); } });
    }

    private static int keyFor(char c) {
        switch (c) {
            case ' ': return org.lwjgl.input.Keyboard.KEY_SPACE;
            case '/': return org.lwjgl.input.Keyboard.KEY_SLASH;
            case '_': return org.lwjgl.input.Keyboard.KEY_MINUS;
            default: return org.lwjgl.input.Keyboard.getKeyIndex(String.valueOf(Character.toUpperCase(c)));
        }
    }

    /** Returns true when finished. */
    static boolean tick(final Minecraft mc) {
        final Apsis a = Apsis.get();
        final MinecraftServer s = mc.getIntegratedServer();
        switch (step) {
            case 0:
                if (!after(10)) return false;
                mc.displayGuiScreen(null);
                server(mc, p -> {
                    World w = p.worldObj;
                    p.playerNetServerHandler.setPlayerLocation(p.posX, p.posY, p.posZ, 0, 32);
                    int id = w.getUniqueDataId("map");
                    String key = "map_" + id;
                    MapData d = new MapData(key);
                    d.scale = 0;
                    //#if MC>=10800
                    d.calculateMapCenter(p.posX, p.posZ, 0);
                    //#else
                    d.xCenter = (int) p.posX; d.zCenter = (int) p.posZ;
                    //#endif
                    d.markDirty();
                    w.setItemData(key, d);
                    ItemStack m = new ItemStack(Items.filled_map, 1, id);
                    p.inventory.setInventorySlotContents(1, m);
                    p.inventory.currentItem = 1;
                    cmd(s, "time set 6000");
                    cmd(s, "weather clear");
                });
                mc.thePlayer.inventory.currentItem = 1;
                a.tooltips.setEnabled(true);
                step++;
                return false;
            case 1:
                // Holding the map fills it in.
                if (!after(100)) return false;
                map = mc.thePlayer.inventory.getStackInSlot(1);
                GuiInventory inv = new GuiInventory(mc.thePlayer);
                mc.displayGuiScreen(inv);
                ExtrasForge.testStack = map;
                ExtrasForge.testX = (inv.width - 176) / 2 + 8 + 18 + 8;
                ExtrasForge.testY = (inv.height - 166) / 2 + 142 + 8;
                step++;
                return false;
            case 2:
                if (!after(15)) return false;
                shot(mc, "24-map-tooltip");
                ExtrasForge.testStack = null;
                mc.displayGuiScreen(null);
                mc.thePlayer.inventory.currentItem = 4;
                server(mc, p -> {
                    p.inventory.currentItem = 4;
                    World w = p.worldObj;
                    double x = p.posX, y = p.posY, z = p.posZ;
                    net.minecraft.entity.item.EntityTNTPrimed t1 = new net.minecraft.entity.item.EntityTNTPrimed(w, x + 1.5, y, z + 5, null);
                    t1.fuse = 100; w.spawnEntityInWorld(t1);
                    net.minecraft.entity.item.EntityTNTPrimed t2 = new net.minecraft.entity.item.EntityTNTPrimed(w, x - 2, y, z + 7, null);
                    t2.fuse = 40; w.spawnEntityInWorld(t2);
                    net.minecraft.item.Item[] items = {Items.diamond, Items.gold_ingot, Items.redstone};
                    for (int i = 0; i < 3; i++) {
                        net.minecraft.entity.item.EntityItem it = new net.minecraft.entity.item.EntityItem(w, x + (i - 1) * 0.8, y + 0.6, z + 3.2, new ItemStack(items[i]));
                        SelfTest.noPickup(it); it.motionX = it.motionY = it.motionZ = 0; w.spawnEntityInWorld(it);
                    }
                    cmd(s, "scoreboard objectives add apsis dummy Apsis Test");
                    cmd(s, "scoreboard objectives setdisplay sidebar apsis");
                    cmd(s, "scoreboard players set Kills apsis 12");
                    cmd(s, "scoreboard players set Beds apsis 3");
                    cmd(s, "scoreboard players set Coins apsis 1450");
                });
                Extras.Waypoint wp = a.waypoints.addHere(ApsisForge.GAME);
                if (wp != null) { wp.z += 14; wp.x += 4; wp.name = "Base"; }
                a.waypoints.setEnabled(true);
                a.tntTimer.setEnabled(true);
                a.blockOutline.setEnabled(true);
                a.blockOutline.fill.value = true;
                a.blockOutline.thickness.value = 3;
                a.itemPhysics.setEnabled(true);
                a.scoreboard.setEnabled(true);
                a.bossBar.setEnabled(true);
                a.chatTweaks.setEnabled(true);
                a.chatTweaks.timestamps.value = true;
                a.chatTweaks.transparent.value = true;
                step++;
                return false;
            case 3:
                if (!after(20)) return false;
                server(mc, p -> {
                    for (int i = 0; i < 3; i++) p.addChatMessage(new ChatComponentText("Join the party at spawn!"));
                    p.addChatMessage(new ChatComponentText("Apsis self-test line"));
                    p.addChatMessage(new ChatComponentText("1st Killer - Alex - 7"));
                });
                step++;
                return false;
            case 4:
                if (!after(50)) return false;
                log("waypoints here=" + a.waypoints.here(ApsisForge.GAME).size() + " sidebar=" + (ApsisForge.GAME.sidebar() != null) + " bossBars=" + ApsisForge.GAME.bossBars());
                shot(mc, "25-world-extras");
                mc.displayGuiScreen(new net.minecraft.client.gui.GuiChat(""));
                step++;
                return false;
            case 5:
                if (!after(15)) return false;
                shot(mc, "26-chat-tweaks");
                ApsisConfigGui c = new ApsisConfigGui(null);
                c.ui().setLayout(true);
                mc.displayGuiScreen(c);
                step++;
                return false;
            case 6:
                if (!after(15)) return false;
                shot(mc, "27-layout-extras");
                ApsisConfigGui d = new ApsisConfigGui(null);
                d.ui().select(a.waypoints);
                mc.displayGuiScreen(d);
                step++;
                return false;
            case 7:
                if (!after(15)) return false;
                shot(mc, "28-waypoints-settings");
                // AutoText: click-to-edit a macro box, then type the way LWJGL 2 delivers keys (key code + char).
                ApsisConfigGui e = new ApsisConfigGui(null);
                mc.displayGuiScreen(e);
                a.autoText.texts[0].set("");
                e.ui().editForTest(a.autoText.texts[0]);
                step++;
                return false;
            case 8: {
                if (!after(10)) return false;
                ApsisConfigGui e2 = (ApsisConfigGui) mc.currentScreen;
                for (char ch : "/play solo_insanex".toCharArray()) e2.keyTyped(ch, keyFor(ch));
                e2.keyTyped('\b', org.lwjgl.input.Keyboard.KEY_BACK); // removes the x
                log("autotext typed: '" + e2.ui().editText() + "'");
                shot(mc, "29-autotext-typing");
                e2.keyTyped('\r', org.lwjgl.input.Keyboard.KEY_RETURN);
                step++;
                return false;
            }
            case 9:
                if (!after(10)) return false;
                log("autotext saved: '" + a.autoText.texts[0].value + "' screen still open=" + (mc.currentScreen instanceof ApsisConfigGui));
                shot(mc, "30-autotext-saved");
                a.autoText.texts[0].set("gg");
                mc.displayGuiScreen(null);
                step++;
                return false;
            case 10:
                if (!after(5)) return false;
                server(mc, p -> cmd(s, "scoreboard objectives remove apsis"));
                a.waypoints.points.clear();
                for (dev.apsis.core.Module m : new dev.apsis.core.Module[]{a.tooltips, a.blockOutline, a.itemPhysics, a.scoreboard, a.bossBar}) m.setEnabled(false);
                a.chatTweaks.timestamps.value = false; a.chatTweaks.transparent.value = false;
                // New visuals: a glass wall (plain + red stained) ahead, fire at our feet, thunder.
                server(mc, p -> {
                    int x = (int) Math.floor(p.posX), y = (int) Math.floor(p.posY), z = (int) Math.floor(p.posZ);
                    cmd(s, "fill " + (x - 3) + " " + y + " " + (z + 4) + " " + (x - 1) + " " + (y + 3) + " " + (z + 4) + " glass");
                    cmd(s, "fill " + x + " " + y + " " + (z + 4) + " " + (x + 3) + " " + (y + 3) + " " + (z + 4) + " stained_glass 14");
                    cmd(s, "effect " + p.getName() + " 11 60 4 true");
                    cmd(s, "effect " + p.getName() + " 12 60 0 true");
                    cmd(s, "setblock " + x + " " + (y - 1) + " " + z + " netherrack"); // burns forever
                    cmd(s, "setblock " + x + " " + y + " " + z + " fire");
                });
                mc.guiAchievement.clearAchievements(); // the "Press E" hint covers the top-right HUD
                a.serverAddress.setEnabled(true); a.serverAddress.singleplayer.value = true;
                a.packDisplay.setEnabled(true); a.packDisplay.hideDefault.value = false;
                a.memory.setEnabled(true);
                a.ping.tps.value = true;
                a.weather.setEnabled(true); a.weather.weather.index = 2;
                a.lowFire.setEnabled(true);
                a.clearGlass.setEnabled(true); a.clearGlass.style.index = 1;
                step++;
                return false;
            case 11:
                if (!after(60)) return false;
                server(mc, p -> cmd(s, "tp " + p.getName() + " ~ ~ ~ 0 0")); // look ahead: the overlay, not the fire block
                VisualsForge.fireFrames = 0;
                step = 111;
                return false;
            case 111:
                if (!after(40)) return false;
                log("visuals: tps=" + a.tps() + " pack=" + VisualsForge.packName(mc) + " rain=" + mc.theWorld.getRainStrength(1f) + " thunder=" + PerfHooks.thunder(mc.theWorld)
                    + " onFire=" + mc.thePlayer.isBurning() + " fireOffset=" + a.lowFire.offset() + " fireDraws=" + VisualsForge.fireFrames);
                shot(mc, "31-visuals-connected");
                a.clearGlass.style.index = 0;
                step = 12;
                return false;
            case 12:
                if (!after(80)) return false;
                shot(mc, "32-visuals-clean");
                for (dev.apsis.core.Module m : new dev.apsis.core.Module[]{a.serverAddress, a.packDisplay, a.memory, a.weather, a.lowFire, a.clearGlass}) m.setEnabled(false);
                a.ping.tps.value = false;
                server(mc, p -> {
                    int x = (int) Math.floor(p.posX), y = (int) Math.floor(p.posY), z = (int) Math.floor(p.posZ);
                    cmd(s, "fill " + (x - 3) + " " + y + " " + (z + 4) + " " + (x + 3) + " " + (y + 3) + " " + (z + 4) + " air");
                    cmd(s, "setblock " + x + " " + y + " " + z + " air");
                });
                step++;
                return false;
            case 13:
                if (!after(40)) return false;
                step++;
                return true;
            default:
                return true;
        }
    }
}
