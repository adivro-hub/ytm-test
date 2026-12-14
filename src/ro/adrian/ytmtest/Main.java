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
import android.media.session.MediaSession;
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
    EditText query, listField, keyField, nField;
    /** 0.3: the last list shown (queue, playlist or suggestions): what "Sari la #N" plays. */
    String listKind = "";
    final List<String[]> list = new ArrayList<>();   // {queueId or videoId, title, artist}
    String listSeed = "";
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
        // 0.3 (test 0c): the Up next list from three sources
        listField = new EditText(this);
        listField.setHint("Link playlist (music.youtube.com/playlist?list=...)");
        listField.setSingleLine(true);
        root.addView(listField);
        LinearLayout kr = row(root);
        keyField = new EditText(this);
        keyField.setHint("Cheie YouTube Data API (optional)");
        keyField.setSingleLine(true);
        kr.addView(keyField, new LinearLayout.LayoutParams(0, -2, 3f));
        nField = new EditText(this);
        nField.setHint("N");
        nField.setText("3");
        nField.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        kr.addView(nField, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout r4 = row(root);
        btn(r4, "E Coada", new View.OnClickListener() { public void onClick(View v) { queue(); } });
        btn(r4, "F Playlist", new View.OnClickListener() { public void onClick(View v) { playlist(); } });
        btn(r4, "G Sugestii", new View.OnClickListener() { public void onClick(View v) { suggestions(); } });
        btn(r4, "Sari la #N", new View.OnClickListener() { public void onClick(View v) { jump(); } });
        btn(r4, "H #N id", new View.OnClickListener() { public void onClick(View v) { byMediaId(); } });
        LinearLayout r0 = row(root), r1 = row(root), r2 = row(root), r3 = row(root);
        // 0.2 (test 0b): YouTube Music refused the MediaBrowser connection; its media session through notification access
        btn(r0, "A Acces notif.", new View.OnClickListener() { public void onClick(View v) { startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")); } });
        btn(r0, "B Sesiune YTM", new View.OnClickListener() { public void onClick(View v) { session(); } });
        btn(r0, "C Link", new View.OnClickListener() { public void onClick(View v) { link(); } });
        btn(r0, "D playFromUri", new View.OnClickListener() { public void onClick(View v) { fromUri(); } });
        btn(r1, "1 Conecteaza", new View.OnClickListener() { public void onClick(View v) { connect(); } });
        btn(r1, "2 Radacina", new View.OnClickListener() { public void onClick(View v) { browseRoot(); } });
        btn(r1, "3 Cauta", new View.OnClickListener() { public void onClick(View v) { search(); } });
        btn(r2, "4 Play cautare", new View.OnClickListener() { public void onClick(View v) { playFromSearch(); } });
        btn(r2, "5 Play primul", new View.OnClickListener() { public void onClick(View v) { playFirst(); } });
        btn(r2, "Stare", new View.OnClickListener() { public void onClick(View v) { state(); } });
        btn(r3, "Pauza", new View.OnClickListener() { public void onClick(View v) { if (ok()) controller.getTransportControls().pause(); } });
        btn(r3, "Play", new View.OnClickListener() { public void onClick(View v) { if (ok()) controller.getTransportControls().play(); } });
        btn(r3, "Urmatoarea", new View.OnClickListener() { public void onClick(View v) { if (ok()) controller.getTransportControls().skipToNext(); } });
        btn(r3, "Copiaza log", new View.OnClickListener() { public void onClick(View v) { copy(); } });
        log = new TextView(this);
        log.setTextSize(12);
        log.setTextIsSelectable(true);
        ScrollView sv = new ScrollView(this);
        sv.addView(log);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
        w("YTM test 0.3.4, Android " + android.os.Build.VERSION.RELEASE + " (API " + android.os.Build.VERSION.SDK_INT + "), " + android.os.Build.MODEL);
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
        ui.post(new Runnable() { public void run() { log.append(line); } });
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
                @Override public void onQueueChanged(List<MediaSession.QueueItem> q) { w("coada s-a schimbat: " + (q == null ? "null" : q.size() + " melodii")); }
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
        d.putParcelable("data_result_receiver", new ResultReceiver(Main.class.getClassLoader(), new ResultReceiver.Listener() { public void onResult(int code, Bundle data) {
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
        }}));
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
        if ((acts & PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM) != 0) a += " skipToQueueItem";
        return "state=" + s.getState() + (s.getErrorMessage() != null ? " eroare=\"" + s.getErrorMessage() + "\"" : "") + " actiuni:" + a;
    }

    String meta(MediaMetadata m) {
        if (m == null) return "-";
        String t = m.getString(MediaMetadata.METADATA_KEY_TITLE), ar = m.getString(MediaMetadata.METADATA_KEY_ARTIST);
        boolean art = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) != null || m.getBitmap(MediaMetadata.METADATA_KEY_ART) != null;
        String uri = m.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI);
        String id = m.getString(MediaMetadata.METADATA_KEY_MEDIA_ID);
        return t + " / " + ar + (art ? " [coperta]" : "") + (uri != null ? " [coperta uri]" : "") + (id != null ? " id=" + cut(id) : "");
    }

    String bundle(Bundle b) {
        if (b == null) return "null";
        StringBuilder s = new StringBuilder("{");
        for (String k : b.keySet()) s.append(k).append(',');
        return s.append('}').toString();
    }

    String cut(String s) { return s == null ? "null" : s.length() > 40 ? s.substring(0, 40) + "..." : s; }


    // ---------------- 0.3 (test 0c): where the Up next list can come from ----------------

    /** Source 1: the queue YouTube Music publishes on its media session (what Android Auto's queue screen would use). */
    void queue() {
        if (!ok()) return;
        List<MediaSession.QueueItem> q = controller.getQueue();
        PlaybackState s = controller.getPlaybackState();
        w("E COADA: titlu=" + controller.getQueueTitle() + ", melodia activa id=" + (s == null ? "-" : s.getActiveQueueItemId())
            + ", skipToQueueItem " + (s != null && (s.getActions() & PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM) != 0 ? "DA" : "nu"));
        if (q == null) { w("! E: YouTube Music NU publica coada (getQueue = null)"); return; }
        w("E: " + q.size() + " melodii in coada");
        list.clear(); listKind = "coada"; listSeed = "";
        int i = 0;
        for (MediaSession.QueueItem it : q) {
            android.media.MediaDescription d = it.getDescription();
            String t = String.valueOf(d.getTitle()), a = String.valueOf(d.getSubtitle());
            list.add(new String[] { String.valueOf(it.getQueueId()), t, a, d.getMediaId() });
            if (i < 15) w("  #" + (i + 1) + "  " + t + " / " + a + "  qid=" + it.getQueueId() + (s != null && s.getActiveQueueItemId() == it.getQueueId() ? "  <- acum" : ""));
            // 0.3.4: what else YouTube Music puts in a queue item (is there a video id to start it directly?)
            if (i < 3) w("      mediaId=" + d.getMediaId() + " uri=" + d.getMediaUri() + " extras=" + bundle(d.getExtras()));
            i++;
        }
    }

    /** Source 2: a playlist read through the official YouTube Data API (with a key), else through the internal one. */
    void playlist() {
        final String pl = playlistId();
        if (pl == null) { w("! F: pune un link de playlist (…list=PL…) in campul de playlist"); return; }
        final String key = keyField.getText().toString().trim();
        w("F PLAYLIST " + pl + (key.isEmpty() ? " (fara cheie: prin interfata interna)" : " (API oficial)"));
        new Thread(new Runnable() { public void run() {
            try {
                list.clear(); listKind = "playlist"; listSeed = pl;
                if (!key.isEmpty()) {
                    String u = "https://www.googleapis.com/youtube/v3/playlistItems?part=snippet,contentDetails&maxResults=15&playlistId="
                        + java.net.URLEncoder.encode(pl, "UTF-8") + "&key=" + java.net.URLEncoder.encode(key, "UTF-8");
                    org.json.JSONObject r = new org.json.JSONObject(http("GET", u, null));
                    org.json.JSONArray items = r.optJSONArray("items");
                    if (items == null) { w("! F: raspuns fara items: " + cut(r.toString())); return; }
                    for (int i = 0; i < items.length(); i++) {
                        org.json.JSONObject sn = items.getJSONObject(i).getJSONObject("snippet");
                        list.add(new String[] { items.getJSONObject(i).getJSONObject("contentDetails").optString("videoId"),
                            sn.optString("title"), sn.optString("videoOwnerChannelTitle") });
                    }
                    w("F: total in playlist " + r.optJSONObject("pageInfo"));
                } else {
                    org.json.JSONObject b = ctx();
                    b.put("playlistId", pl);
                    panel(new org.json.JSONObject(http("POST", INNER + "next?prettyPrint=false", b.toString())));
                }
                show("F");
            } catch (Exception e) { w("! F: " + e); }
        }}).start();
    }

    /** Source 3: YouTube Music's own suggestions (radio) for the current song, through its internal interface (read only). */
    void suggestions() {
        new Thread(new Runnable() { public void run() {
            try {
                String id = null, typed = query.getText().toString().trim();
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?:v=|youtu\\.be/)([A-Za-z0-9_-]{11})").matcher(typed);
                if (m.find()) id = m.group(1);
                if (id == null && controller != null && controller.getMetadata() != null) {
                    MediaMetadata md = controller.getMetadata();
                    String mid = md.getString(MediaMetadata.METADATA_KEY_MEDIA_ID);
                    w("G: melodia curenta: " + meta(md));
                    if (mid != null && mid.matches("[A-Za-z0-9_-]{11}")) id = mid;
                    else {
                        String q = md.getString(MediaMetadata.METADATA_KEY_TITLE) + " " + md.getString(MediaMetadata.METADATA_KEY_ARTIST);
                        id = searchSong(q);
                    }
                }
                if (id == null) id = searchSong(typed.isEmpty() ? "Coldplay Yellow" : typed);
                if (id == null) { w("! G: n-am gasit melodia de pornire"); return; }
                w("G SUGESTII pentru " + id);
                org.json.JSONObject b = ctx();
                b.put("videoId", id);
                b.put("playlistId", "RDAMVM" + id);
                b.put("isAudioOnly", true);
                list.clear(); listKind = "sugestii"; listSeed = "RDAMVM" + id;
                panel(new org.json.JSONObject(http("POST", INNER + "next?prettyPrint=false", b.toString())));
                show("G");
            } catch (Exception e) { w("! G: " + e); }
        }}).start();
    }

    /** Plays item #N of the last list: skipToQueueItem for the queue, playFromUri (video + list) for the others. */
    void jump() {
        int n;
        try { n = Integer.parseInt(nField.getText().toString().trim()); } catch (Exception e) { n = 1; }
        if (list.isEmpty()) { w("! intai E, F sau G"); return; }
        if (n < 1 || n > list.size()) { w("! N intre 1 si " + list.size()); return; }
        if (!ok()) return;
        String[] it = list.get(n - 1);
        if ("coada".equals(listKind)) {
            // 0.3.4: YouTube Music does not offer skipToQueueItem; "next" (N - active) times keeps its queue
            PlaybackState s = controller.getPlaybackState();
            long act = s == null ? -1 : s.getActiveQueueItemId();
            List<MediaSession.QueueItem> q = controller.getQueue();
            int from = -1, to = -1;
            if (q != null) for (int i = 0; i < q.size(); i++) {
                if (q.get(i).getQueueId() == act) from = i;
                if (String.valueOf(q.get(i).getQueueId()).equals(it[0])) to = i;
            }
            if (from < 0 || to < 0) { w("! #" + n + ": coada s-a schimbat, apasa din nou E (activ=" + from + ", tinta=" + to + ")"); return; }
            final int steps = to - from;
            if (steps <= 0) { w("! #" + n + " e inainte de melodia curenta (#" + (from + 1) + "): pentru asta incearca H"); return; }
            w("SARI #" + n + " (" + it[1] + "): Urmatoarea x" + steps + " (de la #" + (from + 1) + ")");
            final long t0 = System.currentTimeMillis();
            for (int k = 0; k < steps; k++) {
                final int kk = k;
                ui.postDelayed(new Runnable() { public void run() {
                    controller.getTransportControls().skipToNext();
                    if (kk == steps - 1) ui.postDelayed(new Runnable() { public void run() { after("SARI", t0); } }, 2000);
                } }, k * 600L);
            }
        } else {
            String u = "https://music.youtube.com/watch?v=" + it[0] + "&list=" + listSeed;
            w("playFromUri #" + n + " (" + it[1] + "): " + u);
            controller.getTransportControls().playFromUri(android.net.Uri.parse(u), new Bundle());
        }
    }

    /** 0.3.4: start queue item #N by its media id (playFromMediaId is offered): does the queue stay? */
    void byMediaId() {
        int n;
        try { n = Integer.parseInt(nField.getText().toString().trim()); } catch (Exception e) { n = 1; }
        if (!"coada".equals(listKind) || list.isEmpty()) { w("! H: intai E (coada)"); return; }
        if (n < 1 || n > list.size()) { w("! N intre 1 si " + list.size()); return; }
        if (!ok()) return;
        String[] it = list.get(n - 1);
        if (it[3] == null) { w("! H: #" + n + " nu are mediaId"); return; }
        w("H playFromMediaId #" + n + " (" + it[1] + "): " + it[3]);
        controller.getTransportControls().playFromMediaId(it[3], new Bundle());
        final long t0 = System.currentTimeMillis();
        ui.postDelayed(new Runnable() { public void run() { after("H", t0); } }, 2500);
    }

    /** After a jump: what plays now and where it is in the queue. */
    void after(String tag, long t0) {
        if (!ok()) return;
        PlaybackState s = controller.getPlaybackState();
        MediaMetadata m = controller.getMetadata();
        List<MediaSession.QueueItem> q = controller.getQueue();
        int pos = -1;
        if (q != null && s != null) for (int i = 0; i < q.size(); i++) if (q.get(i).getQueueId() == s.getActiveQueueItemId()) pos = i;
        w(tag + " dupa " + (System.currentTimeMillis() - t0) + " ms: canta " + (m == null ? "-" : m.getString(MediaMetadata.METADATA_KEY_TITLE))
            + ", pozitia #" + (pos + 1) + " din " + (q == null ? 0 : q.size()) + (q != null && !q.isEmpty() ? ", prima din coada: " + q.get(0).getDescription().getTitle() : ""));
    }

    static final String INNER = "https://music.youtube.com/youtubei/v1/";

    org.json.JSONObject ctx() throws org.json.JSONException {
        org.json.JSONObject c = new org.json.JSONObject();
        c.put("clientName", "WEB_REMIX");
        c.put("clientVersion", "1.20241211.01.00");
        c.put("hl", "en");
        c.put("gl", "RO");
        org.json.JSONObject x = new org.json.JSONObject();
        x.put("client", c);
        org.json.JSONObject b = new org.json.JSONObject();
        b.put("context", x);
        return b;
    }

    /** The first song (videoId) found for a text, through the internal search (songs filter). */
    String searchSong(String q) throws Exception {
        org.json.JSONObject b = ctx();
        b.put("query", q);
        b.put("params", "EgWKAQIIAWoKEAkQBRAKEAMQBA==");
        String id = firstKey(new org.json.JSONObject(http("POST", INNER + "search?prettyPrint=false", b.toString())), "videoId");
        w("cautare interna \"" + q + "\" -> " + id);
        return id;
    }

    /** The songs of a watch-next panel (playlistPanelVideoRenderer, wherever they are in the answer). */
    void panel(Object o) throws org.json.JSONException {
        if (o instanceof org.json.JSONObject) {
            org.json.JSONObject j = (org.json.JSONObject) o;
            org.json.JSONObject r = j.optJSONObject("playlistPanelVideoRenderer");
            if (r != null) {
                list.add(new String[] { r.optString("videoId"), runs(r.optJSONObject("title")),
                    runs(r.optJSONObject("shortBylineText")) + "  " + runs(r.optJSONObject("lengthText")) });
                return;
            }
            java.util.Iterator<String> k = j.keys();
            while (k.hasNext()) panel(j.get(k.next()));
        } else if (o instanceof org.json.JSONArray) {
            org.json.JSONArray a = (org.json.JSONArray) o;
            for (int i = 0; i < a.length(); i++) panel(a.get(i));
        }
    }

    String runs(org.json.JSONObject t) {
        if (t == null) return "";
        org.json.JSONArray r = t.optJSONArray("runs");
        if (r == null) return t.optString("simpleText");
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < r.length(); i++) s.append(r.optJSONObject(i).optString("text"));
        return s.toString();
    }

    String firstKey(Object o, String key) throws org.json.JSONException {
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

    void show(String tag) {
        w(tag + ": " + list.size() + " melodii (" + listKind + ")");
        for (int i = 0; i < Math.min(15, list.size()); i++) w("  #" + (i + 1) + "  " + list.get(i)[1] + " / " + list.get(i)[2]);
        if (!list.isEmpty()) w(tag + ": acum pune N si apasa \"Sari la #N\" (cu sesiunea B gasita)");
    }

    String http(String method, String url, String body) throws Exception {
        java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(10000);
        c.setReadTimeout(15000);
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36");
        if (url.startsWith(INNER)) { c.setRequestProperty("Origin", "https://music.youtube.com"); c.setRequestProperty("Referer", "https://music.youtube.com/"); }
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
        if (code >= 400) throw new Exception("HTTP " + code + ": " + cut(s.replace('\n', ' ')));
        return s;
    }

    String playlistId() {
        String t = listField.getText().toString().trim();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("list=([A-Za-z0-9_-]+)").matcher(t);
        if (m.find()) return m.group(1);
        if (t.matches("[A-Za-z0-9_-]{12,}")) return t;
        return null;
    }

    void copy() {
        ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("YTM test", log.getText()));
        Toast.makeText(this, "Log copiat", Toast.LENGTH_SHORT).show();
    }

    @Override protected void onDestroy() { if (browser != null) browser.disconnect(); super.onDestroy(); }
}
