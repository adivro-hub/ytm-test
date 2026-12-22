package ro.adrian.ytmtest;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 1.0: the link with the car, as a foreground service (it keeps running with the screen off or the app closed).
 *
 * The car's app (Road / av_muzica) calls the phone on port 8766 (JSON lines): pairing, the phone's state (YouTube Music's
 * song and queue, the playlists, the search, the family's WhatsApp messages), the car's commands, the covers. New in 1.0:
 * - dictation: {"cmd":"listen","id"} -> {"heard":{"id","st":"listening"|"partial"|"final"|"err","text"?,"err"?}}
 *   (Android's speech recognition, Romanian), for the Claude screen;
 * - the SSH tunnel: port 2222 on the phone's Tailscale address only (100.64.0.0/10, from the tailnet only) to the car's
 *   SSH (port 22), so a PC on the tailnet reaches the car while the phone is in it. Off by default.
 * New in 1.0.2: the phone as the car's keyboard (cap type): {"cmd":"ask","id","title","mask"} -> a notification ("Masina
 *   cere: <title>": write in it, or tap it for a field; a password only in the field, masked) -> {"typed":{"id","text"}} or
 *   {"typed":{"id","cancel":true}}; {"cmd":"ask_end","id"}: the car took the field back. The text is never logged.
 */
public class Car extends Service {
    static final String V = "1.19.3";
    static final int CAR_PORT = 8766, TUNNEL_PORT = 2222;
    static final String CAR_WIFI = "172.16.222.97";   // the head unit on its own Wi-Fi
    static final String YTM = "com.google.android.apps.youtube.music";
    static volatile Car self;

    final Handler ui = new Handler(Looper.getMainLooper());
    final SimpleDateFormat hms = new SimpleDateFormat("HH:mm:ss", Locale.US);
    static final List<String> LOG = new ArrayList<>();

    static android.content.SharedPreferences prefs(Context c) { return c.getSharedPreferences("ytm", MODE_PRIVATE); }
    android.content.SharedPreferences prefs() { return prefs(this); }

    void w(String s) {
        synchronized (LOG) {
            LOG.add(hms.format(new Date()) + "  " + s);
            while (LOG.size() > 400) LOG.remove(0);
        }
        android.util.Log.i("Road", s);
    }

    static boolean has(Context c, String perm) { return c.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED; }

    // ---------------- the service ----------------
    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        self = this;
        w("Road telefon " + V + ", Android " + android.os.Build.VERSION.RELEASE + ", " + android.os.Build.MODEL);
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (i != null && "typed".equals(i.getAction())) {   // 1.0.2: written in the notification (RemoteInput)
            Bundle r = android.app.RemoteInput.getResultsFromIntent(i);
            CharSequence t = r == null ? null : r.getCharSequence("text");
            if (t != null) typed(i.getStringExtra("id"), t.toString(), false);
        }
        foreground();
        if (!carOn) {
            carOn = true;
            new Thread(new Runnable() { public void run() { carAccept(); } }).start();
        }
        tunnelSet(prefs().getBoolean("tunnel", false));
        return START_STICKY;
    }

    @Override public void onDestroy() {
        carOn = false;
        java.net.ServerSocket l = carListen;
        carListen = null;
        if (l != null) try { l.close(); } catch (Exception e) { }
        java.net.Socket s = carSock;
        if (s != null) try { s.close(); } catch (Exception e) { }
        tunnelSet(false);
        ui.post(new Runnable() { public void run() { stopListening(); } });
        if (self == this) self = null;
        w("legatura cu masina oprita");
        super.onDestroy();
    }

    static void start(Context c) {
        Intent i = new Intent(c, Car.class);
        if (android.os.Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
    }
    static void stop(Context c) { c.stopService(new Intent(c, Car.class)); }

    static final String CH = "car", CH_ASK = "ask";

    void channels() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CH, "Legatura cu masina", NotificationManager.IMPORTANCE_LOW));
        nm.createNotificationChannel(new NotificationChannel(CH_ASK, "Masina cere legatura", NotificationManager.IMPORTANCE_HIGH));
    }

    PendingIntent openApp() {
        return PendingIntent.getActivity(this, 0, new Intent(this, Main.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE);
    }

    Notification note(String text) {
        return new Notification.Builder(this, CH).setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("Road").setContentText(text).setContentIntent(openApp()).setOngoing(true).build();
    }

    String noteText() {
        java.net.Socket s = carSock;
        return (s != null ? "Masina conectata" : "Astept masina") + (tunnel != null ? " · tunel SSH pornit" : "");
    }

    void foreground() {
        channels();
        Notification n = note(noteText());
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            int type = android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE;
            if (has(this, android.Manifest.permission.RECORD_AUDIO)) {
                // (the microphone only when started from the app's screen: Android refuses it from the background)
                try { startForeground(1, n, type | android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE); return; }
                catch (Exception e) { w("dictarea merge dupa ce deschizi Road pe telefon (" + e.getClass().getSimpleName() + ")"); }
            }
            try { startForeground(1, n, type); }
            catch (Exception e) { w("! serviciul nu poate porni acum: deschide Road pe telefon"); stopSelf(); }
        } else startForeground(1, n);
    }

    void refreshNote() {
        try { getSystemService(NotificationManager.class).notify(1, note(noteText())); } catch (Exception e) { }
    }

    // ---------------- the car calls the phone (port 8766) ----------------
    volatile boolean carOn = false;
    volatile java.net.Socket carSock;
    volatile String carName = null, carIp = null;
    static volatile java.net.ServerSocket carListen;

    void carAccept() {
        java.net.ServerSocket ss = null;
        Exception last = null;
        for (int k = 0; k < 10 && ss == null; k++) {   // (an earlier listener closing: a moment, a few tries)
            try {
                java.net.ServerSocket n = new java.net.ServerSocket();
                n.setReuseAddress(true);
                n.bind(new java.net.InetSocketAddress(CAR_PORT));
                ss = n;
            } catch (Exception e) { last = e; try { Thread.sleep(300); } catch (InterruptedException ie) { } }
        }
        if (ss == null) { w("! nu pot asculta pe " + CAR_PORT + ": " + (last == null ? "?" : last.getMessage())); return; }
        carListen = ss;
        w("astept masina (portul " + CAR_PORT + ")");
        while (carOn && !ss.isClosed()) {
            try {
                final java.net.Socket c = ss.accept();
                java.net.InetAddress from = c.getInetAddress();
                if (!(from.isSiteLocalAddress() || from.isLinkLocalAddress() || from.isLoopbackAddress())) {
                    w("refuzat " + from.getHostAddress() + " (nu e din reteaua locala)");
                    try { c.close(); } catch (Exception e) { }
                    continue;
                }
                new Thread(new Runnable() { public void run() {
                    try { carSession(c); }
                    catch (Exception e) { if (carOn) w("! legatura: " + e.getMessage()); }
                    try { c.close(); } catch (Exception e) { }
                } }).start();
            } catch (Exception e) { if (carOn && !ss.isClosed()) w("! asteptare: " + e.getMessage()); }
        }
        try { ss.close(); } catch (Exception e) { }
    }

    void carSend(java.io.OutputStream o, org.json.JSONObject j) throws java.io.IOException {
        byte[] b = (j.toString() + "\n").getBytes("UTF-8");
        synchronized (o) { o.write(b); o.flush(); }
    }

    volatile java.io.OutputStream carOut;

    /** 1.0.3: a YouTube video shared from the phone (Share) played in the car's Road: {"share":{"yt":id}}. False
     *  without a car accepted. The title is never sent nor logged. */
    boolean sendShare(final String id) {
        final java.io.OutputStream o = carOut;
        if (o == null) return false;
        new Thread(new Runnable() { public void run() {
            try {
                carSend(o, new org.json.JSONObject().put("share", new org.json.JSONObject().put("yt", id)));
                w("video trimis la masina");
            } catch (Exception e) { w("! share: " + e.getMessage()); }
        } }).start();
        return true;
    }

    /** 1.2: a message for Claude written or spoken on the phone (Road 0.3.1 shows it in its message bar); never logged. */
    boolean sendSay(final String text) {
        final java.io.OutputStream o = carOut;
        if (o == null) return false;
        new Thread(() -> {
            try {
                carSend(o, new org.json.JSONObject().put("say", new org.json.JSONObject().put("text", text)));
                w("mesaj pentru Claude trimis la masina");
            } catch (Exception e) { w("! mesaj: " + e.getMessage()); }
        }).start();
        return true;
    }

    /** 1.0.1: the Claude relay's address and token to the car (Road 0.1.9 signs its Claude screen in with them). 1.1: they
     *  wait in the settings ("relay", "relayWait") for the car; sent, the token is deleted here. False with nothing sent.
     *  The token is never logged. */
    boolean relayFlush() {
        final java.io.OutputStream o = carOut;
        final String server = prefs().getString("relay", ""), token = prefs().getString("relayWait", "");
        if (o == null || server.isEmpty() || token.isEmpty()) return false;
        new Thread(new Runnable() { public void run() {
            try {
                carSend(o, new org.json.JSONObject().put("relay", new org.json.JSONObject().put("server", server).put("token", token)));
                if (token.equals(prefs().getString("relayWait", ""))) prefs().edit().remove("relayWait").apply();
                w("relay-ul Claude trimis la masina");
            } catch (Exception e) { w("! relay: " + e.getMessage()); }
        } }).start();
        return true;
    }

    /** 1.16.0: a Jellyfin address with its scheme (http:// when none is written), or null when it is not one. */
    static String jfServer(String raw) {
        String a = raw == null ? "" : raw.trim();
        int h = a.indexOf('#'); if (h >= 0) a = a.substring(0, h);   // the web page's link pasted whole (…/web/#/home)
        while (a.endsWith("/")) a = a.substring(0, a.length() - 1);
        if (a.toLowerCase(java.util.Locale.ROOT).endsWith("/web")) a = a.substring(0, a.length() - 4);
        while (a.endsWith("/")) a = a.substring(0, a.length() - 1);
        if (a.isEmpty() || a.contains(" ")) return null;
        if (!a.startsWith("http://") && !a.startsWith("https://")) a = "http://" + a;
        android.net.Uri u = android.net.Uri.parse(a);
        return u.getHost() == null || u.getHost().isEmpty() ? null : a;
    }

    /** 1.16.0: the Jellyfin server, user and password to the car, on every connection and when saved. The car logs in
     *  with them only when they changed. False with nothing sent. The password is never logged. */
    boolean jellyfinSend() {
        final java.io.OutputStream o = carOut;
        final String server = prefs().getString("jfServer", ""), user = prefs().getString("jfUser", ""), pass = prefs().getString("jfPass", "");
        if (o == null || server.isEmpty() || user.isEmpty()) return false;
        new Thread(new Runnable() { public void run() {
            try {
                carSend(o, new org.json.JSONObject().put("jellyfin", new org.json.JSONObject().put("server", server).put("user", user).put("password", pass)));
                prefs().edit().putBoolean("jfSent", true).apply();
                w("serverul Jellyfin trimis la masina");
            } catch (Exception e) { w("! jellyfin: " + e.getMessage()); }
        } }).start();
        return true;
    }

    /** One connection from the car: pairing, hello, the state on change (at least every 4 s), the car's commands. */
    void carSession(java.net.Socket s) throws Exception {
        String host = s.getInetAddress().getHostAddress();
        s.setTcpNoDelay(true);
        final java.io.OutputStream o = s.getOutputStream();
        final java.io.BufferedReader in = new java.io.BufferedReader(new java.io.InputStreamReader(s.getInputStream(), "UTF-8"));
        // pairing: the car's first line is {"auth":{"car","token","name"}}; a token not seen before is accepted on this phone
        // (the same 4-digit code on both screens); until then no state goes out and no command runs
        s.setSoTimeout(10000);
        String first = in.readLine();
        org.json.JSONObject a = first == null ? null : new org.json.JSONObject(first).optJSONObject("auth");
        if (a == null) { w(host + " nu s-a prezentat, inchid"); return; }
        String car = a.optString("car"), tok = a.optString("token"), name = a.optString("name", "masina");
        if (!car.matches("[A-Za-z0-9_-]{1,40}") || !tok.matches("[0-9a-f]{32,64}")) { w(host + ": date gresite, inchid"); return; }
        String code = pairCode(tok);
        java.util.Set<String> known = prefs().getStringSet("cars", new java.util.HashSet<String>());
        if (!known.contains(car + ":" + tok)) {
            carSend(o, new org.json.JSONObject().put("pair", new org.json.JSONObject().put("st", "wait").put("code", code)));
            w(name + " cere legatura, codul " + code);
            s.setSoTimeout(0);
            if (!askPair(name, code)) {
                carSend(o, new org.json.JSONObject().put("pair", new org.json.JSONObject().put("st", "no")));
                w("legatura refuzata");
                return;
            }
            java.util.HashSet<String> k2 = new java.util.HashSet<>(prefs().getStringSet("cars", new java.util.HashSet<String>()));
            k2.add(car + ":" + tok);
            prefs().edit().putStringSet("cars", k2).apply();
            w(name + " acceptata");
        }
        s.setSoTimeout(0);
        carSend(o, new org.json.JSONObject().put("pair", new org.json.JSONObject().put("st", "ok")));
        java.net.Socket old = carSock;
        carSock = s; carOut = o; carName = name; carIp = host;
        if (old != null && old != s) try { old.close(); } catch (Exception e) { }
        w("masina conectata: " + name + " (" + host + ")");
        refreshNote();
        try {
            org.json.JSONObject hello = new org.json.JSONObject();
            hello.put("app", "road-phone"); hello.put("v", V); hello.put("model", android.os.Build.MODEL);
            hello.put("caps", new org.json.JSONArray().put("listen").put("type").put("nav").put("light").put("stop").put("navx").put("beat"));   // (stop: 1.7.0, navx: 1.7.2, beat: 1.14.0)
            carSend(o, new org.json.JSONObject().put("hello", hello));
            final java.net.Socket fs = s;
            new Thread(new Runnable() { public void run() {
                try {
                    String line;
                    while ((line = in.readLine()) != null) {
                        org.json.JSONObject c = new org.json.JSONObject(line);
                        String cmd = c.optString("cmd");
                        if ("art".equals(cmd)) { artServe(o, c.optJSONArray("keys")); continue; }
                        if ("bg".equals(cmd)) { bgServe(o, c.optString("k")); continue; }
                        org.json.JSONObject r;
                        try { r = "listen".equals(cmd) ? listen(o, c.opt("id")) : "listen_stop".equals(cmd) ? stopListen()
                            : "ask".equals(cmd) ? ask(c) : "ask_end".equals(cmd) ? askEnd(c.opt("id")) : carCmd(c); }
                        catch (RuntimeException e) { w("! comanda " + cmd + ": " + e.getMessage()); r = err("eroare pe telefon"); }
                        if (r.optBoolean("later")) continue;   // (1.4: its answer comes when it is known)
                        org.json.JSONObject done = new org.json.JSONObject();
                        done.put("id", c.opt("id")); done.put("ok", r.optBoolean("ok")); if (r.has("err")) done.put("err", r.optString("err"));
                        if (r.has("dest")) done.put("dest", r.optBoolean("dest"));   // (1.7.0: stop_go, the stop with the destination after it)
                        carSend(o, new org.json.JSONObject().put("done", done));
                    }
                } catch (Exception e) { if (carOn && carSock == fs) w("citire: " + e.getMessage()); }
                try { fs.close(); } catch (Exception e) { }
            } }).start();
            final long since = System.currentTimeMillis();
            long lightAsked = 0;   // 1.3: the lamp's state, once a minute while the car is here
            boolean relayed = false;   // (a waiting relay: a moment after the start, the car's own service up too)
            String last = "";
            long sent = 0, lastPos = -1;
            boolean lastPlay = false;
            while (carOn && !s.isClosed() && carSock == s) {
                // 1.13.0: the song's place moves all the time: left out of "changed" (the car moves its bar on by itself);
                // sent with the rest, and at once when it jumps (a seek on the phone)
                org.json.JSONObject so = carState(), nw = so.optJSONObject("now");
                long pos = nw == null ? -1 : nw.optLong("pos", -1);
                if (nw != null) nw.remove("pos");
                String st = so.toString();
                long now = System.currentTimeMillis();
                if (Light.set(this) && now - lightAsked > 60000) { lightAsked = now; Light.read(this, null); }
                long want = lastPos < 0 ? -1 : lastPos + (lastPlay ? now - sent : 0);
                boolean jumped = pos >= 0 && (want < 0 || Math.abs(pos - want) > 1500);
                if (!st.equals(last) || jumped || now - sent > 4000) {
                    if (pos >= 0) nw.put("pos", pos);
                    carSend(o, new org.json.JSONObject().put("state", so));
                    last = st; sent = now; lastPos = pos; lastPlay = nw != null && nw.optInt("st") == PlaybackState.STATE_PLAYING;
                }
                if (!relayed && now - since > 4000) { relayed = true; relayFlush(); jellyfinSend(); }
                Thread.sleep(700);
            }
            if (carOn && carSock == s) w("legatura inchisa, astept masina din nou");
        } finally {
            if (carSock == s) { carSock = null; carOut = null; beat.stop(); prefs().edit().putBoolean("jfSent", false).apply(); refreshNote(); }
        }
    }

    /** The 4 digits both screens show while pairing: the first 4 bytes of sha256(token), mod 10000 (the car does the same). */
    static String pairCode(String tok) throws Exception {
        byte[] h = java.security.MessageDigest.getInstance("SHA-256").digest(tok.getBytes("UTF-8"));
        long v = ((h[0] & 0xffL) << 24) | ((h[1] & 0xffL) << 16) | ((h[2] & 0xffL) << 8) | (h[3] & 0xffL);
        return String.format(Locale.ROOT, "%04d", v % 10000);
    }

    /** A car asking to pair: shown by the app's screen (and a notification that opens it); false after 60 s. */
    static class Ask { String name, code; final java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1); volatile boolean yes; }
    volatile Ask asking;

    boolean askPair(String name, String code) throws InterruptedException {
        Ask a = new Ask(); a.name = name; a.code = code;
        asking = a;
        try {
            getSystemService(NotificationManager.class).notify(2, new Notification.Builder(this, CH_ASK)
                .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth).setContentTitle(name + " cere legatura")
                .setContentText("Codul " + code + ": deschide Road ca sa accepti").setContentIntent(openApp()).setAutoCancel(true).build());
        } catch (Exception e) { }
        a.done.await(60, java.util.concurrent.TimeUnit.SECONDS);
        if (asking == a) asking = null;
        try { getSystemService(NotificationManager.class).cancel(2); } catch (Exception e) { }
        return a.yes;
    }

    // ---------------- 1.0.2: the phone as the car's keyboard ----------------
    static class Asked { String id, title; boolean mask; }
    volatile Asked asked;
    static final int NOTE_ASK = 3;

    org.json.JSONObject ask(org.json.JSONObject c) throws org.json.JSONException {
        Asked a = new Asked();
        a.id = String.valueOf(c.opt("id"));
        a.title = c.optString("title", "Text").replaceAll("[\\x00-\\x1f]", " ");
        if (a.title.length() > 80) a.title = a.title.substring(0, 80);
        a.mask = c.optBoolean("mask");
        asked = a;
        w("masina cere un camp: " + a.title + (a.mask ? " (ascuns)" : ""));
        try {
            Intent open = new Intent(this, Type.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            Notification.Builder n = new Notification.Builder(this, CH_ASK).setSmallIcon(android.R.drawable.ic_menu_edit)
                .setContentTitle("Mașina cere: " + a.title)
                .setContentText(a.mask ? "Atinge ca să scrii (ascuns)" : "Atinge ca să scrii sau să vorbești")
                .setContentIntent(PendingIntent.getActivity(this, NOTE_ASK, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .setAutoCancel(true).setCategory(Notification.CATEGORY_MESSAGE);
            if (!a.mask) {   // a password never in the notification's own field (shown as typed, kept in its history)
                Intent send = new Intent(this, Car.class).setAction("typed").putExtra("id", a.id);
                int fl = PendingIntent.FLAG_UPDATE_CURRENT | (android.os.Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                android.app.RemoteInput in = new android.app.RemoteInput.Builder("text").setLabel(a.title).build();
                n.addAction(new Notification.Action.Builder(null, "Scrie", PendingIntent.getService(this, NOTE_ASK, send, fl)).addRemoteInput(in).build());
            }
            getSystemService(NotificationManager.class).notify(NOTE_ASK, n.build());
        } catch (Exception e) { w("! notificarea campului: " + e.getMessage()); return err("telefonul nu poate arata campul"); }
        Type.refresh();
        return new org.json.JSONObject().put("ok", true);
    }

    org.json.JSONObject askEnd(Object id) throws org.json.JSONException {
        Asked a = asked;
        if (a != null && a.id.equals(String.valueOf(id))) {
            asked = null;
            try { getSystemService(NotificationManager.class).cancel(NOTE_ASK); } catch (Exception e) { }
            w("campul a fost luat inapoi de masina");
            Type.refresh();
        }
        return new org.json.JSONObject().put("ok", true);
    }

    /** The field written (or cancelled) on the phone, to the car; false when the car no longer waits. Never logged. */
    boolean typed(String id, final String text, final boolean cancel) {
        Asked a = asked;
        final java.io.OutputStream o = carOut;
        if (a == null || id == null || !a.id.equals(id) || o == null) {
            try { getSystemService(NotificationManager.class).cancel(NOTE_ASK); } catch (Exception e) { }
            return false;
        }
        asked = null;
        try { getSystemService(NotificationManager.class).cancel(NOTE_ASK); } catch (Exception e) { }
        Object jid = a.id;
        try { jid = Long.parseLong(a.id); } catch (NumberFormatException e) { }
        final Object fid = jid;
        new Thread(new Runnable() { public void run() {
            try {
                org.json.JSONObject t = new org.json.JSONObject().put("id", fid);
                if (cancel) t.put("cancel", true); else t.put("text", text);
                carSend(o, new org.json.JSONObject().put("typed", t));
                w(cancel ? "camp renuntat" : "camp trimis la masina");
            } catch (Exception e) { w("! camp: " + e.getMessage()); }
        } }).start();
        return true;
    }

    // ---------------- dictation for the car's Claude screen ----------------
    android.speech.SpeechRecognizer rec;
    volatile Object listenId;

    org.json.JSONObject err(String m) throws org.json.JSONException { return new org.json.JSONObject().put("ok", m == null).put("err", m); }

    void heard(java.io.OutputStream o, Object id, String st, String text, String error) {
        try {
            org.json.JSONObject h = new org.json.JSONObject().put("id", id).put("st", st);
            if (text != null) h.put("text", text);
            if (error != null) h.put("err", error);
            carSend(o, new org.json.JSONObject().put("heard", h));
        } catch (Exception e) { }
    }

    org.json.JSONObject listen(final java.io.OutputStream o, final Object id) throws org.json.JSONException {
        if (!prefs().getBoolean("dictation", true)) return err("dictarea e oprita pe telefon");
        if (!has(this, android.Manifest.permission.RECORD_AUDIO)) return err("telefonul nu are voie la microfon: deschide Road pe telefon");
        if (!android.speech.SpeechRecognizer.isRecognitionAvailable(this)) return err("telefonul nu are recunoastere vocala");
        ui.post(new Runnable() { public void run() {
            stopListening();
            listenId = id;
            try {
                rec = android.speech.SpeechRecognizer.createSpeechRecognizer(Car.this);
                rec.setRecognitionListener(new android.speech.RecognitionListener() {
                    boolean over = false;
                    public void onReadyForSpeech(Bundle b) { heard(o, id, "listening", null, null); }
                    public void onBeginningOfSpeech() { }
                    public void onRmsChanged(float v) { }
                    public void onBufferReceived(byte[] b) { }
                    public void onEndOfSpeech() { }
                    public void onError(int e) {
                        if (over) return;
                        over = true;
                        String m = e == android.speech.SpeechRecognizer.ERROR_NO_MATCH || e == android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT ? "n-am auzit nimic"
                            : e == android.speech.SpeechRecognizer.ERROR_NETWORK || e == android.speech.SpeechRecognizer.ERROR_NETWORK_TIMEOUT ? "fara internet"
                            : e == android.speech.SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ? "fara voie la microfon" : "eroare " + e;
                        w("dictare: " + m);
                        heard(o, id, "err", null, m);
                        stopListening();
                    }
                    public void onResults(Bundle b) {
                        if (over) return;
                        over = true;
                        ArrayList<String> r = b.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                        String t = r == null || r.isEmpty() ? "" : r.get(0);
                        w("dictare: " + t.length() + " caractere");   // (the text itself never logged)
                        if (t.isEmpty()) heard(o, id, "err", null, "n-am auzit nimic"); else heard(o, id, "final", t, null);
                        stopListening();
                    }
                    public void onPartialResults(Bundle b) {
                        ArrayList<String> r = b.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                        if (r != null && !r.isEmpty() && !r.get(0).isEmpty()) heard(o, id, "partial", r.get(0), null);
                    }
                    public void onEvent(int t, Bundle b) { }
                });
                Intent i = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, prefs().getString("lang", "ro-RO"));
                i.putExtra(android.speech.RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
                i.putExtra(android.speech.RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L);
                rec.startListening(i);
                w("dictare: ascult");
            } catch (Exception e) { w("! dictare: " + e); heard(o, id, "err", null, "nu pot asculta: " + e.getMessage()); stopListening(); }
        } });
        return err(null);
    }

    org.json.JSONObject stopListen() throws org.json.JSONException {
        ui.post(new Runnable() { public void run() { if (rec != null) try { rec.stopListening(); } catch (Exception e) { } } });
        return err(null);
    }

    void stopListening() {
        if (rec != null) { try { rec.destroy(); } catch (Exception e) { } rec = null; }
        listenId = null;
    }

    // ---------------- the SSH tunnel (tailnet only) ----------------
    volatile java.net.ServerSocket tunnel;
    volatile String tunnelIp = null, tunnelErr = null;
    volatile boolean tunnelWanted = false;
    volatile int tunnelConns = 0;

    /** The phone's Tailscale address (100.64.0.0/10 on a tun interface), null without one. */
    static String tailscaleIp() {
        try {
            for (java.net.NetworkInterface ni : java.util.Collections.list(java.net.NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp()) continue;
                for (java.net.InetAddress a : java.util.Collections.list(ni.getInetAddresses())) {
                    byte[] b = a.getAddress();
                    if (b.length == 4 && (b[0] & 0xff) == 100 && (b[1] & 0xc0) == 64) return a.getHostAddress();
                }
            }
        } catch (Exception e) { }
        return null;
    }

    static boolean tailnet(java.net.InetAddress a) {
        byte[] b = a.getAddress();
        if (b.length == 4) return (b[0] & 0xff) == 100 && (b[1] & 0xc0) == 64;
        return b.length == 16 && (b[0] & 0xff) == 0xfd && (b[1] & 0xff) == 0x7a && (b[2] & 0xff) == 0x11 && (b[3] & 0xff) == 0x5c;   // fd7a:115c:a1e0::/48
    }

    void tunnelSet(boolean on) {
        tunnelWanted = on;
        if (!on) {
            java.net.ServerSocket t = tunnel;
            tunnel = null;
            if (t != null) { try { t.close(); } catch (Exception e) { } w("tunel SSH oprit"); refreshNote(); }
            return;
        }
        if (tunnel != null) return;
        new Thread(new Runnable() { public void run() { tunnelLoop(); } }).start();
    }

    void tunnelLoop() {
        while (tunnelWanted && tunnel == null) {
            String ip = tailscaleIp();
            if (ip == null) {
                if (tunnelErr == null || !tunnelErr.startsWith("Tailscale")) w("tunel: Tailscale nu e pornit pe telefon (astept)");
                tunnelErr = "Tailscale nu e pornit pe telefon";
                try { Thread.sleep(10000); } catch (InterruptedException e) { }
                continue;
            }
            try {
                java.net.ServerSocket ss = new java.net.ServerSocket();
                ss.setReuseAddress(true);
                ss.bind(new java.net.InetSocketAddress(ip, TUNNEL_PORT));
                tunnel = ss; tunnelIp = ip; tunnelErr = null;
                w("tunel SSH pornit: " + ip + ":" + TUNNEL_PORT + " -> masina:22");
                refreshNote();
                while (tunnelWanted && !ss.isClosed()) {
                    final java.net.Socket c;
                    try { c = ss.accept(); } catch (Exception e) { break; }
                    if (!tailnet(c.getInetAddress())) { w("tunel: refuzat " + c.getInetAddress().getHostAddress()); try { c.close(); } catch (Exception e) { } continue; }
                    new Thread(new Runnable() { public void run() { tunnelConn(c); } }).start();
                }
                try { ss.close(); } catch (Exception e) { }
                if (tunnel == ss) tunnel = null;
                if (tunnelWanted) { tunnelErr = "adresa Tailscale s-a schimbat"; try { Thread.sleep(3000); } catch (InterruptedException e) { } }
            } catch (Exception e) {
                tunnelErr = "nu pot asculta pe " + ip + ":" + TUNNEL_PORT + ": " + e.getMessage();
                w("! tunel: " + tunnelErr);
                try { Thread.sleep(10000); } catch (InterruptedException ie) { }
            }
        }
    }

    /** The car's SSH: its address on this phone's hotspot (the one that called on 8766), else its own Wi-Fi. */
    java.net.Socket carSsh() throws Exception {
        StringBuilder errs = new StringBuilder();
        String ip = carIp;
        if (ip != null) {
            java.net.Socket s = new java.net.Socket();
            try { s.connect(new java.net.InetSocketAddress(ip, 22), 4000); return s; }
            catch (Exception e) { try { s.close(); } catch (Exception e2) { } errs.append(ip).append(": ").append(e.getMessage()).append("; "); }
        }
        java.net.Socket s = new java.net.Socket();
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            for (android.net.Network n : cm.getAllNetworks()) {
                android.net.NetworkCapabilities c = cm.getNetworkCapabilities(n);
                if (c != null && c.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)) { n.bindSocket(s); break; }
            }
            s.connect(new java.net.InetSocketAddress(CAR_WIFI, 22), 4000);
            return s;
        } catch (Exception e) {
            try { s.close(); } catch (Exception e2) { }
            errs.append(CAR_WIFI).append(": ").append(e.getMessage());
            throw new Exception(ip == null ? "masina nu e conectata la telefon; " + errs : errs.toString());
        }
    }

    void tunnelConn(java.net.Socket c) {
        String from = c.getInetAddress().getHostAddress();
        java.net.Socket car = null;
        try {
            car = carSsh();
            tunnelConns++;
            w("tunel: " + from + " -> " + car.getInetAddress().getHostAddress() + ":22");
            final java.net.Socket a = c, b = car;
            Thread t = new Thread(new Runnable() { public void run() { pipe(a, b); } });
            t.start();
            pipe(b, a);
            t.join(2000);
        } catch (Exception e) { w("! tunel: " + e.getMessage()); }
        finally {
            if (car != null) { tunnelConns--; try { car.close(); } catch (Exception e) { } }
            try { c.close(); } catch (Exception e) { }
        }
    }

    static void pipe(java.net.Socket from, java.net.Socket to) {
        byte[] buf = new byte[16384];
        try {
            java.io.InputStream in = from.getInputStream();
            java.io.OutputStream out = to.getOutputStream();
            int n;
            while ((n = in.read(buf)) > 0) { out.write(buf, 0, n); out.flush(); }
        } catch (Exception e) { }
        try { to.shutdownOutput(); } catch (Exception e) { }
    }

    // ---------------- YouTube Music: its session, the state, the car's commands ----------------
    volatile String lastErr = "";

    /** YouTube Music's session, looked up every time (it can restart); needs the notification access. */
    MediaController ytm() {
        try {
            android.media.session.MediaSessionManager sm = (android.media.session.MediaSessionManager) getSystemService(MEDIA_SESSION_SERVICE);
            for (MediaController c : sm.getActiveSessions(new ComponentName(this, Listener.class)))
                if (YTM.equals(c.getPackageName())) { lastErr = ""; return c; }
            lastErr = "YouTube Music nu ruleaza: porneste o melodie";
        } catch (SecurityException e) { lastErr = "Road nu are acces la notificari (deschide Road pe telefon)"; }
        catch (Exception e) { lastErr = "sesiuni: " + e; }
        return null;
    }

    static int activeIndex(MediaController y, List<MediaSession.QueueItem> q) {
        PlaybackState s = y.getPlaybackState();
        if (s == null || q == null) return -1;
        for (int i = 0; i < q.size(); i++) if (q.get(i).getQueueId() == s.getActiveQueueItemId()) return i;
        return -1;
    }

    /** What plays, the queue and the active index (the covers' keys too). */
    org.json.JSONObject playerState() throws Exception {
        org.json.JSONObject r = new org.json.JSONObject();
        r.put("v", V);
        MediaController y = ytm();
        r.put("session", y != null);
        if (y == null) { r.put("err", lastErr); return r; }
        MediaMetadata m = y.getMetadata();
        PlaybackState s = y.getPlaybackState();
        org.json.JSONObject now = new org.json.JSONObject();
        now.put("t", m == null ? "" : m.getString(MediaMetadata.METADATA_KEY_TITLE));
        now.put("a", m == null ? "" : m.getString(MediaMetadata.METADATA_KEY_ARTIST));
        now.put("st", s == null ? 0 : s.getState());
        // 1.13.0: where the song is and how long it is (the car's progress bar; it moves it on by itself between states)
        if (s != null) {
            long p = s.getPosition();
            if (s.getState() == PlaybackState.STATE_PLAYING && s.getLastPositionUpdateTime() > 0)
                p += (long) ((android.os.SystemClock.elapsedRealtime() - s.getLastPositionUpdateTime()) * s.getPlaybackSpeed());
            if (p >= 0) now.put("pos", p);
        }
        long dur = m == null ? 0 : m.getLong(MediaMetadata.METADATA_KEY_DURATION);
        if (dur > 0) now.put("dur", dur);
        if (m != null) {
            String mid = m.getString(MediaMetadata.METADATA_KEY_MEDIA_ID);
            String nk = artKey(mid != null ? mid : now.optString("t") + "|" + now.optString("a"));
            if (mid != null && mid.matches("[A-Za-z0-9_-]{11}")) now.put("id", mid);   // 1.0.3: the song's video id (Road: add it to Noi / Leila)
            else { String sid = songId(now.optString("t"), now.optString("a")); if (sid != null) now.put("id", sid); }   // 1.5.1: YouTube Music does not say it
            android.graphics.Bitmap nb = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
            if (nb == null) nb = m.getBitmap(MediaMetadata.METADATA_KEY_ART);
            if (nb == null) nb = m.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
            String nu = m.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI);
            if (nu == null) nu = m.getString(MediaMetadata.METADATA_KEY_ART_URI);
            if (nu == null) nu = m.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI);
            if (nb != null || nu != null) { artSource(nk, nb, nu); now.put("k", nk); }
        }
        r.put("now", now);
        List<MediaSession.QueueItem> q = y.getQueue();
        org.json.JSONArray qa = new org.json.JSONArray();
        if (q != null) for (MediaSession.QueueItem it : q) {
            android.media.MediaDescription qd = it.getDescription();
            String qt = String.valueOf(qd.getTitle()), qs = qd.getSubtitle() == null ? "" : String.valueOf(qd.getSubtitle());
            // YouTube Music gives no cover for its queue: the phone finds it by the video id, else by the search
            String qk = artKey(qd.getMediaId() != null ? qd.getMediaId() : qt + "|" + qs);
            if (qd.getIconBitmap() != null || qd.getIconUri() != null) artSource(qk, qd.getIconBitmap(), qd.getIconUri() == null ? null : qd.getIconUri().toString());
            else if (qd.getMediaId() != null && qd.getMediaId().matches("[A-Za-z0-9_-]{11}")) artSource(qk, null, "https://i.ytimg.com/vi/" + qd.getMediaId() + "/mqdefault.jpg");
            else if (!artPx.containsKey(qk)) artQuery.put(qk, qt + " " + qs);
            qa.put(new org.json.JSONArray().put(qt).put(qs).put(qk));
        }
        r.put("q", qa);
        r.put("act", activeIndex(y, q));
        return r;
    }

    /** pause, play, next (a song tapped in a list: playTapped). */
    org.json.JSONObject playerCmd(String what, int n) throws Exception {
        MediaController y = ytm();
        if (y == null) return err(lastErr);
        MediaController.TransportControls tc = y.getTransportControls();
        if (what.equals("pause")) tc.pause();
        else if (what.equals("play")) tc.play();
        else if (what.equals("next")) tc.skipToNext();
        else return err("comanda necunoscuta");
        w("masina: " + what + (n >= 0 ? " #" + n : ""));
        return err(null);
    }

    static String nowTitle(MediaController c) {
        MediaMetadata m = c.getMetadata();
        return m == null ? "" : String.valueOf(m.getString(MediaMetadata.METADATA_KEY_TITLE));
    }

    // ---------------- 1.4: a song tapped in the car ----------------
    // The car says which song (key: its cover's key, as in the state), not only its place: the queue moves meanwhile. The
    // newest tap wins; what really plays is checked, and the car hears when it did not start.
    final java.util.concurrent.ExecutorService playExec = java.util.concurrent.Executors.newSingleThreadExecutor();
    final java.util.concurrent.atomic.AtomicInteger playSeq = new java.util.concurrent.atomic.AtomicInteger();
    static final int MAX_STEPS = 12;        // farther in the queue: the song itself is started (0.6 s a step)
    volatile String lastList = null;        // the playlist started last from the car
    static final String GONE = "lista s-a schimbat, alege din nou melodia";

    /** Where `key` is now: at n, else the nearest place to it, else -1. No key (an older Road): n. */
    static int placeOf(List<String> keys, int n, String key) {
        if (key == null || key.isEmpty()) return n >= 0 && n < keys.size() ? n : -1;
        int best = -1;
        for (int i = 0; i < keys.size(); i++)
            if (key.equals(keys.get(i)) && (best < 0 || Math.abs(i - n) < Math.abs(best - n))) best = i;
        return best;
    }

    static String norm(String t) {
        return java.text.Normalizer.normalize(t == null ? "" : t, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }
    /** The same song under two titles ("Yellow", "Yellow (Official Video)"). */
    static boolean sameTitle(String a, String b) {
        if (a != null && b != null && !a.trim().isEmpty() && a.trim().equalsIgnoreCase(b.trim())) return true;   // (a title of signs only)
        String x = norm(a), y = norm(b);
        return !x.isEmpty() && !y.isEmpty() && (x.equals(y) || (" " + x + " ").contains(" " + y + " ") || (" " + y + " ").contains(" " + x + " "));
    }

    // ---------------- 1.5.1: the video id of what plays (YouTube Music gives only the title and the artist) ----------------
    final java.util.Map<String, String> songIds = lru(300);        // title|artist -> id ("": looked for, not found)
    final java.util.Set<String> idAsked = java.util.Collections.synchronizedSet(new java.util.HashSet<String>());

    /** The same artist, as the lists and YouTube Music write it ("Shakira", "Shakira & Burna Boy"). */
    static boolean sameArtist(String a, String b) {
        String x = norm(a), y = norm(b);
        return !x.isEmpty() && !y.isEmpty() && ((" " + x + " ").contains(" " + y + " ") || (" " + y + " ").contains(" " + x + " "));
    }
    static String pickId(List<String[]> l, String t, String a) {
        for (String[] x : l) if (norm(x[1]).equals(norm(t)) && sameArtist(x[2], a)) return x[0];
        for (String[] x : l) if (sameTitle(x[1], t) && sameArtist(x[2], a)) return x[0];
        return null;
    }
    /** From the lists read here, else from the search (in the background: null until it is known). */
    String songId(final String t, final String a) {
        if (t.isEmpty() || a.isEmpty()) return null;
        final String k = t + "|" + a;
        String id = songIds.get(k);
        if (id != null) return id.isEmpty() ? null : id;
        List<String[]> all = new ArrayList<>();
        synchronized (pls) { for (Pl p : pls.values()) all.addAll(p.items); }
        synchronized (res) { all.addAll(res); }
        id = pickId(all, t, a);
        if (id != null) { songIds.put(k, id); return id; }
        if (!idAsked.add(k)) return null;
        new Thread(new Runnable() { public void run() {
            try {
                org.json.JSONObject b = ctx();
                b.put("query", t + " " + a);
                b.put("params", "EgWKAQIIAWoKEAkQBRAKEAMQBA==");
                List<String[]> got = new ArrayList<>();
                collectSearch(new org.json.JSONObject(http("POST", INNER + "search?prettyPrint=false", b.toString())), got);
                String f = pickId(got, t, a);
                songIds.put(k, f == null ? "" : f);
                if (f == null) w("! melodia care canta nu e gasita in YouTube (pentru +)");
            } catch (Exception e) { w("! cautarea melodiei: " + e); try { Thread.sleep(20000); } catch (InterruptedException x) { } }   // (asked again after)
            finally { idAsked.remove(k); }
        } }).start();
        return null;
    }

    static String queueKey(MediaSession.QueueItem it) {
        android.media.MediaDescription d = it.getDescription();
        return artKey(d.getMediaId() != null ? d.getMediaId() : d.getTitle() + "|" + (d.getSubtitle() == null ? "" : String.valueOf(d.getSubtitle())));
    }

    boolean isNow(String vid, String title) {
        MediaController y = ytm();
        MediaMetadata m = y == null ? null : y.getMetadata();
        if (m == null) return false;
        return (vid != null && vid.equals(m.getString(MediaMetadata.METADATA_KEY_MEDIA_ID))) || sameTitle(m.getString(MediaMetadata.METADATA_KEY_TITLE), title)
            || (vid != null && alias.containsKey(vid) && sameTitle(m.getString(MediaMetadata.METADATA_KEY_TITLE), alias.get(vid)));
    }
    /** 1.13.1: t is the title of another song of the lists or the search read here (the list's first song, started in
     *  place of the one tapped): not this song under another name. */
    boolean otherSong(String vid, String t) {
        List<String[]> all = new ArrayList<>();
        synchronized (pls) { for (Pl p : pls.values()) all.addAll(p.items); }
        synchronized (res) { all.addAll(res); }
        for (String[] x : all) if (x[0] != null && !x[0].equals(vid) && sameTitle(x[1], t)) return true;
        return false;
    }
    /** A song YouTube Music names otherwise than the list: its name there, by video id. */
    final java.util.concurrent.ConcurrentHashMap<String, String> alias = new java.util.concurrent.ConcurrentHashMap<>();
    /** Waits until the song is the current one, then sees that it plays (a paused player stays paused otherwise). */
    boolean playsNow(int seq, String vid, String title, long ms) throws InterruptedException {
        long end = System.currentTimeMillis() + ms, asked = 0;
        while (System.currentTimeMillis() < end) {
            if (seq != playSeq.get()) return true;   // (another song tapped: that one counts)
            if (isNow(vid, title)) {
                MediaController y = ytm();
                PlaybackState st = y == null ? null : y.getPlaybackState();
                if (st != null && st.getState() == PlaybackState.STATE_PLAYING) return true;
                if (y != null && (st == null || st.getState() != PlaybackState.STATE_BUFFERING) && System.currentTimeMillis() - asked > 1200) { asked = System.currentTimeMillis(); y.getTransportControls().play(); }
            }
            Thread.sleep(100);
        }
        return false;
    }

    volatile long cmdAt = 0;   // (1.14.1: the car's last command)
    /** 1.14.1: a song started from a list, watched 8 s: YouTube Music may start it and then go to another (the list's
     *  first: a song it cannot play from the list); then it is started alone. Nothing done once the car asks anything. */
    void stays(final int seq, final String vid, final String title, final String u) {
        final long t0 = System.currentTimeMillis();
        new Thread(new Runnable() { public void run() {
            try {
                int miss = 0;
                while (System.currentTimeMillis() - t0 < 8000) {
                    Thread.sleep(250);
                    if (seq != playSeq.get() || cmdAt > t0) return;
                    MediaController y = ytm();
                    if (y == null || y.getMetadata() == null) continue;
                    miss = isNow(vid, title) ? 0 : miss + 1;
                    if (miss >= 3) break;
                }
                if (miss < 3) return;
                long s = (System.currentTimeMillis() - t0) / 1000;
                w("! dupa " + s + " s YouTube Music a trecut la alta melodie: o pornesc singura, fara lista");
                int s2 = playSeq.get();
                if (playUri(u) != null) return;
                w(playsNow(s2, vid, title, 7000) ? "melodia canta singura" : "! nici singura nu porneste: poate nu e disponibila in YouTube Music");
            } catch (Exception e) { }
        } }).start();
    }

    /** One song by its video id, in its playlist when there is one; null, else why it does not play. */
    String startSong(int seq, String vid, String list, String title) throws Exception { return startSong(seq, vid, list, title, null); }
    /** after: the list's songs from this one on (a playlist of the user's): when YouTube Music does not find the song in
     *  the list (1.13.1: its copy of the list is older than the list, e.g. a song just added: it starts the list's first
     *  song), a list of YouTube's own made from them is tried before the song alone. */
    String startSong(int seq, String vid, String list, String title, List<String[]> after) throws Exception {
        String u = "https://music.youtube.com/watch?v=" + vid;
        MediaController y0 = ytm();
        String before = y0 == null ? "" : nowTitle(y0);
        String e = playUri(u + (list == null ? "" : "&list=" + list));
        if (e != null) return e;
        if (playsNow(seq, vid, title, 7000)) { if (list != null) stays(seq, vid, title, u); return null; }
        if (seq != playSeq.get()) return null;
        if (list != null && after != null) {
            String l2 = followList(after);
            if (l2 != null && !l2.equals(list)) {
                w("! melodia nu a pornit din playlist (lista din YouTube Music e mai veche?), o pornesc dintr-o lista noua");
                e = playUri(u + "&list=" + l2);
                if (e == null && playsNow(seq, vid, title, 7000)) { lastList = l2; stays(seq, vid, title, u); return null; }
            }
        }
        MediaController y = ytm();
        String first = y == null ? "" : nowTitle(y);
        w("! melodia nu a pornit" + (list == null ? "" : " din playlist") + ", mai incerc");
        e = playUri(u);
        if (e != null) return e;
        if (playsNow(seq, vid, title, 7000)) return null;
        y = ytm();   // asked alone it gives the same one, playing: this is the song, under another name
        PlaybackState st = y == null ? null : y.getPlaybackState();
        if (list != null && st != null && st.getState() == PlaybackState.STATE_PLAYING && !first.isEmpty() && first.equals(nowTitle(y)) && !first.equals(before) && !otherSong(vid, first)) { alias.put(vid, first); return null; }
        return "YouTube Music nu a pornit melodia (poate nu mai e disponibila)";
    }

    /** The video id of a queue entry: its own, else from the playlists and the search read here, by the title. */
    String videoOf(MediaSession.QueueItem it) {
        String id = it.getDescription().getMediaId();
        if (id != null && id.matches("[A-Za-z0-9_-]{11}")) return id;
        String t = norm(String.valueOf(it.getDescription().getTitle())), a = norm(it.getDescription().getSubtitle() == null ? "" : String.valueOf(it.getDescription().getSubtitle()));
        List<String[]> all = new ArrayList<>();
        synchronized (pls) { for (Pl p : pls.values()) all.addAll(p.items); }
        synchronized (res) { all.addAll(res); }
        for (String[] x : all) if (norm(x[1]).equals(t) && (a.isEmpty() || norm(x[2]).isEmpty() || a.contains(norm(x[2])) || norm(x[2]).contains(a))) return x[0];
        return null;
    }
    String listWith(String vid) {
        String l = lastList;
        if (l == null || vid == null) return null;
        synchronized (pls) { for (Pl p : pls.values()) if (l.equals(p.list)) for (String[] x : p.items) if (x[0].equals(vid)) return l; }
        return null;
    }

    String jumpTo(int seq, int n, String key) throws Exception {
        MediaController y = ytm();
        if (y == null) return lastErr;
        List<MediaSession.QueueItem> q = y.getQueue();
        if (q == null) return GONE;
        List<String> keys = new ArrayList<>();
        for (MediaSession.QueueItem it : q) keys.add(queueKey(it));
        int to = placeOf(keys, n, key), from = activeIndex(y, q);
        if (to < 0) return GONE;
        MediaSession.QueueItem it = q.get(to);
        String title = String.valueOf(it.getDescription().getTitle()), vid = videoOf(it);
        long t0 = System.currentTimeMillis();
        if (from >= 0 && to >= from && (to - from <= MAX_STEPS || vid == null)) {
            stepTo(y, seq, to - from, title);
            if (playsNow(seq, vid, title, 2500)) { w("salt la #" + (to + 1) + " in " + (System.currentTimeMillis() - t0) + " ms"); return null; }
            w("! salt la #" + (to + 1) + " neterminat");
        }
        if (vid != null) return startSong(seq, vid, listWith(vid), title);
        CharSequence by = it.getDescription().getSubtitle();
        y.getTransportControls().playFromSearch(title + (by == null ? "" : " " + by), new Bundle());
        return playsNow(seq, null, title, 8000) ? null : "YouTube Music nu a pornit melodia";
    }

    /** "next" n times at most, each as soon as YouTube Music moved, until `target` plays; the music muted meanwhile. */
    void stepTo(MediaController c, int seq, int n, String target) throws InterruptedException {
        android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
        boolean muted = false;
        try {
            if (n > 1) { am.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.ADJUST_MUTE, 0); muted = true; }
            for (int k = 0; k < n && seq == playSeq.get(); k++) {
                String before = nowTitle(c);
                PlaybackState s = c.getPlaybackState();
                long ab = s == null ? -1 : s.getActiveQueueItemId();
                c.getTransportControls().skipToNext();
                long w0 = System.currentTimeMillis();
                boolean id = false, name = false;
                while (System.currentTimeMillis() - w0 < 1500 && !(id && name)) {   // (both moved: else the next step counts this one again)
                    Thread.sleep(40);
                    PlaybackState s2 = c.getPlaybackState();
                    id = s2 != null && s2.getActiveQueueItemId() != ab;
                    name = !nowTitle(c).equals(before);
                }
            }
        } finally { if (muted) am.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.ADJUST_UNMUTE, 0); }
    }

    /** jump {n, key}, plplay {k, i, key}, list {k}, resplay {i, key}: done on its own thread, the answer sent when it is known. */
    org.json.JSONObject playTapped(final String what, final org.json.JSONObject c) throws org.json.JSONException {
        final int seq = playSeq.incrementAndGet(), n = c.optInt("jump".equals(what) ? "n" : "i", -1);
        final String key = c.optString("key"), k = c.optString("k");
        final java.io.OutputStream o = carOut;
        playExec.execute(new Runnable() { public void run() {
            String e;
            try {
                if (seq != playSeq.get()) e = null;
                else if ("jump".equals(what)) e = jumpTo(seq, n, key);
                else if ("resplay".equals(what)) {
                    String[] it = null;
                    List<String[]> rest = new ArrayList<>();
                    synchronized (res) { int at = placeOf(keysOf(res), n, key); if (at >= 0) { it = res.get(at); rest.addAll(res.subList(at, res.size())); } }
                    e = it == null ? GONE : startSong(seq, it[0], it == null ? null : followList(rest), it[1]);   // (1.6.1: the results after it follow)
                } else {
                    plOpen = k;
                    Pl p = plLoad(k);
                    List<String[]> items;
                    synchronized (pls) { items = new ArrayList<>(p.items); }
                    int at = "list".equals(what) ? 0 : placeOf(keysOf(items), n, key);
                    if (items.isEmpty()) e = p.err != null ? p.err : "playlist gol";
                    else if (at < 0) e = GONE;
                    else {
                        String l = p.list != null ? p.list : followList(items.subList(at, items.size()));   // (1.6.1: a list YouTube has no id for: the songs after it follow)
                        lastList = l; e = startSong(seq, items.get(at)[0], l, items.get(at)[1], p.list != null ? items.subList(at, items.size()) : null);
                    }
                }
            } catch (Exception x) { e = "eroare pe telefon"; w("! " + what + ": " + x); }
            w("masina: " + what + (n >= 0 ? " #" + (n + 1) : "") + (seq != playSeq.get() ? ", inlocuita de alta" : e == null ? "" : " - ! " + e));
            try { if (o != null) carSend(o, new org.json.JSONObject().put("done", new org.json.JSONObject().put("id", c.opt("id")).put("ok", e == null).put("err", e))); } catch (Exception x) { }
        } });
        return new org.json.JSONObject().put("later", true);
    }
    /** 1.6.1: a list of YouTube's own from these songs (the first one: the song tapped), so that the next ones follow it
     *  in YouTube Music; null when YouTube does not make one (the song then plays alone). */
    String followList(List<String[]> songs) {
        if (songs.size() < 2) return null;
        List<String> ids = new ArrayList<>();
        for (String[] x : songs) { if (x[0] != null && x[0].matches("[A-Za-z0-9_-]{11}")) ids.add(x[0]); if (ids.size() >= 50) break; }
        try { return ids.size() < 2 ? null : Charts.tempList(ids); } catch (Exception e) { w("! lista de urmat: " + e); return null; }
    }
    static List<String> keysOf(List<String[]> l) { List<String> k = new ArrayList<>(); for (String[] x : l) k.add(artKey(x[0])); return k; }

    // ---------------- the playlists (Noi, Leila) and the search ----------------
    static String listIdOf(String t) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("list=([A-Za-z0-9_-]+)").matcher(t == null ? "" : t);
        if (m.find()) return m.group(1);
        return t != null && t.trim().matches("[A-Za-z0-9_-]{12,}") ? t.trim() : null;
    }

    static class Pl { String k, id, list, name, err;   /* (list: what YouTube Music is asked to play from; null: none) */ boolean busy; long at; final List<String[]> items = new ArrayList<>(); }
    final java.util.HashMap<String, Pl> pls = new java.util.HashMap<>();
    volatile String plOpen = null;
    final List<String[]> res = new ArrayList<>();   // search results {videoId, title, artist}
    volatile String resQ = "", resErr = null;
    volatile boolean resBusy = false;

    void dropPlaylists() { synchronized (pls) { pls.clear(); } synchronized (have) { have.clear(); } haveAt = 0; }

    // 1.12.0: the video ids in Noi and Leila (read again every 15 min while the car asks), so the car shows a song
    // already in one in place of its +
    final java.util.HashMap<String, java.util.HashSet<String>> have = new java.util.HashMap<>();
    volatile long haveAt = 0;
    volatile boolean haveBusy = false;
    static final long HAVE_MS = 15 * 60000L;
    void haveCheck() {
        if (haveBusy || System.currentTimeMillis() - haveAt < HAVE_MS) return;
        haveBusy = true; haveAt = System.currentTimeMillis();
        new Thread(new Runnable() { public void run() {
            try {
                for (String k : new String[] { "noi", "leila" }) {
                    String id = listIdOf(plLink(k));
                    if (id == null) { synchronized (have) { have.remove(k); } continue; }
                    java.util.HashSet<String> got = new java.util.HashSet<>();
                    try {
                        org.json.JSONObject b = ctx(); b.put("playlistId", id);
                        collectIds(new org.json.JSONObject(http("POST", INNER + "next?prettyPrint=false", b.toString())), got);
                        synchronized (have) { have.put(k, got); }
                        w("in " + plName(k) + ": " + got.size() + " melodii");
                    } catch (Exception e) { w("! in " + plName(k) + ": " + e); }
                }
            } finally { haveBusy = false; }
        } }).start();
    }
    /** 1 the song is in Noi, 2 in Leila, 3 in both, 0 in neither (or not known). */
    int inOf(String id) {
        if (id == null || !id.matches("[A-Za-z0-9_-]{11}")) return 0;
        int m = 0;
        synchronized (have) {
            java.util.HashSet<String> n = have.get("noi"), l = have.get("leila");
            if (n != null && n.contains(id)) m |= 1;
            if (l != null && l.contains(id)) m |= 2;
        }
        return m;
    }
    void collectIds(Object o, java.util.Set<String> out) throws org.json.JSONException {
        if (o instanceof org.json.JSONObject) {
            org.json.JSONObject j = (org.json.JSONObject) o;
            org.json.JSONObject r = j.optJSONObject("playlistPanelVideoRenderer");
            if (r != null) { String id = r.optString("videoId"); if (!id.isEmpty()) out.add(id); return; }
            java.util.Iterator<String> k = j.keys();
            while (k.hasNext()) { String n = k.next(); if (!"counterpart".equals(n)) collectIds(j.get(n), out); }
        } else if (o instanceof org.json.JSONArray) {
            org.json.JSONArray a = (org.json.JSONArray) o;
            for (int i = 0; i < a.length(); i++) collectIds(a.get(i), out);
        }
    }
    // 1.6: YouTube Music's own lists of new music (read without an account; in place of 1.5's tops), and Radio: what is
    // like the song that plays
    static final String[][] OURS = {
        { "top", "Top 40", "chart-kiss-profm-zu" },                                // three radio stations' charts in one (Charts.java)
        { "kiss", "Kiss FM", "chart-kiss" },                                       // 1.17.0: each station's own chart (Road's tabs)
        { "zu", "Radio ZU", "chart-zu" },
        { "shazam", "Shazam", "chart-shazam" },                               // 1.19.0: Shazam's Top 50, Bucharest (weekly)
        { "yt100", "Top 100", "PL4fGSI1pDJn6L8lQpfbnXpXUR71uksmP2" },              // 1.18.0: YouTube's Top 100 music videos, Romania (weekly)
        { "noutati", "Noutati", "RDCLAK5uy_k5n4srrEB1wgvIjPNTXS9G1ufE9WQxhnA" },   // RELEASED
        { "hituri", "Hituri", "RDCLAK5uy_kmPRjHDECIcuVwnKsx2Ng7fyNgFKWNJFs" },     // The Hit List
        { "dance", "Dance", "RDCLAK5uy_kLWIr9gv1XLlPbaDS965-Db4TrBoUTxQ8" },       // Chroma: Today's Dance Hits
        { "rock", "Rock", "RDCLAK5uy_k5vcGRXixxemtzK1eKDS7BeHys7mvYOdk" },         // Maximum Decibels: Today's Rock Hits
    };
    static boolean isChart(String k) { return "top".equals(k) || "kiss".equals(k) || "zu".equals(k) || "shazam".equals(k); }
    static final long OURS_MS = 6 * 3600000L;   // read again after
    static final String[] LISTS = { "noi", "leila", "top", "kiss", "zu", "shazam", "yt100", "noutati", "hituri", "dance", "rock", "radio" };
    static String[] ours(String k) { for (String[] o : OURS) if (o[0].equals(k)) return o; return null; }
    volatile String radioOf = null;             // the song Radio was made from (its video id)
    String plLink(String k) {
        if ("radio".equals(k)) return radioOf == null ? "" : "RDAMVM" + radioOf;
        String[] o = ours(k);
        return o != null ? o[2] : prefs().getString("noi".equals(k) ? "plNoi" : "plLeila", "");
    }
    static String plName(String k) {
        String[] o = ours(k);
        return o != null ? o[1] : "noi".equals(k) ? "Noi" : "radio".equals(k) ? "Radio" : "Leila";
    }

    /** The video id of the song that plays, waited for at most `ms` (it may have to be looked for). */
    String nowId(long ms) throws InterruptedException {
        for (long end = System.currentTimeMillis() + ms; ; Thread.sleep(300)) {
            MediaController y = ytm();
            MediaMetadata m = y == null ? null : y.getMetadata();
            if (m != null) {
                String id = m.getString(MediaMetadata.METADATA_KEY_MEDIA_ID);
                if (id != null && id.matches("[A-Za-z0-9_-]{11}")) return id;
                String t = m.getString(MediaMetadata.METADATA_KEY_TITLE), a = m.getString(MediaMetadata.METADATA_KEY_ARTIST);
                id = songId(t == null ? "" : t, a == null ? "" : a);
                if (id != null) return id;
            }
            if (System.currentTimeMillis() > end) return null;
        }
    }
    /** Radio opened: made again from the song that plays, unless that one is already in it. */
    void radioPick() throws InterruptedException {
        Pl p;
        synchronized (pls) { p = pls.get("radio"); if (p == null || p.items.isEmpty()) { p = new Pl(); p.k = "radio"; p.id = ""; p.name = "Radio"; p.busy = true; pls.put("radio", p); } }
        String id = nowId(8000);
        synchronized (pls) {
            if (p.id.isEmpty()) p.busy = false;
            if (id == null) { if (p.id.isEmpty()) p.err = "porneste intai o melodie: Radio cauta altele ca ea"; return; }
            for (String[] x : p.items) if (x[0].equals(id)) return;
            radioOf = id;
        }
    }

    Pl plLoad(String k) throws Exception {
        String id = isChart(k) ? plLink(k) : listIdOf(plLink(k));   // (1.19.0: a chart's own id, whatever its length)
        if (id == null) throw new Exception("radio".equals(k) ? "porneste intai o melodie" : "playlist-ul " + plName(k) + " nu e setat pe telefon");
        Pl p;
        for (int t = 0; t < 150; t++) {   // another thread is reading it: wait for it (at most 15 s)
            synchronized (pls) { p = pls.get(k); }
            if (p == null || !p.busy || !id.equals(p.id)) break;
            Thread.sleep(100);
        }
        synchronized (pls) {
            p = pls.get(k);
            if (p != null && id.equals(p.id) && (p.busy || (!p.items.isEmpty() && !(ours(k) != null && System.currentTimeMillis() - p.at > OURS_MS)))) return p;
            p = new Pl(); p.k = k; p.id = id; p.list = isChart(k) ? null : id; p.name = plName(k); p.busy = true; p.at = System.currentTimeMillis();
            pls.put(k, p);
        }
        try {
            org.json.JSONObject b = ctx();
            List<String> ids = isChart(k) ? chartIds(k) : null;
            String list = ids == null ? id : null;
            if (ids != null) try { list = Charts.tempList(ids); } catch (Exception e) { w("! coada " + p.name + ": " + e); }
            p.list = list;
            if (list == null) b.put("videoIds", new org.json.JSONArray(ids));   // (no list: the songs alone, each starts by itself)
            else b.put("playlistId", list);
            if ("radio".equals(k)) b.put("videoId", id.substring(6));
            List<String[]> got = new ArrayList<>();
            collectPanel(new org.json.JSONObject(http("POST", INNER + (list == null ? "music/get_queue" : "next") + "?prettyPrint=false", b.toString())), got);
            synchronized (pls) { p.items.addAll(got); p.err = got.isEmpty() ? "playlist gol sau privat" : null; }
            if (("noi".equals(k) || "leila".equals(k)) && !got.isEmpty()) { java.util.HashSet<String> h = new java.util.HashSet<>(); for (String[] x : got) h.add(x[0]); synchronized (have) { have.put(k, h); } }   // (1.12.0)
            w("playlist " + p.name + ": " + got.size() + " melodii");
        } catch (Exception e) { p.err = e.getMessage(); w("! playlist " + p.name + ": " + e); }
        finally { p.busy = false; }
        return p;
    }

    /** 1.11.0: Top 40 read again now (the phone's button): what was read, or why not. */
    String topNow() throws Exception {
        synchronized (pls) {
            Pl p = pls.get("top");
            if (p != null && p.busy) return "Topul se citește deja";
            pls.remove("top");
        }
        Pl p = plLoad("top");
        return p.err != null ? "Top 40: " + p.err : "Top 40: " + prefs().getString("topInfo", "citit");
    }

    /** The stations' chart as video ids. A song without a video is looked for once, then kept (the charts change weekly). */
    List<String> chartIds(String k) throws Exception {
        List<List<String[]>> charts = new ArrayList<>();
        List<Integer> weights = new ArrayList<>();
        String read = "";
        // 1.17.0: Kiss FM or Radio ZU alone (their own order), or the three in one (Top 40)
        final String[] whos = "shazam".equals(k) ? new String[] { "Shazam" } : "kiss".equals(k) ? new String[] { "Kiss" } : "zu".equals(k) ? new String[] { "ZU" } : new String[] { "Kiss", "ProFM", "ZU" };
        final boolean top40 = "top".equals(k);
        final String key = top40 ? "topIds" : k + "Ids";
        for (String who : whos) {   // (a station that cannot be read: the others count)
            List<String[]> l = new ArrayList<>();
            try { l = "Shazam".equals(who) ? Charts.shazam(http("GET", Charts.SHAZAM_BUC, null)) : "Kiss".equals(who) ? Charts.kiss(http("GET", Charts.KISS, null)) : "ProFM".equals(who) ? Charts.profm(http("GET", Charts.PROFM, null)) : zuSongs(); }
            catch (Exception e) { w("! topul " + who + ": " + e); }
            read += (read.isEmpty() ? "" : ", ") + who + " " + l.size() + (l.isEmpty() ? " (pagina nu s-a citit)" : "");
            if (!l.isEmpty()) { charts.add(l); weights.add("Kiss".equals(who) ? Charts.W_KISS : "ProFM".equals(who) ? Charts.W_PROFM : Charts.W_ZU); }
        }
        final List<Charts.Song> top = Charts.merge(charts, weights, 40);
        if (top.isEmpty()) throw new Exception("topurile nu au putut fi citite");
        final org.json.JSONObject was = new org.json.JSONObject(prefs().getString(key, "{}")), now = new org.json.JSONObject();
        java.util.concurrent.ExecutorService ex = java.util.concurrent.Executors.newFixedThreadPool(2);   // (1.19.3: 2 searches at once, not 5: YouTube refused the bursts)
        final String[] ids = new String[top.size()];
        for (int i = 0; i < ids.length; i++) {
            final int at = i;
            final Charts.Song s = top.get(i);
            ids[i] = s.id != null ? s.id : was.optString(s.artist + "|" + s.title, null);
            if (ids[i] == null) ex.execute(new Runnable() { public void run() { try { ids[at] = chartSong(s.artist, s.title); } catch (Exception e) { w("! Top 40, cautarea: " + e); } } });
        }
        ex.shutdown();
        ex.awaitTermination(75, java.util.concurrent.TimeUnit.SECONDS);
        java.util.LinkedHashSet<String> o = new java.util.LinkedHashSet<>();
        for (int i = 0; i < ids.length; i++) {
            String id = ids[i];
            if (id == null) continue;
            o.add(id);
            if (top.get(i).id == null) now.put(top.get(i).artist + "|" + top.get(i).title, id);
        }
        // 1.11.0: what was read, for the phone's "Reîmprospătează Top 40" row (a station read as 0: its page changed)
        if (top40) prefs().edit().putString("topIds", now.toString()).putString("topInfo", read + " · " + o.size() + " din " + top.size() + " găsite")
            .putLong("topAt", System.currentTimeMillis()).apply();
        else prefs().edit().putString(key, now.toString()).apply();
        w(plName(k) + ": " + read + "; " + o.size() + " din " + top.size() + " gasite");
        if (o.isEmpty()) throw new Exception("piesele din top nu au fost gasite");
        return new ArrayList<>(o);
    }
    /** Radio ZU's chart {artist, title, video id}: the names as YouTube Music has them. */
    List<String[]> zuSongs() throws Exception {
        java.util.LinkedHashSet<String> ids = new java.util.LinkedHashSet<>();
        for (int n = 1; n <= Charts.ZU_PAGES; n++) {
            List<String> l;
            try { l = Charts.zuIds(http("GET", Charts.ZU + n, null)); }
            catch (Exception e) { if (ids.isEmpty()) throw e; break; }
            if (!ids.addAll(l)) break;   // (no new song: the end)
        }
        List<String[]> got = new ArrayList<>(), o = new ArrayList<>();
        if (ids.isEmpty()) return o;
        queueNames(new ArrayList<>(ids), got);
        for (String id : ids) for (String[] x : got) if (x[0].equals(id)) o.add(new String[] { x[2], x[1], id });
        return o;
    }
    /** 1.19.0: one video gone (deleted, private) and YouTube refuses the whole get_queue (403): halves, down to the one left out */
    void queueNames(List<String> ids, List<String[]> got) throws Exception {
        if (ids.isEmpty()) return;
        try {
            org.json.JSONObject b = ctx();
            b.put("videoIds", new org.json.JSONArray(ids));
            collectPanel(new org.json.JSONObject(http("POST", INNER + "music/get_queue?prettyPrint=false", b.toString())), got);
        } catch (Exception e) {
            if (ids.size() == 1) { w("! Radio ZU: un videoclip nu mai e pe YouTube, sarit"); return; }
            int h = ids.size() / 2;
            queueNames(new ArrayList<>(ids.subList(0, h)), got);
            queueNames(new ArrayList<>(ids.subList(h, ids.size())), got);
        }
    }
    String chartSong(String artist, String title) throws Exception {
        try { return chartSong1(artist, title); }
        catch (Exception e) {
            if (!String.valueOf(e.getMessage()).contains("403")) throw e;
            visitor = null; Thread.sleep(1500 + (long) (Math.random() * 1500));   // (1.19.3: a 403: a new visitor id, once more)
            return chartSong1(artist, title);
        }
    }
    String chartSong1(String artist, String title) throws Exception {
        ensureVisitor();
        for (String only : new String[] { "EgWKAQIIAWoKEAkQBRAKEAMQBA==", "EgWKAQIQAWoKEAkQBRAKEAMQBA==" }) {   // songs, then videos
            org.json.JSONObject b = ctx();
            b.put("query", Charts.query(artist, title));
            b.put("params", only);
            List<String[]> got = new ArrayList<>();
            collectSearch(new org.json.JSONObject(http("POST", INNER + "search?prettyPrint=false", b.toString())), got);
            String id = Charts.pick(got, artist, title);
            if (id != null) return id;
        }
        return null;
    }

    // (a deleted or blocked song is left out; "counterpart": the same song's video, not another one)
    void collectPanel(Object o, List<String[]> out) throws org.json.JSONException {
        if (o instanceof org.json.JSONObject) {
            org.json.JSONObject j = (org.json.JSONObject) o;
            org.json.JSONObject r = j.optJSONObject("playlistPanelVideoRenderer");
            if (r != null) {
                String id = r.optString("videoId");
                if (!id.isEmpty() && !r.has("unplayableText") && out.size() < 200) {
                    for (String[] x : out) if (x[0].equals(id)) return;
                    out.add(new String[] { id, runs(r.optJSONObject("title")), runs(r.optJSONObject("shortBylineText")) });
                    artSource(id, null, firstKey(r.opt("thumbnail"), "url"));
                }
                return;
            }
            java.util.Iterator<String> k = j.keys();
            while (k.hasNext()) { String n = k.next(); if (!"counterpart".equals(n)) collectPanel(j.get(n), out); }
        } else if (o instanceof org.json.JSONArray) {
            org.json.JSONArray a = (org.json.JSONArray) o;
            for (int i = 0; i < a.length(); i++) collectPanel(a.get(i), out);
        }
    }

    void collectSearch(Object o, List<String[]> out) throws org.json.JSONException {
        if (o instanceof org.json.JSONObject) {
            org.json.JSONObject j = (org.json.JSONObject) o;
            org.json.JSONObject r = j.optJSONObject("musicResponsiveListItemRenderer");
            if (r != null) {
                String id = r.has("playlistItemData") ? firstKey(r.opt("playlistItemData"), "videoId") : null;
                if (id == null) id = firstKey(r.opt("overlay"), "videoId");
                org.json.JSONArray fc = r.optJSONArray("flexColumns");
                String t = "", a = "";
                if (fc != null && fc.length() > 0) t = runs(fc.getJSONObject(0).optJSONObject("musicResponsiveListItemFlexColumnRenderer").optJSONObject("text"));
                if (fc != null && fc.length() > 1) a = runs(fc.getJSONObject(1).optJSONObject("musicResponsiveListItemFlexColumnRenderer").optJSONObject("text"));
                int dot = a.indexOf(" • ");
                if (dot > 0) a = a.substring(0, dot);
                if (id != null && out.size() < 20) {
                    for (String[] x : out) if (x[0].equals(id)) return;
                    out.add(new String[] { id, t, a });
                    artSource(id, null, firstKey(r.opt("thumbnail"), "url"));
                }
                return;
            }
            java.util.Iterator<String> k = j.keys();
            while (k.hasNext()) collectSearch(j.get(k.next()), out);
        } else if (o instanceof org.json.JSONArray) {
            org.json.JSONArray a = (org.json.JSONArray) o;
            for (int i = 0; i < a.length(); i++) collectSearch(a.get(i), out);
        }
    }

    /** Starts a song in YouTube Music: playFromUri on its session, else a link (YouTube Music not running yet). */
    String playUri(String u) {
        MediaController y = ytm();
        if (y != null) { y.getTransportControls().playFromUri(android.net.Uri.parse(u), new Bundle()); return null; }
        Intent i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(u)).setPackage(YTM).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (getPackageManager().resolveActivity(i, 0) == null) return "YouTube Music nu e pe telefon";
        String why = android.provider.Settings.canDrawOverlays(this) ? goMap(i, "Road: pornesc muzica…") : "fara permisiune";
        if (why != null) w("! YouTube Music: " + why);
        return why == null ? null : "deschide YouTube Music pe telefon";
    }

    // ---------------- 1.3: a route started from the car's buttons (Road 0.3.2) ----------------
    static final int NOTE_NAV = 4;

    /** {"cmd":"nav","lat","lon","name","app"}: Google Maps or Waze started there. Android lets an app in the background
     *  open another only with "display over other apps"; without it, locked or refused: the notification to tap
     *  ("tap", which the car says). Where to is never logged. */
    org.json.JSONObject nav(org.json.JSONObject c) throws Exception {
        double la = c.optDouble("lat"), lo = c.optDouble("lon");
        if (!(Math.abs(la) <= 90 && Math.abs(lo) <= 180)) return err("loc gresit");
        String at = String.format(Locale.ROOT, "%.6f,%.6f", la, lo);
        boolean waze = "waze".equals(c.optString("app"));
        // 1.7.0: kept for a stop on the way (the route goes on to it after the stop); never logged
        prefs().edit().putString("dLat", String.valueOf(la)).putString("dLon", String.valueOf(lo)).putLong("dAt", System.currentTimeMillis()).apply();
        Intent i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(waze ? "https://waze.com/ul?ll=" + at + "&navigate=yes" : Stops.mapsUrl(la, lo, null)))
            .setPackage(waze ? "com.waze" : "com.google.android.apps.maps").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (getPackageManager().resolveActivity(i, 0) == null) { w("! navigatie: aplicatia lipseste"); return err((waze ? "Waze" : "Google Maps") + " nu e pe telefon"); }
        // 1.7.4: the Maps link sets the destination but stops at the route's preview (its Start on the phone); then
        // google.navigation: on the same place starts the navigation itself (as the notification's tap did before 1.7.1)
        Intent go = waze ? i : new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("google.navigation:q=" + at + "&mode=d"))
            .setPackage("com.google.android.apps.maps").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        // 1.3.1: the notification always, so one tap starts the route whatever Android does with the rest
        NotificationManager nm = getSystemService(NotificationManager.class);
        String name = c.optString("name", "").replaceAll("[\\x00-\\x1f]", " ");
        nm.notify(NOTE_NAV, new Notification.Builder(this, CH_ASK).setSmallIcon(android.R.drawable.ic_menu_directions)
            .setContentTitle("Pornește traseul: " + (name.length() > 40 ? name.substring(0, 40) : name)).setContentText("Atinge dacă nu s-a deschis " + (waze ? "Waze" : "Google Maps"))
            .setContentIntent(PendingIntent.getActivity(this, NOTE_NAV, go, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
            .setAutoCancel(true).setTimeoutAfter(180000).setCategory(Notification.CATEGORY_NAVIGATION).build());
        final boolean lit = getSystemService(android.os.PowerManager.class).isInteractive();
        if (!waze && Starter.on()) Starter.arm(this, 30000);   // (1.9.0: Maps' Start pressed by the accessibility service)
        final String why = android.provider.Settings.canDrawOverlays(this) ? goMap(i, "Road: pornesc traseul…") : "fara permisiune";
        final String head = "navigatie ceruta de masina: " + (why == null ? "harta deschisa" : "! " + why) + (lit ? "" : ", ecranul era stins") + (nm.areNotificationsEnabled() ? "" : ", notificarile sunt oprite");
        final int gen = ++navGen;
        if (!waze && (why == null || why.startsWith("telefon blocat, harta"))) {
            // 1.8.1: the rest in its own thread (the car's next command is not kept waiting): google.navigation: on the same
            // place, then whether Maps really navigates (its notification with an Exit button); else once more, Maps' task
            // started afresh (unlocked, Maps stayed at the route's preview, its Start; locked, it navigated)
            final Intent g = go;
            final String at2 = at;
            new Thread(new Runnable() { public void run() {
                String r = head;
                try {
                    Thread.sleep(1500);
                    if (gen != navGen) { w(r + ", inlocuita"); return; }
                    String w2 = goMap(g, "Road: pornesc navigația…");
                    r += w2 == null ? ", pas 2 ok" : ", ! pas 2: " + w2;
                    // 1.8.3: Maps may take 10 s and more to navigate (locked, with Android Auto); the third ask, Maps' task
                    // started afresh, only with the phone unlocked (locked, it could cut short a start still on its way)
                    if (Starter.on()) {   // 1.9.0: the service presses Start; no third ask (it would close the preview)
                        boolean ok = navWait(gen, 28000);
                        w(r + (ok ? ", navigatia confirmata" : gen != navGen ? ", inlocuita" : ", ! fara navigatie (" + navSeen() + "; " + Starter.missed() + ")"));
                        return;
                    }
                    if (navWait(gen, 15000)) { w(r + ", navigatia confirmata"); return; }
                    if (gen != navGen) { w(r + ", inlocuita"); return; }
                    if (getSystemService(android.app.KeyguardManager.class).isKeyguardLocked()) { w(r + ", ! fara navigatie in 15 s, telefon blocat (" + navSeen() + ")"); return; }
                    r += ", fara navigatie (" + navSeen() + ")";
                    Intent g3 = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("google.navigation:q=" + at2 + "&mode=d"))
                        .setPackage("com.google.android.apps.maps").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    String w3 = goMap(g3, "Road: pornesc navigația din nou…");
                    r += w3 == null ? ", pas 3 ok" : ", ! pas 3: " + w3;
                    r += navWait(gen, 8000) ? ", navigatia confirmata" : gen != navGen ? ", inlocuita" : ", ! tot fara navigatie (" + navSeen() + ")";
                } catch (Exception e) { r += ", ! " + e.getClass().getSimpleName(); }
                w(r);
            } }).start();
        } else w(head);
        return err(why == null || why.startsWith("telefon blocat, harta") ? null : "tap");   // (1.6.2: started behind the lock: the car says nothing more)
    }
    volatile int navGen;
    /** 1.8.1: true once Maps or Waze navigates (its notification has an Exit button), within ms; false if not or replaced */
    boolean navWait(int gen, long ms) {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end && gen == navGen) {
            android.service.notification.StatusBarNotification s = Listener.navNote();
            if (s != null && Listener.exitAction(s.getNotification()) != null) return true;
            try { Thread.sleep(500); } catch (InterruptedException e) { return false; }
        }
        return false;
    }
    /** 1.8.1: what Maps shows, for the log: its notification's buttons only (never its title: the place) */
    String navSeen() {
        if (Listener.self == null) return "fara acces la notificari";
        android.service.notification.StatusBarNotification s = Listener.navNote();
        if (s == null) return "nicio notificare Maps";
        Notification n = s.getNotification();
        StringBuilder b = new StringBuilder("butoane:");
        if (n.actions == null || n.actions.length == 0) b.append(" niciunul");
        else for (int k = 0; k < n.actions.length && k < 4; k++) {
            String t = n.actions[k] == null ? "" : Listener.plain(n.actions[k].title);
            b.append(' ').append(t.length() > 24 ? t.substring(0, 24) : t).append(k < n.actions.length - 1 ? "," : "");
        }
        return b.toString();
    }

    /** 1.7.2: the car's X: the route ended with Maps' (or Waze's) own Exit button; the destination forgotten. */
    org.json.JSONObject navStop() throws Exception {
        navGen++;   // (1.8.1: a start still trying gives up)
        Starter.disarm();
        prefs().edit().remove("dLat").remove("dLon").remove("dAt").apply();
        getSystemService(NotificationManager.class).cancel(NOTE_NAV);
        String e = Listener.navExit();
        w("navigatie oprita de masina: " + (e == null ? "iesire apasata" : "! " + e));
        return err(e);
    }

    // ---------------- 1.7.0: a stop on the way (Road 0.4.0) ----------------
    /** The destination a car's place button started, if it is from the last 12 hours: {lat, lon}, else null. */
    double[] lastDest() {
        android.content.SharedPreferences p = prefs();
        if (System.currentTimeMillis() - p.getLong("dAt", 0) > 12 * 3600000L) return null;
        try { return new double[] { Double.parseDouble(p.getString("dLat", "")), Double.parseDouble(p.getString("dLon", "")) }; }
        catch (Exception e) { return null; }
    }

    /** Where the phone is: the newest fix it has (fresh: at most 2 minutes old), else one asked now (8 s at most). */
    android.location.Location here() throws InterruptedException {
        if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
            && checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null;
        android.location.LocationManager lm = getSystemService(android.location.LocationManager.class);
        android.location.Location best = null;
        for (String pr : lm.getAllProviders()) {
            try { android.location.Location l = lm.getLastKnownLocation(pr); if (l != null && (best == null || l.getTime() > best.getTime())) best = l; }
            catch (SecurityException e) { }
        }
        if (best != null && System.currentTimeMillis() - best.getTime() < 120000) return best;
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            final android.location.Location[] got = { null };
            final java.util.concurrent.CountDownLatch d = new java.util.concurrent.CountDownLatch(1);
            String pr = android.os.Build.VERSION.SDK_INT >= 31 && lm.getAllProviders().contains("fused") ? "fused" : android.location.LocationManager.GPS_PROVIDER;
            try {
                lm.getCurrentLocation(pr, null, java.util.concurrent.Executors.newSingleThreadExecutor(), new java.util.function.Consumer<android.location.Location>() {
                    public void accept(android.location.Location l) { got[0] = l; d.countDown(); }
                });
                d.await(8, java.util.concurrent.TimeUnit.SECONDS);
            } catch (SecurityException e) { }
            if (got[0] != null) return got[0];
        }
        return best;
    }

    /** stop_find {id, cat | q}: the places ahead, answered later as {"stops":{"id","items":[{n,lat,lon,m,ahead}]}} or {"stops":{"id","err"}}. */
    org.json.JSONObject stopFind(final org.json.JSONObject c) throws Exception {
        final Object id = c.opt("id");
        final String cat = c.optString("cat", ""), q = c.optString("q", "");
        final boolean isDest = c.optBoolean("dest");   // (1.7.3: a destination typed in the car)
        if (Stops.cat(cat) == null && Stops.text(q) == null) return err("cautare goala");
        final String key = prefs(this).getString("placesKey", "");
        final java.io.OutputStream o = carOut;
        new Thread(new Runnable() { public void run() {
            String e = null, note = null;
            org.json.JSONArray items = new org.json.JSONArray();
            try {
                android.location.Location me = key.isEmpty() ? null : here();
                if (key.isEmpty()) e = "Pune cheia Google Places in Road pe telefon (Altele)";
                else if (me == null) e = checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED ? "Telefonul nu are voie la locatie (Road pe telefon)" : "Telefonul nu stie unde e";
                else {
                    double[] dest = lastDest();
                    double heading = me.hasBearing() && me.hasSpeed() && me.getSpeed() > 2 ? me.getBearing()
                        : dest != null ? Stops.bearing(me.getLatitude(), me.getLongitude(), dest[0], dest[1]) : Double.NaN;
                    // 1.8.0: a stop with the destination known: along the route, with each place's detour (Road 0.4.3)
                    boolean along = false;
                    if (!isDest) {
                        if (dest == null) note = "Detour unknown: the phone has no destination";
                        else if (Stops.dist(me.getLatitude(), me.getLongitude(), dest[0], dest[1]) < 1000) note = "Near the destination: the places around the phone";   // (1.8.3)
                        else {
                            Object[] rt = null;
                            try { rt = Stops.route(new org.json.JSONObject(httpPlaces(Stops.ROUTES, Stops.routeBody(me.getLatitude(), me.getLongitude(), dest[0], dest[1]), key, Stops.ROUTE_FIELDS))); }
                            catch (Exception x) { w("! opriri, traseul: " + why(x)); }
                            String body = rt == null ? null : Stops.alongBody(cat, q, me.getLatitude(), me.getLongitude(), (String) rt[1]);
                            if (rt == null) note = "Detour unknown: turn on the Routes API for the key";
                            else if (body != null) {
                                try {
                                    String[] cc = Stops.cat(cat);
                                    for (Stops.Place p : Stops.pickAlong(new org.json.JSONObject(httpPlaces(Stops.TEXT, body, key, Stops.ALONG_FIELDS)), me.getLatitude(), me.getLongitude(), (Integer) rt[0], cc != null ? cc[2] : null)) {
                                        org.json.JSONObject it = new org.json.JSONObject().put("n", p.name).put("a", p.addr).put("lat", p.lat).put("lon", p.lon).put("m", p.m).put("ahead", true);
                                        if (p.det >= 0) it.put("det", p.det).put("tt", p.tt);
                                        items.put(it);
                                    }
                                    along = items.length() > 0;
                                    w("opriri pe traseu: " + items.length() + " gasite");   // (never what nor where)
                                } catch (Exception x) { w("! opriri pe traseu: " + why(x)); }
                                if (!along) note = "Nothing on the route: the places near the phone";
                            }
                        }
                    }
                    String[] rq = Stops.request(cat, q, me.getLatitude(), me.getLongitude(), isDest);
                    org.json.JSONObject ans = null;
                    if (!along) try { ans = new org.json.JSONObject(httpPlaces(rq[0], rq[1], key)); }
                    catch (Exception x) {
                        String m = String.valueOf(x.getMessage());
                        w("! opriri: " + m);
                        e = m.startsWith("HTTP 400") || m.startsWith("HTTP 403") ? "Google nu primeste cheia (Places API pornit, facturare?)"
                            : m.startsWith("HTTP 429") ? "Prea multe cautari, mai incearca" : "Google Places nu raspunde";
                    }
                    if (ans != null) {
                        String[] cc = Stops.cat(cat);
                        for (Stops.Place p : Stops.pick(ans, me.getLatitude(), me.getLongitude(), isDest ? Double.NaN : heading, cc != null ? cc[2] : null, isDest))
                            items.put(new org.json.JSONObject().put("n", p.name).put("a", p.addr).put("lat", p.lat).put("lon", p.lon).put("m", p.m).put("ahead", p.ahead));
                        w("opriri: " + items.length() + " gasite");   // (never what nor where)
                    }
                }
            } catch (Exception x) { e = "eroare pe telefon"; w("! opriri: " + x); }
            try {
                org.json.JSONObject r = new org.json.JSONObject().put("id", id);
                if (e != null) r.put("err", e); else { r.put("items", items); if (note != null) r.put("note", note); }
                if (o != null) carSend(o, new org.json.JSONObject().put("stops", r));
            } catch (Exception x) { }
        } }).start();
        return err(null);
    }

    /** stop_go {lat, lon, name, route}: Google Maps to the stop, then on to the destination a place button started (route: the car has one). */
    org.json.JSONObject stopGo(org.json.JSONObject c) throws Exception {
        double la = c.optDouble("lat"), lo = c.optDouble("lon");
        if (!(Math.abs(la) <= 90 && Math.abs(lo) <= 180)) return err("loc gresit");
        double[] dest = c.optBoolean("route") ? lastDest() : null;
        if (dest != null && Stops.dist(la, lo, dest[0], dest[1]) < 300) dest = null;
        Intent i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(Stops.mapsUrl(la, lo, dest))).setPackage("com.google.android.apps.maps").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (getPackageManager().resolveActivity(i, 0) == null) return err("Google Maps nu e pe telefon");
        NotificationManager nm = getSystemService(NotificationManager.class);
        String name = c.optString("name", "").replaceAll("[\\x00-\\x1f]", " ");
        nm.notify(NOTE_NAV, new Notification.Builder(this, CH_ASK).setSmallIcon(android.R.drawable.ic_menu_directions)
            .setContentTitle("Oprire: " + (name.length() > 40 ? name.substring(0, 40) : name)).setContentText("Atinge dacă nu s-a deschis Google Maps")
            .setContentIntent(PendingIntent.getActivity(this, NOTE_NAV, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
            .setAutoCancel(true).setTimeoutAfter(180000).setCategory(Notification.CATEGORY_NAVIGATION).build());
        if (Starter.on()) Starter.arm(this, 30000);   // (1.9.0: its Start too)
        String why = android.provider.Settings.canDrawOverlays(this) ? goMap(i, "Road: adaug oprirea…") : "fara permisiune";
        w("oprire ceruta de masina: " + (dest != null ? "cu destinatia dupa" : "doar oprirea") + (why == null ? "" : " - " + why));
        org.json.JSONObject r = err(why == null || why.startsWith("telefon blocat, harta") ? null : "tap");
        return r.put("dest", dest != null);
    }

    /** The map opened through Go, with a small window of ours on the screen meanwhile. Null when it was opened, else why not. */
    synchronized String goMap(Intent map, final String label) {
        final java.util.concurrent.CountDownLatch d = new java.util.concurrent.CountDownLatch(1);
        Go.err = null; Go.what = map; Go.done = d;
        final android.view.WindowManager wm = getSystemService(android.view.WindowManager.class);
        final android.widget.TextView[] pill = { null };
        ui.post(new Runnable() { public void run() {
            try {
                android.widget.TextView t = new android.widget.TextView(Car.this);
                t.setText(label); t.setTextColor(0xffffffff); t.setTextSize(15); t.setPadding(40, 24, 40, 24); t.setBackgroundColor(0xff1c69d4);
                android.view.WindowManager.LayoutParams p = new android.view.WindowManager.LayoutParams(-2, -2, android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, android.graphics.PixelFormat.TRANSLUCENT);
                p.gravity = android.view.Gravity.TOP | android.view.Gravity.CENTER_HORIZONTAL; p.y = 120;
                wm.addView(t, p);
                pill[0] = t;
            } catch (Exception e) { w("! fereastra traseului: " + e.getMessage()); }
            ui.postDelayed(new Runnable() { public void run() {   // (the window has to be drawn first)
                try { startActivity(new Intent(Car.this, Go.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION)); }
                catch (Exception e) { Go.err = String.valueOf(e.getMessage()); d.countDown(); }
            } }, 250);
            ui.postDelayed(new Runnable() { public void run() { if (pill[0] != null) try { wm.removeView(pill[0]); } catch (Exception e) { } } }, 2500);
        } });
        boolean came = false;
        try { came = d.await(4, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException e) { }
        Go.done = null; Go.what = null;
        return came ? Go.err : "Android nu a lasat aplicatia sa se deschida";
    }

    /** "Încearcă traseul" in the app: the same start as from the car, 5 seconds later, to a public place. */
    void navTry() {
        new Thread(new Runnable() { public void run() {
            try {
                Thread.sleep(5000);
                nav(new org.json.JSONObject().put("lat", 44.4325).put("lon", 26.1039).put("name", "Test: centrul Bucureștiului").put("app", "maps"));
            } catch (Exception e) { w("! test traseu: " + e.getMessage()); }
        } }).start();
    }

    // 1.14.0: the music's beats for the car's ambient lights (Beat.java)
    final Beat beat = new Beat();
    org.json.JSONObject beatCmd(boolean on) throws org.json.JSONException {
        if (!on) { if (beat.on()) w("ritmul pentru lumini: oprit"); beat.stop(); return err(null); }
        if (!has(this, android.Manifest.permission.RECORD_AUDIO)) return err("telefonul nu are voie la microfon: deschide Road pe telefon");
        final java.io.OutputStream o = carOut;
        boolean was = beat.on();
        String e = beat.start(new Beat.Out() { public void beat(double x) {
            try { if (o != null && o == carOut) carSend(o, new org.json.JSONObject().put("beat", new org.json.JSONObject().put("e", Math.round(x * 100) / 100.0))); }
            catch (Exception ex) { }
        } });
        if (e != null) { w("! " + e); return err(e); }
        if (!was) {
            w("ritmul pentru lumini: pornit");
            ui.postDelayed(new Runnable() { public void run() { beat.idle(); if (beat.on()) ui.postDelayed(this, 10000); } }, 10000);
            // 1.14.1: every 3 s what it hears (frames, silent ones, the bass's top) to the car and, now and then, the log
            final int[] k = { 0 };
            ui.postDelayed(new Runnable() { public void run() {
                if (!beat.on()) return;
                final double[] st = beat.stats();
                final String src = beat.source(), be = beat.err;
                if (k[0]++ % 10 == 0) w("ritm (" + ("mic".equals(src) ? "microfon" : "ce canta telefonul") + "): " + (int) st[0] + " cadre in 3 s, " + (int) st[1] + " tacute, bas maxim " + Math.round(st[2]) + (be != null ? ", ! " + be : ""));
                new Thread(new Runnable() { public void run() {
                    try { java.io.OutputStream o2 = carOut; if (o2 != null) carSend(o2, new org.json.JSONObject().put("beatlv", new org.json.JSONObject().put("n", (int) st[0]).put("z", (int) st[1]).put("top", Math.round(st[2])).put("src", src).put("err", be == null ? "" : be))); }
                    catch (Exception ex) { }
                } }).start();
                ui.postDelayed(this, 3000);
            } }, 3000);
        }
        return err(null);
    }

    /** A command from the car. */
    org.json.JSONObject carCmd(org.json.JSONObject c) throws Exception {
        String what = c.optString("cmd");
        if (!"beat".equals(what)) cmdAt = System.currentTimeMillis();
        if ("nav".equals(what)) return nav(c);
        if ("stop_find".equals(what)) return stopFind(c);
        if ("stop_go".equals(what)) return stopGo(c);
        if ("nav_stop".equals(what)) return navStop();
        if ("beat".equals(what)) return beatCmd(c.optBoolean("on"));
        if ("light".equals(what)) {
            if (!Light.set(this)) return err("lumina nu e setata");
            Light.turn(this, c.optBoolean("on"), null);   // (the answer comes with the state)
            return err(null);
        }
        final String k = c.optString("k");
        boolean tapped = "jump".equals(what) || "list".equals(what) || "plplay".equals(what) || "resplay".equals(what);
        if ("open".equals(what) || "list".equals(what) || "plplay".equals(what)) {
            if (!java.util.Arrays.asList(LISTS).contains(k)) return err("playlist necunoscut");
            if (!tapped) {
                plOpen = k;
                new Thread(new Runnable() { public void run() { try { if ("radio".equals(k)) radioPick(); plLoad(k); } catch (Exception e) { } } }).start();
                return err(null);
            }
        }
        if (tapped) return playTapped(what, c);
        if ("search".equals(what)) {
            final String q = c.optString("q").trim();
            if (q.isEmpty() || q.length() > 80) return err("cautare goala");
            resQ = q; resBusy = true; resErr = null;
            synchronized (res) { res.clear(); }
            new Thread(new Runnable() { public void run() {
                try {
                    org.json.JSONObject b = ctx();
                    b.put("query", q);
                    b.put("params", "EgWKAQIIAWoKEAkQBRAKEAMQBA==");
                    List<String[]> got = new ArrayList<>();
                    collectSearch(new org.json.JSONObject(http("POST", INNER + "search?prettyPrint=false", b.toString())), got);
                    synchronized (res) { if (q.equals(resQ)) { res.clear(); res.addAll(got); } }
                    if (got.isEmpty()) resErr = "nimic gasit";
                } catch (Exception e) { resErr = e.getMessage(); w("! cautare: " + e); }
                resBusy = false;
            } }).start();
            return err(null);
        }
        if ("seek".equals(what)) {   // 1.13.0: the car's progress bar (a finger, the knob): to ms
            long ms = c.optLong("ms", -1);
            MediaController y = ytm();
            if (y == null) return err(lastErr);
            if (ms < 0) return err("pozitia lipseste");
            y.getTransportControls().seekTo(ms);
            w("masina: seek");
            return err(null);
        }
        return playerCmd(what, c.optInt("n", -1));
    }

    /** 1.12.0: the queue's songs (their key is the video id when there is one) get the lists they are in. */
    void markIn(org.json.JSONArray q) throws org.json.JSONException {
        if (q == null) return;
        for (int i = 0; i < q.length(); i++) { org.json.JSONArray x = q.optJSONArray(i); if (x != null) x.put(inOf(x.optString(2))); }
    }

    /** The state for the car: the player, the playlists, the open one, the search and the family's messages. */
    org.json.JSONObject carState() throws Exception {
        org.json.JSONObject st = playerState();
        haveCheck();   // (1.12.0)
        markIn(st.optJSONArray("q"));
        org.json.JSONObject nw = st.optJSONObject("now");
        if (nw != null && inOf(nw.optString("id", null)) != 0) nw.put("in", inOf(nw.optString("id", null)));
        org.json.JSONArray lists = new org.json.JSONArray();
        for (String k : LISTS) if ("radio".equals(k) || isChart(k) || listIdOf(plLink(k)) != null)   // (1.19.0: chart-kiss / chart-zu are too short for listIdOf: they were not sent)
            lists.put(new org.json.JSONObject().put("k", k).put("name", plName(k)).put("id", "noi".equals(k) || "leila".equals(k) ? listIdOf(plLink(k)) : null));   // (only the user's own lists have an id: songs are added to them)   // (id: 1.0.3)
        st.put("lists", lists);
        String ok = plOpen;
        if (ok != null) {
            Pl p;
            synchronized (pls) { p = pls.get(ok); }
            org.json.JSONObject pv = new org.json.JSONObject().put("k", ok).put("name", plName(ok));
            if (p != null) {
                org.json.JSONArray it = new org.json.JSONArray();
                synchronized (pls) { for (String[] x : p.items) it.put(new org.json.JSONArray().put(x[1]).put(x[2]).put(artKey(x[0])).put(inOf(x[0]))); }
                pv.put("items", it).put("busy", p.busy);
                if (p.err != null) pv.put("err", p.err);
            } else pv.put("busy", true);
            st.put("pl", pv);
        }
        if (!resQ.isEmpty()) {
            org.json.JSONArray it = new org.json.JSONArray();
            synchronized (res) { for (String[] x : res) it.put(new org.json.JSONArray().put(x[1]).put(x[2]).put(artKey(x[0])).put(inOf(x[0]))); }
            org.json.JSONObject rv = new org.json.JSONObject().put("q", resQ).put("items", it).put("busy", resBusy);
            if (resErr != null) rv.put("err", resErr);
            st.put("res", rv);
        }
        org.json.JSONArray msgs = new org.json.JSONArray();
        synchronized (Listener.MSGS) {
            for (String[] m : Listener.MSGS) if (Listener.family(this, m[0])) msgs.put(new org.json.JSONObject().put("f", m[0]).put("t", m[1]).put("at", Long.parseLong(m[2])));
        }
        st.put("msgs", msgs);
        org.json.JSONObject li = Light.state(this);
        if (li != null) st.put("light", li);
        org.json.JSONObject wx = Wx.state(this);   // (1.10.0: the weather where the phone is)
        if (wx != null) st.put("wx", wx);
        // 1.7.2: a route on in Google Maps or Waze (their navigation notification), for the car's X
        if (Listener.self != null) { android.service.notification.StatusBarNotification nn = Listener.navNote(); st.put("route", new org.json.JSONObject().put("on", nn != null).put("app", nn == null ? "" : Listener.WAZE.equals(nn.getPackageName()) ? "waze" : "maps")); }
        return st;
    }

    // ---------------- YouTube Music's internal interface (read only) ----------------
    static final String INNER = "https://music.youtube.com/youtubei/v1/";

    static org.json.JSONObject ctx() throws org.json.JSONException {
        org.json.JSONObject c = new org.json.JSONObject();
        c.put("clientName", "WEB_REMIX");
        c.put("clientVersion", "1.20241211.01.00");
        c.put("hl", "en");
        c.put("gl", "RO");
        if (visitor != null) c.put("visitorData", visitor);   // (1.19.3: as a browser: YouTube refused the phone's anonymous searches, 403)
        return new org.json.JSONObject().put("context", new org.json.JSONObject().put("client", c));
    }
    static volatile String visitor = null;
    /** 1.19.3: a visitor id from YouTube Music (visitor_id), once; searches carry it as a browser's do */
    static void ensureVisitor() {
        if (visitor != null) return;
        try {
            String r = http("POST", INNER + "visitor_id?prettyPrint=false", ctx().toString());
            String v = new org.json.JSONObject(r).getJSONObject("responseContext").optString("visitorData", "");
            if (!v.isEmpty()) visitor = v;
        } catch (Exception e) { /* searched without one, as before */ }
    }

    static String runs(org.json.JSONObject t) {
        if (t == null) return "";
        org.json.JSONArray r = t.optJSONArray("runs");
        if (r == null) return t.optString("simpleText");
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < r.length(); i++) s.append(r.optJSONObject(i).optString("text"));
        return s.toString();
    }

    static String firstKey(Object o, String key) throws org.json.JSONException {
        if (o instanceof org.json.JSONObject) {
            org.json.JSONObject j = (org.json.JSONObject) o;
            if (j.has(key) && j.get(key) instanceof String) return j.getString(key);
            java.util.Iterator<String> k = j.keys();
            while (k.hasNext()) { String r = firstKey(j.get(k.next()), key); if (r != null) return r; }
        } else if (o instanceof org.json.JSONArray) {
            org.json.JSONArray a = (org.json.JSONArray) o;
            for (int i = 0; i < a.length(); i++) { String r = firstKey(a.get(i), key); if (r != null) return r; }
        }
        return null;
    }

    /** 1.7.0: a Google Places (new) search: POST JSON with the key in a header (never in the log); the answer's text. */
    /** 1.8.0: an error for the log: the HTTP code, else its kind (a parser's message could quote places) */
    static String why(Exception x) { String m = String.valueOf(x.getMessage()); return m.startsWith("HTTP ") ? m : x.getClass().getSimpleName(); }
    static String httpPlaces(String url, String body, String key) throws Exception { return httpPlaces(url, body, key, Stops.FIELDS); }
    static String httpPlaces(String url, String body, String key, String fields) throws Exception {
        java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
        try {
            c.setRequestMethod("POST"); c.setDoOutput(true);
            c.setConnectTimeout(10000); c.setReadTimeout(15000);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("X-Goog-Api-Key", key);
            c.setRequestProperty("X-Goog-FieldMask", fields);
            c.getOutputStream().write(body.getBytes("UTF-8"));
            int code = c.getResponseCode();
            if (code != 200) throw new Exception("HTTP " + code);
            java.io.InputStream in = c.getInputStream();
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            for (int n; (n = in.read(buf)) > 0; ) { b.write(buf, 0, n); if (b.size() > 2000000) throw new Exception("raspuns prea mare"); }
            return b.toString("UTF-8");
        } finally { c.disconnect(); }
    }
    static String http(String method, String url, String body) throws Exception {
        if (url.startsWith(INNER + "search?")) ensureVisitor();   // (1.19.3: every search with a visitor id, the header at least)
        java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(10000);
        c.setReadTimeout(15000);
        // (1.19.2: Shazam answers 405 to a full Chrome User-Agent from a client that is not Chrome, 200 to a plain one)
        c.setRequestProperty("User-Agent", url.contains("shazam.com/") ? "Mozilla/5.0" : "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36");
        if (url.startsWith(INNER)) { c.setRequestProperty("Origin", "https://music.youtube.com"); c.setRequestProperty("Referer", "https://music.youtube.com/"); if (visitor != null) c.setRequestProperty("X-Goog-Visitor-Id", visitor); }
        if (body != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.getOutputStream().write(body.getBytes("UTF-8"));
        }
        int code = c.getResponseCode();
        java.io.InputStream in = code < 400 ? c.getInputStream() : c.getErrorStream();
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while (in != null && (n = in.read(buf)) > 0) o.write(buf, 0, n);
        String s = o.toString("UTF-8");
        if (code >= 400) throw new Exception("HTTP " + code);
        return s;
    }

    static byte[] httpBytes(String url) throws Exception {
        java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(10000);
        if (c.getResponseCode() >= 400) throw new Exception("HTTP " + c.getResponseCode());
        java.io.InputStream in = c.getInputStream();
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) { o.write(buf, 0, n); if (o.size() > 4 << 20) throw new Exception("imagine prea mare"); }
        return o.toByteArray();
    }

    // ---------------- the covers for the car: 40 x 40 RGB and a 128 x 64 background band, base64 ----------------
    static final int ART = 40, BG_W = 128, BG_H = 64;

    static <V> java.util.Map<String, V> lru(final int max) {
        return java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<String, V>(16, 0.75f, true) {
            protected boolean removeEldestEntry(java.util.Map.Entry<String, V> e) { return size() > max; }
        });
    }
    final java.util.Map<String, android.graphics.Bitmap> artBmp = lru(40);
    final java.util.Map<String, String> artUrl = lru(800);
    final java.util.Map<String, String> artPx = lru(300);
    final java.util.Map<String, String> artQuery = lru(300);
    final java.util.Map<String, String> bgPx = lru(20);
    final java.util.Map<String, android.graphics.Bitmap> artSrc = lru(12);
    final java.util.concurrent.ExecutorService artExec = java.util.concurrent.Executors.newSingleThreadExecutor();

    /** A key the car accepts: a video id as it is, anything else hashed. */
    static String artKey(String id) {
        if (id == null) return "";
        if (id.matches("[A-Za-z0-9_-]{1,64}")) return id;
        return "h" + Integer.toHexString(id.hashCode());
    }
    void artSource(String id, android.graphics.Bitmap b, String url) {
        String k = artKey(id);
        if (k.isEmpty() || artPx.containsKey(k)) return;
        if (b != null) artBmp.put(k, b);
        if (url != null && url.startsWith("http")) artUrl.put(k, url);
    }
    String artPixels(String k) throws Exception {
        String p = artPx.get(k);
        if (p != null) return p;
        android.graphics.Bitmap b = artSource(k);
        if (b == null) return null;
        int w = b.getWidth(), h = b.getHeight(), s = Math.min(w, h);
        android.graphics.Bitmap c = android.graphics.Bitmap.createBitmap(b, (w - s) / 2, (h - s) / 2, s, s);
        if (s > 4 * ART) c = android.graphics.Bitmap.createScaledBitmap(c, 4 * ART, 4 * ART, true);   // in two steps: smoother
        c = android.graphics.Bitmap.createScaledBitmap(c, ART, ART, true);
        p = rgb64(c, ART, ART);
        artPx.put(k, p);
        return p;
    }
    String bgPixels(String k) throws Exception {
        String p = bgPx.get(k);
        if (p != null) return p;
        android.graphics.Bitmap b = artSource(k);
        if (b == null) return null;
        int w = b.getWidth(), h = b.getHeight(), s = Math.min(w, h), bh = Math.max(1, s * BG_H / BG_W);
        android.graphics.Bitmap c = android.graphics.Bitmap.createBitmap(b, (w - s) / 2, (h - bh) / 2, s, bh);
        if (s > 2 * BG_W) c = android.graphics.Bitmap.createScaledBitmap(c, 2 * BG_W, 2 * BG_H, true);
        c = android.graphics.Bitmap.createScaledBitmap(c, BG_W, BG_H, true);
        p = rgb64(c, BG_W, BG_H);
        bgPx.put(k, p);
        return p;
    }
    static String rgb64(android.graphics.Bitmap c, int w, int h) {
        int[] px = new int[w * h];
        c.getPixels(px, 0, w, 0, 0, w, h);
        byte[] o = new byte[w * h * 3];
        for (int i = 0; i < px.length; i++) { o[i * 3] = (byte) (px[i] >> 16); o[i * 3 + 1] = (byte) (px[i] >> 8); o[i * 3 + 2] = (byte) px[i]; }
        return android.util.Base64.encodeToString(o, android.util.Base64.NO_WRAP);
    }
    /** The cover of key k as a bitmap (software, at most 512 px), fetched or found once; null if there is none. */
    android.graphics.Bitmap artSource(String k) throws Exception {
        android.graphics.Bitmap b = artSrc.get(k);
        if (b != null) return b;
        b = artBmp.get(k);
        if (b == null) {
            String u = artUrl.get(k);
            String q = u == null ? artQuery.get(k) : null;
            if (q != null) {
                org.json.JSONObject b0 = ctx();
                b0.put("query", q);
                b0.put("params", "EgWKAQIIAWoKEAkQBRAKEAMQBA==");
                List<String[]> got = new ArrayList<>();
                collectSearch(new org.json.JSONObject(http("POST", INNER + "search?prettyPrint=false", b0.toString())), got);
                if (got.isEmpty()) throw new Exception("negasita");
                u = artUrl.get(artKey(got.get(0)[0]));
                if (u == null) u = "https://i.ytimg.com/vi/" + got.get(0)[0] + "/mqdefault.jpg";
                artUrl.put(k, u);
                artQuery.remove(k);
            }
            if (u == null) return null;
            byte[] d = httpBytes(u);
            b = android.graphics.BitmapFactory.decodeByteArray(d, 0, d.length);
            if (b == null) throw new Exception("imagine necitita");
        }
        if (android.os.Build.VERSION.SDK_INT >= 26 && b.getConfig() == android.graphics.Bitmap.Config.HARDWARE) b = b.copy(android.graphics.Bitmap.Config.ARGB_8888, false);
        int m = Math.max(b.getWidth(), b.getHeight());
        if (m > 512) b = android.graphics.Bitmap.createScaledBitmap(b, b.getWidth() * 512 / m, b.getHeight() * 512 / m, true);
        artSrc.put(k, b);
        artBmp.remove(k);
        return b;
    }
    void bgServe(final java.io.OutputStream o, final String k) {
        if (k == null || !k.matches("[A-Za-z0-9_-]{1,64}")) return;
        artExec.execute(new Runnable() { public void run() {
            org.json.JSONObject a = new org.json.JSONObject();
            try {
                a.put("k", k);
                String px = bgPixels(k);
                if (px != null) { a.put("w", BG_W); a.put("h", BG_H); a.put("px", px); } else a.put("err", "fara coperta");
            } catch (Exception e) { try { a.put("err", String.valueOf(e.getMessage())); } catch (Exception e2) { } }
            try { carSend(o, new org.json.JSONObject().put("bg", a)); } catch (Exception e) { }
        } });
    }
    void artServe(final java.io.OutputStream o, final org.json.JSONArray keys) {
        if (keys == null) return;
        artExec.execute(new Runnable() { public void run() {
            for (int i = 0; i < Math.min(12, keys.length()); i++) {
                String k = keys.optString(i);
                if (!k.matches("[A-Za-z0-9_-]{1,64}")) continue;
                org.json.JSONObject a = new org.json.JSONObject();
                try {
                    a.put("k", k);
                    String px = artPixels(k);
                    if (px != null) a.put("px", px); else a.put("err", "fara coperta");
                } catch (Exception e) { try { a.put("err", String.valueOf(e.getMessage())); } catch (Exception e2) { } }
                try { carSend(o, new org.json.JSONObject().put("art", a)); } catch (Exception e) { return; }
            }
        } });
    }
}
