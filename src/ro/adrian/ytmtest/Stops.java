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
    static class Place { String name, addr = ""; double lat, lon; int m; boolean ahead; int det = -1, tt = -1; }   // (1.8.0: det, tt along the route, s)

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

    // 1.8.0: along the route (Road 0.4.3): the car's route from here to the destination (Routes API, the same key), then
    // the kind or the name looked for along it (Text Search's searchAlongRouteParameters), each with Google's own two
    // drives: here -> the place and the place -> the destination. Their sum less the route's own: the detour.
    static final String ROUTES = "https://routes.googleapis.com/directions/v2:computeRoutes";
    static final String ROUTE_FIELDS = "routes.duration,routes.distanceMeters,routes.polyline.encodedPolyline";
    static final String ALONG_FIELDS = FIELDS + ",routingSummaries";
    /** the text looked for, by kind, and the one type kept (null: the text alone) */
    static final String[][] ALONG = {
        { "fuel", "benzinarie", "gas_station" }, { "food", "restaurant", null }, { "cafe", "cafenea", null },
        { "pharmacy", "farmacie", "pharmacy" }, { "parking", "parcare", "parking" },
    };

    static org.json.JSONObject latLng(double lat, double lon) throws org.json.JSONException {
        return new org.json.JSONObject().put("latitude", lat).put("longitude", lon);
    }
    /** computeRoutes' body: driving, with the traffic, from here to the destination. */
    static String routeBody(double lat, double lon, double dLat, double dLon) throws org.json.JSONException {
        return new org.json.JSONObject()
            .put("origin", new org.json.JSONObject().put("location", new org.json.JSONObject().put("latLng", latLng(lat, lon))))
            .put("destination", new org.json.JSONObject().put("location", new org.json.JSONObject().put("latLng", latLng(dLat, dLon))))
            .put("travelMode", "DRIVE").put("routingPreference", "TRAFFIC_AWARE").put("languageCode", "ro").toString();
    }
    /** "165s" -> 165; -1 if not a duration. */
    static int secs(String d) {
        if (d == null || !d.matches("[0-9]+(\\.[0-9]+)?s")) return -1;
        return (int) Math.round(Double.parseDouble(d.substring(0, d.length() - 1)));
    }
    /** The route: { seconds, encoded polyline }; null if none. */
    static Object[] route(org.json.JSONObject ans) {
        org.json.JSONArray rs = ans == null ? null : ans.optJSONArray("routes");
        org.json.JSONObject r = rs == null ? null : rs.optJSONObject(0);
        if (r == null) return null;
        int t = secs(r.optString("duration", null));
        org.json.JSONObject pl = r.optJSONObject("polyline");
        String enc = pl == null ? "" : pl.optString("encodedPolyline", "");
        if (t < 0 || enc.isEmpty()) return null;
        return new Object[] { t, enc };
    }
    /** Text Search along the route: a kind's text (and its type) or the name typed; null if nothing. */
    static String alongBody(String catKey, String q, double lat, double lon, String poly) throws org.json.JSONException {
        String[] a = null;
        for (String[] x : ALONG) if (x[0].equals(catKey)) a = x;
        String t = a != null ? a[1] : text(q);
        if (t == null) return null;
        org.json.JSONObject b = new org.json.JSONObject().put("textQuery", t).put("pageSize", 20).put("languageCode", "ro").put("regionCode", "RO")
            .put("searchAlongRouteParameters", new org.json.JSONObject().put("polyline", new org.json.JSONObject().put("encodedPolyline", poly)))
            .put("routingParameters", new org.json.JSONObject().put("origin", latLng(lat, lon)).put("travelMode", "DRIVE"));
        if (a != null && a[2] != null) b.put("includedType", a[2]).put("strictTypeFiltering", true);
        return b.toString();
    }
    /**
     * Along the route's answer -> at most MAX places, each with det (the detour, s) and tt (here -> it, s): the ones on
     * the way first (the detour in whole minutes), then the nearest by the drive. routeSec: the route's own drive.
     */
    static List<Place> pickAlong(org.json.JSONObject ans, double lat, double lon, int routeSec, String label) {
        List<Place> all = new ArrayList<>();
        org.json.JSONArray els = ans == null ? null : ans.optJSONArray("places"), rs = ans == null ? null : ans.optJSONArray("routingSummaries");
        if (els == null) return all;
        for (int i = 0; i < els.length(); i++) {
            org.json.JSONObject e = els.optJSONObject(i);
            if (e == null || e.optString("businessStatus", "OPERATIONAL").startsWith("CLOSED")) continue;
            org.json.JSONObject c = e.optJSONObject("location"), dn = e.optJSONObject("displayName");
            double la = c != null ? c.optDouble("latitude") : Double.NaN, lo = c != null ? c.optDouble("longitude") : Double.NaN;
            if (Double.isNaN(la) || Double.isNaN(lo)) continue;
            String n = dn == null ? "" : dn.optString("text", "").trim();
            if (n.isEmpty()) n = label == null ? "Loc" : label;
            Place p = new Place();
            p.name = n.length() > 60 ? n.substring(0, 60) : n;
            p.lat = la; p.lon = lo; p.ahead = true;
            String ad = e.optString("shortFormattedAddress", "").trim();
            p.addr = ad.length() > 80 ? ad.substring(0, 80) : ad;
            p.m = (int) Math.round(dist(lat, lon, la, lo));
            org.json.JSONObject sm = rs == null ? null : rs.optJSONObject(i);
            org.json.JSONArray legs = sm == null ? null : sm.optJSONArray("legs");
            if (legs != null && legs.length() >= 2) {
                int l0 = secs(legs.optJSONObject(0) == null ? null : legs.optJSONObject(0).optString("duration", null));
                int l1 = secs(legs.optJSONObject(1) == null ? null : legs.optJSONObject(1).optString("duration", null));
                if (l0 >= 0 && l1 >= 0) { p.tt = l0; p.det = Math.max(0, l0 + l1 - routeSec); }
                if (l0 >= 0 && legs.optJSONObject(0).has("distanceMeters")) p.m = legs.optJSONObject(0).optInt("distanceMeters", p.m);
            }
            boolean twin = false;
            for (Place o : all) if (o.name.equalsIgnoreCase(p.name) && dist(o.lat, o.lon, la, lo) < 150) { twin = true; break; }
            if (!twin) all.add(p);
        }
        Collections.sort(all, new Comparator<Place>() { public int compare(Place a, Place b) {
            int da = a.det < 0 ? Integer.MAX_VALUE : a.det / 60, db = b.det < 0 ? Integer.MAX_VALUE : b.det / 60;
            if (da != db) return Integer.compare(da, db);
            return Integer.compare(a.tt < 0 ? Integer.MAX_VALUE : a.tt, b.tt < 0 ? Integer.MAX_VALUE : b.tt);
        } });
        return all.size() > MAX ? new ArrayList<>(all.subList(0, MAX)) : all;
    }

    // 1.8.2: "Verifică cheia" (Altele, Opriri pe drum): one small ask to Places and one to Routes, each with Google's reason
    /** One API asked with the key: "OK" or why not, in Romanian (from Google's own error: its reason, else its HTTP code). */
    static String ask(String url, String body, String key, String fields) {
        java.net.HttpURLConnection c = null;
        try {
            c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
            c.setRequestMethod("POST"); c.setDoOutput(true);
            c.setConnectTimeout(10000); c.setReadTimeout(15000);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("X-Goog-Api-Key", key);
            c.setRequestProperty("X-Goog-FieldMask", fields);
            c.getOutputStream().write(body.getBytes("UTF-8"));
            int code = c.getResponseCode();
            if (code == 200) return "OK";
            java.io.InputStream in = c.getErrorStream();
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
            if (in != null) { byte[] buf = new byte[8192]; for (int n; (n = in.read(buf)) > 0 && b.size() < 100000; ) b.write(buf, 0, n); }
            return why(code, b.toString("UTF-8"));
        } catch (java.io.IOException e) {
            return "fara internet sau Google nu raspunde";
        } finally { if (c != null) c.disconnect(); }
    }
    /** Google's error (HTTP code, its JSON) -> what to do, in Romanian. */
    static String why(int code, String body) {
        String reason = "", status = "", msg = "";
        try {
            org.json.JSONObject e = new org.json.JSONObject(body).optJSONObject("error");
            if (e != null) {
                status = e.optString("status", ""); msg = e.optString("message", "");
                org.json.JSONArray ds = e.optJSONArray("details");
                for (int i = 0; ds != null && i < ds.length(); i++) { org.json.JSONObject d = ds.optJSONObject(i); if (d != null && d.has("reason")) reason = d.optString("reason"); }
            }
        } catch (Exception x) { }
        String all = (reason + " " + status + " " + msg).toUpperCase(Locale.ROOT);
        if (all.contains("API_KEY_INVALID") || all.contains("API KEY NOT VALID")) return "cheia nu e buna (verifica ce ai copiat)";
        if (all.contains("SERVICE_DISABLED") || all.contains("HAS NOT BEEN USED") || all.contains("IS DISABLED")) return "API-ul nu e pornit in proiect (Enable in Google Cloud)";
        if (all.contains("API_KEY_SERVICE_BLOCKED") || all.contains("ARE BLOCKED")) return "cheia nu are voie la acest API (API restrictions la cheie)";
        if (all.contains("ANDROID_APP_BLOCKED") || all.contains("IP_ADDRESS_BLOCKED") || all.contains("REFERER_BLOCKED") || all.contains("APPLICATION RESTRICTIONS"))
            return "cheia e restransa la aplicatii sau adrese (Application restrictions: None)";
        if (all.contains("BILLING")) return "proiectul nu are facturarea pornita";
        if (code == 429 || all.contains("RESOURCE_EXHAUSTED")) return "prea multe cereri sau cota depasita";
        return "refuzat de Google (HTTP " + code + (reason.isEmpty() ? status.isEmpty() ? "" : ", " + status : ", " + reason) + ")";
    }
    /** Both checks, near the given place (else Bucharest): {places, routes}. */
    static String[] check(String key, double lat, double lon) throws org.json.JSONException {
        if (Double.isNaN(lat)) { lat = 44.4325; lon = 26.1039; }
        String p = ask(TEXT, new org.json.JSONObject().put("textQuery", "benzinarie").put("pageSize", 1).put("languageCode", "ro")
            .put("locationBias", circle(lat, lon, R_TEXT)).toString(), key, "places.displayName");
        String r = ask(ROUTES, routeBody(lat, lon, lat + 0.02, lon + 0.02), key, "routes.duration");
        return new String[] { p, r };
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
