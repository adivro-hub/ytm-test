package ro.adrian.ytmtest;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 1.0.3: Share from YouTube (or any app with a YouTube link): the video plays in the car's Road. Nothing is shown
 *  but a short note; the link's text (the title) is not kept or logged. */
public class Share extends Activity {
    static final Pattern YT = Pattern.compile("(?:youtu\\.be/|[?&]v=|/shorts/|/live/|/embed/)([A-Za-z0-9_-]{11})(?![A-Za-z0-9_-])");

    static String videoId(String text) {
        if (text == null) return null;
        Matcher m = YT.matcher(text);
        return m.find() ? m.group(1) : null;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Intent i = getIntent();
        String id = i != null && Intent.ACTION_SEND.equals(i.getAction()) ? videoId(i.getStringExtra(Intent.EXTRA_TEXT)) : null;
        String note;
        if (id == null) note = "Nu e un link YouTube";
        else if (Car.self != null && Car.self.sendShare(id)) note = "Trimis la masina";
        else note = "Masina nu e conectata la Road";
        Toast.makeText(this, note, Toast.LENGTH_SHORT).show();
        finish();
    }
}
