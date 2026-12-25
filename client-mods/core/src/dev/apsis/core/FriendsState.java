package dev.apsis.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Your friends and the open chat, read from the file the Apsis launcher keeps up to date. The game
 * never connects to the friends service or holds your sign-in: requests go through the launcher.
 */
public final class FriendsState {
    public static final int MAX_MESSAGE = 200;

    public static final class Friend {
        public final String id, name, state, status, version, activity;
        public final int unread;
        Friend(JsonObject o) {
            id = str(o, "id"); name = clean(str(o, "username")); state = str(o, "state"); status = str(o, "status");
            version = clean(str(o, "version")); activity = clean(str(o, "activity"));
            unread = o.has("unread") && o.get("unread").isJsonPrimitive() ? o.get("unread").getAsInt() : 0;
        }
        public boolean isFriend() { return "friend".equals(state); }
        /** They asked you. */
        public boolean received() { return "received".equals(state); }
        public boolean online() { return isFriend() && !"offline".equals(status); }
        public String statusText() {
            if (received()) return "Wants to be friends";
            if (!isFriend()) return "Request sent";
            if ("ingame".equals(status)) return "Minecraft" + (version.length() > 0 ? " " + version : "") + (activity.length() > 0 ? "  |  " + activity : "");
            return "online".equals(status) ? "In the launcher" : "Offline";
        }
    }

    public static final class Message {
        public final boolean mine;
        public final String body;
        Message(boolean mine, String body) { this.mine = mine; this.body = body; }
    }

    /** connecting, needs-name, ready or error (empty before the first read). */
    public String status = "";
    public String error = "", me = "", code = "";
    public boolean demo;
    public List<Friend> friends = Collections.emptyList();
    /** The chat the launcher is sending us, and its messages (oldest first). */
    public String chatId = "";
    public List<Message> messages = Collections.emptyList();
    /** Answer to the last request (e.g. "No one with that username"). */
    public String notice = "";
    public boolean noticeBad;
    public long noticeAt;

    private final File file;
    private final NowPlaying bridge;
    private long lastCheck, lastModified, lastLength, lastPing = System.currentTimeMillis();

    FriendsState(File file, NowPlaying bridge) { this.file = file; this.bridge = bridge; }

    public boolean available() { return file != null && bridge.canControl(); }
    public boolean ready() { return available() && "ready".equals(status); }

    public Friend find(String id) {
        for (Friend f : friends) if (f.id.equals(id)) return f;
        return null;
    }

    public int unread() {
        int n = 0;
        for (Friend f : friends) n += f.unread;
        return n;
    }

    // ------------------------------------------------------------ requests

    public void open(String id) { chatId = ""; messages = Collections.emptyList(); send("friendOpen", "id", id, null, null); }
    public void close() { send("friendClose", null, null, null, null); }
    public void add(String handle) { send("friendAdd", "handle", handle, null, null); }
    public void accept(String id) { send("friendAccept", "id", id, null, null); }
    /** Declines a request, or cancels one you sent. */
    public void decline(String id) { send("friendDecline", "id", id, null, null); }

    public void message(String id, String text) {
        if (!send("friendSend", "id", id, "text", text)) return;
        List<Message> l = new ArrayList<Message>(messages);
        l.add(new Message(true, clean(text))); // shown right away; the launcher's next update confirms it
        messages = l;
    }

    private boolean send(String action, String k1, String v1, String k2, String v2) {
        if (!available()) return false;
        JsonObject o = new JsonObject();
        o.addProperty("action", action);
        if (k1 != null) o.addProperty(k1, v1);
        if (k2 != null) o.addProperty(k2, v2);
        return bridge.send(o.toString());
    }

    // ------------------------------------------------------------- reading

    public void poll(Game g) {
        long now = System.currentTimeMillis();
        if (file == null || now - lastCheck < 200) return;
        lastCheck = now;
        long mod = file.lastModified(), len = file.length();
        if (mod == 0) { status = ""; return; }
        // Old Java versions only see whole seconds, so keep re-reading a file that just changed.
        if (mod == lastModified && len == lastLength && now - mod > 2000) return;
        lastModified = mod;
        lastLength = len;
        JsonObject o = NowPlaying.read(file);
        if (o == null) return;
        try { apply(o, g); } catch (RuntimeException e) { System.err.println("[Apsis] Bad friends file: " + e); }
    }

    private void apply(JsonObject o, Game g) {
        status = str(o, "status"); error = clean(str(o, "error"));
        demo = "demo".equals(str(o, "mode"));
        me = clean(str(o, "username")); code = str(o, "code");
        List<Friend> l = new ArrayList<Friend>();
        for (JsonElement e : array(o, "friends")) l.add(new Friend(e.getAsJsonObject()));
        friends = l;
        List<Message> ms = new ArrayList<Message>();
        for (JsonElement e : array(o, "messages")) {
            JsonObject m = e.getAsJsonObject();
            ms.add(new Message(m.has("mine") && m.get("mine").getAsBoolean(), clean(str(m, "body"))));
        }
        chatId = str(o, "chatId"); messages = ms;
        JsonElement n = o.get("notice");
        if (n != null && n.isJsonObject()) { notice = clean(str(n.getAsJsonObject(), "text")); noticeBad = "true".equals(str(n.getAsJsonObject(), "bad")); noticeAt = time(n.getAsJsonObject()); }
        JsonElement p = o.get("ping");
        if (p != null && p.isJsonObject() && time(p.getAsJsonObject()) > lastPing) {
            lastPing = time(p.getAsJsonObject());
            if (g.inWorld() && Apsis.get().friendsPanel.notify.value) g.actionBar(clean(str(p.getAsJsonObject(), "text")));
        }
    }

    private static long time(JsonObject o) { return o.has("at") ? o.get("at").getAsLong() : 0; }
    private static JsonArray array(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e != null && e.isJsonArray() ? e.getAsJsonArray() : new JsonArray();
    }
    private static String str(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e == null || !e.isJsonPrimitive() ? "" : e.getAsString();
    }
    /** No line breaks or Minecraft color codes: this is other people's text. */
    private static String clean(String s) { return s.replaceAll("[\\u0000-\\u001F\\u007F]+", " ").replace("\u00A7", ""); }
}
