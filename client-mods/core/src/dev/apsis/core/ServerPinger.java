package dev.apsis.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.HashMap;
import java.util.Hashtable;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/**
 * Pings servers for the Apsis server browser with the standard server-list status request,
 * so it behaves the same on every Minecraft version. Runs on background threads.
 */
public final class ServerPinger {
    public static final class Status {
        public volatile boolean done, online;
        public volatile int ping = -1, players = -1, maxPlayers = -1;
        public volatile String motd = "", version = "";
        final long startedAt = System.currentTimeMillis();
    }

    private static final ExecutorService POOL = Executors.newFixedThreadPool(4, new ThreadFactory() {
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "Apsis server pinger");
            t.setDaemon(true);
            return t;
        }
    });
    private static final Map<String, Status> CACHE = new HashMap<String, Status>();

    private ServerPinger() {}

    /** Latest status for an address, starting a ping if there's none or it's older than a minute. */
    public static synchronized Status get(final String address) {
        Status s = CACHE.get(address);
        if (s != null && (!s.done || System.currentTimeMillis() - s.startedAt < 60000)) return s;
        final Status fresh = new Status();
        CACHE.put(address, fresh);
        POOL.execute(new Runnable() { public void run() { ping(address, fresh); } });
        return fresh;
    }

    public static synchronized void refreshAll() { CACHE.clear(); }

    private static void ping(String address, Status st) {
        Socket socket = null;
        try {
            String host = address.trim();
            int port = 25565;
            boolean explicitPort = false;
            int colon = host.lastIndexOf(':');
            if (colon > 0 && host.indexOf(':') == colon) {
                port = Integer.parseInt(host.substring(colon + 1));
                host = host.substring(0, colon);
                explicitPort = true;
            }
            if (!explicitPort) {
                String[] srv = srv(host);
                if (srv != null) { host = srv[0]; port = Integer.parseInt(srv[1]); }
            }
            socket = new Socket();
            socket.setSoTimeout(5000);
            socket.connect(new InetSocketAddress(host, port), 4000);
            DataOutputStream out = new DataOutputStream(socket.getOutputStream());
            DataInputStream in = new DataInputStream(socket.getInputStream());

            ByteArrayOutputStream hs = new ByteArrayOutputStream();
            DataOutputStream h = new DataOutputStream(hs);
            h.writeByte(0x00);
            varint(h, 47);
            string(h, host);
            h.writeShort(port);
            varint(h, 1);
            packet(out, hs.toByteArray());
            packet(out, new byte[] {0x00});

            long sent = System.nanoTime();
            readVarint(in); // length
            if (readVarint(in) != 0x00) throw new IOException("bad status packet");
            byte[] json = new byte[readVarint(in)];
            in.readFully(json);
            int latency = (int) ((System.nanoTime() - sent) / 1000000L);
            parse(new String(json, "UTF-8"), st);

            // Ping/pong for a cleaner latency figure; some servers skip it, which is fine.
            try {
                ByteArrayOutputStream pp = new ByteArrayOutputStream();
                DataOutputStream p = new DataOutputStream(pp);
                p.writeByte(0x01);
                long t = System.currentTimeMillis();
                p.writeLong(t);
                long before = System.nanoTime();
                packet(out, pp.toByteArray());
                readVarint(in);
                if (readVarint(in) == 0x01) { in.readLong(); latency = (int) ((System.nanoTime() - before) / 1000000L); }
            } catch (IOException ignored) { }
            st.ping = latency;
            st.online = true;
        } catch (Exception e) {
            st.online = false;
        } finally {
            st.done = true;
            if (socket != null) try { socket.close(); } catch (IOException ignored) { }
        }
    }

    /** Looks up the _minecraft._tcp SRV record, like the game does. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static String[] srv(String host) {
        try {
            Hashtable env = new Hashtable();
            env.put("java.naming.factory.initial", "com.sun.jndi.dns.DnsContextFactory");
            env.put("java.naming.provider.url", "dns:");
            env.put("com.sun.jndi.dns.timeout.retries", "1");
            javax.naming.directory.DirContext ctx = new javax.naming.directory.InitialDirContext(env);
            javax.naming.directory.Attribute a = ctx.getAttributes("_minecraft._tcp." + host, new String[] {"SRV"}).get("srv");
            if (a == null) return null;
            String[] parts = a.get().toString().split(" ", 4);
            String target = parts[3].endsWith(".") ? parts[3].substring(0, parts[3].length() - 1) : parts[3];
            return new String[] {target, parts[2]};
        } catch (Throwable e) {
            return null;
        }
    }

    @SuppressWarnings("deprecation")
    private static void parse(String json, Status st) {
        JsonObject o = new JsonParser().parse(json).getAsJsonObject();
        if (o.has("players") && o.get("players").isJsonObject()) {
            JsonObject p = o.getAsJsonObject("players");
            if (p.has("online")) st.players = p.get("online").getAsInt();
            if (p.has("max")) st.maxPlayers = p.get("max").getAsInt();
        }
        if (o.has("version") && o.get("version").isJsonObject() && o.getAsJsonObject("version").has("name")) {
            st.version = stripCodes(o.getAsJsonObject("version").get("name").getAsString());
        }
        if (o.has("description")) {
            StringBuilder sb = new StringBuilder();
            text(o.get("description"), sb);
            st.motd = stripCodes(sb.toString()).replaceAll("\\s+", " ").trim();
        }
    }

    private static void text(JsonElement e, StringBuilder sb) {
        if (e == null || e.isJsonNull()) return;
        if (e.isJsonPrimitive()) { sb.append(e.getAsString()); return; }
        if (e.isJsonArray()) { for (JsonElement x : (JsonArray) e) text(x, sb); return; }
        JsonObject o = e.getAsJsonObject();
        if (o.has("text")) sb.append(o.get("text").getAsString());
        if (o.has("extra")) text(o.get("extra"), sb);
    }

    static String stripCodes(String s) { return s.replaceAll("\u00a7.", ""); }

    private static void packet(DataOutputStream out, byte[] body) throws IOException {
        varint(out, body.length);
        out.write(body);
        out.flush();
    }

    private static void varint(DataOutputStream out, int v) throws IOException {
        while ((v & ~0x7F) != 0) { out.writeByte((v & 0x7F) | 0x80); v >>>= 7; }
        out.writeByte(v);
    }

    private static int readVarint(DataInputStream in) throws IOException {
        int v = 0, shift = 0;
        while (true) {
            int b = in.readUnsignedByte();
            v |= (b & 0x7F) << shift;
            if ((b & 0x80) == 0) return v;
            shift += 7;
            if (shift > 35) throw new IOException("varint too long");
        }
    }

    private static void string(DataOutputStream out, String s) throws IOException {
        byte[] b = s.getBytes("UTF-8");
        varint(out, b.length);
        out.write(b);
    }
}
