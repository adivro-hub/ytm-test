package ro.adrian.ytmtest;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.media.MediaMetadata;
import android.media.browse.MediaBrowser;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Message;
import android.os.Messenger;
import android.os.Parcelable;
import android.support.v4.media.MediaBrowserCompat;
import android.support.v4.os.ResultReceiver;
import android.os.Handler;
import android.os.Looper;
import android.text.method.ScrollingMovementMethod;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Etapa 0: can a third-party app browse, search and play YouTube Music through its MediaBrowserService
 * (the way Android Auto does)? Every step is written to the log on screen; "Copy log" puts it on the clipboard.
 */
public class Main extends Activity {
    static final String YTM = "com.google.android.apps.youtube.music";
    TextView log;
    EditText query;
    MediaBrowser browser;
    MediaController controller;
    Messenger service, callbacks;
    String firstPlayable;
    final Handler ui = new Handler(Looper.getMainLooper());
    final SimpleDateFormat hms = new SimpleDateFormat("HH:mm:ss", Locale.US);

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 48, 24, 24);
        query = new EditText(this);
        query.setHint("Cautare (ex. Coldplay Yellow)");
        query.setText("Coldplay Yellow");
        root.addView(query);
        LinearLayout r0 = row(root), r1 = row(root), r2 = row(root), r3 = row(root);
        // 0.2 (test 0b): YouTube Music refused the MediaBrowser connection; its media session through notification access
        btn(r0, "A Acces notif.", v -> startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")));
        btn(r0, "B Sesiune YTM", v -> session());
        btn(r0, "C Link", v -> link());
        btn(r0, "D playFromUri", v -> fromUri());
        btn(r1, "1 Conecteaza", v -> connect());
        btn(r1, "2 Radacina", v -> browseRoot());
        btn(r1, "3 Cauta", v -> search());
        btn(r2, "4 Play cautare", v -> playFromSearch());
        btn(r2, "5 Play primul", v -> playFirst());
        btn(r2, "Stare", v -> state());
        btn(r3, "Pauza", v -> { if (ok()) controller.getTransportControls().pause(); });
        btn(r3, "Play", v -> { if (ok()) controller.getTransportControls().play(); });
        btn(r3, "Urmatoarea", v -> { if (ok()) controller.getTransportControls().skipToNext(); });
        btn(r3, "Copiaza log", v -> copy());
        log = new TextView(this);
        log.setTextSize(12);
        log.setTextIsSelectable(true);
        ScrollView sv = new ScrollView(this);
        sv.addView(log);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
        w("YTM test 0.2, Android " + android.os.Build.VERSION.RELEASE + " (API " + android.os.Build.VERSION.SDK_INT + "), " + android.os.Build.MODEL);
        try {
            w("YouTube Music: " + getPackageManager().getPackageInfo(YTM, 0).versionName);
        } catch (PackageManager.NameNotFoundException e) { w("YouTube Music NU e instalat"); }
    }

    LinearLayout row(LinearLayout root) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        root.addView(r);
        return r;
    }

    void btn(LinearLayout r, String t, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(t);
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setOnClickListener(l);
        r.addView(b, new LinearLayout.LayoutParams(0, -2, 1f));
    }

    void w(String s) {
        final String line = hms.format(new Date()) + "  " + s + "\n";
        ui.post(() -> log.append(line));
        android.util.Log.i("YTMtest", s);
    }

    boolean ok() {
        if (controller == null) { w("! intai Conecteaza (fara controller)"); return false; }
        return true;
    }

    static final String DEFAULT_ID = "yKNxeF4KMsY";   // Coldplay - Yellow

    /** The YouTube Music session from the active ones (needs notification access); becomes the controller. */
    void session() {
        try {
            android.media.session.MediaSessionManager sm = (android.media.session.MediaSessionManager) getSystemService(MEDIA_SESSION_SERVICE);
            List<MediaController> l = sm.getActiveSessions(new ComponentName(this, Listener.class));
            w("sesiuni active: " + l.size());
            MediaController y = null;
            for (MediaController c : l) {
                w("  " + c.getPackageName() + "  " + st(c.getPlaybackState()));
                if (YTM.equals(c.getPackageName()) && y == null) y = c;
            }
            if (y == null) { w("! YouTube Music nu are sesiune activa: porneste o melodie in YouTube Music si apasa din nou"); return; }
            controller = y;
            controller.registerCallback(new MediaController.Callback() {
                @Override public void onPlaybackStateChanged(PlaybackState s) { w("stare: " + st(s)); }
                @Override public void onMetadataChanged(MediaMetadata m) { w("melodie: " + meta(m)); }
            }, ui);
            w("SESIUNE YTM gasita. Acum merg Pauza / Play / Urmatoarea / 4 Play cautare / D playFromUri");
            state();
        } catch (SecurityException e) {
            w("! fara acces la notificari: apasa A, porneste YTM test, apoi B (" + e.getMessage() + ")");
        } catch (Exception e) { w("! sesiuni: " + e); }
    }

    String videoId() {
        String t = query.getText().toString().trim();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?:v=|youtu\\.be/)([A-Za-z0-9_-]{11})").matcher(t);
        if (m.find()) return m.group(1);
        if (t.matches("[A-Za-z0-9_-]{11}")) return t;
        return DEFAULT_ID;
    }

    /** Opens music.youtube.com/watch?v=ID in YouTube Music (the id in the box, else Coldplay - Yellow). */
    void link() {
        String u = "https://music.youtube.com/watch?v=" + videoId();
        w("link: " + u);
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(u));
            i.setPackage(YTM);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            w("link trimis catre YouTube Music (vezi daca porneste melodia)");
        } catch (Exception e) { w("! link: " + e); }
    }

    void fromUri() {
        if (!ok()) return;
        String u = "https://music.youtube.com/watch?v=" + videoId();
        w("playFromUri: " + u);
        controller.getTransportControls().playFromUri(android.net.Uri.parse(u), new Bundle());
    }

    void connect() {
        if (browser != null) { try { browser.disconnect(); } catch (Exception e) { } browser = null; controller = null; }
        Intent i = new Intent("android.media.browse.MediaBrowserService");
        i.setPackage(YTM);
        List<ResolveInfo> l = getPackageManager().queryIntentServices(i, 0);
        if (l == null || l.isEmpty()) { w("! YouTube Music nu are MediaBrowserService vizibil"); return; }
        ResolveInfo ri = l.get(0);
        ComponentName cn = new ComponentName(ri.serviceInfo.packageName, ri.serviceInfo.name);
        w("serviciu: " + cn.flattenToShortString() + (l.size() > 1 ? " (+" + (l.size() - 1) + ")" : ""));
        Bundle hints = new Bundle();
        // the androidx (compat) protocol: the service then hands us its messenger (search goes through it)
        hints.putInt("extra_client_version", 1);
        hints.putInt("extra_calling_pid", android.os.Process.myPid());
        browser = new MediaBrowser(this, cn, new MediaBrowser.ConnectionCallback() {
            @Override public void onConnected() {
                w("CONECTAT. radacina = " + browser.getRoot() + ", extras = " + bundle(browser.getExtras()));
                Bundle ex = browser.getExtras();
                IBinder mb = ex == null ? null : ex.getBinder("extra_messenger");
                w("protocol compat: " + (mb != null ? "da (service version " + ex.getInt("extra_service_version", 0) + ")" : "NU (cautarea nu va merge)"));
                if (mb != null) {
                    service = new Messenger(mb);
                    callbacks = new Messenger(new Handler(Looper.getMainLooper()) {
                        @Override public void handleMessage(Message m) { w("mesaj de la serviciu: what=" + m.what); }
                    });
                    Bundle d = new Bundle();
                    d.putBundle("data_root_hints", new Bundle());
                    send(6, d);   // CLIENT_MSG_REGISTER_CALLBACK_MESSENGER
                }
                controller = new MediaController(Main.this, browser.getSessionToken());
                controller.registerCallback(new MediaController.Callback() {
                    @Override public void onPlaybackStateChanged(PlaybackState s) { w("stare: " + st(s)); }
                    @Override public void onMetadataChanged(MediaMetadata m) { w("melodie: " + meta(m)); }
                }, ui);
                state();
            }
            @Override public void onConnectionFailed() { w("! CONEXIUNE REFUZATA de YouTube Music (onConnectionFailed)"); }
            @Override public void onConnectionSuspended() { w("! conexiune suspendata"); }
        }, hints);
        w("conectez...");
        browser.connect();
    }

    void browseRoot() {
        if (browser == null || !browser.isConnected()) { w("! intai Conecteaza"); return; }
        final String root = browser.getRoot();
        browser.subscribe(root, new MediaBrowser.SubscriptionCallback() {
            @Override public void onChildrenLoaded(String id, List<MediaBrowser.MediaItem> items) {
                w("radacina: " + items.size() + " elemente");
                for (MediaBrowser.MediaItem it : items) {
                    w("  " + (it.isPlayable() ? "[play] " : "") + (it.isBrowsable() ? "[dir] " : "") + it.getDescription().getTitle() + "  id=" + cut(it.getMediaId()));
                    if (it.isPlayable() && firstPlayable == null) firstPlayable = it.getMediaId();
                }
                browser.unsubscribe(id);
            }
            @Override public void onError(String id) { w("! eroare la radacina " + id); }
        });
    }

    void search() {
        if (browser == null || !browser.isConnected()) { w("! intai Conecteaza"); return; }
        if (service == null) { w("! serviciul nu a dat messenger-ul compat: fara cautare"); return; }
        final String q = query.getText().toString();
        w("caut: " + q);
        Bundle d = new Bundle();
        d.putString("data_search_query", q);
        d.putBundle("data_search_extras", new Bundle());
        d.putParcelable("data_result_receiver", new ResultReceiver(Main.class.getClassLoader(), (code, data) -> {
            if (code != 0 || data == null) { w("! CAUTAREA a esuat: cod " + code + ", " + bundle(data)); return; }
            ArrayList<Parcelable> items;
            try { items = data.getParcelableArrayList("search_results"); }
            catch (Exception e) { w("! rezultate necitite: " + e); return; }
            if (items == null) { w("! fara search_results: " + bundle(data)); return; }
            w("rezultate: " + items.size());
            firstPlayable = null;
            int n = 0;
            for (Parcelable p : items) {
                if (!(p instanceof MediaBrowserCompat.MediaItem)) { w("  ? " + p.getClass().getName()); continue; }
                MediaBrowserCompat.MediaItem it = (MediaBrowserCompat.MediaItem) p;
                if (n++ < 12) w("  " + (it.playable() ? "[play] " : "") + (it.browsable() ? "[dir] " : "") + it.description.getTitle() + " / " + it.description.getSubtitle() + "  id=" + cut(it.description.getMediaId()));
                if (it.playable() && firstPlayable == null) firstPlayable = it.description.getMediaId();
            }
        }));
        send(8, d);   // CLIENT_MSG_SEARCH
    }

    void send(int what, Bundle data) {
        try {
            Message m = Message.obtain();
            m.what = what; m.arg1 = 1; m.setData(data); m.replyTo = callbacks;
            service.send(m);
        } catch (Exception e) { w("! trimitere " + what + ": " + e); }
    }

    void playFromSearch() {
        if (!ok()) return;
        String q = query.getText().toString();
        w("playFromSearch: " + q);
        controller.getTransportControls().playFromSearch(q, new Bundle());
    }

    void playFirst() {
        if (!ok()) return;
        if (firstPlayable == null) { w("! niciun element [play] din Radacina / Cauta"); return; }
        w("playFromMediaId: " + cut(firstPlayable));
        controller.getTransportControls().playFromMediaId(firstPlayable, new Bundle());
    }

    void state() {
        if (!ok()) return;
        PlaybackState s = controller.getPlaybackState();
        w("stare acum: " + st(s) + " | melodie: " + meta(controller.getMetadata()));
    }

    String st(PlaybackState s) {
        if (s == null) return "null";
        String a = "";
        long acts = s.getActions();
        if ((acts & PlaybackState.ACTION_PLAY_FROM_SEARCH) != 0) a += " fromSearch";
        if ((acts & PlaybackState.ACTION_PLAY_FROM_MEDIA_ID) != 0) a += " fromMediaId";
        if ((acts & PlaybackState.ACTION_SKIP_TO_NEXT) != 0) a += " next";
        if ((acts & PlaybackState.ACTION_PAUSE) != 0) a += " pause";
        if ((acts & PlaybackState.ACTION_PLAY_FROM_URI) != 0) a += " fromUri";
        if ((acts & PlaybackState.ACTION_SEEK_TO) != 0) a += " seek";
        return "state=" + s.getState() + (s.getErrorMessage() != null ? " eroare=\"" + s.getErrorMessage() + "\"" : "") + " actiuni:" + a;
    }

    String meta(MediaMetadata m) {
        if (m == null) return "-";
        String t = m.getString(MediaMetadata.METADATA_KEY_TITLE), ar = m.getString(MediaMetadata.METADATA_KEY_ARTIST);
        boolean art = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) != null || m.getBitmap(MediaMetadata.METADATA_KEY_ART) != null;
        String uri = m.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI);
        return t + " / " + ar + (art ? " [coperta]" : "") + (uri != null ? " [coperta uri]" : "");
    }

    String bundle(Bundle b) {
        if (b == null) return "null";
        StringBuilder s = new StringBuilder("{");
        for (String k : b.keySet()) s.append(k).append(',');
        return s.append('}').toString();
    }

    String cut(String s) { return s == null ? "null" : s.length() > 40 ? s.substring(0, 40) + "..." : s; }

    void copy() {
        ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("YTM test", log.getText()));
        Toast.makeText(this, "Log copiat", Toast.LENGTH_SHORT).show();
    }

    @Override protected void onDestroy() { if (browser != null) browser.disconnect(); super.onDestroy(); }
}
