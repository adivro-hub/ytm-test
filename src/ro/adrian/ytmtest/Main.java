package ro.adrian.ytmtest;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/**
 * 1.0: the phone's screen for Road. The link itself runs in the Car service (it keeps going with this screen closed);
 * here: its state, the switches (the link, dictation for Claude, the SSH tunnel), what the car needs allowed, the
 * playlists and the family's names, and the details (the log) folded away.
 */
public class Main extends Activity {
    static final int BG = 0xff0f131a, CARD = 0xff1a2029, TEXT = 0xfff4f7fb, DIM = 0xff9aa4b2, BLUE = 0xff4fa3ff, GREEN = 0xff2bd46a, AMBER = 0xffffb020, RED = 0xffff6b6b;
    final Handler ui = new Handler(Looper.getMainLooper());
    TextView carDot, carLine, carSub, musicLine, permNotes, permMic, permNotif, tunnelLine, logView;
    View permCard;
    Switch linkSw, dictSw, tunnelSw;
    EditText plNoi, plLeila, family, relaySrv, relayTok;
    LinearLayout logBox;
    android.app.AlertDialog pairDialog;
    Car.Ask shown;

    float dp(float v) { return v * getResources().getDisplayMetrics().density; }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        LinearLayout root = new LinearLayout(Main.this);
        root.setOrientation(LinearLayout.VERTICAL);
        int p = (int) dp(16);
        root.setPadding(p, (int) dp(24), p, (int) dp(32));
        root.setBackgroundColor(BG);

        TextView title = text(root, "Road", 28, TEXT, true);
        title.setPadding(0, 0, 0, (int) dp(4));
        text(root, "Telefonul tău pentru BMW: muzica, Claude, accesul la mașină", 14, DIM, false);

        // the car
        LinearLayout car = card(root);
        LinearLayout row = new LinearLayout(Main.this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        car.addView(row);
        carDot = new TextView(Main.this);
        carDot.setText("●");
        carDot.setTextSize(22);
        carDot.setPadding(0, 0, (int) dp(10), 0);
        row.addView(carDot);
        LinearLayout col = new LinearLayout(Main.this);
        col.setOrientation(LinearLayout.VERTICAL);
        row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        carLine = text(col, "", 18, TEXT, true);
        carSub = text(col, "", 13, DIM, false);
        linkSw = sw(car, "Legătura cu mașina", "Pornită, mașina găsește telefonul singură (pe hotspot). Merge și cu ecranul închis.");
        linkSw.setChecked(Car.prefs(Main.this).getBoolean("link", true));
        linkSw.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() { public void onCheckedChanged(android.widget.CompoundButton v, boolean on) { Car.prefs(Main.this).edit().putBoolean("link", on).apply(); if (on) Car.start(Main.this); else Car.stop(Main.this); refresh(); } });
        musicLine = text(car, "", 13, DIM, false);
        musicLine.setPadding(0, (int) dp(8), 0, 0);

        // what is missing
        LinearLayout perm = card(root);
        permCard = perm;
        text(perm, "De permis", 16, AMBER, true);
        permNotes = action(perm, "Acces la notificări (muzica din YouTube Music, mesajele familiei)", new Runnable() { public void run() { startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")); } });
        permMic = action(perm, "Microfon (dictare pentru Claude)", new Runnable() { public void run() { requestPermissions(new String[] { android.Manifest.permission.RECORD_AUDIO }, 1); } });
        permNotif = action(perm, "Notificări (mașina cere legătura)", new Runnable() { public void run() { if (android.os.Build.VERSION.SDK_INT >= 33) requestPermissions(new String[] { "android.permission.POST_NOTIFICATIONS" }, 2); } });

        // Claude
        LinearLayout cl = card(root);
        text(cl, "Claude", 16, TEXT, true);
        dictSw = sw(cl, "Dictare pentru Claude", "Pe ecranul Claude din mașină apeși Vorbește, iar telefonul ascultă și trimite textul (în română).");
        dictSw.setChecked(Car.prefs(Main.this).getBoolean("dictation", true));
        dictSw.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() { public void onCheckedChanged(android.widget.CompoundButton v, boolean on) {
            Car.prefs(Main.this).edit().putBoolean("dictation", on).apply();
            if (on && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[] { android.Manifest.permission.RECORD_AUDIO }, 1);
            refresh();
        } });
        // 1.0.1: the PC's relay, typed here rather than on the iDrive: the car signs its Claude screen in with it
        text(cl, "PC-ul cu sesiunile Claude", 15, TEXT, true);
        relaySrv = field(cl, "Adresa (https://…ts.net:8443)", Car.prefs(Main.this).getString("relay", ""));
        relayTok = field(cl, "Tokenul relay-ului", "");
        relayTok.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        button(cl, "Trimite la mașină", BLUE, new Runnable() { public void run() {
            String s = relaySrv.getText().toString().replaceAll("\\s+", ""), t = relayTok.getText().toString().replaceAll("\\s+", "");
            if (s.isEmpty() || t.isEmpty()) { Toast.makeText(Main.this, "Scrie adresa și tokenul", Toast.LENGTH_SHORT).show(); return; }
            Car.prefs(Main.this).edit().putString("relay", s).apply();
            Car c = Car.self;
            if (c == null || !c.sendRelay(s, t)) { Toast.makeText(Main.this, "Mașina nu e conectată la telefon", Toast.LENGTH_LONG).show(); return; }
            relayTok.setText("");
            Toast.makeText(Main.this, "Trimis: pe ecranul Claude din mașină apar sesiunile", Toast.LENGTH_LONG).show();
        } });

        // SSH
        LinearLayout ssh = card(root);
        text(ssh, "Acces la mașină de pe PC", 16, TEXT, true);
        tunnelSw = sw(ssh, "Tunel SSH prin telefon", "Doar din rețeaua ta Tailscale (pornește Tailscale pe telefon). De pe PC: ssh -p 2222 root@<telefonul în Tailscale>, cu cheia mașinii.");
        tunnelSw.setChecked(Car.prefs(Main.this).getBoolean("tunnel", false));
        tunnelSw.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() { public void onCheckedChanged(android.widget.CompoundButton v, boolean on) {
            Car.prefs(Main.this).edit().putBoolean("tunnel", on).apply();
            Car c = Car.self;
            if (c != null) c.tunnelSet(on); else if (on) Car.start(Main.this);
            refresh();
        } });
        tunnelLine = text(ssh, "", 13, DIM, false);
        tunnelLine.setTextIsSelectable(true);

        // music
        LinearLayout mu = card(root);
        text(mu, "Muzica din mașină", 16, TEXT, true);
        android.content.SharedPreferences pr = Car.prefs(Main.this);
        plNoi = field(mu, "Playlist „Noi” (linkul din YouTube Music)", pr.getString("plNoi", ""));
        plLeila = field(mu, "Playlist „Leila” (linkul)", pr.getString("plLeila", ""));
        family = field(mu, "Familia pe WhatsApp: nume, cu virgulă", pr.getString("family", ""));
        button(mu, "Salvează", BLUE, new Runnable() { public void run() { save(); } });

        // the cars and the details
        LinearLayout more = card(root);
        text(more, "Altele", 16, TEXT, true);
        button(more, "Uită mașinile acceptate", 0xff2a313c, new Runnable() { public void run() {
            Car.prefs(Main.this).edit().remove("cars").apply();
            Toast.makeText(Main.this, "La următoarea legătură, mașina cere din nou codul", Toast.LENGTH_LONG).show();
        } });
        button(more, "Detalii (jurnal)", 0xff2a313c, new Runnable() { public void run() { logBox.setVisibility(logBox.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE); refresh(); } });
        logBox = new LinearLayout(Main.this);
        logBox.setOrientation(LinearLayout.VERTICAL);
        logBox.setVisibility(View.GONE);
        more.addView(logBox);
        button(logBox, "Copiază jurnalul", 0xff2a313c, new Runnable() { public void run() {
            ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Road", logText()));
            Toast.makeText(Main.this, "Copiat", Toast.LENGTH_SHORT).show();
        } });
        logView = text(logBox, "", 11, DIM, false);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setTextIsSelectable(true);
        TextView ver = text(root, "Road telefon " + Car.V, 12, DIM, false);
        ver.setGravity(Gravity.CENTER);
        ver.setPadding(0, (int) dp(12), 0, 0);

        ScrollView sv = new ScrollView(Main.this);
        sv.setBackgroundColor(BG);
        sv.addView(root);
        setContentView(sv);
        if (linkSw.isChecked()) Car.start(Main.this);
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[] { "android.permission.POST_NOTIFICATIONS" }, 2);
    }

    // ---------------- the parts ----------------
    TextView text(LinearLayout p, String s, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        p.addView(t);
        return t;
    }

    LinearLayout card(LinearLayout root) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        int p = (int) dp(16);
        c.setPadding(p, p, p, p);
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD);
        g.setCornerRadius(dp(16));
        c.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = (int) dp(14);
        root.addView(c, lp);
        return c;
    }

    Switch sw(LinearLayout p, String label, String help) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextSize(16);
        s.setTextColor(TEXT);
        s.setPadding(0, (int) dp(10), 0, 0);
        p.addView(s);
        TextView h = text(p, help, 13, DIM, false);
        h.setPadding(0, (int) dp(2), (int) dp(48), 0);
        return s;
    }

    TextView action(LinearLayout p, String label, final Runnable run) {
        TextView t = text(p, "→  " + label, 15, BLUE, false);
        t.setPadding(0, (int) dp(10), 0, (int) dp(4));
        t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { run.run(); } });
        return t;
    }

    void button(LinearLayout p, String label, int color, final Runnable run) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(TEXT);
        b.setTextSize(15);
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(24));
        b.setBackground(g);
        b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { run.run(); } });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, (int) dp(48));
        lp.topMargin = (int) dp(10);
        p.addView(b, lp);
    }

    EditText field(LinearLayout p, String hint, String val) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(DIM);
        e.setTextColor(TEXT);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        e.setText(val);
        e.setTextSize(15);
        p.addView(e);
        return e;
    }

    void save() {
        String a = plNoi.getText().toString().trim(), b = plLeila.getText().toString().trim();
        if (!a.isEmpty() && Car.listIdOf(a) == null) { Toast.makeText(this, "Linkul „Noi” nu e de playlist (list=...)", Toast.LENGTH_LONG).show(); return; }
        if (!b.isEmpty() && Car.listIdOf(b) == null) { Toast.makeText(this, "Linkul „Leila” nu e de playlist (list=...)", Toast.LENGTH_LONG).show(); return; }
        Car.prefs(this).edit().putString("plNoi", a).putString("plLeila", b).putString("family", family.getText().toString().trim()).apply();
        Car c = Car.self;
        if (c != null) c.dropPlaylists();
        Toast.makeText(this, "Salvat", Toast.LENGTH_SHORT).show();
    }

    String logText() {
        StringBuilder s = new StringBuilder();
        synchronized (Car.LOG) { for (String l : Car.LOG) s.append(l).append('\n'); }
        return s.toString();
    }

    // ---------------- the state, every second ----------------
    final Runnable tick = new Runnable() { public void run() { refresh(); ui.postDelayed(this, 1000); } };

    @Override protected void onResume() { super.onResume(); ui.post(tick); }
    @Override protected void onPause() { ui.removeCallbacks(tick); super.onPause(); }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        // the microphone allowed: the service again, so that it may use it (its foreground type)
        if (code == 1 && linkSw.isChecked()) Car.start(this);
        refresh();
    }

    boolean notesAllowed() {
        String s = android.provider.Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return s != null && s.contains(getPackageName());
    }

    void refresh() {
        Car c = Car.self;
        boolean up = c != null && c.carSock != null;
        carDot.setTextColor(up ? GREEN : c != null ? AMBER : RED);
        carLine.setText(up ? "Mașina e conectată" : c != null ? "Aștept mașina" : "Legătura e oprită");
        carSub.setText(up ? c.carName + " · " + c.carIp
            : c != null ? "Pornește hotspotul telefonului și aplicația Road în mașină" : "Pornește-o mai jos");
        String m = "";
        if (c != null) {
            android.media.session.MediaController y = c.ytm();
            if (y != null && y.getMetadata() != null) {
                android.media.MediaMetadata md = y.getMetadata();
                m = "♪  " + md.getString(android.media.MediaMetadata.METADATA_KEY_TITLE) + " · " + md.getString(android.media.MediaMetadata.METADATA_KEY_ARTIST);
            } else if (!c.lastErr.isEmpty()) m = c.lastErr;
        }
        musicLine.setText(m);
        musicLine.setVisibility(m.isEmpty() ? View.GONE : View.VISIBLE);

        boolean notes = notesAllowed();
        boolean mic = checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED;
        boolean notif = android.os.Build.VERSION.SDK_INT < 33 || checkSelfPermission("android.permission.POST_NOTIFICATIONS") == android.content.pm.PackageManager.PERMISSION_GRANTED;
        boolean wantMic = dictSw.isChecked();
        permNotes.setVisibility(notes ? View.GONE : View.VISIBLE);
        permMic.setVisibility(mic || !wantMic ? View.GONE : View.VISIBLE);
        permNotif.setVisibility(notif ? View.GONE : View.VISIBLE);
        permCard.setVisibility(notes && (mic || !wantMic) && notif ? View.GONE : View.VISIBLE);

        if (!tunnelSw.isChecked()) tunnelLine.setText("");
        else if (c == null) tunnelLine.setText("Pornește legătura cu mașina.");
        else if (c.tunnel != null) tunnelLine.setText("Pornit: ssh -p " + Car.TUNNEL_PORT + " root@" + c.tunnelIp + (c.tunnelConns > 0 ? "  ·  " + c.tunnelConns + " conexiune(i)" : "") + (up ? "" : "\nMașina nu e conectată acum: tunelul merge doar cu ea legată."));
        else tunnelLine.setText(c.tunnelErr != null ? c.tunnelErr : "Pornesc…");
        tunnelLine.setTextColor(c != null && c.tunnel != null ? GREEN : DIM);

        if (logBox.getVisibility() == View.VISIBLE) logView.setText(logText());

        // a car asking to pair
        Car.Ask a = c == null ? null : c.asking;
        if (a != null && a != shown) {
            shown = a;
            final Car.Ask aa = a;
            pairDialog = new android.app.AlertDialog.Builder(this)
                .setTitle("Legătura cu mașina")
                .setMessage(a.name + " cere legătura.\n\nCodul: " + a.code + "\n\nAcelași cod apare pe ecranul mașinii?")
                .setPositiveButton("Accept", new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface d, int i) { aa.yes = true; aa.done.countDown(); } })
                .setNegativeButton("Refuz", new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface d, int i) { aa.done.countDown(); } })
                .setOnCancelListener(new android.content.DialogInterface.OnCancelListener() { public void onCancel(android.content.DialogInterface d) { aa.done.countDown(); } })
                .show();
        } else if (a == null && pairDialog != null && pairDialog.isShowing() && shown != null && shown.done.getCount() == 0) {
            pairDialog.dismiss();
        }
    }
}
