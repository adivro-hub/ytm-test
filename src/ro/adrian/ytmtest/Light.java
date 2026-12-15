package ro.adrian.ytmtest;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 1.3: one Shelly switch (a lamp) through Shelly Cloud, "Control API v2": POST /v2/devices/api/get and .../set/switch with
 * the account's key in the address. The server, the key and the device are typed on this phone and stay in its settings:
 * never logged, never sent to the car. The key goes only to https://*.shelly.cloud. One request a second at most.
 */
class Light {
    static volatile Boolean on;        // null: not known
    static volatile boolean busy;
    static volatile String err;
    static volatile long at;           // the last answer
    private static long sent;
    private static final ExecutorService Q = Executors.newSingleThreadExecutor();

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("ytm", Context.MODE_PRIVATE); }
    static boolean set(Context c) { return !prefs(c).getString("lightHost", "").isEmpty() && !prefs(c).getString("lightKey", "").isEmpty() && !prefs(c).getString("lightId", "").isEmpty(); }

    /** The server out of what was pasted (an address, or the whole URL of a shortcut); null when it is not Shelly's. */
    static String host(String s) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^\\s*(?:https://)?([a-z0-9-]+(?:\\.[a-z0-9-]+)*\\.shelly\\.cloud)(?:[:/?].*)?\\s*$", java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.DOTALL).matcher(s == null ? "" : s);
        return m.matches() ? m.group(1).toLowerCase(java.util.Locale.ROOT) : null;
    }
    /** The key in a pasted URL (auth_key=...), or null. */
    static String keyIn(String s) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("[?&]auth_key=([A-Za-z0-9_-]{16,})").matcher(s == null ? "" : s);
        return m.find() ? m.group(1) : null;
    }
    static boolean goodKey(String s) { return s != null && s.matches("[A-Za-z0-9_-]{16,300}"); }
    /** The device's id: 48F6:..., 48f6...; null when it is not one. */
    static String id(String s) {
        String x = s == null ? "" : s.replaceAll("[\\s:]", "").toLowerCase(java.util.Locale.ROOT);
        return x.matches("[0-9a-f]{6,16}") ? x : null;
    }

    static void save(Context c, String host, String key, String id) {
        prefs(c).edit().putString("lightHost", host).putString("lightKey", key).putString("lightId", id).apply();
        on = null; err = null; at = 0;
    }
    static void clear(Context c) { prefs(c).edit().remove("lightHost").remove("lightKey").remove("lightId").apply(); on = null; err = null; at = 0; busy = false; }

    /** for the car's state: {"on":true|false,"busy":...,"err":...}; null when no lamp is set */
    static JSONObject state(Context c) throws org.json.JSONException {
        if (!set(c)) return null;
        JSONObject o = new JSONObject().put("busy", busy);
        if (on != null) o.put("on", on.booleanValue());
        if (err != null) o.put("err", err);
        return o;
    }

    static void turn(Context x, final boolean want, final Runnable then) {
        final Context c = x.getApplicationContext();
        busy = true; err = null;
        Q.execute(() -> {
            try {
                call(c, "set/switch", new JSONObject().put("id", prefs(c).getString("lightId", "")).put("channel", 0).put("on", want));
                on = want; at = System.currentTimeMillis();
            } catch (Exception e) { err = said(e); on = null; }
            busy = false;
            if (then != null) then.run();
        });
    }

    static void read(Context x, final Runnable then) {
        final Context c = x.getApplicationContext();
        Q.execute(() -> {
            if (busy) return;   // (a press waits behind this one: its own answer comes)
            try {
                JSONArray a = new JSONArray(call(c, "get", new JSONObject().put("ids", new JSONArray().put(prefs(c).getString("lightId", "")))
                    .put("select", new JSONArray().put("status")).put("pick", new JSONObject().put("status", new JSONArray().put("switch:0")))));
                JSONObject d = a.optJSONObject(0);
                if (d == null) throw new Exception("DEVICE_NOT_FOUND");
                if (d.optInt("online") != 1) throw new Exception("DEVICE_OFFLINE");
                JSONObject st = d.optJSONObject("status"), sw = st == null ? null : st.optJSONObject("switch:0");
                if (busy) return;
                on = sw != null && sw.has("output") ? Boolean.valueOf(sw.optBoolean("output")) : null;
                err = null;
            } catch (Exception e) { if (!busy) { err = said(e); on = null; } }
            at = System.currentTimeMillis();
            if (then != null) then.run();
        });
    }

    private static String call(Context c, String what, JSONObject body) throws Exception {
        String h = host(prefs(c).getString("lightHost", "")), k = prefs(c).getString("lightKey", "");
        if (h == null || !goodKey(k)) throw new Exception("SETUP");
        long wait = sent + 1100 - System.currentTimeMillis();
        if (wait > 0) Thread.sleep(Math.min(wait, 1100));
        sent = System.currentTimeMillis();
        java.net.HttpURLConnection u = (java.net.HttpURLConnection) new java.net.URL("https://" + h + "/v2/devices/api/" + what + "?auth_key=" + k).openConnection();
        try {
            u.setInstanceFollowRedirects(false);   // (the key is in the address)
            u.setRequestMethod("POST"); u.setConnectTimeout(8000); u.setReadTimeout(10000); u.setDoOutput(true);
            u.setRequestProperty("Content-Type", "application/json");
            u.getOutputStream().write(body.toString().getBytes("UTF-8"));
            int code = u.getResponseCode();
            java.io.InputStream in = code < 400 ? u.getInputStream() : u.getErrorStream();
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int n;
            while (in != null && o.size() < 200000 && (n = in.read(b)) > 0) o.write(b, 0, n);
            if (code == 200) return o.toString("UTF-8");
            String e = "";
            try { e = new JSONObject(o.toString("UTF-8")).optString("error"); } catch (Exception x) { }
            throw new Exception(code == 401 || code == 403 ? "AUTH" : e.isEmpty() ? "HTTP " + code : e);
        } finally { u.disconnect(); }
    }

    /** said in words; the address (with the key) is never in it */
    static String said(Exception e) {
        String m = String.valueOf(e.getMessage());
        if (e instanceof java.io.IOException) return "Fără internet";
        if (m.startsWith("DEVICE_OFFLINE")) return "Lampa nu are semnal";
        if (m.startsWith("DEVICE_NOT_FOUND")) return "Lampa nu e găsită";
        if (m.equals("AUTH")) return "Cheia Shelly nu e bună";
        if (m.equals("SETUP")) return "Lampa nu e setată";
        return m.matches("[A-Z_]{3,40}|HTTP \\d{3}") ? "Shelly: " + m : "Lampa nu răspunde";
    }
}
