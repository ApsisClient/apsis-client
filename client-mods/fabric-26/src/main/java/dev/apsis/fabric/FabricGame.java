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
import net.minecraft.client.gui.screens.options.OptionsScreen;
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
//#if MC>=260300
import org.lwjgl.sdl.SDLMouse;
//#endif

import java.nio.FloatBuffer;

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
    public boolean screenOpen() { return mc.gui.screen() != null; }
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
            out.add(new Effect(e.getEffect().value().getDisplayName().getString(), e.getAmplifier(), e.getDuration(),
                e.getEffect().value().isBeneficial(), e.isInfiniteDuration(), e.getEffect()));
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
    public boolean moveDown(Move m) {
        InputConstants.Key key = ((KeyMappingAccessor) mapping(m)).apsis$key();
        if (key == null || key.getValue() < 0) return false;
        if (key.getType() == InputConstants.Type.MOUSE) return mouseDown(key.getValue());
        if (key.getType() == KEYBOARD) return pressed(key.getValue());
        return mapping(m).isDown();
    }

    public String moveKeyName(Move m) {
        String s = mapping(m).getTranslatedKeyMessage().getString();
        if (s.length() > 4) s = s.substring(0, 3);
        return s.toUpperCase(java.util.Locale.ROOT);
    }

    public boolean bindDown(Bind b) {
        switch (b) {
            case MOUSE_4: return mouseDown(InputConstants.MOUSE_BUTTON_4);
            case MOUSE_5: return mouseDown(InputConstants.MOUSE_BUTTON_5);
            default: { int k = keyCode(b); return k >= 0 && pressed(k); }
        }
    }

    //#if MC>=260300
    private static final InputConstants.Type KEYBOARD = InputConstants.Type.KEYBOARD;
    private static boolean pressed(int key) { return InputConstants.isKeyDown(key); }

    /** SDL_BUTTON_MASK(button) against the current mouse state. */
    static boolean mouseDown(int sdlButton) {
        return (SDLMouse.SDL_GetMouseState((FloatBuffer) null, (FloatBuffer) null) & (1 << (sdlButton - 1))) != 0;
    }
    //#else
    // 26.1 and 26.2 still use GLFW.
    private static final InputConstants.Type KEYBOARD = InputConstants.Type.KEYSYM;
    private static boolean pressed(int key) { return InputConstants.isKeyDown(Minecraft.getInstance().getWindow(), key); }
    static boolean mouseDown(int button) {
        return org.lwjgl.glfw.GLFW.glfwGetMouseButton(Minecraft.getInstance().getWindow().handle(), button) == org.lwjgl.glfw.GLFW.GLFW_PRESS;
    }
    //#endif

    // Apsis keybinds: keyboard keys use Minecraft's key names ("key.keyboard.j"); mouse buttons
    // are "mouse:<n>" in the core's numbering (2 = middle, 3/4 = side buttons).
    public String bindCode(Bind b) {
        if (b == Bind.MOUSE_4) return "mouse:3";
        if (b == Bind.MOUSE_5) return "mouse:4";
        return "key.keyboard." + b.modern;
    }

    public String mouseCode(int button) { return "mouse:" + button; }

    /** Core button numbering (0 left, 1 right, 2 middle, 3/4 side) to SDL's (1 left, 2 middle, 3 right, 4/5 side). */
    static int sdlButton(int core) {
        switch (core) {
            case 0: return InputConstants.MOUSE_BUTTON_LEFT;
            case 1: return InputConstants.MOUSE_BUTTON_RIGHT;
            case 2: return InputConstants.MOUSE_BUTTON_MIDDLE;
            //#if MC>=260300
            default: return core + 1;
            //#else
            default: return core;
            //#endif
        }
    }

    public boolean keyDown(String code) {
        try {
            if (code.startsWith("mouse:")) return mouseDown(sdlButton(Integer.parseInt(code.substring(6))));
            InputConstants.Key k = InputConstants.getKey(code);
            return k.getType() == KEYBOARD && k.getValue() >= 0 && pressed(k.getValue());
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
    public String minecraftVersion() { return SharedConstants.getCurrentVersion().name(); }

    private Screen here() { return mc.gui.screen(); }
    // The setScreen mixin swaps these vanilla screens for the Apsis ones when they're enabled.
    public void openSingleplayer() { mc.gui.setScreen(new SelectWorldScreen(here())); }
    public void openMultiplayer() { mc.gui.setScreen(new JoinMultiplayerScreen(here())); }
    public void openClassicSingleplayer() { ApsisFabric.classicOnce = true; openSingleplayer(); }
    public void openClassicMultiplayer() { ApsisFabric.classicOnce = true; openMultiplayer(); }
    public void openClassicPause() { ApsisFabric.classicOnce = true; mc.gui.setScreen(new PauseScreen(true)); }
    //#if MC>=260300
    public void openOptions() { mc.gui.setScreen(new OptionsScreen(here(), mc.options)); }
    //#else
    public void openOptions() { mc.gui.setScreen(new OptionsScreen(here(), mc.options, inWorld())); }
    //#endif

    public void openResourcePacks() {
        final Screen back = here();
        mc.gui.setScreen(new PackSelectionScreen(mc.getResourcePackRepository(), repo -> {
            mc.options.updateResourcePacks(repo);
            mc.gui.setScreen(back);
        }, mc.getResourcePackDirectory(), Component.translatable("resourcePack.title")));
    }

    public void openHudEditor() {
        ApsisConfigScreen s = new ApsisConfigScreen(here());
        s.ui().setLayout(true);
        mc.gui.setScreen(s);
    }

    public void createWorld() { final Screen back = here(); CreateWorldScreen.openFresh(mc, () -> mc.gui.setScreen(back)); }
    public void openWorld(String id) { final Screen back = here(); mc.createWorldOpenFlows().openWorld(id, () -> mc.gui.setScreen(back)); }
    public void resume() { mc.gui.setScreen(null); }

    public void disconnect() { mc.disconnectFromWorld(ClientLevel.DEFAULT_QUIT_MESSAGE); }

    /** Where Back goes from an Apsis menu: the pause menu in game, else the title screen. */
    void back(Menu menu) {
        if (menu instanceof PauseMenu) resume();
        else if (inWorld()) mc.gui.setScreen(new PauseScreen(true));
        else mc.gui.setScreen(new TitleScreen());
    }

    public List<Server> servers() {
        ServerList list = new ServerList(mc);
        list.load();
        List<Server> out = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) out.add(new Server(list.get(i).name, list.get(i).ip));
        return out;
    }

    public void addServer(String name, String address) {
        ServerList list = new ServerList(mc);
        list.load();
        list.add(new ServerData(name, address, ServerData.Type.OTHER), false);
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
                mc.gui.setScreen((Screen) c.getConstructor(Screen.class).newInstance(here()));
                return;
            } catch (ReflectiveOperationException | RuntimeException ignored) { }
        }
        openConfig();
    }

    public void openClassicMenu() { ApsisFabric.classicMenu = true; mc.gui.setScreen(new TitleScreen()); }
    public void openConfig() { mc.gui.setScreen(new ApsisConfigScreen(here())); }

    public void connect(String address) {
        if (!ServerAddress.isValidAddress(address)) return;
        // Switching servers from the pause menu: leave the current world first.
        if (mc.level != null) disconnect();
        ServerData data = new ServerData(address, address, ServerData.Type.OTHER);
        ConnectScreen.startConnecting(here() != null ? here() : new TitleScreen(), mc, ServerAddress.parseString(address), data, false, null);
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
        return inWorld() ? ((dev.apsis.fabric.mixin.BossOverlayAccessor) mc.gui.hud.getBossOverlay()).apsis$events().size() : 0;
    }

    public void actionBar(String message) { if (inWorld()) mc.gui.hud.setOverlayMessage(net.minecraft.network.chat.Component.literal(message), false); }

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
    public long worldTime() { return inWorld() ? mc.level.getOverworldClockTime() : -1; }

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
