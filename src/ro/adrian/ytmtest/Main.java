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
        // 0.4 (test 0d): the car's app (av_muzica) reads the queue from here and sends the commands
        LinearLayout rs = row(root);
        // 0.5: the car's apps have no network (14.12.2026), so the phone connects to the car's service (av-muzica-d, port 8766)
        carField = new EditText(this);
        carField.setHint("IP masina (gol = automat)");
        carField.setSingleLine(true);
        rs.addView(carField, new LinearLayout.LayoutParams(0, -2, 1f));
        btn(rs, "Conectare masina (pornit / oprit)", new View.OnClickListener() { public void onClick(View v) { carToggle(); } });
        // 0.8: the passenger's screen - two playlists and the family's names (WhatsApp), kept on this phone only
        android.content.SharedPreferences pr = prefs();
        LinearLayout rp = row(root);
        plNoiField = field(rp, "Playlist Noi (link)", pr.getString("plNoi", ""));
        plLeilaField = field(rp, "Playlist Leila (link)", pr.getString("plLeila", ""));
        LinearLayout rf = row(root);
        familyField = field(rf, "Familie WhatsApp: nume, cu virgula", pr.getString("family", ""));
        btn(rf, "Salveaza", new View.OnClickListener() { public void onClick(View v) { saveSettings(); } });
        btn(rf, "Uita masinile", new View.OnClickListener() { public void onClick(View v) { prefs().edit().remove("cars").apply(); w("SETARI: masinile uitate (la urmatoarea legatura se cere din nou confirmarea)"); } });
        LinearLayout r4 = row(root);
        btn(r4, "E Coada", new View.OnClickListener() { public void onClick(View v) { queue(); } });
        btn(r4, "F Playlist", new View.OnClickListener() { public void onClick(View v) { playlist(); } });
        btn(r4, "G Sugestii", new View.OnClickListener() { public void onClick(View v) { suggestions(); } });
        btn(r4, "Sari la #N", new View.OnClickListener() { public void onClick(View v) { jump(); } });
        btn(r4, "H #N id", new View.OnClickListener() { public void onClick(View v) { byMediaId(); } });
        // 0.7 (test 0e): jumping in the queue without hearing every song on the way
        LinearLayout r5 = row(root);
        btn(r5, "I Diagnostic", new View.OnClickListener() { public void onClick(View v) { diag(); } });
        btn(r5, "J Rapid #N", new View.OnClickListener() { public void onClick(View v) { fastJumpN(); } });
        btn(r5, "K Direct #N", new View.OnClickListener() { public void onClick(View v) { directJump(); } });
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
        w("YTM test 0.9.2, Android " + android.os.Build.VERSION.RELEASE + " (API " + android.os.Build.VERSION.SDK_INT + "), " + android.os.Build.MODEL);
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

    /* ---------------- 0.7 (test 0e) ---------------- */

    /** Everything YouTube Music says about the current song and its queue: is there a video id or a list id somewhere? */
    void diag() {
        if (!ok()) return;
        MediaMetadata m = controller.getMetadata();
        if (m != null) for (String k : m.keySet()) {
            Object v = null;
            try { v = m.getString(k); } catch (Exception e) { }
            if (v == null) try { v = m.getLong(k); } catch (Exception e) { }
            if (v == null && m.getBitmap(k) != null) v = "[imagine]";
            w("I meta " + k + " = " + cut(String.valueOf(v)));
        }
        Bundle ex = controller.getExtras();
        w("I extras sesiune: " + dump(ex));
        w("I coada: titlu=" + controller.getQueueTitle() + ", flags=" + controller.getFlags());
        PlaybackState s = controller.getPlaybackState();
        if (s != null) {
            w("I stare extras: " + dump(s.getExtras()) + ", actiuni " + Long.toHexString(s.getActions()));
            for (PlaybackState.CustomAction a : s.getCustomActions()) w("I actiune proprie: " + a.getAction() + " (" + a.getName() + ") " + dump(a.getExtras()));
        }
        List<MediaSession.QueueItem> q = controller.getQueue();
        if (q != null && !q.isEmpty()) {
            android.media.MediaDescription d = q.get(Math.max(0, activeIndex(controller, q))).getDescription();
            w("I melodia din coada: id=" + d.getMediaId() + " uri=" + d.getMediaUri() + " icon=" + d.getIconUri() + " extras=" + dump(d.getExtras()));
        }
        android.app.PendingIntent pi = controller.getSessionActivity();
        w("I activitatea sesiunii: " + pi);
    }

    String dump(Bundle b) {
        if (b == null) return "null";
        StringBuilder sb = new StringBuilder("{");
        for (String k : b.keySet()) { Object v = null; try { v = b.get(k); } catch (Exception e) { } sb.append(k).append('=').append(cut(String.valueOf(v))).append(", "); }
        return sb.append('}').toString();
    }

    int nInput() {
        try { return Integer.parseInt(nField.getText().toString().trim()); } catch (Exception e) { return 1; }
    }

    /** J: #N of the queue (1 = the first song of the queue, as E shows it), muted, each "next" as soon as the song changed. */
    void fastJumpN() {
        if (!ok()) return;
        final int n = nInput() - 1;
        final MediaController c = controller;
        new Thread(new Runnable() { public void run() { fastJump(c, n, "J"); } }).start();
    }

    String nowTitle(MediaController c) {
        MediaMetadata m = c.getMetadata();
        return m == null ? "" : String.valueOf(m.getString(MediaMetadata.METADATA_KEY_TITLE));
    }

    volatile boolean jumping = false;

    /** "next" until queue index `to` is playing; the music stream muted meanwhile (the car hears a short silence). */
    void fastJump(MediaController c, int to, String tag) {
        if (jumping) { w(tag + ": un salt e deja in curs"); return; }
        jumping = true;
        android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
        boolean muted = false;
        long t0 = System.currentTimeMillis();
        int steps = 0;
        try {
            List<MediaSession.QueueItem> q = c.getQueue();
            int from = activeIndex(c, q);
            if (q == null || from < 0 || to <= from || to >= q.size()) { w(tag + ": #" + (to + 1) + " nu e dupa melodia curenta (#" + (from + 1) + ")"); return; }
            String targetTitle = String.valueOf(q.get(to).getDescription().getTitle());
            if (to - from > 1) {
                am.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.ADJUST_MUTE, 0);
                muted = true;
            }
            // 0.7.1: exactly (to - from) "next"s; 0.7 waited for the target's queue id, which YouTube Music changes when
            // it moves (the queue is renumbered), so it skipped to the end of the queue. Stops early on the target's title.
            int need = to - from;
            for (int k = 0; k < need && System.currentTimeMillis() - t0 < 15000; k++) {
                String before = nowTitle(c);
                PlaybackState s = c.getPlaybackState();
                long ab = s == null ? -1 : s.getActiveQueueItemId();
                c.getTransportControls().skipToNext();
                steps++;
                long w0 = System.currentTimeMillis();
                // wait until YouTube Music moved (active item or title changed), at most 1.5 s
                while (System.currentTimeMillis() - w0 < 1500) {
                    Thread.sleep(40);
                    PlaybackState s2 = c.getPlaybackState();
                    if ((s2 != null && s2.getActiveQueueItemId() != ab) || !nowTitle(c).equals(before)) break;
                }
                if (nowTitle(c).equals(targetTitle)) break;
            }
            Thread.sleep(150);
            boolean ok = nowTitle(c).equals(targetTitle);
            PlaybackState s = c.getPlaybackState();
            w(tag + ": " + (ok ? "ajuns la " : "NU am ajuns la ") + "#" + (to + 1) + " (" + targetTitle + ") in " + (System.currentTimeMillis() - t0) + " ms, " + steps + " x next" + (muted ? ", fara sunet intre timp" : ""));
        } catch (Exception e) { w("! " + tag + ": " + e); }
        finally {
            if (muted) am.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.ADJUST_UNMUTE, 0);
            jumping = false;
        }
    }

    /**
     * K: #N started directly: its video id from YouTube Music's internal search (title + artist), then playFromUri.
     * Measures the time and how much of the old queue stays after it.
     */
    void directJump() {
        if (!ok()) return;
        final int n = nInput() - 1;
        final MediaController c = controller;
        new Thread(new Runnable() { public void run() {
            try {
                List<MediaSession.QueueItem> q = c.getQueue();
                if (q == null || n < 0 || n >= q.size()) { w("! K: #" + (n + 1) + " nu e in coada"); return; }
                android.media.MediaDescription d = q.get(n).getDescription();
                final java.util.ArrayList<String> rest = new java.util.ArrayList<>();
                for (int i = n + 1; i < Math.min(q.size(), n + 11); i++) rest.add(String.valueOf(q.get(i).getDescription().getTitle()));
                long t0 = System.currentTimeMillis();
                String id = searchSong(d.getTitle() + " " + d.getSubtitle());
                if (id == null) { w("! K: n-am gasit id-ul pentru " + d.getTitle()); return; }
                String u = "https://music.youtube.com/watch?v=" + id;
                w("K: playFromUri " + u + " (" + d.getTitle() + "), cautarea " + (System.currentTimeMillis() - t0) + " ms");
                c.getTransportControls().playFromUri(android.net.Uri.parse(u), new Bundle());
                for (int i = 0; i < 60; i++) {
                    Thread.sleep(100);
                    if (nowTitle(c).equals(String.valueOf(d.getTitle()))) break;
                }
                w("K: canta " + nowTitle(c) + " dupa " + (System.currentTimeMillis() - t0) + " ms");
                Thread.sleep(2500);
                List<MediaSession.QueueItem> q2 = c.getQueue();
                int a2 = activeIndex(c, q2), same = 0;
                StringBuilder nx = new StringBuilder();
                if (q2 != null) for (int i = a2 + 1; i < Math.min(q2.size(), a2 + 11); i++) {
                    String t = String.valueOf(q2.get(i).getDescription().getTitle());
                    if (rest.contains(t)) same++;
                    if (i < a2 + 4) nx.append(t).append("; ");
                }
                w("K: coada noua " + (q2 == null ? 0 : q2.size()) + " melodii, din urmatoarele 10 vechi raman " + same + ". Urmeaza: " + nx);
            } catch (Exception e) { w("! K: " + e); }
        } }).start();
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

    @Override protected void onDestroy() {
        if (browser != null) browser.disconnect();
        java.net.ServerSocket ss = server;
        server = null;
        if (ss != null) try { ss.close(); } catch (Exception e) { }
        super.onDestroy();
    }

    /* ---------------- 0.5: "Conectare masina" - the phone connects to the car's service av-muzica-d ---------------- */
    static final int CAR_PORT = 8766;
    static final String CAR_DEFAULT = "172.16.222.97";   // the head unit on the car's own Wi-Fi
    EditText carField;
    volatile boolean carOn = false;
    volatile java.net.Socket carSock;
    volatile String carLastErr = "";

    void carToggle() {
        if (carOn) {
            carOn = false;
            java.net.Socket s = carSock;
            if (s != null) try { s.close(); } catch (Exception e) { }
            java.net.ServerSocket l = carListen;
            carListen = null;
            if (l != null) try { l.close(); } catch (Exception e) { }
            getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            w("MASINA: oprit");
            return;
        }
        carOn = true;
        carLastErr = "";
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        w("MASINA: pornit. Adresele telefonului: " + ips() + ". Lasa YTM test deschis.");
        // 0.8: only the car calls (its app has the internet through mgu-uplink); the phone no longer dials
        new Thread(new Runnable() { public void run() { carAccept(); } }).start();
    }

    /**
     * 0.6: the car's input firewall drops new connections even with av-muzica-d's rule (0.5.2: timeout to 10.85.60.211
     * from the phone's hotspot), so av-muzica-d 0.2.0 calls the phone instead: the phone listens on 8766 and talks
     * exactly as when it connects itself. Only local addresses (the hotspot's clients, the car's Wi-Fi).
     */
    volatile java.net.ServerSocket carListen;

    void carAccept() {
        java.net.ServerSocket ss;
        try {
            ss = new java.net.ServerSocket(CAR_PORT);
            carListen = ss;
            w("MASINA: astept si apelul masinii pe portul " + CAR_PORT);
        } catch (Exception e) { w("! MASINA: nu pot asculta pe " + CAR_PORT + ": " + e.getMessage()); return; }
        while (carOn && !ss.isClosed()) {
            try {
                final java.net.Socket c = ss.accept();
                java.net.InetAddress from = c.getInetAddress();
                if (!(from.isSiteLocalAddress() || from.isLinkLocalAddress() || from.isLoopbackAddress())) {
                    w("MASINA: refuzat " + from.getHostAddress() + " (nu e din reteaua locala)");
                    try { c.close(); } catch (Exception e) { }
                    continue;
                }
                new Thread(new Runnable() { public void run() {
                    try { carSession(c, "masina m-a sunat"); }
                    catch (Exception e) { if (carOn) w("! MASINA apel: " + e.getMessage()); }
                    try { c.close(); } catch (Exception e) { }
                } }).start();
            } catch (Exception e) { if (carOn && !ss.isClosed()) w("! MASINA asteptare: " + e.getMessage()); }
        }
        try { ss.close(); } catch (Exception e) { }
    }

    /** The car: the IP typed in, else the Wi-Fi's gateway (the head unit on its own hotspot), else 172.16.222.97. */
    String carHost() {
        String t = carField.getText().toString().trim();
        if (!t.isEmpty()) return t;
        try {
            android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            int g = wm.getDhcpInfo().gateway;
            if (g != 0) return (g & 0xff) + "." + ((g >> 8) & 0xff) + "." + ((g >> 16) & 0xff) + "." + ((g >> 24) & 0xff);
        } catch (Exception e) { }
        return CAR_DEFAULT;
    }

    /** The Wi-Fi network (the car's), null without one. */
    android.net.Network wifiNetwork() {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            for (android.net.Network n : cm.getAllNetworks()) {
                android.net.NetworkCapabilities c = cm.getNetworkCapabilities(n);
                if (c != null && c.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)) return n;
            }
        } catch (Exception e) { w("! retele: " + e); }
        return null;
    }

    void carSend(java.io.OutputStream o, org.json.JSONObject j) throws java.io.IOException {
        byte[] b = (j.toString() + "\n").getBytes("UTF-8");
        synchronized (o) { o.write(b); o.flush(); }
    }

    volatile String carFound = null;

    java.net.Socket tryCar(String host, android.net.Network n, int ms) throws Exception {
        java.net.Socket s = new java.net.Socket();
        try {
            if (n != null) n.bindSocket(s);
            s.connect(new java.net.InetSocketAddress(host, CAR_PORT), ms);
            return s;
        } catch (Exception e) { try { s.close(); } catch (Exception e2) { } throw e; }
    }

    static String shortErr(Exception e) {
        String m = String.valueOf(e.getMessage());
        int i = m.lastIndexOf(": ");
        return i > 0 && i < m.length() - 2 ? m.substring(i + 2) : m;
    }

    /** The Wi-Fi's gateway (the head unit on its own hotspot), null without one. */
    String wifiGateway() {
        try {
            android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            int g = wm.getDhcpInfo().gateway;
            if (g != 0) return (g & 0xff) + "." + ((g >> 8) & 0xff) + "." + ((g >> 16) & 0xff) + "." + ((g >> 24) & 0xff);
        } catch (Exception e) { }
        return null;
    }

    /**
     * 0.5.2: the car's Wi-Fi belongs to Android Auto (0.5.1: ENETUNREACH for other apps), but the head unit is also a
     * client of the phone's hotspot (its internet): look for port 8766 there. Order: the IP typed in; the last one found;
     * the car's Wi-Fi gateway (bound to that network); every address of the phone's other local networks (/24).
     */
    java.net.Socket openCar() throws Exception {
        String typed = carField.getText().toString().trim();
        if (!typed.isEmpty()) return tryCar(typed, null, 4000);
        StringBuilder errs = new StringBuilder();
        String f = carFound;
        if (f != null) {
            try { return tryCar(f, null, 2000); } catch (Exception e) { errs.append(f).append(": ").append(shortErr(e)).append("; "); carFound = null; }
        }
        android.net.Network wn = wifiNetwork();
        String gw = wifiGateway();
        if (gw == null) gw = CAR_DEFAULT;
        try { return tryCar(gw, wn, 2500); } catch (Exception e) { errs.append("wifi ").append(gw).append(": ").append(shortErr(e)).append("; "); }
        final java.util.concurrent.atomic.AtomicReference<String> hit = new java.util.concurrent.atomic.AtomicReference<>();
        StringBuilder where = new StringBuilder();
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(64);
        try {
            for (java.net.NetworkInterface ni : java.util.Collections.list(java.net.NetworkInterface.getNetworkInterfaces())) {
                String name = ni.getName();
                if (!ni.isUp() || ni.isLoopback() || name.startsWith("rmnet") || name.startsWith("ccmni") || name.equals("wlan0") || name.startsWith("dummy") || name.startsWith("tun")) continue;
                for (java.net.InetAddress a : java.util.Collections.list(ni.getInetAddresses())) {
                    if (!(a instanceof java.net.Inet4Address) || !a.isSiteLocalAddress()) continue;
                    byte[] b = a.getAddress();
                    final String pre = (b[0] & 0xff) + "." + (b[1] & 0xff) + "." + (b[2] & 0xff) + ".";
                    final int own = b[3] & 0xff;
                    where.append(name).append(' ').append(pre).append("x ");
                    for (int k = 1; k < 255; k++) {
                        if (k == own) continue;
                        final String ip = pre + k;
                        pool.submit(new Runnable() { public void run() {
                            if (hit.get() != null) return;
                            java.net.Socket t = new java.net.Socket();
                            try { t.connect(new java.net.InetSocketAddress(ip, CAR_PORT), 800); hit.compareAndSet(null, ip); }
                            catch (Exception e) { }
                            try { t.close(); } catch (Exception e) { }
                        } });
                    }
                }
            }
        } finally {
            pool.shutdown();
            pool.awaitTermination(20, java.util.concurrent.TimeUnit.SECONDS);
        }
        String ip = hit.get();
        if (ip != null) {
            carFound = ip;
            w("MASINA: gasita la " + ip + " (cautare in " + where.toString().trim() + ")");
            return tryCar(ip, null, 3000);
        }
        throw new Exception(errs + "cautat in: " + (where.length() > 0 ? where.toString().trim() : "nicio alta retea locala (hotspot oprit?)"));
    }

    void carLoop() {
        while (carOn) {
            if (carSock != null) { try { Thread.sleep(1000); } catch (InterruptedException e) { } continue; }
            java.net.Socket s = null;
            try {
                s = openCar();
                carSession(s, "conectat");
            } catch (Exception e) {
                String m = e.getMessage();
                if (carOn && carSock == null && !String.valueOf(m).equals(carLastErr)) w("! MASINA " + m + " (reincerc la 3 s)");
                carLastErr = String.valueOf(m);
            }
            if (s != null) try { s.close(); } catch (Exception e) { }
            if (carOn) try { Thread.sleep(3000); } catch (InterruptedException e) { }
        }
    }

    /** One connection to av-muzica-d, whoever opened it: hello, the state on change (at least every 4 s), the car's commands. */
    void carSession(java.net.Socket s, String how) throws Exception {
        String host = s.getInetAddress().getHostAddress();
        s.setTcpNoDelay(true);
        final java.io.OutputStream o = s.getOutputStream();
        final java.io.BufferedReader in = new java.io.BufferedReader(new java.io.InputStreamReader(s.getInputStream(), "UTF-8"));
        // 0.8: pairing. The car's first line: {"auth":{"car","token","name"}}. A token not seen before has to be accepted on
        // this phone (the same 4-digit code shows on both screens); until then no state goes out and no command runs.
        s.setSoTimeout(10000);
        String first = in.readLine();
        org.json.JSONObject a = first == null ? null : new org.json.JSONObject(first).optJSONObject("auth");
        if (a == null) { w("MASINA: " + host + " nu s-a prezentat (fara auth), inchid"); return; }
        String car = a.optString("car"), tok = a.optString("token"), name = a.optString("name", "masina");
        if (!car.matches("[A-Za-z0-9_-]{1,40}") || !tok.matches("[0-9a-f]{32,64}")) { w("MASINA: " + host + " auth gresit, inchid"); return; }
        String code = pairCode(tok);
        java.util.Set<String> known = prefs().getStringSet("cars", new java.util.HashSet<String>());
        if (!known.contains(car + ":" + tok)) {
            carSend(o, new org.json.JSONObject().put("pair", new org.json.JSONObject().put("st", "wait").put("code", code)));
            w("MASINA: " + name + " (" + host + ") cere legatura, codul " + code + ": confirma pe ecran");
            s.setSoTimeout(0);
            if (!askPair(name, code)) {
                carSend(o, new org.json.JSONObject().put("pair", new org.json.JSONObject().put("st", "no")));
                w("MASINA: legatura refuzata");
                return;
            }
            java.util.HashSet<String> k2 = new java.util.HashSet<>(prefs().getStringSet("cars", new java.util.HashSet<String>()));
            k2.add(car + ":" + tok);
            prefs().edit().putStringSet("cars", k2).apply();
            w("MASINA: " + name + " acceptata (codul " + code + ")");
        }
        s.setSoTimeout(0);
        carSend(o, new org.json.JSONObject().put("pair", new org.json.JSONObject().put("st", "ok")));
        java.net.Socket old = carSock;
        carSock = s;
        if (old != null && old != s) try { old.close(); } catch (Exception e) { }
        carLastErr = "";
        w("MASINA: " + how + " " + host + ":" + s.getPort());
        try {
            org.json.JSONObject hello = new org.json.JSONObject();
            hello.put("app", "ytm-test"); hello.put("v", "0.9.2"); hello.put("model", android.os.Build.MODEL);
            carSend(o, new org.json.JSONObject().put("hello", hello));
            final java.net.Socket fs = s;
            new Thread(new Runnable() { public void run() {
                try {
                    String line;
                    while ((line = in.readLine()) != null) {
                        org.json.JSONObject c = new org.json.JSONObject(line);
                        if ("art".equals(c.optString("cmd"))) { artServe(o, c.optJSONArray("keys")); continue; }
                        if ("bg".equals(c.optString("cmd"))) { bgServe(o, c.optString("k")); continue; }
                        org.json.JSONObject r = carCmd(c);
                        org.json.JSONObject done = new org.json.JSONObject();
                        done.put("id", c.opt("id")); done.put("ok", r.optBoolean("ok")); if (r.has("err")) done.put("err", r.optString("err"));
                        carSend(o, new org.json.JSONObject().put("done", done));
                    }
                } catch (Exception e) { if (carOn && carSock == fs) w("MASINA: citire: " + e.getMessage()); }
                try { fs.close(); } catch (Exception e) { }
            } }).start();
            String last = "";
            long sent = 0;
            while (carOn && !s.isClosed() && carSock == s) {
                String st = carState().toString();
                long now = System.currentTimeMillis();
                if (!st.equals(last) || now - sent > 4000) {
                    carSend(o, new org.json.JSONObject().put("state", new org.json.JSONObject(st)));
                    last = st; sent = now;
                }
                Thread.sleep(700);
            }
            if (carOn && carSock == s) w("MASINA: legatura inchisa (" + host + "), reincerc");
        } finally {
            if (carSock == s) carSock = null;
        }
    }

    /* ---------------- 0.8: the passenger's screen ---------------- */
    EditText plNoiField, plLeilaField, familyField;

    android.content.SharedPreferences prefs() { return getSharedPreferences("ytm", MODE_PRIVATE); }

    EditText field(LinearLayout r, String hint, String val) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setText(val);
        r.addView(e, new LinearLayout.LayoutParams(0, -2, 1f));
        return e;
    }

    static String listIdOf(String t) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("list=([A-Za-z0-9_-]+)").matcher(t == null ? "" : t);
        if (m.find()) return m.group(1);
        return t != null && t.trim().matches("[A-Za-z0-9_-]{12,}") ? t.trim() : null;
    }

    void saveSettings() {
        String a = plNoiField.getText().toString().trim(), b = plLeilaField.getText().toString().trim();
        if (!a.isEmpty() && listIdOf(a) == null) { w("! SETARI: linkul Noi nu are list=..."); return; }
        if (!b.isEmpty() && listIdOf(b) == null) { w("! SETARI: linkul Leila nu are list=..."); return; }
        prefs().edit().putString("plNoi", a).putString("plLeila", b).putString("family", familyField.getText().toString().trim()).apply();
        synchronized (pls) { pls.clear(); }
        w("SETARI salvate: Noi " + (a.isEmpty() ? "-" : listIdOf(a)) + ", Leila " + (b.isEmpty() ? "-" : listIdOf(b)) + ", familie: " + familyField.getText().toString().trim());
    }

    /** The 4 digits both screens show while pairing: the first 4 bytes of sha256(token), mod 10000 (av_muzica does the same). */
    static String pairCode(String tok) throws Exception {
        byte[] h = java.security.MessageDigest.getInstance("SHA-256").digest(tok.getBytes("UTF-8"));
        long v = ((h[0] & 0xffL) << 24) | ((h[1] & 0xffL) << 16) | ((h[2] & 0xffL) << 8) | (h[3] & 0xffL);
        return String.format(Locale.ROOT, "%04d", v % 10000);
    }

    /** Asks on this screen whether to accept the car; false after 60 s without an answer. */
    boolean askPair(final String name, final String code) throws InterruptedException {
        final java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        final java.util.concurrent.atomic.AtomicBoolean yes = new java.util.concurrent.atomic.AtomicBoolean(false);
        ui.post(new Runnable() { public void run() {
            try {
                new android.app.AlertDialog.Builder(Main.this)
                    .setTitle("Legatura cu masina")
                    .setMessage(name + " cere legatura.\n\nCodul: " + code + "\n\nAcelasi cod apare pe ecranul masinii? Accepti?")
                    .setPositiveButton("Accept", new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface d, int i) { yes.set(true); done.countDown(); } })
                    .setNegativeButton("Refuz", new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface d, int i) { done.countDown(); } })
                    .setOnCancelListener(new android.content.DialogInterface.OnCancelListener() { public void onCancel(android.content.DialogInterface d) { done.countDown(); } })
                    .show();
            } catch (Exception e) { w("! confirmarea: " + e); done.countDown(); }
        } });
        done.await(60, java.util.concurrent.TimeUnit.SECONDS);
        return yes.get();
    }

    /** A loaded playlist: key, list id, name, items {videoId, title, artist}. */
    static class Pl { String k, id, name, err; boolean busy; final List<String[]> items = new ArrayList<>(); }
    final java.util.HashMap<String, Pl> pls = new java.util.HashMap<>();
    volatile String plOpen = null;                 // the one the car shows
    final List<String[]> res = new ArrayList<>();  // search results {videoId, title, artist}
    volatile String resQ = "", resErr = null;
    volatile boolean resBusy = false;

    String plLink(String k) { return prefs().getString("noi".equals(k) ? "plNoi" : "plLeila", ""); }
    String plName(String k) { return "noi".equals(k) ? "Noi" : "Leila"; }

    /** The playlist's songs, read once through YouTube Music's internal interface (as F does). */
    Pl plLoad(String k) throws Exception {
        String id = listIdOf(plLink(k));
        if (id == null) throw new Exception("playlist-ul " + plName(k) + " nu e setat pe telefon");
        Pl p;
        for (int t = 0; t < 150; t++) {   // another thread is reading it: wait for it (at most 15 s)
            synchronized (pls) { p = pls.get(k); }
            if (p == null || !p.busy || !id.equals(p.id)) break;
            Thread.sleep(100);
        }
        synchronized (pls) {
            p = pls.get(k);
            if (p != null && id.equals(p.id) && (p.busy || !p.items.isEmpty())) return p;
            p = new Pl(); p.k = k; p.id = id; p.name = plName(k); p.busy = true;
            pls.put(k, p);
        }
        try {
            org.json.JSONObject b = ctx();
            b.put("playlistId", id);
            List<String[]> got = new ArrayList<>();
            collectPanel(new org.json.JSONObject(http("POST", INNER + "next?prettyPrint=false", b.toString())), got);
            synchronized (pls) { p.items.addAll(got); p.err = got.isEmpty() ? "playlist gol sau privat" : null; }
            w("PLAYLIST " + p.name + ": " + got.size() + " melodii");
        } catch (Exception e) { p.err = e.getMessage(); w("! PLAYLIST " + p.name + ": " + e); }
        finally { p.busy = false; }
        return p;
    }

    void collectPanel(Object o, List<String[]> out) throws org.json.JSONException {
        if (o instanceof org.json.JSONObject) {
            org.json.JSONObject j = (org.json.JSONObject) o;
            org.json.JSONObject r = j.optJSONObject("playlistPanelVideoRenderer");
            if (r != null) {
                String id = r.optString("videoId");
                if (!id.isEmpty() && out.size() < 200) {
                    for (String[] x : out) if (x[0].equals(id)) return;
                    out.add(new String[] { id, runs(r.optJSONObject("title")), runs(r.optJSONObject("shortBylineText")) });
                    artSource(id, null, firstKey(r.opt("thumbnail"), "url"));
                }
                return;
            }
            java.util.Iterator<String> k = j.keys();
            while (k.hasNext()) collectPanel(j.get(k.next()), out);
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
        w("MASINA: porneste " + u);
        if (y != null) { y.getTransportControls().playFromUri(android.net.Uri.parse(u), new Bundle()); return null; }
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(u));
            i.setPackage(YTM);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return null;
        } catch (Exception e) { return "YouTube Music nu porneste: " + e.getMessage(); }
    }

    org.json.JSONObject err(String m) throws org.json.JSONException { return new org.json.JSONObject().put("ok", m == null).put("err", m); }

    /** A command from the car. The 0.4 ones (pause, play, next, jump) go through route(). */
    org.json.JSONObject carCmd(org.json.JSONObject c) throws Exception {
        String what = c.optString("cmd");
        final String k = c.optString("k");
        int i = c.optInt("i", -1);
        if ("open".equals(what) || "list".equals(what) || "plplay".equals(what)) {
            if (!"noi".equals(k) && !"leila".equals(k)) return err("playlist necunoscut");
            plOpen = k;
            if ("open".equals(what)) {
                new Thread(new Runnable() { public void run() { try { plLoad(k); } catch (Exception e) { } } }).start();
                return err(null);
            }
            Pl p = plLoad(k);
            if (p.items.isEmpty()) return err(p.err != null ? p.err : "playlist gol");
            int at = "list".equals(what) ? 0 : i;
            if (at < 0 || at >= p.items.size()) return err("melodia nu e in playlist");
            w("MASINA: " + p.name + " #" + (at + 1) + " " + p.items.get(at)[1]);
            return err(playUri("https://music.youtube.com/watch?v=" + p.items.get(at)[0] + "&list=" + p.id));
        }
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
                    w("MASINA: cautare \"" + q + "\": " + got.size());
                } catch (Exception e) { resErr = e.getMessage(); w("! cautare: " + e); }
                resBusy = false;
            } }).start();
            return err(null);
        }
        if ("resplay".equals(what)) {
            String[] it;
            synchronized (res) { if (i < 0 || i >= res.size()) return err("rezultatul nu mai e"); it = res.get(i); }
            w("MASINA: din cautare " + it[1] + " / " + it[2]);
            return err(playUri("https://music.youtube.com/watch?v=" + it[0]));
        }
        int n = c.optInt("n", -1);
        return new org.json.JSONObject(route("/cmd?do=" + what + (n >= 0 ? "&n=" + n : "")));
    }

    /* ---------------- 0.9: covers for the car: 40 x 40 RGB, base64, sent when the car asks ---------------- */
    // the car's renderer takes no pixel images, so the car draws the cover from these few pixels (and blurs the current one)
    static final int ART = 40;
    static <V> java.util.Map<String, V> lru(final int max) {
        return java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<String, V>(16, 0.75f, true) {
            protected boolean removeEldestEntry(java.util.Map.Entry<String, V> e) { return size() > max; }
        });
    }
    final java.util.Map<String, android.graphics.Bitmap> artBmp = lru(40);
    final java.util.Map<String, String> artUrl = lru(800);
    final java.util.Map<String, String> artPx = lru(300);
    final java.util.Map<String, String> artQuery = lru(300);   // 0.9.1: covers found through the search (title + artist)
    final java.util.concurrent.ExecutorService artExec = java.util.concurrent.Executors.newSingleThreadExecutor();

    /** A key the car accepts: a video id as it is, anything else hashed. */
    static String artKey(String id) {
        if (id == null) return "";
        if (id.matches("[A-Za-z0-9_-]{1,64}")) return id;
        return "h" + Integer.toHexString(id.hashCode());
    }
    /** Where a cover comes from: a bitmap (the media session) or an address (YouTube Music's lists, the search). */
    void artSource(String id, android.graphics.Bitmap b, String url) {
        String k = artKey(id);
        if (k.isEmpty() || artPx.containsKey(k)) return;
        if (b != null) artBmp.put(k, b);
        if (url != null && url.startsWith("http")) artUrl.put(k, url);
    }
    byte[] httpBytes(String url) throws Exception {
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
    /** The cover of key k as ART x ART RGB in base64 (cut square in the middle), or null. */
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
    /* 0.9.2: the car's background: 40 x 40 stretched over 1064 px was too blurred; a band of BG_W x BG_H (the middle of the cover) */
    static final int BG_W = 128, BG_H = 64;
    final java.util.Map<String, String> bgPx = lru(20);
    final java.util.Map<String, android.graphics.Bitmap> artSrc = lru(12);   // the decoded covers, at most 512 px, for the background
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
                // the first song YouTube Music's search finds for it: its thumbnail (collectSearch keeps the address)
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
    /** {"cmd":"bg","k":key}: {"bg":{"k","w","h","px"}} or {"bg":{"k","err"}}. */
    void bgServe(final java.io.OutputStream o, final String k) {
        if (k == null || !k.matches("[A-Za-z0-9_-]{1,64}")) return;
        artExec.execute(new Runnable() { public void run() {
            org.json.JSONObject a = new org.json.JSONObject();
            try {
                a.put("k", k);
                String px = bgPixels(k);
                if (px != null) { a.put("w", BG_W); a.put("h", BG_H); a.put("px", px); } else a.put("err", "fara coperta");
            } catch (Exception e) {
                try { a.put("err", String.valueOf(e.getMessage())); } catch (Exception e2) { }
            }
            try { carSend(o, new org.json.JSONObject().put("bg", a)); } catch (Exception e) { }
        } });
    }
    /** {"cmd":"art","keys":[...]}: one line per key, {"art":{"k","px"}} or {"art":{"k","err"}}, one cover at a time. */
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
                } catch (Exception e) {
                    try { a.put("err", String.valueOf(e.getMessage())); } catch (Exception e2) { }
                }
                try { carSend(o, new org.json.JSONObject().put("art", a)); } catch (Exception e) { return; }
            }
        } });
    }

    /** /state plus the playlists, the open one, the search and the family's messages. */
    org.json.JSONObject carState() throws Exception {
        org.json.JSONObject st = new org.json.JSONObject(route("/state"));
        org.json.JSONArray lists = new org.json.JSONArray();
        for (String k : new String[] { "noi", "leila" }) if (listIdOf(plLink(k)) != null) lists.put(new org.json.JSONObject().put("k", k).put("name", plName(k)));
        st.put("lists", lists);
        String ok = plOpen;
        if (ok != null) {
            Pl p;
            synchronized (pls) { p = pls.get(ok); }
            org.json.JSONObject pv = new org.json.JSONObject().put("k", ok).put("name", plName(ok));
            if (p != null) {
                org.json.JSONArray it = new org.json.JSONArray();
                synchronized (pls) { for (String[] x : p.items) it.put(new org.json.JSONArray().put(x[1]).put(x[2]).put(artKey(x[0]))); }
                pv.put("items", it).put("busy", p.busy);
                if (p.err != null) pv.put("err", p.err);
            } else pv.put("busy", true);
            st.put("pl", pv);
        }
        if (!resQ.isEmpty()) {
            org.json.JSONArray it = new org.json.JSONArray();
            synchronized (res) { for (String[] x : res) it.put(new org.json.JSONArray().put(x[1]).put(x[2]).put(artKey(x[0]))); }
            org.json.JSONObject rv = new org.json.JSONObject().put("q", resQ).put("items", it).put("busy", resBusy);
            if (resErr != null) rv.put("err", resErr);
            st.put("res", rv);
        }
        org.json.JSONArray msgs = new org.json.JSONArray();
        synchronized (Listener.MSGS) {
            for (String[] m : Listener.MSGS) if (Listener.family(this, m[0])) msgs.put(new org.json.JSONObject().put("f", m[0]).put("t", m[1]).put("at", Long.parseLong(m[2])));
        }
        st.put("msgs", msgs);
        return st;
    }

    /* ---------------- 0.4: "Server masina" - the car asks, the phone answers (port 8765) ---------------- */
    static final int PORT = 8765;
    volatile java.net.ServerSocket server;
    volatile String lastErr = "";
    final java.util.HashSet<String> peers = new java.util.HashSet<>();
    volatile int stateCount = 0;

    void serverToggle() {
        if (server != null) {
            try { server.close(); } catch (Exception e) { }
            server = null;
            getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            w("SERVER oprit");
            return;
        }
        try {
            final java.net.ServerSocket ss = new java.net.ServerSocket(PORT);
            server = ss;
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            w("SERVER pornit, portul " + PORT + ". Adresele telefonului: " + ips());
            w("Lasa YTM test deschis (ecranul ramane aprins). In masina: aplicatia Muzica pasager.");
            new Thread(new Runnable() { public void run() {
                while (!ss.isClosed()) {
                    try {
                        final java.net.Socket c = ss.accept();
                        new Thread(new Runnable() { public void run() { serve(c); } }).start();
                    } catch (Exception e) { if (!ss.isClosed()) w("! server: " + e); }
                }
            } }).start();
        } catch (Exception e) { server = null; w("! serverul nu porneste: " + e); }
    }

    String ips() {
        StringBuilder b = new StringBuilder();
        try {
            for (java.net.NetworkInterface n : java.util.Collections.list(java.net.NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || n.isLoopback()) continue;
                for (java.net.InetAddress a : java.util.Collections.list(n.getInetAddresses()))
                    if (a instanceof java.net.Inet4Address) b.append(n.getName()).append(' ').append(a.getHostAddress()).append("  ");
            }
        } catch (Exception e) { b.append(e); }
        return b.length() == 0 ? "niciuna (Wi-Fi oprit?)" : b.toString().trim();
    }

    void serve(java.net.Socket c) {
        try {
            c.setSoTimeout(5000);
            java.net.InetAddress from = c.getInetAddress();
            java.io.BufferedReader in = new java.io.BufferedReader(new java.io.InputStreamReader(c.getInputStream(), "UTF-8"));
            String line = in.readLine();
            for (int i = 0; i < 50; i++) { String h = in.readLine(); if (h == null || h.isEmpty()) break; }
            String path = "/";
            if (line != null) { String[] p = line.split(" "); if (p.length > 1) path = p[1]; }
            int code = 200;
            String body;
            if (!(from.isSiteLocalAddress() || from.isLinkLocalAddress() || from.isLoopbackAddress())) { code = 403; body = "{\"err\":\"doar din reteaua locala\"}"; }
            else {
                String peer = from.getHostAddress();
                boolean fresh;
                synchronized (peers) { fresh = peers.add(peer); }
                if (fresh) w("SERVER: prima cerere de la " + peer + " (" + path + ")");
                body = route(path);
            }
            byte[] b = body.getBytes("UTF-8");
            java.io.OutputStream o = c.getOutputStream();
            o.write(("HTTP/1.1 " + code + (code == 200 ? " OK" : " Forbidden") + "\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: "
                + b.length + "\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
            o.write(b);
            o.flush();
        } catch (Exception e) { w("! cerere: " + e); }
        finally { try { c.close(); } catch (Exception e) { } }
    }

    /** YouTube Music's session, looked up at every request (it can restart). */
    MediaController ytm() {
        try {
            android.media.session.MediaSessionManager sm = (android.media.session.MediaSessionManager) getSystemService(MEDIA_SESSION_SERVICE);
            for (MediaController c : sm.getActiveSessions(new ComponentName(this, Listener.class)))
                if (YTM.equals(c.getPackageName())) { lastErr = ""; return c; }
            lastErr = "YouTube Music nu ruleaza: porneste o melodie";
        } catch (SecurityException e) { lastErr = "YTM test nu are acces la notificari (butonul A)"; }
        catch (Exception e) { lastErr = "sesiuni: " + e; }
        return null;
    }

    int activeIndex(MediaController y, List<MediaSession.QueueItem> q) {
        PlaybackState s = y.getPlaybackState();
        if (s == null || q == null) return -1;
        for (int i = 0; i < q.size(); i++) if (q.get(i).getQueueId() == s.getActiveQueueItemId()) return i;
        return -1;
    }

    String route(String path) {
        try {
            String p = path, query = "";
            int qm = path.indexOf('?');
            if (qm >= 0) { p = path.substring(0, qm); query = path.substring(qm + 1); }
            if (p.equals("/ping")) return "{\"app\":\"ytm-test\",\"v\":\"0.9.2\"}";
            org.json.JSONObject r = new org.json.JSONObject();
            r.put("v", "0.9.2");
            final MediaController y = ytm();
            if (p.equals("/state")) {
                if ((++stateCount) % 200 == 1) w("SERVER: /state x" + stateCount);
                r.put("session", y != null);
                if (y == null) { r.put("err", lastErr); return r.toString(); }
                MediaMetadata m = y.getMetadata();
                PlaybackState s = y.getPlaybackState();
                org.json.JSONObject now = new org.json.JSONObject();
                now.put("t", m == null ? "" : m.getString(MediaMetadata.METADATA_KEY_TITLE));
                now.put("a", m == null ? "" : m.getString(MediaMetadata.METADATA_KEY_ARTIST));
                now.put("st", s == null ? 0 : s.getState());
                if (m != null) {
                    // 0.9: the cover's key (the car asks for the cover by it)
                    String mid = m.getString(MediaMetadata.METADATA_KEY_MEDIA_ID);
                    String nk = artKey(mid != null ? mid : now.optString("t") + "|" + now.optString("a"));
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
                    org.json.JSONArray e = new org.json.JSONArray();
                    e.put(String.valueOf(it.getDescription().getTitle()));
                    e.put(it.getDescription().getSubtitle() == null ? "" : String.valueOf(it.getDescription().getSubtitle()));
                    android.media.MediaDescription qd = it.getDescription();
                    // 0.9.1: YouTube Music gives no cover for its queue (in the car: grey squares): then the phone
                    // finds it itself, by the video id or else through the search (title + artist), when the car asks
                    String qt = String.valueOf(qd.getTitle()), qs = qd.getSubtitle() == null ? "" : String.valueOf(qd.getSubtitle());
                    String qk = artKey(qd.getMediaId() != null ? qd.getMediaId() : qt + "|" + qs);
                    if (qd.getIconBitmap() != null || qd.getIconUri() != null) artSource(qk, qd.getIconBitmap(), qd.getIconUri() == null ? null : qd.getIconUri().toString());
                    else if (qd.getMediaId() != null && qd.getMediaId().matches("[A-Za-z0-9_-]{11}")) artSource(qk, null, "https://i.ytimg.com/vi/" + qd.getMediaId() + "/mqdefault.jpg");
                    else if (!artPx.containsKey(qk)) artQuery.put(qk, qt + " " + qs);
                    e.put(qk);
                    qa.put(e);
                }
                r.put("q", qa);
                r.put("act", activeIndex(y, q));
                return r.toString();
            }
            if (p.equals("/cmd")) {
                String what = "";
                int n = -1;
                for (String kv : query.split("&")) {
                    if (kv.startsWith("do=")) what = kv.substring(3);
                    if (kv.startsWith("n=")) try { n = Integer.parseInt(kv.substring(2)); } catch (Exception e) { }
                }
                if (y == null) { r.put("ok", false); r.put("err", lastErr); return r.toString(); }
                final MediaController.TransportControls tc = y.getTransportControls();
                if (what.equals("pause")) tc.pause();
                else if (what.equals("play")) tc.play();
                else if (what.equals("next")) tc.skipToNext();
                else if (what.equals("jump")) {
                    List<MediaSession.QueueItem> q = y.getQueue();
                    int from = activeIndex(y, q);
                    final int steps = n - from;
                    if (from < 0 || n < 0 || q == null || n >= q.size() || steps <= 0) {
                        w("MASINA: sari la #" + n + " refuzat (activa " + from + ")");
                        r.put("ok", false); r.put("err", "doar inainte in coada (activa " + from + ", ceruta " + n + ")");
                        return r.toString();
                    }
                    // 0.7: muted, each "next" as soon as YouTube Music took the previous one
                    final MediaController yy = y;
                    final int target = n;
                    new Thread(new Runnable() { public void run() { fastJump(yy, target, "MASINA"); } }).start();
                    r.put("steps", steps);
                } else { r.put("ok", false); r.put("err", "comanda necunoscuta"); return r.toString(); }
                w("MASINA: " + what + (n >= 0 ? " #" + n : ""));
                r.put("ok", true);
                return r.toString();
            }
            r.put("err", "necunoscut: " + p);
            return r.toString();
        } catch (Exception e) { return "{\"err\":\"" + String.valueOf(e).replace("\"", "'") + "\"}"; }
    }
}
