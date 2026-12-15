package ro.adrian.ytmtest;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Intent;
import android.os.Bundle;
import java.util.concurrent.CountDownLatch;

/**
 * 1.3.1: the step between the car's place button and the map. Android drops an activity started from the background
 * without an error, so Road opens this empty one first: when it comes up, Road is in front and may open the map; when
 * it does not, Road knows it was refused and says "tap the notification".
 */
public class Go extends Activity {
    /** one start at a time: the map to open, who waits, how it went */
    static volatile Intent what;
    static volatile CountDownLatch done;
    static volatile String err;

    @Override protected void onCreate(Bundle b) {
        if (android.os.Build.VERSION.SDK_INT >= 27) setTurnScreenOn(true);
        super.onCreate(b);
        Intent i = what;
        CountDownLatch d = done;
        what = null;
        if (i != null && d != null) {
            if (getSystemService(KeyguardManager.class).isKeyguardLocked()) err = "telefon blocat";
            else try { startActivity(i); err = null; } catch (Exception e) { err = String.valueOf(e.getMessage()); }
            d.countDown();
        }
        finish();
    }
}
