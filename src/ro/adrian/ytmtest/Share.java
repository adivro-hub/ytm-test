package ro.adrian.ytmtest;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 1.0.3: Share from YouTube (or any app with a YouTube link): the video plays in the car's Road. 1.1: a playlist's
 *  link becomes Noi or Leila, and the Claude code of the PC is taken too. The shared text is not kept or logged. */
public class Share extends Activity {
    static final Pattern YT = Pattern.compile("(?:youtu\\.be/|[?&]v=|/shorts/|/live/|/embed/)([A-Za-z0-9_-]{11})(?![A-Za-z0-9_-])");
    static final Pattern LIST = Pattern.compile("youtube\\.com/playlist\\?\\S*?list=([A-Za-z0-9_-]{2,})");

    static String videoId(String text) {
        if (text == null) return null;
        Matcher m = YT.matcher(text);
        return m.find() ? m.group(1) : null;
    }

    /** a playlist's own link (not a song's that also names its list), as the settings keep it, or null */
    static String playlist(String text) {
        Matcher m = LIST.matcher(text == null ? "" : text);
        return m.find() ? "https://music.youtube.com/playlist?list=" + m.group(1) : null;
    }

    static void setPlaylist(Activity a, String key, String link) {
        Car.prefs(a).edit().putString(key, link).apply();
        if (Car.self != null) Car.self.dropPlaylists();
    }

    static String play(String id) { return Car.self != null && Car.self.sendShare(id) ? "Trimis la mașină" : "Mașina nu e conectată la Road"; }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Intent i = getIntent();
        final String s = i != null && Intent.ACTION_SEND.equals(i.getAction()) ? i.getStringExtra(Intent.EXTRA_TEXT) : null;
        String[] relay = Link.parse(s);
        if (relay != null) { Link.ask(this, relay, this::finish); return; }
        final String list = playlist(s);
        if (list != null) {
            Ui.sheet(this, "Playlist pentru mașină", "Unde îl pun? Îl înlocuiește pe cel de acum.", (body, d) -> {
                Ui.button(body, "Noi", Ui.BLUE, Ui.TEXT, () -> { setPlaylist(this, "plNoi", list); Ui.toast(this, "Playlistul „Noi” e setat"); d.dismiss(); });
                Ui.button(body, "Leila", 0xff8a5cf6, Ui.TEXT, () -> { setPlaylist(this, "plLeila", list); Ui.toast(this, "Playlistul „Leila” e setat"); d.dismiss(); });
            }).setOnDismissListener(x -> finish());
            return;
        }
        String id = videoId(s);
        Ui.toast(this, id == null ? "Nu e un link YouTube" : play(id));
        finish();
    }
}
