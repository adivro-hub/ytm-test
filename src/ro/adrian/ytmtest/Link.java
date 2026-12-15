package ro.adrian.ytmtest;

import android.app.Activity;
import android.content.Context;
import android.net.Uri;
import android.os.Bundle;

/**
 * 1.1: the Claude relay from a QR code on the PC (Road's tools/claude-start.ps1): road://claude?s=<address>&t=<token>.
 * Opened by the camera, shared to Road or pasted in the app; asked first, since any app can open such a link.
 * The token waits in the app's private settings until the car has it, then it is deleted; never logged.
 */
public class Link extends Activity {
    /** {address, token} or null */
    static String[] parse(String s) {
        try {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("road://claude\\?\\S+").matcher(s == null ? "" : s);
            if (!m.find()) return null;
            Uri u = Uri.parse(m.group());
            return valid(u.getQueryParameter("s"), u.getQueryParameter("t"));
        } catch (Exception e) { return null; }
    }

    static String[] valid(String server, String token) {
        if (server == null || token == null) return null;
        server = server.replaceAll("\\s+", "");
        token = token.replaceAll("\\s+", "");
        Uri u = Uri.parse(server);
        boolean ok = "https".equals(u.getScheme()) && u.getHost() != null && u.getUserInfo() == null && server.length() <= 300 && token.length() >= 24 && token.length() <= 300;
        return ok ? new String[] { server, token } : null;
    }

    /** the PC's short name, out of the address */
    static String host(Context c) {
        String h = Uri.parse(Car.prefs(c).getString("relay", "")).getHost();
        return h == null ? "" : h.split("\\.")[0];
    }

    static void ask(final Activity a, final String[] r, final Runnable then) {
        final boolean[] yes = { false };
        Ui.sheet(a, "Conectezi Claude la PC?", Uri.parse(r[0]).getAuthority() + "\n\nMașina va citi de aici sesiunile tale Claude și îi va trimite mesajele tale. Acceptă doar dacă ai scanat codul de pe PC-ul tău.", (b, d) -> {
            Ui.button(b, "Conectează", Ui.BLUE, Ui.TEXT, () -> { yes[0] = true; d.dismiss(); });
            Ui.button(b, "Renunță", Ui.GREY, Ui.TEXT, d::dismiss);
        }).setOnDismissListener(x -> {
            if (yes[0]) {
                Car.prefs(a).edit().putString("relay", r[0]).putString("relayWait", r[1]).apply();
                Car c = Car.self;
                Ui.toast(a, c != null && c.relayFlush() ? "Trimis la mașină" : "Salvat: ajunge în mașină când se conectează");
            }
            then.run();
        });
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        String[] r = parse(getIntent() == null ? null : getIntent().getDataString());
        if (r == null) { Ui.toast(this, "Codul nu e de la PC-ul cu Claude"); finish(); return; }
        ask(this, r, this::finish);
    }
}
