package dev.apsis.fabric;

import dev.apsis.core.Apsis;
import dev.apsis.core.Extras;
import dev.apsis.fabric.mixin.SelfTestContainerAccessor;
import dev.apsis.fabric.mixin.SelfTestMouseAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MapItem;

/** Self-test steps for the tooltip previews, world modules, chat tweaks and Discord chat. */
final class ExtrasSelfTest {
    private ExtrasSelfTest() {}
    private static int step, wait;
    private static boolean after(int t) {
        if (!SelfTest.ready() || ++wait < t) return false;
        wait = 0;
        SelfTest.next();
        return true;
    }
    private static void log(String s) { System.out.println("[Apsis selftest] " + s); }

    static void chat(Minecraft mc, String s) { mc.gui.getChat().addMessage(Component.literal(s)); }

    static void cmd(MinecraftServer s, String c) {
        s.getCommands().performPrefixedCommand(s.createCommandSourceStack().withSuppressedOutput(), c);
    }

    /** Puts the game's cursor over hotbar slot n of the open inventory. */
    private static void hover(Minecraft mc, int slot) {
        if (!(mc.screen instanceof InventoryScreen)) return;
        SelfTestContainerAccessor c = (SelfTestContainerAccessor) mc.screen;
        double gx = c.apsis$left() + 8 + slot * 18 + 8, gy = c.apsis$top() + 142 + 8;
        double f = (double) mc.getWindow().getScreenWidth() / mc.getWindow().getGuiScaledWidth();
        ((SelfTestMouseAccessor) mc.mouseHandler).apsis$setX(gx * f);
        ((SelfTestMouseAccessor) mc.mouseHandler).apsis$setY(gy * f);
    }

    /** Wraps a recording ChatGraphicsAccess and reports the background color that reaches it. */
    //#if MC<12111
    private static String probe() { return Integer.toHexString(ExtrasHooks.fade(0x80000000, Apsis.get().chatTweaks.backgroundFactor())); }
    //#else
    private static String probe() {
        final int[] got = {-1};
        net.minecraft.client.gui.components.ChatComponent.ChatGraphicsAccess rec = new net.minecraft.client.gui.components.ChatComponent.ChatGraphicsAccess() {
            public void updatePose(java.util.function.Consumer<org.joml.Matrix3x2f> c) { }
            public void fill(int a, int b, int c, int d, int col) { got[0] = col; }
            public boolean handleMessage(int y, float al, net.minecraft.util.FormattedCharSequence t) { return false; }
            public void handleTag(int a, int b, int c, int d, float f, net.minecraft.client.GuiMessageTag t) { }
            public void handleTagIcon(int a, int b, boolean c, net.minecraft.client.GuiMessageTag t, net.minecraft.client.GuiMessageTag.Icon i) { }
        };
        net.minecraft.client.gui.components.ChatComponent.ChatGraphicsAccess w = ExtrasHooks.chatAccess(rec);
        w.fill(0, 0, 1, 1, 0x80000000);
        return (w == rec ? "unwrapped " : "wrapped ") + Integer.toHexString(got[0]);
    }
    //#endif

    /** An item as command NBT ({id, count} since 1.20.5, {id, Count} before). */
    static String item(String id, int n) {
        //#if MC>=12005
        return "{id:\"" + id + "\",count:" + n + "}";
        //#else
        return "{id:\"" + id + "\",Count:" + n + "b}";
        //#endif
    }

    private static String shulker(Object... slotIdCount) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < slotIdCount.length; i += 3) {
            String it = item((String) slotIdCount[i + 1], (Integer) slotIdCount[i + 2]);
            //#if MC>=12005
            b.append(i > 0 ? "," : "").append("{slot:").append(slotIdCount[i]).append(",item:").append(it).append('}');
            //#else
            b.append(i > 0 ? "," : "").append("{Slot:").append(slotIdCount[i]).append("b,").append(it.substring(1));
            //#endif
        }
        //#if MC>=12005
        return "purple_shulker_box[container=[" + b + "]]";
        //#else
        return "purple_shulker_box{BlockEntityTag:{Items:[" + b + "]}}";
        //#endif
    }

    private static void select(net.minecraft.world.entity.player.Player p, int slot) {
        //#if MC>=12105
        p.getInventory().setSelectedSlot(slot);
        //#else
        p.getInventory().selected = slot;
        //#endif
    }

    /** Returns true when finished. */
    static boolean tick(Minecraft mc, java.util.function.BiConsumer<Minecraft, String> shot) {
        Apsis a = Apsis.get();
        MinecraftServer s = mc.getSingleplayerServer();
        switch (step) {
            case 0:
                if (!after(10)) return false;
                mc.setScreen(null);
                s.execute(() -> {
                    ServerPlayer p = s.getPlayerList().getPlayers().get(0);
                    // A flat, clear stage in front of the player (the spawn can be a snowy mountain).
                    cmd(s, "execute at @a run fill ~-7 ~-1 ~-3 ~7 ~-1 ~16 stone");
                    cmd(s, "execute at @a run fill ~-7 ~ ~-3 ~7 ~6 ~16 air");
                    cmd(s, "execute at @a run fill ~-7 ~7 ~-3 ~7 ~9 ~16 air");
                    p.connection.teleport(Math.floor(p.getX()) + 0.5, Math.floor(p.getY()), Math.floor(p.getZ()) + 0.5, 0, 32);
                    cmd(s, "item replace entity @a hotbar.0 with " + shulker(0, "diamond", 64, 1, "golden_apple", 12, 4, "ender_pearl", 16, 9, "diamond_sword", 1, 13, "tnt", 32, 22, "cobblestone", 64, 26, "oak_planks", 7));
                    ItemStack map = MapItem.create(s.overworld(), (int) p.getX(), (int) p.getZ(), (byte) 0, true, false);
                    MapItem.renderBiomePreviewMap(s.overworld(), map);
                    p.getInventory().setItem(1, map);
                    select(p, 1);
                    cmd(s, "time set noon");
                    cmd(s, "weather clear");
                });
                mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE); // no tutorial toasts over the HUD (temp profile)
                a.hitboxes.setEnabled(false);
                a.tooltips.setEnabled(true);
                a.tooltips.shulkerMode.index = 1; // Always
                step++;
                return false;
            case 1: if (after(60)) { mc.setScreen(new InventoryScreen(mc.player)); step++; } return false;
            case 2: if (after(10)) { hover(mc, 0); step++; } return false;
            case 3: if (after(10)) { shot.accept(mc, "23-shulker-tooltip"); hover(mc, 1); step++; } return false;
            case 4:
                if (!after(15)) return false;
                shot.accept(mc, "24-map-tooltip");
                mc.setScreen(null);
                s.execute(() -> {
                    ServerPlayer p = s.getPlayerList().getPlayers().get(0);
                    select(p, 4);
                    //#if MC>=12003
                    cmd(s, "execute at @a run summon tnt ~2.5 ~ ~6 {fuse:100}");
                    cmd(s, "execute at @a run summon tnt ~-3 ~ ~8 {fuse:140}");
                    //#else
                    cmd(s, "execute at @a run summon tnt ~2.5 ~ ~6 {Fuse:100}");
                    cmd(s, "execute at @a run summon tnt ~-3 ~ ~8 {Fuse:140}");
                    //#endif
                    for (int i = 0; i < 3; i++) cmd(s, "execute at @a run summon item ~" + (i - 1) * 0.7 + " ~0.4 ~2.6 {PickupDelay:32767,Item:" + item(new String[]{"diamond", "gold_ingot", "redstone"}[i], 1) + "}");
                    cmd(s, "scoreboard objectives add apsis dummy \"Apsis Test\"");
                    cmd(s, "scoreboard objectives setdisplay sidebar apsis");
                    cmd(s, "scoreboard players set Kills apsis 12");
                    cmd(s, "scoreboard players set Beds apsis 3");
                    cmd(s, "scoreboard players set Coins apsis 1450");
                    cmd(s, "bossbar add apsis:test \"Ender Dragon (test)\"");
                    cmd(s, "bossbar set apsis:test players @a");
                    cmd(s, "bossbar set apsis:test value 60");
                    cmd(s, "bossbar set apsis:test color purple");
                });
                Extras.Waypoint w = a.waypoints.addHere(ApsisFabric.GAME);
                if (w != null) { w.z += 14; w.x += 4; w.name = "Base"; }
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
            case 5:
                if (!after(20)) return false;
                for (int i = 0; i < 3; i++) chat(mc, "Join the party at spawn!");
                chat(mc, "Apsis self-test line");
                chat(mc, "1st Killer - Alex - 7");
                step++;
                return false;
            case 6:
                if (!after(50)) return false;
                log("chat background: wraps=" + ExtrasHooks.chatWraps + " factor=" + a.chatTweaks.backgroundFactor() + " probe=" + probe());
                log("waypoints here=" + a.waypoints.here(ApsisFabric.GAME).size() + " sidebar=" + (ApsisFabric.GAME.sidebar() != null) + " bossBars=" + ApsisFabric.GAME.bossBars());
                shot.accept(mc, "25-world-extras");
                //#if MC>=12109
                mc.setScreen(new net.minecraft.client.gui.screens.ChatScreen("", false));
                //#else
                mc.setScreen(new net.minecraft.client.gui.screens.ChatScreen(""));
                //#endif
                step++;
                return false;
            case 7:
                if (!after(15)) return false;
                shot.accept(mc, "26-chat-tweaks");
                ApsisConfigScreen c = new ApsisConfigScreen(null);
                c.ui().setLayout(true);
                mc.setScreen(c);
                step++;
                return false;
            case 8:
                if (!after(15)) return false;
                shot.accept(mc, "27-layout-extras");
                ApsisConfigScreen d = new ApsisConfigScreen(null);
                d.ui().setTab(dev.apsis.core.Module.Category.GAMEPLAY);
                d.ui().select(a.waypoints);
                mc.setScreen(d);
                step++;
                return false;
            case 9:
                if (!after(15)) return false;
                shot.accept(mc, "28-waypoints-settings");
                // AutoText: click-to-edit a macro box, then type through the screen's real input methods.
                ApsisConfigScreen e = new ApsisConfigScreen(null);
                mc.setScreen(e);
                a.autoText.texts[0].set("");
                e.ui().editForTest(a.autoText.texts[0]);
                step++;
                return false;
            case 10: {
                if (!after(10)) return false;
                ApsisConfigScreen e2 = (ApsisConfigScreen) mc.screen;
                for (char ch : "/play solo_insanex".toCharArray()) e2.testType(ch);
                e2.testKey(org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE); // removes the x
                log("autotext typed: '" + e2.ui().editText() + "' textInput=" + TextInputProbe.state());
                shot.accept(mc, "29-autotext-typing");
                e2.testKey(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER);
                step++;
                return false;
            }
            case 11:
                if (!after(10)) return false;
                log("autotext saved: '" + a.autoText.texts[0].value + "' screen still open=" + (mc.screen instanceof ApsisConfigScreen));
                shot.accept(mc, "30-autotext-saved");
                a.autoText.texts[0].set("gg");
                mc.setScreen(null);
                step++;
                return false;
            case 12:
                if (!after(5)) return false;
                s.execute(() -> { cmd(s, "bossbar remove apsis:test"); cmd(s, "scoreboard objectives remove apsis"); });
                a.waypoints.points.clear();
                for (dev.apsis.core.Module m : new dev.apsis.core.Module[]{a.tooltips, a.blockOutline, a.itemPhysics, a.scoreboard, a.bossBar}) m.setEnabled(false);
                a.tooltips.shulkerMode.index = 0;
                a.chatTweaks.timestamps.value = false; a.chatTweaks.transparent.value = false;
                // New visuals: a glass wall (plain + red stained) ahead, fire at our feet, thunder.
                s.execute(() -> {
                    cmd(s, "execute at @a run fill ~-3 ~ ~4 ~-1 ~3 ~4 glass");
                    cmd(s, "execute at @a run fill ~0 ~ ~4 ~3 ~3 ~4 red_stained_glass");
                    cmd(s, "effect give @a resistance 60 4 true");
                    cmd(s, "effect give @a fire_resistance 60 0 true");
                    cmd(s, "execute at @a run setblock ~ ~-1 ~ netherrack"); // burns forever
                    cmd(s, "execute at @a run setblock ~ ~ ~ fire");
                });
                a.serverAddress.setEnabled(true); a.serverAddress.singleplayer.value = true;
                a.packDisplay.setEnabled(true); a.packDisplay.hideDefault.value = false;
                a.memory.setEnabled(true);
                a.ping.tps.value = true;
                a.weather.setEnabled(true); a.weather.weather.index = 2;
                a.lowFire.setEnabled(true);
                a.clearGlass.setEnabled(true); a.clearGlass.style.index = 1;
                step++;
                return false;
            case 13:
                if (!after(60)) return false;
                s.execute(() -> cmd(s, "execute as @a at @s run tp @s ~ ~ ~ 0 0")); // look ahead: the overlay, not the fire block
                Hooks.fireFrames = 0;
                step = 113;
                return false;
            case 113:
                if (!after(40)) return false;
                log("visuals: tps=" + a.tps() + " pack=" + ApsisFabric.GAME.packName() + " rain=" + mc.level.getRainLevel(1f) + " thunder=" + mc.level.getThunderLevel(1f)
                    + " onFire=" + mc.player.isOnFire() + " fireOffset=" + a.lowFire.offset() + " fireDraws=" + Hooks.fireFrames + " glassEdits=" + Hooks.glassEdits);
                shot.accept(mc, "31-visuals-connected");
                a.clearGlass.style.index = 0;
                step = 14;
                return false;
            case 14:
                if (!after(80)) return false;
                log("clean glass: glassEdits=" + Hooks.glassEdits);
                shot.accept(mc, "32-visuals-clean");
                for (dev.apsis.core.Module m : new dev.apsis.core.Module[]{a.serverAddress, a.packDisplay, a.memory, a.weather, a.lowFire, a.clearGlass}) m.setEnabled(false);
                a.ping.tps.value = false;
                s.execute(() -> { cmd(s, "execute at @a run fill ~-3 ~ ~4 ~3 ~3 ~4 air"); cmd(s, "execute at @a run setblock ~ ~ ~ air"); cmd(s, "execute at @a run setblock ~ ~-1 ~ stone"); cmd(s, "effect clear @a"); });
                step++;
                return false;
            case 15:
                if (!after(40)) return false;
                step++;
                return true;
            default:
                return true;
        }
    }
}
