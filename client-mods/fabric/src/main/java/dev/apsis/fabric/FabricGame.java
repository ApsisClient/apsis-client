package dev.apsis.fabric;

import com.mojang.blaze3d.platform.InputConstants;
import dev.apsis.core.Bind;
import dev.apsis.core.Game;
import dev.apsis.fabric.mixin.KeyMappingAccessor;
import net.minecraft.SharedConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
//#if MC>=12100
import net.minecraft.client.gui.screens.options.OptionsScreen;
//#else
import net.minecraft.client.gui.screens.OptionsScreen;
//#endif
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.fabricmc.loader.api.FabricLoader;
import org.lwjgl.glfw.GLFW;

import dev.apsis.core.Menu;
import dev.apsis.core.PauseMenu;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.storage.LevelSummary;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

public final class FabricGame implements Game {
    private final Minecraft mc = Minecraft.getInstance();
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    public boolean inWorld() { return mc.player != null && mc.level != null; }
    public boolean screenOpen() { return mc.screen != null; }
    public boolean multiplayer() { return inWorld() && !mc.isLocalServer(); }
    public String serverAddress() { ServerData d = mc.getCurrentServer(); return d != null && !mc.isLocalServer() ? d.ip : null; }
    public int fps() { return mc.getFps(); }

    public int ping() {
        if (!multiplayer() || mc.getConnection() == null) return -1;
        PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
        return info == null ? -1 : info.getLatency();
    }

    public double x() { return inWorld() ? mc.player.getX() : 0; }
    public double y() { return inWorld() ? mc.player.getY() : 0; }
    public double z() { return inWorld() ? mc.player.getZ() : 0; }
    public float yaw() { return inWorld() ? mc.player.getYRot() : 0; }

    public String biome() {
        if (!inWorld()) return "";
        return mc.level.getBiome(mc.player.blockPosition()).unwrapKey()
            .map(k -> pretty(k.identifier().getPath())).orElse("Unknown");
    }

    static String pretty(String path) {
        StringBuilder sb = new StringBuilder();
        for (String w : path.split("_")) if (!w.isEmpty()) sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1)).append(' ');
        return sb.toString().trim();
    }

    public List<Item> armor() {
        List<Item> out = new ArrayList<>();
        if (!inWorld()) return out;
        for (EquipmentSlot s : ARMOR) out.add(item(mc.player.getItemBySlot(s)));
        return out;
    }

    public Item mainHand() { return inWorld() ? item(mc.player.getMainHandItem()) : null; }

    private static Item item(ItemStack st) {
        if (st == null || st.isEmpty()) return null;
        return new Item(st, st.isDamageableItem() ? st.getDamageValue() : 0, st.isDamageableItem() ? st.getMaxDamage() : 0, st.getCount());
    }

    public List<Effect> effects() {
        if (!inWorld()) return Collections.emptyList();
        List<Effect> out = new ArrayList<>();
        for (MobEffectInstance e : mc.player.getActiveEffects()) {
            if (!e.showIcon()) continue;
            //#if MC>=12005
            net.minecraft.world.effect.MobEffect kind = e.getEffect().value();
            //#else
            net.minecraft.world.effect.MobEffect kind = e.getEffect();
            //#endif
            out.add(new Effect(kind.getDisplayName().getString(), e.getAmplifier(), e.getDuration(),
                kind.isBeneficial(), e.isInfiniteDuration(), e.getEffect()));
        }
        return out;
    }

    KeyMapping mapping(Move m) {
        switch (m) {
            case FORWARD: return mc.options.keyUp;
            case BACK: return mc.options.keyDown;
            case LEFT: return mc.options.keyLeft;
            case RIGHT: return mc.options.keyRight;
            case JUMP: return mc.options.keyJump;
            case SNEAK: return mc.options.keyShift;
            case SPRINT: return mc.options.keySprint;
            case ATTACK: return mc.options.keyAttack;
            default: return mc.options.keyUse;
        }
    }

    /** Physical state of the key bound to a movement action (ignores toggles we force). */
    public boolean moveDown(Move m) { return down(m); }

    //#if MC>=12109
    private long window() { return mc.getWindow().handle(); }
    private boolean pressed(int key) { return InputConstants.isKeyDown(mc.getWindow(), key); }
    //#else
    private long window() { return mc.getWindow().getWindow(); }
    private boolean pressed(int key) { return InputConstants.isKeyDown(window(), key); }
    //#endif

    private boolean down(Move m) {
        InputConstants.Key key = ((KeyMappingAccessor) mapping(m)).apsis$key();
        if (key == null || key.getValue() < 0) return false;
        long w = window();
        if (key.getType() == InputConstants.Type.MOUSE) return GLFW.glfwGetMouseButton(w, key.getValue()) == GLFW.GLFW_PRESS;
        if (key.getType() == InputConstants.Type.KEYSYM) return pressed(key.getValue());
        return mapping(m).isDown();
    }

    public String moveKeyName(Move m) {
        String s = mapping(m).getTranslatedKeyMessage().getString();
        if (s.length() > 4) s = s.substring(0, 3);
        return s.toUpperCase(java.util.Locale.ROOT);
    }

    public boolean bindDown(Bind b) {
        long w = window();
        switch (b) {
            case MOUSE_4: return GLFW.glfwGetMouseButton(w, GLFW.GLFW_MOUSE_BUTTON_4) == GLFW.GLFW_PRESS;
            case MOUSE_5: return GLFW.glfwGetMouseButton(w, GLFW.GLFW_MOUSE_BUTTON_5) == GLFW.GLFW_PRESS;
            default: { int k = keyCode(b); return k >= 0 && pressed(k); }
        }
    }

    // Apsis keybinds: keyboard keys use Minecraft's key names ("key.keyboard.j"); mouse buttons
    // are "mouse:<n>" in the core's numbering (2 = middle, 3/4 = side buttons, like GLFW).
    public String bindCode(Bind b) {
        if (b == Bind.MOUSE_4) return "mouse:3";
        if (b == Bind.MOUSE_5) return "mouse:4";
        return "key.keyboard." + b.modern;
    }

    public String mouseCode(int button) { return "mouse:" + button; }

    public boolean keyDown(String code) {
        try {
            if (code.startsWith("mouse:")) {
                int b = Integer.parseInt(code.substring(6));
                return GLFW.glfwGetMouseButton(window(), b) == GLFW.GLFW_PRESS;
            }
            InputConstants.Key k = InputConstants.getKey(code);
            return k.getType() == InputConstants.Type.KEYSYM && k.getValue() >= 0 && pressed(k.getValue());
        } catch (RuntimeException e) {
            return false;
        }
    }

    public String keyLabel(String code) {
        if (code.startsWith("mouse:")) {
            try { return "Mouse " + (Integer.parseInt(code.substring(6)) + 1); } catch (NumberFormatException e) { return code; }
        }
        try { return InputConstants.getKey(code).getDisplayName().getString(); } catch (RuntimeException e) { return code; }
    }

    static int keyCode(Bind b) {
        try {
            return InputConstants.getKey("key.keyboard." + b.modern).getValue();
        } catch (RuntimeException e) {
            return -1;
        }
    }

    public int playerHurtTime() { return inWorld() ? mc.player.hurtTime : 0; }
    //#if MC>=12106
    public String minecraftVersion() { return SharedConstants.getCurrentVersion().name(); }
    //#else
    public String minecraftVersion() { return SharedConstants.getCurrentVersion().getName(); }
    //#endif

    private Screen here() { return mc.screen; }
    // The setScreen mixin swaps these vanilla screens for the Apsis ones when they're enabled.
    public void openSingleplayer() { mc.setScreen(new SelectWorldScreen(here())); }
    public void openMultiplayer() { mc.setScreen(new JoinMultiplayerScreen(here())); }
    public void openClassicSingleplayer() { ApsisFabric.classicOnce = true; openSingleplayer(); }
    public void openClassicMultiplayer() { ApsisFabric.classicOnce = true; openMultiplayer(); }
    public void openClassicPause() { ApsisFabric.classicOnce = true; mc.setScreen(new PauseScreen(true)); }
    public void openOptions() { mc.setScreen(new OptionsScreen(here(), mc.options)); }

    public void openResourcePacks() {
        final Screen back = here();
        mc.setScreen(new PackSelectionScreen(mc.getResourcePackRepository(), repo -> {
            mc.options.updateResourcePacks(repo);
            mc.setScreen(back);
        }, mc.getResourcePackDirectory(), Component.translatable("resourcePack.title")));
    }

    public void openHudEditor() {
        ApsisConfigScreen s = new ApsisConfigScreen(here());
        s.ui().setLayout(true);
        mc.setScreen(s);
    }

    public void createWorld() { createWorld(here()); }
    void createWorld(Screen back) {
        //#if MC>=12109
        CreateWorldScreen.openFresh(mc, () -> mc.setScreen(back));
        //#else
        CreateWorldScreen.openFresh(mc, back);
        //#endif
    }
    public void openWorld(String id) { final Screen back = here(); open(id, back); }
    private void open(String id, Screen back) {
        //#if MC>=12005
        mc.createWorldOpenFlows().openWorld(id, () -> mc.setScreen(back));
        //#elseif MC>=12003
        mc.createWorldOpenFlows().checkForBackupAndLoad(id, () -> mc.setScreen(back));
        //#else
        mc.createWorldOpenFlows().loadLevel(back, id);
        //#endif
    }
    public void resume() { mc.setScreen(null); }

    //#if MC>=12109
    public void disconnect() { mc.disconnectFromWorld(ClientLevel.DEFAULT_QUIT_MESSAGE); }
    //#elseif MC>=12106
    public void disconnect() { PauseScreen.disconnectFromWorld(mc, ClientLevel.DEFAULT_QUIT_MESSAGE); }
    //#else
    /** What vanilla's "Save and Quit" / "Disconnect" button does. */
    public void disconnect() {
        boolean local = mc.isLocalServer();
        if (mc.level != null) mc.level.disconnect();
        //#if MC>=12005
        if (local) mc.disconnect(new net.minecraft.client.gui.screens.GenericMessageScreen(Component.translatable("menu.savingLevel")));
        else mc.disconnect();
        //#elseif MC>=12002
        if (local) mc.disconnect(new net.minecraft.client.gui.screens.GenericDirtMessageScreen(Component.translatable("menu.savingLevel")));
        else mc.disconnect();
        //#else
        if (local) mc.clearLevel(new net.minecraft.client.gui.screens.GenericDirtMessageScreen(Component.translatable("menu.savingLevel")));
        else mc.clearLevel();
        //#endif
        mc.setScreen(new TitleScreen());
    }
    //#endif

    /** Where Back goes from an Apsis menu: the pause menu in game, else the title screen. */
    void back(Menu menu) {
        if (menu instanceof PauseMenu) resume();
        else if (inWorld()) mc.setScreen(new PauseScreen(true));
        else mc.setScreen(new TitleScreen());
    }

    public List<Server> servers() {
        ServerList list = new ServerList(mc);
        list.load();
        List<Server> out = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) out.add(new Server(list.get(i).name, list.get(i).ip));
        return out;
    }

    private static ServerData server(String name, String address) {
        //#if MC>=12002
        return new ServerData(name, address, ServerData.Type.OTHER);
        //#else
        return new ServerData(name, address, false);
        //#endif
    }

    public void addServer(String name, String address) {
        ServerList list = new ServerList(mc);
        list.load();
        list.add(server(name, address), false);
        list.save();
    }

    private CompletableFuture<List<LevelSummary>> worldsLoading;
    private List<World> worlds;
    private long worldsAt;

    public List<World> worlds() {
        long now = System.currentTimeMillis();
        if (worldsLoading == null && (worlds == null || now - worldsAt > 5000)) {
            try {
                worldsLoading = mc.getLevelSource().loadLevelSummaries(mc.getLevelSource().findLevelCandidates());
            } catch (Exception e) {
                System.err.println("[Apsis] Could not list worlds: " + e);
                worlds = new ArrayList<>();
                worldsAt = now;
            }
        }
        if (worldsLoading != null && worldsLoading.isDone()) {
            List<World> out = new ArrayList<>();
            try {
                for (LevelSummary s : worldsLoading.join()) {
                    out.add(new World(s.getLevelId(), s.getLevelName(), s.getInfo().getString(), s.getLastPlayed(), s.isLocked()));
                }
            } catch (RuntimeException e) {
                System.err.println("[Apsis] Could not read world summaries: " + e);
                e.printStackTrace();
            }
            // Vanilla skips the world that's open in this game (it can't lock its own session.lock):
            // list it anyway, marked as the current world.
            if (mc.getSingleplayerServer() != null) {
                try {
                    java.nio.file.Path root = mc.getSingleplayerServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).toAbsolutePath().normalize();
                    String id = root.getFileName().toString();
                    boolean listed = false;
                    for (World w : out) if (w.id.equals(id)) listed = true;
                    if (!listed) out.add(new World(id, mc.getSingleplayerServer().getWorldData().getLevelName(), "", System.currentTimeMillis(), true, true));
                } catch (RuntimeException e) {
                    System.err.println("[Apsis] Could not add the open world: " + e);
                }
            }
            out.sort((x, y) -> Long.compare(y.lastPlayed, x.lastPlayed));
            worlds = out;
            worldsAt = now;
            worldsLoading = null;
        }
        return worlds;
    }

    public boolean windowFocused() { return mc.isWindowActive(); }
    public Map<String, String> competitivePreset(int renderDistance) { return OptionMap.preset(renderDistance); }
    public Map<String, String> readOptions(Collection<String> keys) { return OptionMap.read(keys); }
    public void writeOptions(Map<String, String> values) { OptionMap.write(values); }

    public boolean hasModList() { return FabricLoader.getInstance().isModLoaded("modmenu"); }

    public void openMods() {
        if (hasModList()) {
            try {
                Class<?> c = Class.forName("com.terraformersmc.modmenu.gui.ModsScreen");
                mc.setScreen((Screen) c.getConstructor(Screen.class).newInstance(here()));
                return;
            } catch (ReflectiveOperationException | RuntimeException ignored) { }
        }
        openConfig();
    }

    public void openClassicMenu() { ApsisFabric.classicMenu = true; mc.setScreen(new TitleScreen()); }
    public void openConfig() { mc.setScreen(new ApsisConfigScreen(here())); }

    public void connect(String address) {
        if (!ServerAddress.isValidAddress(address)) return;
        // Switching servers from the pause menu: leave the current world first.
        if (mc.level != null) disconnect();
        ServerData data = server(address, address);
        Screen from = here() != null ? here() : new TitleScreen();
        //#if MC>=12005
        ConnectScreen.startConnecting(from, mc, ServerAddress.parseString(address), data, false, null);
        //#else
        ConnectScreen.startConnecting(from, mc, ServerAddress.parseString(address), data, false);
        //#endif
    }

    public void quit() { mc.stop(); }
    public String clipboard() { return mc.keyboardHandler.getClipboard(); }

    // ------------------------------------------------- Waypoints, chat macros, scoreboard

    public String worldKey() {
        if (!inWorld()) return null;
        if (mc.isLocalServer() && mc.getSingleplayerServer() != null) return "sp:" + mc.getSingleplayerServer().getWorldData().getLevelName();
        ServerData d = mc.getCurrentServer();
        return d != null ? "server:" + d.ip.toLowerCase(java.util.Locale.ROOT) : "server:unknown";
    }

    public String dimension() { return inWorld() ? mc.level.dimension().identifier().toString() : "minecraft:overworld"; }

    public void sendChat(String message) {
        if (!inWorld() || message == null) return;
        String m = message.trim();
        if (m.isEmpty()) return;
        if (m.startsWith("/")) mc.player.connection.sendCommand(m.substring(1));
        else mc.player.connection.sendChat(m);
    }

    public Sidebar sidebar() { return inWorld() ? ExtrasHooks.sidebar() : null; }

    public int bossBars() {
        return inWorld() ? ((dev.apsis.fabric.mixin.BossOverlayAccessor) mc.gui.getBossOverlay()).apsis$events().size() : 0;
    }

    public void actionBar(String message) { if (inWorld()) mc.gui.setOverlayMessage(Component.literal(message), false); }

    public String packName() { return Icons.packName(mc); }
    public boolean sprinting() { return mc.player != null && mc.player.isSprinting(); }
    public boolean sneaking() { return mc.player != null && mc.player.isShiftKeyDown(); }
    public boolean flying() { return mc.player != null && mc.player.getAbilities().flying; }
    public void reloadResources() { mc.reloadResourcePacks(); }

    // ------------------------------------------------- Gadgets

    public float pitch() { return inWorld() ? mc.player.getXRot() : 0; }
    public float health() { return inWorld() ? mc.player.getHealth() : 0; }
    public int xpLevel() { return inWorld() ? mc.player.experienceLevel : 0; }
    public float xpProgress() { return inWorld() ? mc.player.experienceProgress : 0; }
    public int xpNeeded() { return inWorld() ? mc.player.getXpNeededForNextLevel() : 0; }
    public long worldTime() { return inWorld() ? mc.level.getDayTime() : -1; }

    public Item count(Kind kind) {
        if (!inWorld()) return null;
        ItemStack first = null;
        int n = 0;
        for (int i = 0; i < mc.player.getInventory().getContainerSize(); i++) {
            ItemStack st = mc.player.getInventory().getItem(i);
            if (st.isEmpty() || !is(st, kind)) continue;
            if (first == null) first = st;
            n += st.getCount();
        }
        return first == null ? null : new Item(first, 0, 0, n);
    }

    private static boolean is(ItemStack st, Kind kind) {
        net.minecraft.world.item.Item i = st.getItem();
        switch (kind) {
            case ARROW: return i == Items.ARROW || i == Items.TIPPED_ARROW || i == Items.SPECTRAL_ARROW;
            case PEARL: return i == Items.ENDER_PEARL;
            case GOLDEN_APPLE: return i == Items.GOLDEN_APPLE || i == Items.ENCHANTED_GOLDEN_APPLE;
            case SPLASH_POTION: return i == Items.SPLASH_POTION;
            default: return i == Items.TOTEM_OF_UNDYING;
        }
    }

    public String[] lookingAt() {
        if (!inWorld() || !(mc.hitResult instanceof BlockHitResult) || mc.hitResult.getType() != HitResult.Type.BLOCK) return null;
        net.minecraft.core.BlockPos p = ((BlockHitResult) mc.hitResult).getBlockPos();
        return new String[] {mc.level.getBlockState(p).getBlock().getName().getString(), p.getX() + ", " + p.getY() + ", " + p.getZ()};
    }

    public int perspective() { return mc.options.getCameraType().ordinal(); }
    public void setPerspective(int p) { mc.options.setCameraType(net.minecraft.client.CameraType.values()[p]); }
}
