package ro.adrian.ytmtest;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Intent;
import android.os.Bundle;
import java.util.concurrent.CountDownLatch;

/**
 * 1.6.2: shown over the lock screen; the map is started there too.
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
        if (android.os.Build.VERSION.SDK_INT >= 27) { setTurnScreenOn(true); setShowWhenLocked(true); }   // (1.6.2: over the lock screen too)
        super.onCreate(b);
        Intent i = what;
        CountDownLatch d = done;
        what = null;
        if (i != null && d != null) {
            // 1.6.2: the phone locked (in a pocket, the usual case in the car) no longer stops it: the map is started behind the
            // lock screen; Google Maps and Waze take the route from it and the car shows it (Android Auto). Said as "locked"
            // so the notification stays, in case the map waits for the phone to be unlocked
            boolean locked = getSystemService(KeyguardManager.class).isKeyguardLocked();
            try { startActivity(i); err = locked ? "telefon blocat, harta pornita in spate" : null; } catch (Exception e) { err = String.valueOf(e.getMessage()); }
            d.countDown();
        }
        finish();
    }
}
