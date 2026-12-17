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

    private Intent i;
    private CountDownLatch d;
    private boolean sent;

    @Override protected void onCreate(Bundle b) {
        if (android.os.Build.VERSION.SDK_INT >= 27) { setTurnScreenOn(true); setShowWhenLocked(true); }   // (1.6.2: over the lock screen too)
        super.onCreate(b);
        i = what; d = done;
        what = null;
        if (i == null || d == null) { finish(); return; }
        // 1.8.4: the map is started once this one is on the screen (its window focused), no longer from onCreate: there,
        // Android 15+ may only bring Maps to the front without its intent (Maps opened, no route); 1.5 s at most
        new android.os.Handler(getMainLooper()).postDelayed(new Runnable() { public void run() { send(); } }, 1500);
    }
    @Override public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (has) new android.os.Handler(getMainLooper()).postDelayed(new Runnable() { public void run() { send(); } }, 150);
    }
    private void send() {
        if (sent) return;
        sent = true;
        // 1.6.2: the phone locked (in a pocket, the usual case in the car) no longer stops it: the map is started behind the
        // lock screen; Google Maps and Waze take the route from it and the car shows it (Android Auto). Said as "locked"
        // so the notification stays, in case the map waits for the phone to be unlocked
        boolean locked = getSystemService(KeyguardManager.class).isKeyguardLocked();
        try {
            android.os.Bundle o = null;
            if (android.os.Build.VERSION.SDK_INT >= 34) o = android.app.ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle();
            startActivity(i, o);
            err = locked ? "telefon blocat, harta pornita in spate" : null;
        } catch (Exception e) { err = String.valueOf(e.getMessage()); }
        d.countDown();
        finish();
    }
}
