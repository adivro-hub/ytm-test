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
