package dev.apsis.core;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/** Read-only view of the game the core needs, plus the few actions menus trigger. */
public interface Game {
    enum Move { FORWARD, BACK, LEFT, RIGHT, JUMP, SNEAK, SPRINT, ATTACK, USE }

    final class Item {
        public final Object handle;
        public final int damage, maxDamage, count;
        public Item(Object handle, int damage, int maxDamage, int count) {
            this.handle = handle; this.damage = damage; this.maxDamage = maxDamage; this.count = count;
        }
    }

    final class Effect {
        public final String name;
        public final int amplifier, durationTicks;
        public final boolean beneficial, infinite;
        public final Object handle;
        public Effect(String name, int amplifier, int durationTicks, boolean beneficial, boolean infinite, Object handle) {
            this.name = name; this.amplifier = amplifier; this.durationTicks = durationTicks;
            this.beneficial = beneficial; this.infinite = infinite; this.handle = handle;
        }
    }

    /** A saved server from servers.dat. */
    final class Server {
        public final String name, address;
        public Server(String name, String address) { this.name = name; this.address = address; }
    }

    /** A singleplayer world. */
    final class World {
        public final String id, name, detail;
        public final long lastPlayed;
        public final boolean locked;
        /** The world open in this game right now (locked, but not by another game). */
        public final boolean current;
        public World(String id, String name, String detail, long lastPlayed, boolean locked) {
            this(id, name, detail, lastPlayed, locked, false);
        }
        public World(String id, String name, String detail, long lastPlayed, boolean locked, boolean current) {
            this.id = id; this.name = name; this.detail = detail; this.lastPlayed = lastPlayed;
            this.locked = locked || current; this.current = current;
        }
    }

    /** The scoreboard sidebar as the server sent it (null when there is none). */
    final class Sidebar {
        public final Object title;
        /** Player/team names and scores, top to bottom, as platform text handles (see {@link Render#richText}). */
        public final List<Object> names, scores;
        public Sidebar(Object title, List<Object> names, List<Object> scores) {
            this.title = title; this.names = names; this.scores = scores;
        }
    }

    boolean inWorld();
    boolean screenOpen();
    boolean multiplayer();
    /** Address of the current server, or null in singleplayer / menus. */
    String serverAddress();
    int fps();
    /** Latency in ms, or -1 when unknown / singleplayer. */
    int ping();
    double x();
    double y();
    double z();
    float yaw();
    String biome();
    /** Helmet, chestplate, leggings, boots (null entries for empty slots). */
    List<Item> armor();
    Item mainHand();
    List<Effect> effects();
    boolean moveDown(Move m);
    String moveKeyName(Move m);
    /** Raw keyboard/mouse state for Apsis binds (zoom, freelook, menu). */
    boolean bindDown(Bind b);
    /** The platform key name for a default {@link Bind} (see {@link Setting.Key}). */
    String bindCode(Bind b);
    /** Whether the key or mouse button with this platform key name is held. */
    boolean keyDown(String code);
    /** Short display name ("J", "Left Alt", "Mouse 4"). */
    String keyLabel(String code);
    /** Platform key name for a mouse button in the core's numbering (2 = middle, 3/4 = side). */
    String mouseCode(int button);
    int playerHurtTime();
    String minecraftVersion();

    // Actions used by the title screen and the Right-Shift menu.
    /** Apsis world list (or vanilla's when the Apsis one is off). */
    void openSingleplayer();
    /** Apsis server browser (or vanilla's when the Apsis one is off). */
    void openMultiplayer();
    void openClassicSingleplayer();
    void openClassicMultiplayer();
    void openClassicPause();
    void openResourcePacks();
    void openHudEditor();
    void createWorld();
    void openWorld(String id);
    /** Closes the current screen (back to the game). */
    void resume();
    /** Leaves the world or server and goes to the main menu. */
    void disconnect();
    /** Saved servers, in servers.dat order. */
    List<Server> servers();
    void addServer(String name, String address);
    /** Singleplayer worlds, newest first; null while still loading. */
    List<World> worlds();
    boolean windowFocused();

    /** Competitive Max FPS: the platform's option values for the preset (option key to value). */
    Map<String, String> competitivePreset(int renderDistance);
    Map<String, String> readOptions(Collection<String> keys);
    void writeOptions(Map<String, String> values);
    void openOptions();
    void openMods();
    void openClassicMenu();
    void openConfig();
    void connect(String address);
    void quit();
    String clipboard();
    /** True if the platform has a separate mod list screen ("Mods" button). */
    boolean hasModList();

    // Added for Waypoints, AutoText, Scoreboard and Boss Bar.
    /** Which world waypoints belong to: "server:host" or "sp:World Name" (null outside worlds). */
    default String worldKey() { return null; }
    /** Dimension id, e.g. "minecraft:overworld". */
    default String dimension() { return "minecraft:overworld"; }
    /** Sends a chat line, or a command when it starts with "/". */
    default void sendChat(String message) {}
    default Sidebar sidebar() { return null; }
    /** Boss bars on screen now. */
    default int bossBars() { return 0; }
    /** Shows a short line above the hotbar. */
    default void actionBar(String message) {}

    // Added for Server Address, Pack Display, the status text and Clear Glass.
    /** Name of the top resource pack you picked, or null with only the default pack. */
    default String packName() { return null; }
    default boolean sprinting() { return false; }
    default boolean sneaking() { return false; }
    default boolean flying() { return false; }
    // Added for the Gadgets modules.
    /** Items the Item Counter knows. */
    enum Kind { ARROW, PEARL, GOLDEN_APPLE, SPLASH_POTION, TOTEM }
    /** Up / down angle: -90 is straight up. */
    float pitch();
    /** In half hearts. */
    float health();
    int xpLevel();
    /** 0..1 towards the next level. */
    float xpProgress();
    /** Total XP the current level needs. */
    int xpNeeded();
    /** Overworld clock in ticks since day 1 began, or -1 when unknown. */
    long worldTime();
    /** All of these in your inventory as one item with the total count; null for none. */
    Item count(Kind kind);
    /** {name, "x, y, z"} of the block under the crosshair within reach, or null. */
    String[] lookingAt();
    /** 0 = first person, 1 = third person from behind, 2 = from the front. */
    int perspective();
    void setPerspective(int p);

    /** Reloads resource packs (block textures), like F3+T. */
    default void reloadResources() {}
}
