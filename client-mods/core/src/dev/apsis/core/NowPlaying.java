package dev.apsis.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Reads the now-playing snapshot the Apsis launcher writes (no Spotify API calls from the game).
 * The file is re-read at most once a second, and only when it changed.
 */
public final class NowPlaying {
    public boolean active, playing, shuffle;
    public String title = "", artist = "", uri = "";
    /** off, context (repeat all) or track (repeat one). */
    public String repeat = "off";
    public long progressMs, durationMs, updatedAt;

    /** A song, playlist or album from the launcher's Liked Songs or search answer. */
    public static final class Track {
        public final String uri, name, artists;
        public final long durationMs;
        Track(String uri, String name, String artists, long durationMs) {
            this.uri = uri; this.name = name; this.artists = artists; this.durationMs = durationMs;
        }
        public boolean isTrack() { return uri.startsWith("spotify:track:"); }
    }

    private final File file, controlDir, likedFile, searchFile;
    private long lastCheck, lastModified;

    // Liked Songs and search answers, re-read when the files change (only while the tab is open).
    private List<Track> liked = Collections.emptyList();
    private String likedError;
    private long likedModified, likedCheck;
    private boolean likedRequested;
    private String searchId = "", searchQuery = "", searchError;
    private List<Track> searchResults = Collections.emptyList();
    private long searchModified, searchCheck, searchSentAt;
    private boolean searchPending;

    NowPlaying(File file, File controlDir) {
        this.file = file;
        this.controlDir = controlDir;
        File dir = file == null ? null : file.getParentFile();
        this.likedFile = dir == null ? null : new File(dir, "spotify-liked.json");
        this.searchFile = dir == null ? null : new File(dir, "spotify-search.json");
    }

    /** The launcher's bridge folder (null when the game wasn't started by Apsis). */
    File dir() { return file == null ? null : file.getParentFile(); }

    /** True when the launcher can take playback commands from the game. */
    public boolean canControl() { return controlDir != null; }

    /**
     * Asks the launcher to run "next", "previous" or "toggle" on Spotify. The game never talks
     * to Spotify itself: it drops a tiny command file the launcher picks up within ~0.3 s.
     */
    public void control(String action) {
        if (!send(action)) return;
        // Show the change right away; the launcher's next snapshot confirms it.
        if ("toggle".equals(action)) {
            progressMs = progressNow();
            updatedAt = System.currentTimeMillis();
            playing = !playing;
        } else if ("shuffle".equals(action)) {
            shuffle = !shuffle;
        } else if ("repeat".equals(action)) {
            repeat = "off".equals(repeat) ? "context" : "context".equals(repeat) ? "track" : "off";
        }
    }

    /** Plays a song (inside Liked Songs when {@code fromLiked}), or a playlist / album. */
    public void play(Track t, boolean fromLiked) {
        JsonObject o = new JsonObject();
        if (t.isTrack()) {
            o.addProperty("action", "playTrack");
            o.addProperty("uri", t.uri);
            if (fromLiked) o.addProperty("context", "liked");
        } else {
            o.addProperty("action", "playContext");
            o.addProperty("uri", t.uri);
        }
        if (send(o.toString())) {
            title = t.name; artist = t.artists; uri = t.uri; playing = true;
            progressMs = 0; durationMs = t.durationMs; updatedAt = System.currentTimeMillis();
        }
    }

    /** Asks the launcher to search Spotify; the answer arrives in {@link #searchResults()}. */
    public void search(String query) {
        query = query.trim();
        if (query.length() == 0) { searchQuery = ""; searchResults = Collections.emptyList(); searchPending = false; return; }
        JsonObject o = new JsonObject();
        o.addProperty("action", "search");
        o.addProperty("query", query);
        String id = Long.toString(System.currentTimeMillis(), 36);
        o.addProperty("id", id);
        if (send(o.toString())) {
            searchId = id; searchQuery = query; searchPending = true; searchError = null;
            searchSentAt = System.currentTimeMillis();
        }
    }

    /** Asks the launcher to re-read Liked Songs from Spotify. */
    public void refreshLiked() {
        JsonObject o = new JsonObject();
        o.addProperty("action", "liked");
        if (send(o.toString())) likedRequested = true;
    }

    /** Drops one command file for the launcher (picked up within ~0.3 s). */
    boolean send(String text) {
        if (controlDir == null) return false;
        try {
            controlDir.mkdirs();
            File f = new File(controlDir, System.currentTimeMillis() + "-" + (int) (Math.random() * 1e6) + ".cmd");
            java.io.Writer w = new java.io.OutputStreamWriter(new java.io.FileOutputStream(f), "UTF-8");
            try { w.write(text); } finally { w.close(); }
            lastModified = 0;
            return true;
        } catch (Exception e) {
            System.err.println("[Apsis] Launcher command failed: " + e);
            return false;
        }
    }

    // ------------------------------------------------------------ library

    public List<Track> liked() {
        long now = System.currentTimeMillis();
        if (likedFile != null && now - likedCheck > 500) {
            likedCheck = now;
            long mod = likedFile.lastModified();
            if (mod != 0 && mod != likedModified) {
                likedModified = mod;
                JsonObject o = read(likedFile);
                if (o != null) {
                    liked = tracks(o, "tracks");
                    likedError = str(o, "error");
                    likedRequested = false;
                }
            }
        }
        return liked;
    }

    public boolean likedLoading() { return likedRequested || (likedModified == 0 && controlDir != null); }
    public String likedError() { return likedError; }

    public List<Track> searchResults() {
        long now = System.currentTimeMillis();
        if (searchPending && searchFile != null && now - searchCheck > 200) {
            searchCheck = now;
            long mod = searchFile.lastModified();
            if (mod != 0 && mod != searchModified) {
                searchModified = mod;
                JsonObject o = read(searchFile);
                if (o != null && searchId.equals(str(o, "id"))) {
                    List<Track> all = new ArrayList<Track>(tracks(o, "tracks"));
                    all.addAll(tracks(o, "playlists"));
                    all.addAll(tracks(o, "albums"));
                    searchResults = all;
                    searchError = str(o, "error");
                    searchPending = false;
                }
            }
            if (searchPending && now - searchSentAt > 8000) {
                searchPending = false;
                searchError = "No answer from the Apsis launcher. Is it still open?";
            }
        }
        return searchResults;
    }

    public boolean searchPending() { return searchPending; }
    public String searchError() { return searchError; }
    public String searchQuery() { return searchQuery; }

    @SuppressWarnings("deprecation")
    static JsonObject read(File f) {
        Reader rd = null;
        try {
            rd = new InputStreamReader(new FileInputStream(f), "UTF-8");
            return new JsonParser().parse(rd).getAsJsonObject();
        } catch (Exception e) {
            return null;
        } finally {
            if (rd != null) try { rd.close(); } catch (Exception ignored) {}
        }
    }

    private static String str(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e == null || e.isJsonNull() ? null : e.getAsString();
    }

    private static List<Track> tracks(JsonObject o, String key) {
        List<Track> out = new ArrayList<Track>();
        JsonElement e = o.get(key);
        if (e == null || !e.isJsonArray()) return out;
        JsonArray arr = e.getAsJsonArray();
        for (int i = 0; i < arr.size(); i++) {
            try {
                JsonObject t = arr.get(i).getAsJsonObject();
                String uri = str(t, "uri");
                if (uri == null) continue;
                String name = str(t, "name"), artists = str(t, "artists");
                long dur = t.has("durationMs") && !t.get("durationMs").isJsonNull() ? t.get("durationMs").getAsLong() : 0;
                out.add(new Track(uri, name == null ? "" : name, artists == null ? "" : artists, dur));
            } catch (RuntimeException ignored) { }
        }
        return out;
    }

    void poll() {
        long now = System.currentTimeMillis();
        if (file == null || now - lastCheck < 1000) return;
        lastCheck = now;
        long mod = file.lastModified();
        if (mod == 0) { active = false; return; }
        if (mod == lastModified) return;
        lastModified = mod;
        Reader rd = null;
        try {
            rd = new InputStreamReader(new FileInputStream(file), "UTF-8");
            @SuppressWarnings("deprecation")
            JsonObject o = new JsonParser().parse(rd).getAsJsonObject();
            active = o.has("active") && o.get("active").getAsBoolean();
            playing = o.has("playing") && o.get("playing").getAsBoolean();
            title = o.has("title") && !o.get("title").isJsonNull() ? o.get("title").getAsString() : "";
            artist = o.has("artist") && !o.get("artist").isJsonNull() ? o.get("artist").getAsString() : "";
            progressMs = o.has("progressMs") ? o.get("progressMs").getAsLong() : 0;
            durationMs = o.has("durationMs") ? o.get("durationMs").getAsLong() : 0;
            shuffle = o.has("shuffle") && o.get("shuffle").getAsBoolean();
            repeat = o.has("repeat") && !o.get("repeat").isJsonNull() ? o.get("repeat").getAsString() : "off";
            uri = o.has("uri") && !o.get("uri").isJsonNull() ? o.get("uri").getAsString() : "";
            updatedAt = o.has("updatedAt") ? o.get("updatedAt").getAsLong() : mod;
        } catch (Exception e) {
            active = false;
        } finally {
            if (rd != null) try { rd.close(); } catch (Exception ignored) {}
        }
    }

    /** The title screen has no client tick of its own on every platform, so it polls here. */
    public void pollFromMenu() { poll(); }

    /** True when there's a track to show and the launcher has written recently. */
    public boolean showable() {
        return active && title.length() > 0 && System.currentTimeMillis() - updatedAt < 120000;
    }

    public long progressNow() {
        long p = progressMs;
        if (playing) p += System.currentTimeMillis() - updatedAt;
        return durationMs > 0 ? Math.min(p, durationMs) : p;
    }

    public static String time(long ms) {
        long s = ms / 1000;
        return (s / 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60);
    }
}
