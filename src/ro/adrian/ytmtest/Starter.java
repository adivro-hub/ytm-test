package ro.adrian.ytmtest;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * 1.9.0: Google Maps stopped at the route's preview for every route the car asked (its Start on the phone; Maps links,
 * google.navigation:, Maps started afresh, locked or not: Android 17, Android Auto on). This accessibility service,
 * turned on by the user (Settings, Accessibility, Road), presses that Start: only in Google Maps' windows (its config,
 * res/xml/road_start.xml) and only while armed, 30 s after the car asked a route (arm()). It reads the buttons' texts
 * and ids to find Start; it logs the ids it saw when it found none (never the texts: they can name the place).
 */
public class Starter extends AccessibilityService {
    static volatile Starter self;
    static volatile long until;
    static volatile Car car;
    /** Start in Maps' languages here (plain: lower case, no diacritics); an id with "start" in it also counts */
    static final String[] WORDS = { "start", "porneste", "pornire", "porniti", "incepe", "incepeti", "navigheaza" };
    private final TreeSet<String> seen = new TreeSet<>();
    private long lastTry;

    static boolean on() { return self != null; }
    /** The car asked a route: Start pressed when Maps shows it, within ms. */
    static void arm(Car c, long ms) {
        car = c; until = System.currentTimeMillis() + ms;
        Starter s = self;
        if (s != null) { synchronized (s.seen) { s.seen.clear(); } s.later(1200); s.later(3000); s.later(6000); }
    }
    static void disarm() { until = 0; }

    @Override protected void onServiceConnected() { self = this; }
    @Override public boolean onUnbind(android.content.Intent i) { self = null; return super.onUnbind(i); }
    @Override public void onDestroy() { self = null; super.onDestroy(); }
    @Override public void onInterrupt() { }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (System.currentTimeMillis() > until) return;
        long now = System.currentTimeMillis();
        if (now - lastTry < 250) return;
        lastTry = now;
        tryStart();
    }

    void later(long ms) {
        new android.os.Handler(getMainLooper()).postDelayed(new Runnable() { public void run() {
            if (System.currentTimeMillis() <= until) tryStart();
        } }, ms);
    }

    /** Looks for Start in Maps' windows; pressed: disarmed and said in the log. */
    void tryStart() {
        List<AccessibilityNodeInfo> roots = new ArrayList<>();
        try {
            for (AccessibilityWindowInfo w : getWindows()) {
                AccessibilityNodeInfo r = w.getRoot();
                if (r != null && "com.google.android.apps.maps".contentEquals(r.getPackageName() == null ? "" : r.getPackageName())) roots.add(r);
            }
        } catch (Exception x) { }
        if (roots.isEmpty()) {
            AccessibilityNodeInfo r = getRootInActiveWindow();
            if (r != null && r.getPackageName() != null && "com.google.android.apps.maps".contentEquals(r.getPackageName())) roots.add(r);
        }
        for (AccessibilityNodeInfo r : roots) {
            AccessibilityNodeInfo b = find(r, 0);
            if (b != null && press(b)) {
                disarm();
                say("Start apasat in Google Maps" + (b.getViewIdResourceName() != null ? " (" + shortId(b.getViewIdResourceName()) + ")" : ""));
                return;
            }
        }
    }

    AccessibilityNodeInfo find(AccessibilityNodeInfo n, int depth) {
        if (n == null || depth > 40) return null;
        String id = n.getViewIdResourceName();
        if (id != null && (n.isClickable() || n.getText() != null)) synchronized (seen) { if (seen.size() < 40) seen.add(shortId(id)); }
        if (n.isVisibleToUser() && n.isEnabled()) {
            String t = Listener.plain(n.getText()).trim(), d = Listener.plain(n.getContentDescription()).trim();
            for (String w : WORDS) if (t.equals(w) || d.equals(w)) return n;
            if (id != null && shortId(id).toLowerCase(java.util.Locale.ROOT).matches(".*start.*(button|nav).*|.*(button|nav).*start.*") && n.isClickable()) return n;
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo f = find(n.getChild(i), depth + 1);
            if (f != null) return f;
        }
        return null;
    }

    static boolean press(AccessibilityNodeInfo n) {
        for (AccessibilityNodeInfo p = n; p != null; p = p.getParent())
            if (p.isClickable()) return p.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        return false;
    }

    static String shortId(String id) { int i = id.indexOf(":id/"); return i >= 0 ? id.substring(i + 4) : id; }

    /** Armed time over without a Start: the ids seen (the texts never), for the next version. */
    static String missed() {
        Starter s = self;
        if (s == null) return "pornirea automata nu e activa (Setari, Accesibilitate, Road)";
        synchronized (s.seen) { return s.seen.isEmpty() ? "nicio fereastra Maps vazuta" : "id-uri Maps: " + String.join(" ", s.seen); }
    }

    void say(String s) { Car c = car; if (c != null) c.w(s); }
}
