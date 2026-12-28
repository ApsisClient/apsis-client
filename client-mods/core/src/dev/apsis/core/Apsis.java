package dev.apsis.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Apsis Client core: module registry, config, input bookkeeping. One instance per game. */
public final class Apsis {
    public static final String NAME = "Apsis Client";
    public static final String VERSION = "1.0.0";

    private static Apsis instance;
    public static Apsis get() { return instance; }

    public final List<Module> modules = new ArrayList<Module>();
    public final List<HudModule> hud = new ArrayList<HudModule>();

    public final Modules.Fps fps = add(new Modules.Fps());
    public final Modules.Cps cpsHud = add(new Modules.Cps());
    public final Modules.Keystrokes keystrokes = add(new Modules.Keystrokes());
    public final Modules.ArmorStatus armor = add(new Modules.ArmorStatus());
    public final Modules.PotionHud potions = add(new Modules.PotionHud());
    public final Modules.Coords coords = add(new Modules.Coords());
    public final Modules.Ping ping = add(new Modules.Ping());
    public final Modules.Reach reach = add(new Modules.Reach());
    public final Modules.Combo comboHud = add(new Modules.Combo());
    public final Modules.Spotify spotify = add(new Modules.Spotify());
    public final Visuals.ServerAddress serverAddress = add(new Visuals.ServerAddress());
    public final Visuals.PackDisplay packDisplay = add(new Visuals.PackDisplay());
    public final Visuals.Memory memory = add(new Visuals.Memory());
    public final Gadgets.Compass compass = add(new Gadgets.Compass());
    public final Gadgets.Speed speed = add(new Gadgets.Speed());
    public final Gadgets.Session session = add(new Gadgets.Session());
    public final Gadgets.Clock clock = add(new Gadgets.Clock());
    public final Gadgets.DayCounter dayCounter = add(new Gadgets.DayCounter());
    public final Gadgets.Stopwatch stopwatch = add(new Gadgets.Stopwatch());
    public final Gadgets.ItemCounter itemCounter = add(new Gadgets.ItemCounter());
    public final Gadgets.Experience experience = add(new Gadgets.Experience());
    public final Gadgets.BlockInfo blockInfo = add(new Gadgets.BlockInfo());
    public final Gadgets.DurabilityWarning durability = add(new Gadgets.DurabilityWarning());
    public final Gadgets.MouseStrokes mouseStrokes = add(new Gadgets.MouseStrokes());
    public final Gadgets.LowHealth lowHealth = add(new Gadgets.LowHealth());
    public final Gadgets.BouncingLogo bouncingLogo = add(new Gadgets.BouncingLogo());
    public final Extras.Scoreboard scoreboard = add(new Extras.Scoreboard());
    public final Extras.BossBar bossBar = add(new Extras.BossBar());
    public final Modules.ToggleSprint toggleSprint = add(new Modules.ToggleSprint());
    public final Modules.Crosshair crosshair = add(new Modules.Crosshair());
    public final Modules.Zoom zoom = add(new Modules.Zoom());
    public final Modules.Freelook freelook = add(new Modules.Freelook());
    public final Gadgets.SnapLook snapLook = add(new Gadgets.SnapLook());
    public final Modules.Fullbright fullbright = add(new Modules.Fullbright());
    public final Modules.HitColor hitColor = add(new Modules.HitColor());
    public final Modules.TimeChanger timeChanger = add(new Modules.TimeChanger());
    public final Visuals.Weather weather = add(new Visuals.Weather());
    public final Visuals.ClearGlass clearGlass = add(new Visuals.ClearGlass());
    public final Visuals.LowFire lowFire = add(new Visuals.LowFire());
    public final Modules.Hitboxes hitboxes = add(new Modules.Hitboxes());
    public final Extras.Waypoints waypoints = add(new Extras.Waypoints());
    public final Extras.BlockOutline blockOutline = add(new Extras.BlockOutline());
    public final Extras.TntTimer tntTimer = add(new Extras.TntTimer());
    public final Extras.ItemPhysics itemPhysics = add(new Extras.ItemPhysics());
    public final Extras.Tooltips tooltips = add(new Extras.Tooltips());
    public final Extras.ChatTweaks chatTweaks = add(new Extras.ChatTweaks());
    public final Extras.AutoText autoText = add(new Extras.AutoText());
    public final Modules.HudEditor hudEditor = add(new Modules.HudEditor());
    public final Modules.SpotifyPanel spotifyPanel = add(new Modules.SpotifyPanel());
    public final Modules.DiscordVoice discordVoice = add(new Modules.DiscordVoice());
    public final Modules.DiscordPanel discordPanel = add(new Modules.DiscordPanel());
    public final Modules.FriendsPanel friendsPanel = add(new Modules.FriendsPanel());
    public final Perf.EntityCulling entityCulling = add(new Perf.EntityCulling());
    public final Perf.Particles particles = add(new Perf.Particles());
    public final Perf.UnfocusedFps unfocused = add(new Perf.UnfocusedFps());
    public final Perf.Competitive competitive = add(new Perf.Competitive());
    public final Modules.MainMenu mainMenu = add(new Modules.MainMenu());
    public final Modules.Menus menus = add(new Modules.Menus());

    public final NowPlaying nowPlaying;
    /** Server TPS, fed by the platform's time-packet hook. */
    public final Visuals.Tps tpsMeter = new Visuals.Tps();
    private String tpsWorld;
    public final DiscordState discord;
    public final FriendsState friends;
    public String lastServer = "";
    /** Set by the Spotify Controller key: the next Right-Shift menu opens on the Spotify tab. */
    public boolean openOnSpotify;
    /** Set by the Discord panel key: the next Right-Shift menu opens on the Discord tab. */
    public boolean openOnDiscord;
    public boolean openOnFriends;
    /** Name shown for the reserved menu key. */
    public static final String MENU_KEY_NAME = "Apsis menu (Right Shift)";
    public final String platform;

    // Combat bookkeeping (Reach / Combo).
    public double lastReach;
    public long lastHitAt;
    public int combo;
    private int lastPlayerHurt;

    private final Modules.ClickCounter[] clicks = {new Modules.ClickCounter(), new Modules.ClickCounter()};
    private final File configFile;
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private boolean dirty;
    private long dirtySince;
    private boolean lastMenuKey;
    private final File gameStateFile;
    private String lastGameState;

    private Apsis(File gameDir, String platform) {
        this.platform = platform;
        this.configFile = new File(new File(gameDir, "config"), "apsis-client.json");
        String np = System.getProperty("apsis.nowplaying");
        String ctl = System.getProperty("apsis.control");
        this.nowPlaying = new NowPlaying(np != null && np.length() > 0 ? new File(np) : null,
            ctl != null && ctl.length() > 0 ? new File(ctl) : null);
        File bridge = nowPlaying.dir();
        this.discord = new DiscordState(bridge == null ? null : new File(bridge, "discord.json"), nowPlaying);
        this.friends = new FriendsState(bridge == null ? null : new File(bridge, "friends.json"), nowPlaying);
        this.gameStateFile = bridge == null ? null : new File(bridge, "gamestate.json");
        load();
    }

    /** Call once from the platform entry point. */
    public static Apsis init(File gameDir, String platform) {
        if (instance == null) instance = new Apsis(gameDir, platform);
        return instance;
    }

    private <T extends Module> T add(T m) {
        modules.add(m);
        if (m instanceof HudModule) hud.add((HudModule) m);
        return m;
    }

    /** Every module whose card key uses this key, other than {@code except}. */
    public List<Module> keyUsers(String code, Module except, Game g) {
        List<Module> out = new ArrayList<Module>();
        if (code == null || code.length() == 0) return out;
        for (Module m : modules) if (m != except && code.equals(m.cardKey().code(g))) out.add(m);
        return out;
    }

    public List<Module> byCategory(Module.Category c) {
        List<Module> out = new ArrayList<Module>();
        for (Module m : modules) if (m.category == c) out.add(m);
        return Collections.unmodifiableList(out);
    }

    /** Called by the platform when the server's time packet arrives (any thread). */
    public void onServerTime(long gameTime) { tpsMeter.onServerTime(gameTime); }

    public double tps() { return tpsMeter.tps(); }

    // ---------------------------------------------------------------- events

    /** Once per client tick (20/s). */
    public void tick(Game g) {
        nowPlaying.poll();
        discord.poll();
        friends.poll(g);
        reportGameState(g);
        for (Module m : modules) if (m.enabled) m.tick(g);
        if (!zoom.enabled) zoom.zooming = false;
        clearGlass.watch(g);
        String world = g.inWorld() ? String.valueOf(g.worldKey()) : null;
        if (world == null ? tpsWorld != null : !world.equals(tpsWorld)) { tpsMeter.reset(); tpsWorld = world; }
        competitive.process(g);

        // Right Shift opens the Apsis menu from in-game.
        boolean menuKey = g.bindDown(Bind.RIGHT_SHIFT);
        if (menuKey && !lastMenuKey && g.inWorld() && !g.screenOpen()) g.openConfig();
        lastMenuKey = menuKey;

        // Module keybinds (set on each card in the Right-Shift menu): press to toggle or open.
        boolean free = g.inWorld() && !g.screenOpen();
        for (Module m : modules) {
            if (m.cardKey() != m.keybind) continue; // Zoom / Freelook: held, handled by the module
            boolean down = m.keybind.code != null && m.keybind.code.length() > 0 && g.keyDown(m.keybind.code);
            if (down && !m.lastKeyDown && free) {
                if (m.action) m.run(g);
                else { m.toggle(); markDirty(); }
            }
            m.lastKeyDown = down;
        }

        if (g.inWorld()) {
            String addr = g.serverAddress();
            if (addr != null && addr.length() > 0 && !addr.equals(lastServer)) { lastServer = addr; markDirty(); }
            int hurt = g.playerHurtTime();
            if (hurt > lastPlayerHurt) combo = 0;     // we got hit
            lastPlayerHurt = hurt;
            if (combo > 0 && System.currentTimeMillis() - lastHitAt > 2500) combo = 0;
        } else {
            combo = 0;
        }

        if (dirty && System.currentTimeMillis() - dirtySince > 1500) save();
    }

    /**
     * Tells the launcher what you're doing (main menu, singleplayer or which server) for Discord
     * Rich Presence. Written only when it changes.
     */
    private void reportGameState(Game g) {
        if (gameStateFile == null) return;
        String state = !g.inWorld() ? "menu" : g.multiplayer() ? "server" : "singleplayer";
        String server = "server".equals(state) && g.serverAddress() != null ? g.serverAddress() : "";
        String key = state + "|" + server;
        if (key.equals(lastGameState)) return;
        lastGameState = key;
        JsonObject o = new JsonObject();
        o.addProperty("state", state);
        o.addProperty("version", g.minecraftVersion());
        if (server.length() > 0) o.addProperty("server", server);
        o.addProperty("updatedAt", System.currentTimeMillis());
        try {
            File tmp = new File(gameStateFile.getPath() + ".tmp");
            Writer w = new OutputStreamWriter(new FileOutputStream(tmp), "UTF-8");
            try { w.write(o.toString()); } finally { w.close(); }
            if (!tmp.renameTo(gameStateFile)) { gameStateFile.delete(); tmp.renameTo(gameStateFile); }
        } catch (Exception e) {
            System.err.println("[Apsis] Could not write game state: " + e);
        }
    }

    /** Mouse button press (0 = left, 1 = right) while in game. */
    public void onClick(int button) {
        if (button == 0 || button == 1) clicks[button].click();
    }

    public int cps(int button) { return clicks[button].get(); }

    /**
     * The local player attacked an entity.
     * @param distance eye-to-hit-point distance in blocks
     * @param targetWasHittable false if the target was still in its damage cooldown (not a new hit)
     */
    public void onAttack(double distance, boolean targetWasHittable) {
        lastReach = distance;
        lastHitAt = System.currentTimeMillis();
        if (targetWasHittable) combo++;
    }

    /** Draws every enabled HUD element (not the crosshair). */
    public void renderHud(Render r, Game g) {
        if (lowHealth.enabled) lowHealth.render(r, g);
        for (HudModule m : hud) if (m.enabled) m.render(r, g, false);
        if (bouncingLogo.enabled) bouncingLogo.render(r);
    }

    // ---------------------------------------------------------------- config

    public void markDirty() {
        if (!dirty) dirtySince = System.currentTimeMillis();
        dirty = true;
    }

    public void save() {
        dirty = false;
        JsonObject root = new JsonObject();
        root.addProperty("version", VERSION);
        root.addProperty("lastServer", lastServer);
        JsonObject mods = new JsonObject();
        for (Module m : modules) mods.add(m.id, m.save());
        root.add("modules", mods);
        try {
            configFile.getParentFile().mkdirs();
            File tmp = new File(configFile.getPath() + ".tmp");
            Writer w = new OutputStreamWriter(new FileOutputStream(tmp), "UTF-8");
            try { gson.toJson(root, w); } finally { w.close(); }
            if (!tmp.renameTo(configFile)) {
                configFile.delete();
                tmp.renameTo(configFile);
            }
        } catch (Exception e) {
            System.err.println("[Apsis] Could not save config: " + e);
        }
    }

    @SuppressWarnings("deprecation")
    private void load() {
        if (!configFile.isFile()) return;
        Reader rd = null;
        try {
            rd = new InputStreamReader(new FileInputStream(configFile), "UTF-8");
            JsonObject root = new JsonParser().parse(rd).getAsJsonObject();
            if (root.has("lastServer")) lastServer = root.get("lastServer").getAsString();
            JsonObject mods = root.has("modules") ? root.getAsJsonObject("modules") : new JsonObject();
            for (Module m : modules) if (mods.has(m.id)) m.load(mods.getAsJsonObject(m.id));
        } catch (Exception e) {
            System.err.println("[Apsis] Config unreadable, using defaults: " + e);
        } finally {
            if (rd != null) try { rd.close(); } catch (Exception ignored) {}
        }
    }
}
