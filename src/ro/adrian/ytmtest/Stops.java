package ro.adrian.ytmtest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * 1.7.0: a stop on the way, asked from the car (Road 0.4.0). The places come from OpenStreetMap (Overpass: free, no
 * key, no account) around the phone's position; the ones ahead (the way the car goes, else towards the destination)
 * first, the nearest first. The route: Google Maps' own route link, the stop as a waypoint before the destination.
 * Plain Java (no Android) so that it can be tried on a PC.
 */
public class Stops {
    /** the quick categories of the car's buttons: key, the OSM tags, the name of a place without one */
    static final String[][] CATS = {
        { "fuel", "[amenity=fuel]", "Benzinarie" },
        { "food", "[amenity~\"^(fast_food|restaurant)$\"]", "Restaurant" },
        { "cafe", "[amenity=cafe]", "Cafenea" },
        { "pharmacy", "[amenity=pharmacy]", "Farmacie" },
        { "parking", "[amenity=parking]", "Parcare" },
    };
    static final String[] SERVERS = { "https://overpass-api.de/api/interpreter", "https://overpass.kumi.systems/api/interpreter" };
    static final int R_CAT = 8000, R_TEXT = 20000, MAX = 6;

    static String[] cat(String k) { for (String[] c : CATS) if (c[0].equals(k)) return c; return null; }

    /** A typed name as a regular expression OSM's names match with or without the Romanian letters; null if nothing. */
    static String pattern(String q) {
        if (q == null) return null;
        String s = java.text.Normalizer.normalize(q.toLowerCase(Locale.ROOT), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        s = s.replaceAll("[^a-z0-9 ]", " ").trim().replaceAll(" +", " ");
        if (s.length() < 2) return null;
        if (s.length() > 40) s = s.substring(0, 40);
        StringBuilder b = new StringBuilder();
        for (char ch : s.toCharArray()) {
            switch (ch) {
                case 'a': b.append("(a|ă|â|Ă|Â)"); break;
                case 'i': b.append("(i|î|Î)"); break;
                case 's': b.append("(s|ș|ş|Ș|Ş)"); break;
                case 't': b.append("(t|ț|ţ|Ț|Ţ)"); break;
                case ' ': b.append("[ '-]?"); break;
                default: b.append(ch);
            }
        }
        return b.toString();
    }

    /** The Overpass query: a category's places, or the ones named (or of a brand) like the text, around lat, lon. */
    static String query(String catKey, String text, double lat, double lon) {
        String at = String.format(Locale.ROOT, "%.6f,%.6f", lat, lon);
        StringBuilder q = new StringBuilder("[out:json][timeout:15];(");
        String[] c = cat(catKey);
        if (c != null) q.append("nwr").append(c[1]).append("(around:").append(R_CAT).append(',').append(at).append(");");
        else {
            String p = pattern(text);
            if (p == null) return null;
            for (String tag : new String[] { "name", "brand" })
                q.append("nwr[\"").append(tag).append("\"~\"").append(p).append("\",i](around:").append(R_TEXT).append(',').append(at).append(");");
        }
        return q.append(");out center tags 120;").toString();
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
    static class Place { String name; double lat, lon; int m; boolean ahead; }

    /**
     * Overpass' answer -> at most MAX places: the ones ahead first (heading: the way the car goes in degrees, else NaN),
     * each the nearest first; the same name and place once. label: the name of one without a name.
     */
    static List<Place> pick(org.json.JSONObject ans, double lat, double lon, double heading, String label) {
        List<Place> all = new ArrayList<>();
        org.json.JSONArray els = ans == null ? null : ans.optJSONArray("elements");
        if (els == null) return all;
        for (int i = 0; i < els.length(); i++) {
            org.json.JSONObject e = els.optJSONObject(i);
            if (e == null) continue;
            org.json.JSONObject c = e.optJSONObject("center");
            double la = c != null ? c.optDouble("lat") : e.optDouble("lat"), lo = c != null ? c.optDouble("lon") : e.optDouble("lon");
            if (Double.isNaN(la) || Double.isNaN(lo)) continue;
            org.json.JSONObject t = e.optJSONObject("tags");
            String n = t == null ? "" : t.optString("name", t.optString("brand", ""));
            String br = t == null ? "" : t.optString("brand", "");
            if (!br.isEmpty() && !n.toLowerCase(Locale.ROOT).contains(br.toLowerCase(Locale.ROOT))) n = br + " " + n;
            if (n.trim().isEmpty()) n = label == null ? "Loc" : label;
            Place p = new Place();
            p.name = n.trim().length() > 60 ? n.trim().substring(0, 60) : n.trim();
            p.lat = la; p.lon = lo;
            p.m = (int) Math.round(dist(lat, lon, la, lo));
            p.ahead = Double.isNaN(heading) || p.m < 700 || turn(heading, bearing(lat, lon, la, lo)) <= 75;
            boolean twin = false;
            for (Place q : all) if (q.name.equalsIgnoreCase(p.name) && dist(q.lat, q.lon, la, lo) < 150) { twin = true; if (p.m < q.m) { q.lat = la; q.lon = lo; q.m = p.m; q.ahead = p.ahead; } break; }
            if (!twin) all.add(p);
        }
        Collections.sort(all, new Comparator<Place>() { public int compare(Place a, Place b) {
            if (a.ahead != b.ahead) return a.ahead ? -1 : 1;
            return Integer.compare(a.m, b.m);
        } });
        return all.size() > MAX ? new ArrayList<>(all.subList(0, MAX)) : all;
    }

    /** Google Maps' route link: the stop, then the destination (none: the stop alone), driving, started. */
    static String mapsUrl(double sLat, double sLon, double[] dest) {
        String stop = String.format(Locale.ROOT, "%.6f,%.6f", sLat, sLon);
        if (dest == null) return "google.navigation:q=" + stop + "&mode=d";
        return "https://www.google.com/maps/dir/?api=1&destination=" + String.format(Locale.ROOT, "%.6f,%.6f", dest[0], dest[1])
            + "&waypoints=" + stop + "&travelmode=driving&dir_action=navigate";
    }
}
