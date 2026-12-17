package ro.adrian.ytmtest;

import java.util.Locale;

/**
 * 1.10.0: the weather where the phone is, for the car (Road 0.4.5): Open-Meteo (free, no key), asked at most every
 * 15 minutes while the car is linked, the place rounded to about 1 km. Sent in the state as
 * {"wx": {"t": °C, "c": WMO code, "day": bool, "r": "19:00" (rain or snow due within 3 h), "at": ms}}; never logged
 * with the place. Plain Java (no Android) but for state(), so that it can be tried on a PC.
 */
public class Wx {
    static volatile org.json.JSONObject last;
    static volatile long at, tried;
    static volatile double lat = Double.NaN, lon = Double.NaN;
    static volatile boolean busy;

    static String url(double la, double lo) {
        return String.format(Locale.ROOT, "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f"
            + "&current=temperature_2m,weather_code,is_day&hourly=precipitation_probability,weather_code&forecast_hours=4&timezone=auto", la, lo);
    }

    static boolean wet(int code) { return code >= 51 && code <= 99 && !(code >= 45 && code <= 48); }

    /** Open-Meteo's answer -> the car's {t, c, day, r?}; null if not readable. */
    static org.json.JSONObject parse(String body) {
        try {
            org.json.JSONObject j = new org.json.JSONObject(body), cur = j.getJSONObject("current");
            double t = cur.getDouble("temperature_2m");
            int c = cur.getInt("weather_code");
            org.json.JSONObject out = new org.json.JSONObject().put("t", Math.round(t * 10) / 10.0).put("c", c).put("day", cur.optInt("is_day", 1) == 1);
            if (!wet(c)) {
                org.json.JSONObject h = j.optJSONObject("hourly");
                org.json.JSONArray tm = h == null ? null : h.optJSONArray("time"), pp = h == null ? null : h.optJSONArray("precipitation_probability"), wc = h == null ? null : h.optJSONArray("weather_code");
                String now = cur.optString("time", "");
                for (int i = 0; tm != null && i < tm.length(); i++) {
                    String ti = tm.optString(i, "");
                    if (ti.compareTo(now) <= 0) continue;   // (the hours after now; local times, timezone=auto)
                    int code = wc == null ? 0 : wc.optInt(i, 0), p = pp == null ? 0 : pp.optInt(i, 0);
                    if (wet(code) && p >= 40) {
                        out.put("r", ti.length() >= 16 ? ti.substring(11, 16) : ti);
                        out.put("rc", code);
                        break;
                    }
                }
            }
            return out;
        } catch (Exception e) { return null; }
    }

    /** The last weather (fresh: at most 2 h old) for the state, and a new one asked when due. */
    static org.json.JSONObject state(final Car car) {
        long now = System.currentTimeMillis();
        if (!busy && now - tried > (last == null ? 60000 : 15 * 60000)) {
            busy = true; tried = now;
            new Thread(new Runnable() { public void run() {
                try {
                    android.location.Location me = car.here();
                    if (me == null) return;
                    String b = Car.http("GET", url(me.getLatitude(), me.getLongitude()), null);
                    org.json.JSONObject w = parse(b);
                    if (w != null) { last = w; at = System.currentTimeMillis(); lat = me.getLatitude(); lon = me.getLongitude(); }
                } catch (Exception e) { car.w("! vremea: " + e.getClass().getSimpleName()); }
                finally { busy = false; }
            } }).start();
        }
        org.json.JSONObject w = last;
        if (w == null || now - at > 2 * 3600000L) return null;
        try { return new org.json.JSONObject(w.toString()).put("at", at); } catch (Exception e) { return null; }
    }
}
