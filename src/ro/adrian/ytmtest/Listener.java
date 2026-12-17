package ro.adrian.ytmtest;

import android.app.Notification;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Being an enabled notification listener lets the app read the active media sessions (YouTube Music's).
 * 0.8: it also keeps the last WhatsApp messages from the family (the names saved in "Familie"), for the car's screen.
 * Only kept in memory, only those names, only the sender, the text and the time; nothing is written anywhere.
 */
public class Listener extends NotificationListenerService {
    /** {sender, text, time ms}, newest first. */
    static final List<String[]> MSGS = new ArrayList<>();
    static volatile int changes = 0;

    static boolean family(android.content.Context c, String title) {
        String names = c.getSharedPreferences("ytm", MODE_PRIVATE).getString("family", "");
        String t = title.toLowerCase(Locale.ROOT);
        for (String n : names.split(",")) {
            n = n.trim().toLowerCase(Locale.ROOT);
            if (n.length() >= 2 && t.contains(n)) return true;
        }
        return false;
    }

    // ---------------- 1.7.2: the route in Google Maps or Waze (Road 0.4.1's X) ----------------
    static volatile Listener self;
    @Override public void onListenerConnected() { self = this; }
    @Override public void onListenerDisconnected() { if (self == this) self = null; }

    static final String MAPS = "com.google.android.apps.maps", WAZE = "com.waze";

    static String plain(CharSequence t) {
        return t == null ? "" : java.text.Normalizer.normalize(t.toString().toLowerCase(Locale.ROOT), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }
    /** The notification's button that ends the route ("Ieșire", "Exit navigation", "Oprește", "Stop"...), or null. */
    static Notification.Action exitAction(Notification n) {
        if (n.actions == null) return null;
        for (String re : new String[] { ".*(exit|iesi|inchide|termin|anuleaza).*", ".*(opri|stop|end).*" })
            for (Notification.Action a : n.actions) {
                String t = a == null ? "" : plain(a.title);
                if (a != null && a.actionIntent != null && t.matches(re) && !t.matches(".*(sunet|voce|sound|voice|mute|audio).*")) return a;
            }
        return null;
    }
    /** The navigation notification of Google Maps or Waze shown now, or null (none, or no access to the notifications). */
    static StatusBarNotification navNote() {
        Listener l = self;
        if (l == null) return null;
        StatusBarNotification[] all;
        try { all = l.getActiveNotifications(); } catch (Exception e) { return null; }
        if (all == null) return null;
        for (StatusBarNotification s : all) {
            String p = s.getPackageName();
            if (!MAPS.equals(p) && !WAZE.equals(p)) continue;
            Notification n = s.getNotification();
            if (Notification.CATEGORY_NAVIGATION.equals(n.category) || ((n.flags & Notification.FLAG_ONGOING_EVENT) != 0 && exitAction(n) != null)) return s;
        }
        return null;
    }
    /** Ends the route with the notification's own button: null when pressed, else why not. */
    static String navExit() {
        StatusBarNotification s = navNote();
        if (s == null) return self == null ? "fara acces la notificari" : "nicio navigatie in notificari";
        Notification.Action a = exitAction(s.getNotification());
        if (a == null) return "butonul de iesire negasit";
        try { a.actionIntent.send(); return null; } catch (Exception e) { return "butonul de iesire nu a mers"; }
    }

    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        try {
            String p = sbn.getPackageName();
            if (!"com.whatsapp".equals(p) && !"com.whatsapp.w4b".equals(p)) return;
            Notification n = sbn.getNotification();
            if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
            Bundle x = n.extras;
            CharSequence title = x.getCharSequence(Notification.EXTRA_TITLE), text = x.getCharSequence(Notification.EXTRA_TEXT);
            if (title == null || text == null) return;
            String f = title.toString(), t = text.toString();
            if (!family(this, f)) return;
            synchronized (MSGS) {
                for (String[] m : MSGS) if (m[0].equals(f) && m[1].equals(t)) return;   // the same notification again
                MSGS.add(0, new String[] { f, t, String.valueOf(sbn.getPostTime()) });
                while (MSGS.size() > 10) MSGS.remove(MSGS.size() - 1);
                changes++;
            }
        } catch (Exception e) { /* a notification we cannot read */ }
    }
}
