package ro.adrian.ytmtest;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * 1.1: the phone's screen for Road (Figma "Road telefon 1.1"). The link itself runs in the Car service (it keeps going
 * with this screen closed). Home: the car, what is missing (only then), and the sections, each opened with a tap; no
 * field is on show: they come up in a sheet, where a link is pasted rather than written.
 */
public class Main extends Activity {
    static final int VIOLET = 0xff8a5cf6, FAMILY = 0xff2f9e6e, SLATE = 0xff5b6b82, DANGER = 0xff4a2a30;
    final Handler ui = new Handler(Looper.getMainLooper());
    String page = "";
    LinearLayout root;
    Runnable live = () -> { };   // the open page's changing parts, every second
    android.app.AlertDialog pairDialog;
    Car.Ask shown;

    SharedPreferences prefs() { return Car.prefs(this); }
    int dp(float v) { return Ui.dp(this, v); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        open(b == null ? "" : b.getString("page", ""));
        if (linkOn()) Car.start(this);
    }
    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); b.putString("page", page); }

    @Override public void onBackPressed() {
        if (page.isEmpty()) super.onBackPressed();
        else open("log".equals(page) ? "more" : "");
    }

    void open(String p) {
        page = p;
        root = Ui.box(this, true);
        root.setPadding(dp(16), dp(28), dp(16), dp(32));
        live = () -> { };
        switch (p) {
            case "music": head("Muzica"); music(); break;
            case "video": head("Video din YouTube"); video(); break;
            case "claude": head("Claude"); claude(); break;
            case "family": head("Familia"); family(); break;
            case "light": head("Lumina"); light(); break;
            case "pc": head("Acces de pe PC"); pc(); break;
            case "more": head("Altele"); more(); break;
            case "log": head("Jurnal"); log(); break;
            default: page = ""; home();
        }
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        sv.setFillViewport(true);
        sv.addView(root);
        setContentView(sv);
        live.run();
    }

    void head(String title) {
        LinearLayout h = Ui.box(this, false);
        h.setGravity(Gravity.CENTER_VERTICAL);
        Ui.Icon b = new Ui.Icon(this, "back", Ui.TEXT);
        int p = dp(12);
        b.setPadding(p, p, p, p);
        b.setContentDescription("Înapoi");
        b.setOnClickListener(v -> onBackPressed());
        h.addView(b, new LinearLayout.LayoutParams(dp(48), dp(48)));
        Ui.text(h, title, 22, Ui.TEXT, true);
        root.addView(h);
    }

    LinearLayout list() { return Ui.card(root, Ui.CARD, 0); }
    void help(String s) { Ui.text(root, s, 14, Ui.DIM, false).setPadding(dp(8), dp(14), dp(8), 0); }
    static void set(TextView t, String s) { if (!s.contentEquals(t.getText())) t.setText(s); }

    void sheet(String title, String help, Ui.Fill f) { Ui.sheet(this, title, help, f); }

    interface Flip { void to(boolean on); }
    Switch sw(boolean on, String what, final Flip f) {
        Switch s = Ui.toggle(this);
        s.setContentDescription(what);
        s.setChecked(on);
        s.setOnCheckedChangeListener((v, o) -> f.to(o));
        return s;
    }

    boolean linkOn() { return prefs().getBoolean("link", true); }
    boolean dictOn() { return prefs().getBoolean("dictation", true); }
    boolean tunnelOn() { return prefs().getBoolean("tunnel", false); }
    boolean has(String key) { return Car.listIdOf(prefs().getString(key, "")) != null; }
    boolean may(String perm) { return checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED; }

    // ---------------- home ----------------
    void home() {
        Ui.text(root, "Road", 28, Ui.TEXT, true).setPadding(dp(4), 0, 0, 0);

        LinearLayout car = Ui.card(root, Ui.CARD, 20);
        LinearLayout top = Ui.box(this, false);
        top.setGravity(Gravity.CENTER_VERTICAL);
        car.addView(top);
        final View dot = new View(this);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(dp(12), dp(12));
        dl.rightMargin = dp(10);
        top.addView(dot, dl);
        final TextView state = Ui.text(top, "", 20, Ui.TEXT, true);
        state.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        top.addView(sw(linkOn(), "Legătura cu mașina", on -> {
            prefs().edit().putBoolean("link", on).apply();
            if (on) Car.start(this); else Car.stop(this);
            refresh();
        }));
        final TextView hint = Ui.text(car, "", 14, Ui.DIM, false);
        hint.setPadding(0, dp(8), 0, 0);
        final TextView hot = Ui.button(car, "Deschide hotspotul", Ui.BLUE, Ui.TEXT, this::hotspot);

        final LinearLayout song = Ui.box(this, false);
        song.setGravity(Gravity.CENTER_VERTICAL);
        car.addView(song, Ui.full(this, 14));
        final ImageView art = new ImageView(this);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setBackground(Ui.shape(this, Ui.GREY, 10));
        art.setClipToOutline(true);
        song.addView(art, new LinearLayout.LayoutParams(dp(56), dp(56)));
        LinearLayout col = Ui.box(this, true);
        col.setPadding(dp(14), 0, 0, 0);
        song.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        final TextView t1 = Ui.text(col, "", 16, Ui.TEXT, true), t2 = Ui.text(col, "", 14, Ui.DIM, false);
        for (TextView t : new TextView[] { t1, t2 }) { t.setSingleLine(true); t.setEllipsize(TextUtils.TruncateAt.END); }

        // what is missing, one at a time
        final LinearLayout miss = Ui.card(root, 0xff33270f, 20);
        final TextView m1 = Ui.text(miss, "", 16, Ui.AMBER, true), m2 = Ui.text(miss, "", 14, Ui.TEXT, false);
        m2.setPadding(0, dp(4), 0, 0);
        Ui.button(miss, "Permite", Ui.AMBER, 0xff1a1408, this::allow);

        LinearLayout l = list();
        final TextView mu = Ui.row(l, "music", Ui.BLUE, "Muzica", "", null, () -> open("music"));
        Ui.row(l, "video", 0xffe5383b, "Video din YouTube", "Share → Road", null, () -> open("video"));
        final TextView cl = Ui.row(l, "claude", Ui.CLAUDE, "Claude", "", null, () -> open("claude"));
        final TextView fa = Ui.row(l, "person", FAMILY, "Familia", "", null, () -> open("family"));
        Ui.row(l, "bulb", Ui.AMBER, "Lumina", Light.set(this) ? "Aprinde sau stinge" : "Nu e setată", null, () -> open("light"));
        final TextView pc = Ui.row(l, "pc", SLATE, "Acces de pe PC", "", null, () -> open("pc"));
        Ui.row(l, "more", 0xff3a4350, "Altele", "Mașini, test traseu, opriri, jurnal", null, () -> open("more"));
        TextView ver = Ui.text(root, "Road telefon " + Car.V, 12, Ui.DIM, false);
        ver.setGravity(Gravity.CENTER);
        ver.setPadding(0, dp(18), 0, 0);

        final Bitmap[] last = { null };
        live = () -> {
            Car c = Car.self;
            boolean up = c != null && c.carSock != null;
            dot.setBackground(Ui.shape(this, up ? Ui.GREEN : linkOn() ? Ui.AMBER : Ui.RED, 6));
            set(state, up ? "Mașina e conectată" : linkOn() ? "Aștept mașina" : "Legătura e oprită");
            set(hint, up ? String.valueOf(c.carName) : linkOn() ? "Pornește hotspotul, apoi Road în mașină." : "Pornește comutatorul ca mașina să găsească telefonul.");
            hot.setVisibility(!up && linkOn() ? View.VISIBLE : View.GONE);
            MediaController y = c == null ? null : c.ytm();
            MediaMetadata md = y == null ? null : y.getMetadata();
            song.setVisibility(md == null ? View.GONE : View.VISIBLE);
            if (md != null) {
                String a = md.getString(MediaMetadata.METADATA_KEY_ARTIST), n = md.getString(MediaMetadata.METADATA_KEY_TITLE);
                PlaybackState ps = y.getPlaybackState();
                set(t1, n == null ? "" : n);
                set(t2, (a == null ? "" : a) + (ps != null && ps.getState() == PlaybackState.STATE_PAUSED ? " · pe pauză" : ""));
                Bitmap bm = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
                if (bm == null) bm = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
                if (bm != last[0]) { last[0] = bm; art.setImageBitmap(bm); }
            }
            String w = missing();
            miss.setVisibility(w == null ? View.GONE : View.VISIBLE);
            if (w != null) {
                set(m1, "music".equals(w) ? "Muzica nu ajunge în mașină" : "over".equals(w) ? "Traseul nu pornește singur din mașină" : "loc".equals(w) || "locbg".equals(w) ? "Oprirea pe traseu nu găsește locuri" : "note".equals(w) ? "Nu vezi când mașina cere ceva" : "Claude nu te aude");
                set(m2, "music".equals(w) ? "Road are nevoie de acces la notificări, ca să vadă ce cântă YouTube Music." : "over".equals(w) ? "Permite pentru Road „Afișare peste alte aplicații”, ca butoanele din mașină să deschidă harta." : "loc".equals(w) ? "Road are nevoie de locație, ca să caute benzinării și alte opriri în fața mașinii." : "locbg".equals(w) ? "La Locație alege „Permite tot timpul”: mașina cere oprirea cu telefonul în buzunar." : "note".equals(w) ? "Road are nevoie să poată trimite notificări." : "Dictarea are nevoie de microfon.");
            }
            List<String> pl = new ArrayList<>();
            if (has("plNoi")) pl.add("Noi");
            if (has("plLeila")) pl.add("Leila");
            set(mu, pl.isEmpty() ? "Niciun playlist ales" : TextUtils.join(", ", pl));
            set(cl, (dictOn() ? "Dictare pornită" : "Dictare oprită") + " · " + (prefs().getString("relay", "").isEmpty() ? "fără PC" : "PC: " + Link.host(this)));
            List<String> f = names();
            set(fa, f.isEmpty() ? "Nimeni ales" : TextUtils.join(", ", f));
            set(pc, !tunnelOn() ? "Oprit" : c == null ? "Legătura e oprită" : c.tunnel != null ? "Pornit" : "Aștept Tailscale");
        };
    }

    String missing() {
        String s = android.provider.Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        if (s == null || !s.contains(getPackageName())) return "music";
        if (Build.VERSION.SDK_INT >= 33 && !may("android.permission.POST_NOTIFICATIONS")) return "note";
        if (dictOn() && !may(Manifest.permission.RECORD_AUDIO)) return "mic";
        if (!android.provider.Settings.canDrawOverlays(this)) return "over";
        // 1.7.0: a stop on the way looks around the phone's position, asked by the car with the phone in a pocket
        if (!may(Manifest.permission.ACCESS_FINE_LOCATION)) return "loc";
        if (Build.VERSION.SDK_INT >= 29 && !may("android.permission.ACCESS_BACKGROUND_LOCATION")) return "locbg";
        return null;
    }

    void allow() {
        String w = missing();
        if ("music".equals(w)) startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"));
        else if ("over".equals(w)) startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:" + getPackageName())));
        else if ("note".equals(w)) requestPermissions(new String[] { "android.permission.POST_NOTIFICATIONS" }, 2);
        else if ("mic".equals(w)) requestPermissions(new String[] { Manifest.permission.RECORD_AUDIO }, 1);
        else if ("loc".equals(w)) requestPermissions(new String[] { Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION }, 3);
        else if ("locbg".equals(w)) requestPermissions(new String[] { "android.permission.ACCESS_BACKGROUND_LOCATION" }, 4);   // (Android opens the Location page: "Allow all the time")
    }

    void hotspot() {
        Intent[] ways = { new Intent("android.settings.TETHER_SETTINGS"),
            new Intent().setClassName("com.android.settings", "com.android.settings.TetherSettings"),
            new Intent(android.provider.Settings.ACTION_WIRELESS_SETTINGS) };
        for (Intent i : ways) try { startActivity(i); return; } catch (Exception e) { /* not on this phone: the next one */ }
        Ui.toast(this, "Deschide hotspotul din Setări");
    }

    // ---------------- music ----------------
    void music() {
        LinearLayout l = list();
        final TextView a = Ui.row(l, "music", Ui.BLUE, "Noi", "", null, () -> playlist("plNoi", "Noi"));
        final TextView b = Ui.row(l, "music", VIOLET, "Leila", "", null, () -> playlist("plLeila", "Leila"));
        help("Apar ca taburi în mașină, iar butonul + pune piesa curentă în ele. Atinge unul ca să-l schimbi.");
        live = () -> { set(a, plInfo("plNoi", "noi")); set(b, plInfo("plLeila", "leila")); };
    }

    String plInfo(String key, String k) {
        if (!has(key)) return "Niciun playlist ales";
        Car c = Car.self;
        if (c != null) synchronized (c.pls) {
            Car.Pl p = c.pls.get(k);
            if (p != null && !p.busy && !p.items.isEmpty()) return "YouTube Music · " + p.items.size() + " piese";
        }
        return "Playlist YouTube Music";
    }

    void playlist(final String key, String name) {
        sheet("Playlistul „" + name + "”", "În YouTube Music deschide playlistul, apasă Share și alege Road. Sau copiază linkul și lipește-l aici.", (b, d) -> {
            Ui.button(b, "Lipește linkul copiat", Ui.BLUE, Ui.TEXT, () -> {
                String s = Ui.clipboard(this);
                if (!s.contains("list=") || Car.listIdOf(s) == null) { Ui.toast(this, "Ce ai copiat nu e un link de playlist"); return; }
                Share.setPlaylist(this, key, "https://music.youtube.com/playlist?list=" + Car.listIdOf(s));
                Ui.toast(this, "Salvat");
                d.dismiss();
                refresh();
            });
            Ui.button(b, "Deschide YouTube Music", Ui.GREY, Ui.TEXT, () -> { d.dismiss(); Ui.openApp(this, Car.YTM, "YouTube Music"); });
            if (has(key)) Ui.button(b, "Scoate din mașină", 0, Ui.RED, () -> { Share.setPlaylist(this, key, ""); d.dismiss(); refresh(); });
        });
    }

    // ---------------- video ----------------
    void video() {
        LinearLayout c = Ui.card(root, Ui.CARD, 20);
        Ui.text(c, "Din YouTube direct în mașină", 18, Ui.TEXT, true);
        Ui.text(c, "Deschide un video în YouTube, apasă Share și alege Road. Pornește pe ecranul mașinii.", 14, Ui.DIM, false).setPadding(0, dp(8), 0, dp(4));
        Ui.button(c, "Deschide YouTube", Ui.BLUE, Ui.TEXT, () -> Ui.openApp(this, "com.google.android.youtube", "YouTube"));
        Ui.button(c, "Trimite linkul copiat", Ui.GREY, Ui.TEXT, () -> {
            String id = Share.videoId(Ui.clipboard(this));
            Ui.toast(this, id == null ? "Ce ai copiat nu e un link YouTube" : Share.play(id));
        });
        final TextView j = Ui.row(list(), "video", 0xffaa5cc3, "Serverul Jellyfin", "", null, this::jellyfin);
        help("Adresa, utilizatorul și parola ajung în mașină la fiecare conectare. Rămân doar pe telefon și în mașină.");
        live = () -> {
            String sv = prefs().getString("jfServer", "");
            Car k = Car.self;
            set(j, sv.isEmpty() ? "Nesetat: atinge ca să-l pui" : sv + (k != null && k.carSock != null ? (prefs().getBoolean("jfSent", false) ? " · trimis la mașină" : " · trimit…") : " · se trimite la conectare"));
        };
    }

    /** 1.16.0: the Jellyfin server, user and password; the car gets them on every connection (Car.jellyfinSend). */
    void jellyfin() {
        sheet("Serverul Jellyfin", "De exemplu http://192.168.1.20:8096 sau adresa Tailscale a stației. Mașina se loghează singură cu ele.", (b, d) -> {
            final EditText sv = Ui.field(b, "Adresa serverului", prefs().getString("jfServer", ""), false);
            final EditText us = Ui.field(b, "Utilizatorul", prefs().getString("jfUser", ""), false);
            final boolean had = !prefs().getString("jfPass", "").isEmpty();
            final EditText pw = Ui.field(b, had ? "Parola (goală = cea de acum)" : "Parola", "", true);
            Ui.button(b, "Salvează", Ui.BLUE, Ui.TEXT, () -> {
                String a = Car.jfServer(sv.getText().toString()), u = us.getText().toString().trim(), w = pw.getText().toString();
                if (a == null) { Ui.toast(this, "Adresa nu e bună (ex. http://192.168.1.20:8096)"); return; }
                if (u.isEmpty()) { Ui.toast(this, "Lipsește utilizatorul"); return; }
                if (w.isEmpty() && had) w = prefs().getString("jfPass", "");
                prefs().edit().putString("jfServer", a).putString("jfUser", u).putString("jfPass", w).putBoolean("jfSent", false).apply();
                d.dismiss();
                Car c = Car.self;
                Ui.toast(this, c != null && c.jellyfinSend() ? "Trimis la mașină" : "Salvat: ajunge în mașină când se conectează");
                refresh();
            });
            if (!prefs().getString("jfServer", "").isEmpty()) Ui.button(b, "Șterge de pe telefon", 0, Ui.RED, () -> {
                prefs().edit().remove("jfServer").remove("jfUser").remove("jfPass").remove("jfSent").apply();
                d.dismiss(); refresh();
            });
        });
    }

    // ---------------- Claude ----------------
    void claude() {
        LinearLayout m = Ui.card(root, Ui.CARD, 20);
        Ui.text(m, "Mesaj pentru Claude", 18, Ui.TEXT, true);
        Ui.text(m, "Apare pe ecranul mașinii, la sesiunea aleasă acolo.", 14, Ui.DIM, false).setPadding(0, dp(8), 0, dp(4));
        Ui.button(m, "Vorbește", Ui.CLAUDE, Ui.TEXT, () -> say("mic"));
        Ui.button(m, "Scrie", Ui.GREY, Ui.TEXT, () -> say("type"));
        Ui.row(list(), "mic", Ui.CLAUDE, "Microfonul din mașină", "Apeși microfonul pe ecranul mașinii, telefonul ascultă", sw(dictOn(), "Dictare", on -> {
            prefs().edit().putBoolean("dictation", on).apply();
            if (on && !may(Manifest.permission.RECORD_AUDIO)) requestPermissions(new String[] { Manifest.permission.RECORD_AUDIO }, 1);
        }), null);
        final TextView s = Ui.row(list(), "pc", FAMILY, "PC-ul cu sesiunile", "", null, this::relay);
        help("Mașina vede sesiunile Claude de pe PC-ul tău. Atinge PC-ul ca să îl conectezi cu un cod QR.");
        live = () -> set(s, prefs().getString("relay", "").isEmpty() ? "Neconectat"
            : Link.host(this) + (prefs().contains("relayWait") ? " · aștept mașina" : " · trimis la mașină"));
    }

    void say(String how) { startActivity(new Intent(this, Type.class).putExtra("say", how)); }

    void relay() {
        sheet("Conectează PC-ul", "1. Pe PC pornește claude-start: apare un cod QR.\n2. Scanează-l cu camera telefonului și deschide-l cu Road.\n\nDacă în cameră apare doar textul, copiază-l și lipește-l aici.", (b, d) -> {
            Ui.button(b, "Deschide camera", Ui.BLUE, Ui.TEXT, () -> {
                try { startActivity(new Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)); d.dismiss(); }
                catch (Exception e) { Ui.toast(this, "Deschide camera telefonului"); }
            });
            Ui.button(b, "Lipește codul copiat", Ui.GREY, Ui.TEXT, () -> {
                String[] r = Link.parse(Ui.clipboard(this));
                if (r == null) { Ui.toast(this, "Ce ai copiat nu e codul de pe PC"); return; }
                d.dismiss();
                Link.ask(this, r, this::refresh);
            });
            Ui.button(b, "Scriu adresa și tokenul", 0, Ui.LIGHT, () -> { d.dismiss(); relayByHand(); });
        });
    }

    void relayByHand() {
        sheet("PC-ul cu Claude", null, (b, d) -> {
            final EditText s = Ui.field(b, "Adresa (https://…ts.net:8443)", prefs().getString("relay", ""), false), t = Ui.field(b, "Tokenul", "", true);
            Ui.button(b, "Continuă", Ui.BLUE, Ui.TEXT, () -> {
                String[] r = Link.valid(s.getText().toString(), t.getText().toString());
                if (r == null) { Ui.toast(this, "Adresa începe cu https://, iar tokenul are cel puțin 24 de caractere"); return; }
                d.dismiss();
                Link.ask(this, r, this::refresh);
            });
        });
    }

    // ---------------- the lamp (Shelly) ----------------
    void light() {
        if (Light.set(this)) {
            LinearLayout m = Ui.card(root, Ui.CARD, 20);
            final TextView st = Ui.text(m, "", 20, Ui.TEXT, true);
            Ui.button(m, "Aprinde", Ui.AMBER, 0xff1a1408, () -> { Light.turn(this, true, () -> runOnUiThread(() -> live.run())); live.run(); });
            Ui.button(m, "Stinge", Ui.GREY, Ui.TEXT, () -> { Light.turn(this, false, () -> runOnUiThread(() -> live.run())); live.run(); });
            live = () -> set(st, Light.busy ? "Trimit…" : Light.err != null ? Light.err : Light.on == null ? "Verific…" : Light.on ? "Lumina e aprinsă" : "Lumina e stinsă");
            Light.read(this, () -> runOnUiThread(() -> live.run()));
        }
        Ui.button(root, Light.set(this) ? "Schimbă lampa" : "Conectează lampa", Light.set(this) ? Ui.GREY : Ui.BLUE, Ui.TEXT, this::lightSet);
        Ui.text(root, "Butonul cu bec din mașină aprinde și stinge lampa prin Shelly Cloud. Cheia rămâne pe telefon.", 14, Ui.DIM, false).setPadding(dp(8), dp(16), dp(8), 0);
    }

    void lightSet() {
        sheet("Lampa Shelly", "Lipește adresa din scurtătura de pe iPhone, cu tot cu cheie. Sau scrie serverul și cheia din aplicația Shelly.", (b, d) -> {
            final EditText h = Ui.field(b, "Adresa sau serverul (…shelly.cloud)", prefs().getString("lightHost", ""), false);
            final EditText k = Ui.field(b, Light.set(this) ? "Cheia (goală = cea de acum)" : "Cheia, dacă nu e în adresă", "", true);
            final EditText i = Ui.field(b, "Device ID", prefs().getString("lightId", ""), false);
            Ui.button(b, "Salvează", Ui.BLUE, Ui.TEXT, () -> {
                String raw = h.getText().toString(), host = Light.host(raw), key = k.getText().toString().trim(), id = Light.id(i.getText().toString());
                if (key.isEmpty()) key = Light.keyIn(raw);
                if (key == null && host != null && host.equals(prefs().getString("lightHost", ""))) key = prefs().getString("lightKey", "");
                if (host == null) { Ui.toast(this, "Serverul se termină în shelly.cloud"); return; }
                if (!Light.goodKey(key)) { Ui.toast(this, "Lipsește cheia Shelly"); return; }
                if (id == null) { Ui.toast(this, "Device ID are doar cifre și litere a–f"); return; }
                Light.save(this, host, key, id);
                d.dismiss();
                open("light");
            });
            if (Light.set(this)) Ui.button(b, "Scoate lampa", 0, Ui.RED, () -> { Light.clear(this); d.dismiss(); open("light"); });
        });
    }

    // ---------------- the family ----------------
    List<String> names() {
        List<String> r = new ArrayList<>();
        for (String n : prefs().getString("family", "").split(",")) if (!n.trim().isEmpty()) r.add(n.trim());
        return r;
    }
    void saveNames(List<String> n) { prefs().edit().putString("family", TextUtils.join(", ", n)).apply(); }

    void addName(String n) {
        n = n == null ? "" : n.replace(',', ' ').trim();
        if (n.length() < 2) { Ui.toast(this, "Numele e prea scurt"); return; }
        List<String> l = names();
        if (!l.contains(n)) { l.add(n); saveNames(l); }
        open("family");
    }

    void family() {
        List<String> n = names();
        if (!n.isEmpty()) {
            LinearLayout l = list();
            for (final String x : n) Ui.row(l, "person", FAMILY, x, "Mesajele WhatsApp apar în mașină", null, () -> person(x));
        }
        Ui.row(list(), "plus", Ui.BLUE, "Adaugă o persoană", "Din contacte sau scrisă de tine", null, this::addPerson);
        help("Doar mesajele persoanelor din listă ajung în mașină. Nu se salvează nicăieri.");
    }

    void person(final String x) {
        sheet(x, "Mesajele WhatsApp de la " + x + " apar pe ecranul mașinii.", (b, d) ->
            Ui.button(b, "Scoate din listă", DANGER, Ui.RED, () -> { List<String> k = names(); k.remove(x); saveNames(k); d.dismiss(); open("family"); }));
    }

    void addPerson() {
        sheet("Adaugă o persoană", "Numele trebuie să fie cel din WhatsApp.", (b, d) -> {
            Ui.button(b, "Alege din contacte", Ui.BLUE, Ui.TEXT, () -> {
                d.dismiss();
                try { startActivityForResult(new Intent(Intent.ACTION_PICK, android.provider.ContactsContract.Contacts.CONTENT_URI), 7); }
                catch (Exception e) { Ui.toast(this, "Nu găsesc aplicația Contacte"); }
            });
            Ui.button(b, "Scriu numele", Ui.GREY, Ui.TEXT, () -> {
                d.dismiss();
                sheet("Numele din WhatsApp", null, (b2, d2) -> {
                    final EditText e = Ui.field(b2, "de exemplu Leila", "", false);
                    Ui.button(b2, "Adaugă", Ui.BLUE, Ui.TEXT, () -> { d2.dismiss(); addName(e.getText().toString()); });
                });
            });
        });
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        Uri u = req == 7 && res == RESULT_OK && data != null ? data.getData() : null;
        if (u == null) return;
        String n = null;
        try (android.database.Cursor q = getContentResolver().query(u, new String[] { android.provider.ContactsContract.Contacts.DISPLAY_NAME }, null, null, null)) {
            if (q != null && q.moveToFirst()) n = q.getString(0);
        } catch (Exception e) { /* said below */ }
        if (n == null) Ui.toast(this, "Nu pot citi contactul: scrie numele"); else addName(n);
    }

    // ---------------- SSH ----------------
    void pc() {
        final TextView s = Ui.row(list(), "pc", SLATE, "Tunel SSH prin telefon", "", sw(tunnelOn(), "Tunel SSH", on -> {
            prefs().edit().putBoolean("tunnel", on).apply();
            Car c = Car.self;
            if (c != null) c.tunnelSet(on);
            refresh();
        }), null);
        final TextView cmd = Ui.button(root, "Copiază comanda pentru PC", Ui.BLUE, Ui.TEXT, () -> {
            Car c = Car.self;
            if (c != null && c.tunnel != null) Ui.copy(this, "ssh -p " + Car.TUNNEL_PORT + " root@" + c.tunnelIp);
        });
        final TextView ts = Ui.button(root, "Deschide Tailscale", Ui.GREY, Ui.TEXT, () -> Ui.openApp(this, "com.tailscale.ipn", "Tailscale"));
        help("Intri pe mașină de pe PC, prin telefon, doar din rețeaua ta Tailscale și cu cheia mașinii. Ține-l oprit când nu îl folosești.");
        live = () -> {
            Car c = Car.self;
            boolean on = tunnelOn(), up = on && c != null && c.tunnel != null;
            set(s, !on ? "Oprit" : c == null ? "Pornește legătura cu mașina" : !up ? (c.tunnelErr != null ? c.tunnelErr : "Pornesc…")
                : c.carSock == null ? "Pornit, dar mașina nu e conectată" : "Pornit" + (c.tunnelConns > 0 ? " · " + c.tunnelConns + " conexiuni" : ""));
            cmd.setVisibility(up ? View.VISIBLE : View.GONE);
            ts.setVisibility(on && !up ? View.VISIBLE : View.GONE);
        };
    }

    // ---------------- the rest ----------------
    void more() {
        LinearLayout l = list();
        int n = prefs().getStringSet("cars", new java.util.HashSet<String>()).size();
        Ui.row(l, "car", SLATE, "Mașini acceptate", n == 0 ? "Niciuna" : String.valueOf(n), null, () ->
            sheet("Uiți mașinile acceptate?", "La următoarea legătură, mașina cere din nou codul de 4 cifre.", (b, d) -> {
                Ui.button(b, "Uită-le", DANGER, Ui.RED, () -> { prefs().edit().remove("cars").apply(); d.dismiss(); open("more"); });
                Ui.button(b, "Renunță", Ui.GREY, Ui.TEXT, d::dismiss);
            }));
        // 1.9.0: the accessibility service that presses Google Maps' Start (Starter)
        Ui.row(l, "car", Starter.on() ? Ui.BLUE : SLATE, "Pornire automată", Starter.on() ? "Pornită: Road apasă Start în Google Maps" : "Oprită: Maps așteaptă Start pe telefon", null, () ->
            sheet("Pornire automată", "Google Maps se oprește la traseu și așteaptă Start. Road îl poate apăsa singur, doar în Google Maps și doar 30 de secunde după ce mașina cere un traseu.\n\n"
                + "Pornește: Setări, Accesibilitate, Aplicații instalate (sau Servicii descărcate), Road, Pornit.\n\n"
                + "Dacă e gri: Setări, Aplicații, Road, meniul ⋮ din dreapta sus, Permite setările restricționate, apoi din nou Accesibilitate.", (b, d) -> {
                Ui.button(b, "Deschide Accesibilitate", Ui.BLUE, Ui.TEXT, () -> { d.dismiss();
                    try { startActivity(new android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)); } catch (Exception x) { Ui.toast(this, "Deschide Setări, Accesibilitate"); } });
                Ui.button(b, "Informații aplicație", Ui.GREY, Ui.TEXT, () -> { d.dismiss();
                    try { startActivity(new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + getPackageName()))); } catch (Exception x) { } });
            }));
        Ui.row(l, "car", Ui.BLUE, "Încearcă traseul", "Harta pornește peste 5 secunde", null, () -> {
            Car c = Car.self;
            if (c == null) { Ui.toast(this, "Pornește întâi legătura cu mașina"); return; }
            c.navTry();
            Ui.toast(this, "Treci pe alt ecran: harta pornește în 5 secunde");
        });
        final boolean pk = !prefs().getString("placesKey", "").isEmpty();
        Ui.row(l, "car", Ui.BLUE, "Opriri pe drum", pk ? "Cheia Google Places e pusă" : "Pune cheia Google Places", null, () ->
            sheet("Google Places", "Butonul + din mașină caută benzinării, restaurante și altele pe traseu cu cheia ta Google: Places API (New) pentru locuri, Routes API pentru ocol, pornite în Google Cloud. Cheia rămâne pe telefon.", (b, d) -> {
                final EditText k = Ui.field(b, pk ? "Cheia nouă (goală = cea de acum)" : "Cheia (AIza…)", "", true);
                Ui.button(b, "Salvează", Ui.BLUE, Ui.TEXT, () -> {
                    String v = k.getText().toString().trim();
                    if (v.isEmpty() && pk) { d.dismiss(); return; }
                    if (!v.matches("[A-Za-z0-9_-]{20,80}")) { Ui.toast(this, "Cheia nu arată bine (de obicei începe cu AIza)"); return; }
                    prefs().edit().putString("placesKey", v).apply();
                    d.dismiss(); open("more");
                });
                // 1.8.2: Places (the places) and Routes (the detour), each OK or why not
                final TextView res = Ui.text(b, "", 14, Ui.DIM, false);
                Ui.button(b, "Verifică cheia", Ui.GREY, Ui.TEXT, () -> {
                    String v = k.getText().toString().trim();
                    final String key = v.isEmpty() ? prefs().getString("placesKey", "") : v;
                    if (!key.matches("[A-Za-z0-9_-]{20,80}")) { res.setText(key.isEmpty() ? "Pune întâi cheia" : "Cheia nu arată bine (de obicei începe cu AIza)"); return; }
                    res.setText("Întreb Google…");
                    final Car car = Car.self;
                    new Thread(() -> {
                        String t;
                        try {
                            android.location.Location me = car == null ? null : car.here();
                            String[] r = Stops.check(key, me == null ? Double.NaN : me.getLatitude(), me == null ? 0 : me.getLongitude());
                            t = "Places (locurile): " + r[0] + "\nRoutes (ocolul): " + r[1];
                        } catch (Exception x) { t = "Eroare pe telefon"; }
                        final String tt = t;
                        runOnUiThread(() -> res.setText(tt));
                        if (car != null) car.w("cheie verificata: places " + (tt.contains("Places (locurile): OK") ? "ok" : "nu") + ", routes " + (tt.contains("Routes (ocolul): OK") ? "ok" : "nu"));
                    }).start();
                });
                if (pk) Ui.button(b, "Scoate cheia", 0, Ui.RED, () -> { prefs().edit().remove("placesKey").apply(); d.dismiss(); open("more"); });
            }));
        // 1.11.0: Top 40 read again from the three stations' pages now (it is read again by itself after 6 hours)
        long ta = prefs().getLong("topAt", 0);
        String ti = prefs().getString("topInfo", "");
        Ui.row(l, "music", Ui.BLUE, "Reîmprospătează Top 40", ta == 0 ? "Citește din nou Kiss, ProFM și ZU"
            : "Actualizat " + new java.text.SimpleDateFormat("dd.MM HH:mm", java.util.Locale.ROOT).format(new java.util.Date(ta)) + (ti.isEmpty() ? "" : " · " + ti), null, () -> {
            final Car c = Car.self;
            if (c == null) { Ui.toast(this, "Pornește întâi legătura cu mașina"); return; }
            Ui.toast(this, "Citesc topurile…");
            new Thread(() -> {
                String r;
                try { r = c.topNow(); } catch (Exception x) { r = "Top 40: " + x.getMessage(); }
                final String rr = r;
                runOnUiThread(() -> { Ui.toast(this, rr); if ("more".equals(page)) open("more"); });
            }).start();
        });
        Ui.row(l, "log", 0xff3a4350, "Jurnal", "Pentru când ceva nu merge", null, () -> open("log"));
    }

    void log() {
        Ui.button(root, "Copiază jurnalul", Ui.GREY, Ui.TEXT, () -> Ui.copy(this, logText()));
        final TextView t = Ui.text(Ui.card(root, Ui.CARD, 16), "", 11, Ui.DIM, false);
        t.setTypeface(Typeface.MONOSPACE);
        t.setTextIsSelectable(true);
        live = () -> set(t, logText());
    }

    String logText() {
        StringBuilder s = new StringBuilder();
        synchronized (Car.LOG) { for (String l : Car.LOG) s.append(l).append('\n'); }
        return s.toString();
    }

    // ---------------- the state, every second ----------------
    final Runnable tick = new Runnable() { public void run() { refresh(); ui.postDelayed(this, 1000); } };
    @Override protected void onResume() { super.onResume(); ui.removeCallbacks(tick); ui.post(tick); }
    @Override protected void onPause() { ui.removeCallbacks(tick); super.onPause(); }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        boolean ok = res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED;
        // the microphone allowed: the service again, so that it may use it (its foreground type)
        if (code == 1 && ok && linkOn()) Car.start(this);
        // refused for good, Android no longer asks: the app's own page in Settings
        if (!ok && perms.length > 0 && !shouldShowRequestPermissionRationale(perms[0]))
            startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
        refresh();
    }

    void refresh() {
        live.run();
        // a car asking to pair
        Car c = Car.self;
        Car.Ask a = c == null ? null : c.asking;
        if (a != null && a != shown) {
            shown = a;
            final Car.Ask aa = a;
            pairDialog = new android.app.AlertDialog.Builder(this)
                .setTitle("Legătura cu mașina")
                .setMessage(a.name + " cere legătura.\n\nCodul: " + a.code + "\n\nAcelași cod apare pe ecranul mașinii?")
                .setPositiveButton("Accept", (d, i) -> { aa.yes = true; aa.done.countDown(); })
                .setNegativeButton("Refuz", (d, i) -> aa.done.countDown())
                .setOnCancelListener(d -> aa.done.countDown())
                .show();
        } else if (a == null && pairDialog != null && pairDialog.isShowing() && shown != null && shown.done.getCount() == 0) {
            pairDialog.dismiss();
        }
    }
}
