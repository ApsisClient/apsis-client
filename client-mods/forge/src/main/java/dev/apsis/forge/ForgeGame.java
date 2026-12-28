package dev.apsis.forge;

import dev.apsis.core.Bind;
import dev.apsis.core.Game;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiMultiplayer;
import net.minecraft.client.gui.GuiOptions;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiSelectWorld;
import net.minecraft.client.multiplayer.GuiConnecting;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraftforge.fml.client.GuiModList;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import dev.apsis.core.Menu;
import dev.apsis.core.PauseMenu;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiCreateWorld;
import net.minecraft.client.gui.GuiScreenResourcePacks;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.world.storage.SaveFormatComparator;
import net.minecraftforge.fml.client.FMLClientHandler;
import org.lwjgl.opengl.Display;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ForgeGame implements Game {
    private final Minecraft mc = Minecraft.getMinecraft();

    public boolean inWorld() { return mc.thePlayer != null && mc.theWorld != null; }
    public boolean screenOpen() { return mc.currentScreen != null; }
    public boolean multiplayer() { return inWorld() && !mc.isSingleplayer(); }
    public String serverAddress() { return multiplayer() && mc.getCurrentServerData() != null ? mc.getCurrentServerData().serverIP : null; }
//#if MC>=10800
    public int fps() { return Minecraft.getDebugFPS(); }
//#else
    public int fps() {
        // "120 fps, 3 chunk updates": the counter itself is private here.
        String s = mc.debug == null ? "" : mc.debug;
        int i = s.indexOf(' ');
        try { return i > 0 ? Integer.parseInt(s.substring(0, i)) : 0; } catch (NumberFormatException e) { return 0; }
    }
//#endif

    public int ping() {
        if (!multiplayer() || mc.getNetHandler() == null) return -1;
//#if MC>=10800
        net.minecraft.client.network.NetworkPlayerInfo info = mc.getNetHandler().getPlayerInfo(mc.thePlayer.getUniqueID());
        return info == null ? -1 : info.getResponseTime();
//#else
        for (Object o : mc.getNetHandler().playerInfoList) {
            net.minecraft.client.gui.GuiPlayerInfo info = (net.minecraft.client.gui.GuiPlayerInfo) o;
            if (info.name.equals(mc.thePlayer.getCommandSenderName())) return info.responseTime;
        }
        return -1;
//#endif
    }

    public double x() { return inWorld() ? mc.thePlayer.posX : 0; }
//#if MC>=10800
    public double y() { return inWorld() ? mc.thePlayer.posY : 0; }
//#else
    public double y() { return inWorld() ? mc.thePlayer.boundingBox.minY : 0; } // posY is at eye level here
//#endif
    public double z() { return inWorld() ? mc.thePlayer.posZ : 0; }
    public float yaw() { return inWorld() ? mc.thePlayer.rotationYaw : 0; }
    public String biome() { return inWorld() ? biomeName() : ""; }

    private String biomeName() {
        //#if MC>=10800
        return mc.theWorld.getBiomeGenForCoords(new net.minecraft.util.BlockPos(mc.thePlayer)).biomeName;
        //#else
        return mc.theWorld.getBiomeGenForCoords((int) Math.floor(mc.thePlayer.posX), (int) Math.floor(mc.thePlayer.posZ)).biomeName;
        //#endif
    }
    static net.minecraft.entity.Entity view(Minecraft mc) {
        //#if MC>=10800
        return mc.getRenderViewEntity();
        //#else
        return mc.renderViewEntity;
        //#endif
    }
    public List<Item> armor() {
        List<Item> out = new ArrayList<Item>();
        if (!inWorld()) return out;
        for (int slot = 3; slot >= 0; slot--) out.add(item(mc.thePlayer.inventory.armorItemInSlot(slot)));
        return out;
    }

    public Item mainHand() { return inWorld() ? item(mc.thePlayer.getHeldItem()) : null; }

    private static Item item(ItemStack st) {
        if (st == null) return null;
        boolean dmg = st.isItemStackDamageable();
        return new Item(st, dmg ? st.getItemDamage() : 0, dmg ? st.getMaxDamage() : 0, st.stackSize);
    }

    public List<Effect> effects() {
        if (!inWorld()) return Collections.emptyList();
        List<Effect> out = new ArrayList<Effect>();
        for (Object o : mc.thePlayer.getActivePotionEffects()) {
            PotionEffect e = (PotionEffect) o;
            int id = e.getPotionID();
            if (id < 0 || id >= Potion.potionTypes.length || Potion.potionTypes[id] == null) continue;
            Potion type = Potion.potionTypes[id];
            out.add(new Effect(I18n.format(type.getName()), e.getAmplifier(), e.getDuration(), !type.isBadEffect(), e.getIsPotionDurationMax(), e));
        }
        return out;
    }

    KeyBinding binding(Move m) {
        GameSettings s = mc.gameSettings;
        switch (m) {
            case FORWARD: return s.keyBindForward;
            case BACK: return s.keyBindBack;
            case LEFT: return s.keyBindLeft;
            case RIGHT: return s.keyBindRight;
            case JUMP: return s.keyBindJump;
            case SNEAK: return s.keyBindSneak;
            case SPRINT: return s.keyBindSprint;
            case ATTACK: return s.keyBindAttack;
            default: return s.keyBindUseItem;
        }
    }

    /** Physical key state (LWJGL 2: negative codes are mouse buttons, offset by 100). */
    static boolean physical(int code) {
        if (code == 0) return false;
        if (code < 0) return Mouse.isButtonDown(code + 100);
        return Keyboard.isKeyDown(code);
    }

    public boolean moveDown(Move m) { return physical(binding(m).getKeyCode()); }

    public String moveKeyName(Move m) {
        String s = GameSettings.getKeyDisplayString(binding(m).getKeyCode());
        if (s.length() > 4) s = s.substring(0, 3);
        return s.toUpperCase(java.util.Locale.ROOT);
    }

    public boolean bindDown(Bind b) {
        if (b == Bind.MOUSE_4) return Mouse.isButtonDown(3);
        if (b == Bind.MOUSE_5) return Mouse.isButtonDown(4);
        int code = Keyboard.getKeyIndex(b.legacy);
        return code != Keyboard.KEY_NONE && Keyboard.isKeyDown(code);
    }

    // Apsis keybinds: "kb:<LWJGL key name>" for keys, "mouse:<n>" for buttons (2 = middle, 3/4 = side).
    public String bindCode(Bind b) {
        if (b == Bind.MOUSE_4) return "mouse:3";
        if (b == Bind.MOUSE_5) return "mouse:4";
        return "kb:" + b.legacy;
    }

    public String mouseCode(int button) { return "mouse:" + button; }

    public boolean keyDown(String code) {
        try {
            if (code.startsWith("mouse:")) {
                int b = Integer.parseInt(code.substring(6));
                return b < Mouse.getButtonCount() && Mouse.isButtonDown(b);
            }
            if (code.startsWith("kb:")) {
                int k = Keyboard.getKeyIndex(code.substring(3));
                return k != Keyboard.KEY_NONE && Keyboard.isKeyDown(k);
            }
        } catch (RuntimeException ignored) { }
        return false;
    }

    private static final String[][] KEY_NAMES = {
        {"LMENU", "Left Alt"}, {"RMENU", "Right Alt"}, {"LCONTROL", "Left Ctrl"}, {"RCONTROL", "Right Ctrl"},
        {"LSHIFT", "Left Shift"}, {"RSHIFT", "Right Shift"}, {"LMETA", "Left Cmd"}, {"RMETA", "Right Cmd"},
        {"CAPITAL", "Caps Lock"}, {"GRAVE", "`"}, {"EQUALS", "="}, {"MINUS", "-"}, {"RETURN", "Enter"},
        {"BACK", "Backspace"}, {"LBRACKET", "["}, {"RBRACKET", "]"}, {"SEMICOLON", ";"}, {"APOSTROPHE", "'"},
        {"BACKSLASH", "\\"}, {"COMMA", ","}, {"PERIOD", "."}, {"SLASH", "/"}, {"SPACE", "Space"}, {"TAB", "Tab"},
    };

    public String keyLabel(String code) {
        if (code.startsWith("mouse:")) {
            try { return "Mouse " + (Integer.parseInt(code.substring(6)) + 1); } catch (NumberFormatException e) { return code; }
        }
        String n = code.startsWith("kb:") ? code.substring(3) : code;
        for (String[] kv : KEY_NAMES) if (kv[0].equals(n)) return kv[1];
        if (n.startsWith("NUMPAD")) return "Num " + n.substring(6);
        return n.length() <= 1 ? n : n.charAt(0) + n.substring(1).toLowerCase(java.util.Locale.ROOT);
    }

    public int playerHurtTime() { return inWorld() ? mc.thePlayer.hurtTime : 0; }
    public String minecraftVersion() { return net.minecraftforge.common.MinecraftForge.MC_VERSION; }

    private GuiScreen here() { return mc.currentScreen; }
    // Events#onGuiOpen swaps these vanilla screens for the Apsis ones when they're enabled.
    public void openSingleplayer() { mc.displayGuiScreen(new GuiSelectWorld(here())); }
    public void openMultiplayer() { mc.displayGuiScreen(new GuiMultiplayer(here())); }
    public void openClassicSingleplayer() { ApsisForge.classicOnce = true; openSingleplayer(); }
    public void openClassicMultiplayer() { ApsisForge.classicOnce = true; openMultiplayer(); }
    public void openClassicPause() { ApsisForge.classicOnce = true; mc.displayGuiScreen(new GuiIngameMenu()); }
    public void openResourcePacks() { mc.displayGuiScreen(new GuiScreenResourcePacks(here())); }

    public void openHudEditor() {
        ApsisConfigGui g = new ApsisConfigGui(here());
        g.ui().setLayout(true);
        mc.displayGuiScreen(g);
    }

    public void createWorld() { mc.displayGuiScreen(new GuiCreateWorld(here())); }

    public void openWorld(String id) {
        String name = id;
        List<World> list = worlds();
        if (list != null) for (World w : list) if (w.id.equals(id)) name = w.name;
        if (mc.getSaveLoader().canLoadWorld(id)) FMLClientHandler.instance().tryLoadExistingWorld(new GuiSelectWorld(here()), id, name);
    }

    public void resume() { mc.displayGuiScreen(null); mc.setIngameFocus(); }

    /** Same as the vanilla pause menu's Disconnect / Save and Quit button. */
    public void disconnect() {
        boolean local = mc.isIntegratedServerRunning();
        if (mc.theWorld != null) mc.theWorld.sendQuittingDisconnectingPacket();
        mc.loadWorld(null);
        if (local) mc.displayGuiScreen(new GuiMainMenu());
        else mc.displayGuiScreen(new GuiMultiplayer(new GuiMainMenu()));
    }

    /** Where Back goes from an Apsis menu: the pause menu in game, else the title screen. */
    void back(Menu menu) {
        if (menu instanceof PauseMenu) resume();
        else if (inWorld()) mc.displayGuiScreen(new GuiIngameMenu());
        else mc.displayGuiScreen(new GuiMainMenu());
    }

    public List<Server> servers() {
        ServerList list = new ServerList(mc);
        list.loadServerList();
        List<Server> out = new ArrayList<Server>();
        for (int i = 0; i < list.countServers(); i++) out.add(new Server(list.getServerData(i).serverName, list.getServerData(i).serverIP));
        return out;
    }

    private static ServerData server(String name, String address) {
        //#if MC>=10800
        return new ServerData(name, address, false);
        //#else
        return new ServerData(name, address);
        //#endif
    }
    public void addServer(String name, String address) {
        ServerList list = new ServerList(mc);
        list.loadServerList();
        list.addServerData(server(name, address));
        list.saveServerList();
    }

    private List<World> worlds;
    private long worldsAt;

    public List<World> worlds() {
        long now = System.currentTimeMillis();
        if (worlds != null && now - worldsAt < 5000) return worlds;
        List<World> out = new ArrayList<World>();
        try {
            List<SaveFormatComparator> saves = mc.getSaveLoader().getSaveList();
            Collections.sort(saves);
            String open = mc.isIntegratedServerRunning() && mc.getIntegratedServer() != null ? mc.getIntegratedServer().getFolderName() : null;
            for (SaveFormatComparator s : saves) {
                String mode = s.isHardcoreModeEnabled() ? "Hardcore" : s.getEnumGameType() == null ? "" : pretty(s.getEnumGameType().getName());
                String detail = mode + (s.getCheatsEnabled() ? ", cheats on" : "") + "  ·  " + s.getFileName();
                boolean current = s.getFileName().equals(open);
                out.add(new World(s.getFileName(), s.getDisplayName(), detail, current ? System.currentTimeMillis() : s.getLastTimePlayed(), false, current));
            }
        } catch (Exception e) {
            System.err.println("[Apsis] Could not list worlds: " + e);
        }
        worlds = out;
        worldsAt = now;
        return worlds;
    }

    private static String pretty(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }

    public boolean windowFocused() { return Display.isActive(); }

    // ---- Competitive Max FPS (1.8.9 video settings)

    public Map<String, String> competitivePreset(int renderDistance) {
        GameSettings o = mc.gameSettings;
        Map<String, String> m = new LinkedHashMap<String, String>();
        m.put("fancyGraphics", "false");
        m.put("ambientOcclusion", "1"); // Minimum
        m.put("renderDistance", String.valueOf(Math.min(o.renderDistanceChunks, renderDistance)));
        m.put("vsync", "false");
        m.put("maxFps", "260");
        m.put("particles", "1"); // Decreased
        m.put("clouds", "0");
        //#if MC>=10800
        m.put("entityShadows", "false");
        m.put("useVbo", "true");
        //#endif
        return m;
    }

    public Map<String, String> readOptions(Collection<String> keys) {
        GameSettings o = mc.gameSettings;
        Map<String, String> out = new LinkedHashMap<String, String>();
        for (String k : keys) {
            if (k.equals("fancyGraphics")) out.put(k, String.valueOf(o.fancyGraphics));
            else if (k.equals("ambientOcclusion")) out.put(k, String.valueOf(o.ambientOcclusion));
            else if (k.equals("renderDistance")) out.put(k, String.valueOf(o.renderDistanceChunks));
            else if (k.equals("vsync")) out.put(k, String.valueOf(o.enableVsync));
            else if (k.equals("maxFps")) out.put(k, String.valueOf(PerfHooks.realFrameLimit(mc)));
            else if (k.equals("particles")) out.put(k, String.valueOf(o.particleSetting));
//#if MC>=10800
            else if (k.equals("clouds")) out.put(k, String.valueOf(o.clouds));
            else if (k.equals("entityShadows")) out.put(k, String.valueOf(o.entityShadows));
            else if (k.equals("useVbo")) out.put(k, String.valueOf(o.useVbo));
//#else
            else if (k.equals("clouds")) out.put(k, o.clouds ? "2" : "0");
//#endif
        }
        return out;
    }

    public void writeOptions(Map<String, String> v) {
        GameSettings o = mc.gameSettings;
        boolean reload = false;
        for (Map.Entry<String, String> e : v.entrySet()) {
            String k = e.getKey(), s = e.getValue();
            try {
                if (k.equals("fancyGraphics")) { boolean b = Boolean.parseBoolean(s); reload |= b != o.fancyGraphics; o.fancyGraphics = b; }
                else if (k.equals("ambientOcclusion")) { int i = Integer.parseInt(s); reload |= i != o.ambientOcclusion; o.ambientOcclusion = i; }
                else if (k.equals("renderDistance")) { int i = Integer.parseInt(s); reload |= i != o.renderDistanceChunks; o.renderDistanceChunks = i; }
                else if (k.equals("vsync")) { o.enableVsync = Boolean.parseBoolean(s); Display.setVSyncEnabled(o.enableVsync); }
                else if (k.equals("maxFps")) o.limitFramerate = Integer.parseInt(s);
                else if (k.equals("particles")) o.particleSetting = Integer.parseInt(s);
//#if MC>=10800
                else if (k.equals("clouds")) o.clouds = Integer.parseInt(s);
                else if (k.equals("entityShadows")) o.entityShadows = Boolean.parseBoolean(s);
                else if (k.equals("useVbo")) { boolean b = Boolean.parseBoolean(s); reload |= b != o.useVbo; o.useVbo = b; }
//#else
                else if (k.equals("clouds")) o.clouds = !"0".equals(s);
//#endif
            } catch (RuntimeException ex) {
                System.err.println("[Apsis] Option " + k + "=" + s + ": " + ex);
            }
        }
        if (reload && mc.renderGlobal != null) mc.renderGlobal.loadRenderers();
        o.saveOptions();
    }
    public void openOptions() { mc.displayGuiScreen(new GuiOptions(here(), mc.gameSettings)); }
    public boolean hasModList() { return true; }
    public void openMods() { mc.displayGuiScreen(new GuiModList(here())); }
    public void openClassicMenu() { ApsisForge.classicMenu = true; mc.displayGuiScreen(new GuiMainMenu()); }
    public void openConfig() { mc.displayGuiScreen(new ApsisConfigGui(here())); }

    public void connect(String address) {
        // Switching servers from the pause menu: leave the current world first.
        if (mc.theWorld != null) disconnect();
        GuiScreen parent = here() != null ? here() : new GuiMainMenu();
        mc.displayGuiScreen(new GuiConnecting(parent, mc, server(address, address)));
    }

    public void quit() { mc.shutdown(); }
    public String clipboard() { return GuiScreen.getClipboardString(); }

    // ------------------------------------------------- Waypoints, chat macros, scoreboard

    public String worldKey() {
        if (!inWorld()) return null;
        if (mc.isSingleplayer() && mc.getIntegratedServer() != null) return "sp:" + mc.getIntegratedServer().getWorldName();
        return mc.getCurrentServerData() != null ? "server:" + mc.getCurrentServerData().serverIP.toLowerCase(java.util.Locale.ROOT) : "server:unknown";
    }

    public String dimension() {
        if (!inWorld()) return "minecraft:overworld";
        int d = mc.theWorld.provider.getDimensionId();
        return d == 0 ? "minecraft:overworld" : d == -1 ? "minecraft:the_nether" : d == 1 ? "minecraft:the_end" : "dim:" + d;
    }

    public void sendChat(String message) {
        if (!inWorld() || message == null || message.trim().isEmpty()) return;
        mc.thePlayer.sendChatMessage(message.trim());
    }

    public Sidebar sidebar() { return ExtrasForge.sidebar(mc); }

    public int bossBars() {
        return inWorld() && net.minecraft.entity.boss.BossStatus.bossName != null && net.minecraft.entity.boss.BossStatus.statusBarTime > 0 ? 1 : 0;
    }

    public void actionBar(String message) { if (inWorld()) mc.ingameGUI.setRecordPlaying(message, false); }

    public String packName() { return VisualsForge.packName(mc); }
    public boolean sprinting() { return mc.thePlayer != null && mc.thePlayer.isSprinting(); }
    public boolean sneaking() { return mc.thePlayer != null && mc.thePlayer.isSneaking(); }
    public boolean flying() { return mc.thePlayer != null && mc.thePlayer.capabilities.isFlying; }
    public void reloadResources() { mc.refreshResources(); }

    // ------------------------------------------------- Gadgets

    public float pitch() { return inWorld() ? mc.thePlayer.rotationPitch : 0; }
    public float health() { return inWorld() ? mc.thePlayer.getHealth() : 0; }
    public int xpLevel() { return inWorld() ? mc.thePlayer.experienceLevel : 0; }
    public float xpProgress() { return inWorld() ? mc.thePlayer.experience : 0; }
    public int xpNeeded() { return inWorld() ? mc.thePlayer.xpBarCap() : 0; }
    public long worldTime() { return inWorld() ? mc.theWorld.getWorldTime() : -1; }

    public Item count(Kind kind) {
        if (!inWorld()) return null;
        ItemStack first = null;
        int n = 0;
        for (ItemStack st : mc.thePlayer.inventory.mainInventory) {
            if (st == null || !is(st, kind)) continue;
            if (first == null) first = st;
            n += st.stackSize;
        }
        return first == null ? null : new Item(first, 0, 0, n);
    }

    private static boolean is(ItemStack st, Kind kind) {
        net.minecraft.item.Item i = st.getItem();
        switch (kind) {
            case ARROW: return i == net.minecraft.init.Items.arrow;
            case PEARL: return i == net.minecraft.init.Items.ender_pearl;
            case GOLDEN_APPLE: return i == net.minecraft.init.Items.golden_apple;
            case SPLASH_POTION: return i == net.minecraft.init.Items.potionitem && net.minecraft.item.ItemPotion.isSplash(st.getItemDamage());
            default: return false; // no totems yet
        }
    }

    public String[] lookingAt() {
        net.minecraft.util.MovingObjectPosition hit = mc.objectMouseOver;
        if (!inWorld() || hit == null || hit.typeOfHit != net.minecraft.util.MovingObjectPosition.MovingObjectType.BLOCK) return null;
        //#if MC>=10800
        net.minecraft.util.BlockPos p = hit.getBlockPos();
        int x = p.getX(), y = p.getY(), z = p.getZ();
        net.minecraft.block.state.IBlockState state = mc.theWorld.getBlockState(p);
        net.minecraft.block.Block b = state.getBlock();
        int meta = b.damageDropped(state);
        //#else
        int x = hit.blockX, y = hit.blockY, z = hit.blockZ;
        net.minecraft.block.Block b = mc.theWorld.getBlock(x, y, z);
        int meta = b.damageDropped(mc.theWorld.getBlockMetadata(x, y, z));
        //#endif
        // The item form knows the variant ("Birch Wood Planks"); some blocks have none.
        net.minecraft.item.Item form = net.minecraft.item.Item.getItemFromBlock(b);
        String name = form == null ? b.getLocalizedName() : new ItemStack(form, 1, meta).getDisplayName();
        return new String[] {name, x + ", " + y + ", " + z};
    }

    public int perspective() { return mc.gameSettings.thirdPersonView; }
    public void setPerspective(int p) { mc.gameSettings.thirdPersonView = p; }
}
