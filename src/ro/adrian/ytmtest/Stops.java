package ro.adrian.ytmtest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * 1.7.0: a stop on the way, asked from the car (Road 0.4.0). The places come from Google Places (the API's new
 * version, places.googleapis.com: Nearby Search for the car's kinds, Text Search for a typed name) around the phone's
 * position, with the user's own key (kept on the phone only); the ones ahead (the way the car goes, else towards the
 * destination) first, the nearest first. The route: Google Maps' own route link, the stop as a waypoint before the
 * destination. Plain Java (no Android) so that it can be tried on a PC.
 */
public class Stops {
    /** the quick kinds of the car's buttons: key, Google's place types, the name of a place without one */
    static final String[][] CATS = {
        { "fuel", "gas_station", "Benzinarie" },
        { "food", "restaurant,fast_food_restaurant", "Restaurant" },
        { "cafe", "cafe,coffee_shop", "Cafenea" },
        { "pharmacy", "pharmacy", "Farmacie" },
        { "parking", "parking", "Parcare" },
    };
    static final String NEARBY = "https://places.googleapis.com/v1/places:searchNearby", TEXT = "https://places.googleapis.com/v1/places:searchText";
    static final String FIELDS = "places.displayName,places.location,places.businessStatus,places.shortFormattedAddress";
    static final int R_CAT = 8000, R_TEXT = 20000, R_DEST = 50000, MAX = 6;

    static String[] cat(String k) { for (String[] c : CATS) if (c[0].equals(k)) return c; return null; }

    /** A typed name, cleaned (no control characters, at most 60); null if too short. */
    static String text(String q) {
        if (q == null) return null;
        String s = q.replaceAll("[\\x00-\\x1f]", " ").trim().replaceAll(" +", " ");
        if (s.length() < 2) return null;
        return s.length() > 60 ? s.substring(0, 60) : s;
    }

    static org.json.JSONObject circle(double lat, double lon, int r) throws org.json.JSONException {
        return new org.json.JSONObject().put("circle", new org.json.JSONObject()
            .put("center", new org.json.JSONObject().put("latitude", lat).put("longitude", lon)).put("radius", (double) r));
    }

    /** The request: { url, body } for a kind's places, or the ones named like the text, around lat, lon; null if nothing. */
    static String[] request(String catKey, String q, double lat, double lon) throws org.json.JSONException { return request(catKey, q, lat, lon, false); }
    /** 1.7.3: dest: a destination typed in the car (Road 0.4.2): the text alone, searched wider (50 km). */
    static String[] request(String catKey, String q, double lat, double lon, boolean dest) throws org.json.JSONException {
        String[] c = dest ? null : cat(catKey);
        if (c != null) {
            org.json.JSONArray types = new org.json.JSONArray();
            for (String t : c[1].split(",")) types.put(t);
            return new String[] { NEARBY, new org.json.JSONObject().put("includedTypes", types).put("maxResultCount", 20)
                .put("rankPreference", "DISTANCE").put("languageCode", "ro").put("regionCode", "RO")
                .put("locationRestriction", circle(lat, lon, R_CAT)).toString() };
        }
        String t = text(q);
        if (t == null) return null;
        return new String[] { TEXT, new org.json.JSONObject().put("textQuery", t).put("pageSize", 20)
            .put("languageCode", "ro").put("regionCode", "RO").put("locationBias", circle(lat, lon, dest ? R_DEST : R_TEXT)).toString() };
    }

    static double dist(double la1, double lo1, double la2, double lo2) {
        double r = 6371000, p1 = Math.toRadians(la1), p2 = Math.toRadians(la2), dp = p2 - p1, dl = Math.toRadians(lo2 - lo1);
        double a = Math.sin(dp / 2) * Math.sin(dp / 2) + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return 2 * r * Math.asin(Math.min(1, Math.sqrt(a)));
    }
    static double bearing(double la1, double lo1, double la2, double lo2) {
        double p1 = Math.toRadians(la1), p2 = Math.toRadians(la2), dl = Math.toRadians(lo2 - lo1);
        double y = Math.sin(dl) * Math.cos(p2), x = Math.cos(p1) * Math.sin(p2) - Math.sin(p1) * Math.cos(p2) * Math.cos(dl);
        return (Math.toDegrees(Math.atan2(y, x)) + 360) % 360;
    }
    static double turn(double a, double b) { double d = Math.abs(a - b) % 360; return d > 180 ? 360 - d : d; }

    /** One place: its name, where, how far (m), whether it is ahead. */
    static class Place { String name, addr = ""; double lat, lon; int m; boolean ahead; }

    /**
     * Google Places' answer -> at most MAX places: the ones ahead first (heading: the way the car goes in degrees, else NaN),
     * each the nearest first; the same name and place once. label: the name of one without a name.
     */
    static List<Place> pick(org.json.JSONObject ans, double lat, double lon, double heading, String label) { return pick(ans, lat, lon, heading, label, false); }
    /** 1.7.3: keep: Google's own order (a destination: the best match first, not the nearest). */
    static List<Place> pick(org.json.JSONObject ans, double lat, double lon, double heading, String label, boolean keep) {
        List<Place> all = new ArrayList<>();
        org.json.JSONArray els = ans == null ? null : ans.optJSONArray("places");
        if (els == null) return all;
        for (int i = 0; i < els.length(); i++) {
            org.json.JSONObject e = els.optJSONObject(i);
            if (e == null) continue;
            String bs = e.optString("businessStatus", "OPERATIONAL");
            if (bs.startsWith("CLOSED")) continue;   // (closed for good, or for now)
            org.json.JSONObject c = e.optJSONObject("location"), dn = e.optJSONObject("displayName");
            double la = c != null ? c.optDouble("latitude") : Double.NaN, lo = c != null ? c.optDouble("longitude") : Double.NaN;
            if (Double.isNaN(la) || Double.isNaN(lo)) continue;
            String n = dn == null ? "" : dn.optString("text", "");
            if (n.trim().isEmpty()) n = label == null ? "Loc" : label;
            Place p = new Place();
            p.name = n.trim().length() > 60 ? n.trim().substring(0, 60) : n.trim();
            p.lat = la; p.lon = lo;
            String ad = e.optString("shortFormattedAddress", "").trim();
            p.addr = ad.length() > 80 ? ad.substring(0, 80) : ad;
            p.m = (int) Math.round(dist(lat, lon, la, lo));
            p.ahead = Double.isNaN(heading) || p.m < 700 || turn(heading, bearing(lat, lon, la, lo)) <= 75;
            boolean twin = false;
            for (Place q : all) if (q.name.equalsIgnoreCase(p.name) && dist(q.lat, q.lon, la, lo) < 150) { twin = true; if (p.m < q.m) { q.lat = la; q.lon = lo; q.m = p.m; q.ahead = p.ahead; } break; }
            if (!twin) all.add(p);
        }
        if (!keep) Collections.sort(all, new Comparator<Place>() { public int compare(Place a, Place b) {
            if (a.ahead != b.ahead) return a.ahead ? -1 : 1;
            return Integer.compare(a.m, b.m);
        } });
        return all.size() > MAX ? new ArrayList<>(all.subList(0, MAX)) : all;
    }

    /**
     * Google Maps' route link (Maps URLs, dir_action=navigate: the navigation started): to the stop, then on to the
     * destination (none: to the stop alone), driving. 1.7.1: also the place buttons' route: google.navigation: only
     * opened the map, with Android Auto on, without a route.
     */
    static String mapsUrl(double sLat, double sLon, double[] dest) {
        String stop = String.format(Locale.ROOT, "%.6f,%.6f", sLat, sLon);
        if (dest == null) return "https://www.google.com/maps/dir/?api=1&destination=" + stop + "&travelmode=driving&dir_action=navigate";
        return "https://www.google.com/maps/dir/?api=1&destination=" + String.format(Locale.ROOT, "%.6f,%.6f", dest[0], dest[1])
            + "&waypoints=" + stop + "&travelmode=driving&dir_action=navigate";
    }
}
