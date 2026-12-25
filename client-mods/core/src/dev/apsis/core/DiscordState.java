package dev.apsis.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Discord voice channel and connection state, read from the file the Apsis launcher keeps up to
 * date (the game never talks to Discord itself), plus mute / deafen / volume requests sent back
 * through the launcher's command folder.
 */
public final class DiscordState {
    /** One person in the voice channel. */
    public static final class Member {
        public final String id, name;
        public final boolean self, mute, deaf, bot;
        public boolean speaking;
        public int volume;
        Member(String id, String name, boolean self, boolean speaking, boolean mute, boolean deaf, boolean bot, int volume) {
            this.id = id; this.name = name; this.self = self; this.speaking = speaking;
            this.mute = mute; this.deaf = deaf; this.bot = bot; this.volume = volume;
        }
    }

    /** off, no-client-id, not-running, connecting, connected or error (empty before the first read). */
    public String connection = "";
    public String error, user, activity;
    public boolean presenceEnabled;
    /** unauthorized, authorizing, ok or error. */
    public String voice = "unauthorized";
    public String voiceError;
    public String channel, guild;
    public boolean selfMute, selfDeaf;
    public List<Member> members = Collections.emptyList();
    public long updatedAt;

    private final File file;
    private final NowPlaying bridge;
    private long lastCheck, lastModified, lastLength;
    /** Volume changes waiting to be sent (dragging a slider sends one command, not dozens). */
    private String pendingVolumeUser;
    private int pendingVolume;
    private long pendingVolumeAt;
    private long overrideUntil;

    DiscordState(File file, NowPlaying bridge) {
        this.file = file;
        this.bridge = bridge;
    }

    /** True when the game was started by the Apsis launcher (so the bridge exists). */
    public boolean available() { return file != null && bridge.canControl(); }

    public boolean connected() { return "connected".equals(connection); }
    public boolean voiceReady() { return connected() && "ok".equals(voice); }
    public boolean inChannel() { return voiceReady() && channel != null; }

    public int speakingCount() {
        int n = 0;
        for (Member m : members) if (m.speaking) n++;
        return n;
    }

    // ------------------------------------------------------------ commands

    public void toggleMute() {
        if (send("{\"action\":\"discordMute\"}")) {
            selfMute = !selfMute;
            if (!selfMute) selfDeaf = false; // Discord undeafens when you unmute
            overrideUntil = System.currentTimeMillis() + 1500;
        }
    }

    public void toggleDeafen() {
        if (send("{\"action\":\"discordDeafen\"}")) {
            selfDeaf = !selfDeaf;
            if (selfDeaf) selfMute = true;
            overrideUntil = System.currentTimeMillis() + 1500;
        }
    }

    public void authorize() {
        if (send("{\"action\":\"discordAuthorize\"}")) { voice = "authorizing"; voiceError = null; overrideUntil = System.currentTimeMillis() + 1500; }
    }

    /** Sets someone's volume (0-200 %) locally right away; sent to Discord when the drag settles. */
    public void setVolume(Member m, int volume) {
        if (m == null || m.self) return;
        volume = Math.max(0, Math.min(200, volume));
        m.volume = volume;
        pendingVolumeUser = m.id;
        pendingVolume = volume;
        pendingVolumeAt = System.currentTimeMillis();
        overrideUntil = pendingVolumeAt + 1500;
    }

    private boolean send(String json) {
        if (!available()) return false;
        return bridge.send(json);
    }

    private void flushVolume() {
        if (pendingVolumeUser == null || System.currentTimeMillis() - pendingVolumeAt < 150) return;
        JsonObject o = new JsonObject();
        o.addProperty("action", "discordVolume");
        o.addProperty("userId", pendingVolumeUser);
        o.addProperty("volume", pendingVolume);
        send(o.toString());
        pendingVolumeUser = null;
    }

    // ------------------------------------------------------------ reading

    /**
     * Re-reads the file when it changed. Speaking indicators need ~0.1 s updates, but older Java
     * versions only see whole-second modification times, so the file is also re-read while it
     * was written in the last two seconds, and when its size changed.
     */
    public void poll() {
        flushVolume();
        long now = System.currentTimeMillis();
        if (file == null || now - lastCheck < 100) return;
        lastCheck = now;
        long mod = file.lastModified();
        if (mod == 0) { connection = ""; members = Collections.emptyList(); return; }
        long len = file.length();
        boolean recent = now - mod < 2000;
        if (mod == lastModified && len == lastLength && !recent) return;
        lastModified = mod;
        lastLength = len;
        JsonObject o = NowPlaying.read(file);
        if (o == null) return;
        if (now < overrideUntil) {
            // Keep our optimistic mute / volume values until the launcher has caught up.
            readKeepingLocal(o);
            return;
        }
        apply(o, false);
    }

    private void readKeepingLocal(JsonObject o) {
        boolean m = selfMute, d = selfDeaf;
        String v = voice;
        List<Member> before = members;
        apply(o, true);
        selfMute = m; selfDeaf = d;
        if ("authorizing".equals(v) && "unauthorized".equals(voice)) voice = v;
        for (Member nm : members) for (Member om : before) if (om.id.equals(nm.id)) nm.volume = om.volume;
    }

    private void apply(JsonObject o, boolean keep) {
        connection = str(o, "connection", "");
        error = str(o, "error", null);
        user = str(o, "user", null);
        activity = str(o, "activity", null);
        // Plain characters in game: older fonts have no music note or middle dot.
        if (activity != null) activity = activity.replace("\u266B ", "").replace(" \u00B7 ", " | ").replace("\u2014", "-").replace("\u2022", "-");
        presenceEnabled = bool(o, "presenceEnabled");
        voice = str(o, "voice", "unauthorized");
        voiceError = str(o, "voiceError", null);
        JsonElement ch = o.get("channel");
        if (ch != null && ch.isJsonObject()) {
            channel = str(ch.getAsJsonObject(), "name", "Voice channel");
            guild = str(ch.getAsJsonObject(), "guild", "");
        } else {
            channel = null; guild = null;
        }
        JsonElement self = o.get("self");
        if (self != null && self.isJsonObject()) {
            selfMute = bool(self.getAsJsonObject(), "mute");
            selfDeaf = bool(self.getAsJsonObject(), "deaf");
        }
        List<Member> list = new ArrayList<Member>();
        JsonElement ms = o.get("members");
        if (ms != null && ms.isJsonArray()) {
            JsonArray arr = ms.getAsJsonArray();
            for (int i = 0; i < arr.size() && i < 99; i++) {
                try {
                    JsonObject m = arr.get(i).getAsJsonObject();
                    String id = str(m, "id", null);
                    if (id == null) continue;
                    list.add(new Member(id, str(m, "name", "?"), bool(m, "self"), bool(m, "speaking"), bool(m, "mute"),
                        bool(m, "deaf"), bool(m, "bot"), m.has("volume") ? m.get("volume").getAsInt() : 100));
                } catch (RuntimeException ignored) { }
            }
        }
        members = list;
        updatedAt = o.has("updatedAt") ? o.get("updatedAt").getAsLong() : 0;
    }

    /** Short status line for the Discord tab and the HUD's empty state. */
    public String statusText() {
        if (!available()) return "Start Minecraft from the Apsis launcher to see Discord here.";
        if (connection.length() == 0 || "off".equals(connection)) return "Discord is off. Turn on Rich Presence in the Apsis launcher's Settings.";
        if ("no-client-id".equals(connection)) return "Add a Discord application ID in the Apsis launcher's Settings.";
        if ("not-running".equals(connection)) return "Discord isn't running. Open the Discord app.";
        if ("connecting".equals(connection)) return "Connecting to Discord...";
        if ("error".equals(connection)) return error != null ? error : "Couldn't connect to Discord.";
        return "Connected" + (user != null ? " as " + user : "");
    }

    private static String str(JsonObject o, String k, String def) {
        JsonElement e = o.get(k);
        return e == null || e.isJsonNull() ? def : e.getAsString();
    }

    private static boolean bool(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e != null && !e.isJsonNull() && e.getAsBoolean();
    }
}
