package ro.adrian.ytmtest;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 1.6: one chart from three radio stations' public pages: Kiss FM's Kiss Top 40, ProFM's The Official 40 (artist and title
 * only: looked for in YouTube Music) and Radio ZU's Most Wanted (each song with its YouTube video). No Android here: tested
 * on the PC.
 */
class Charts {
    static final String ZU = "https://radiozu.ro/mostwanted?page=", PROFM = "https://www.profm.ro/the-official-40", KISS = "https://www.kissfm.ro/kisstop40";
    static final int ZU_PAGES = 8;   // read until a page without songs (4 pages now)

    static List<String> zuIds(String html) {
        LinkedHashSet<String> o = new LinkedHashSet<>();
        Matcher m = Pattern.compile("youtube(?:-nocookie)?\\.com/embed/([A-Za-z0-9_-]{11})(?![A-Za-z0-9_-])").matcher(html);
        while (m.find()) o.add(m.group(1));
        return new ArrayList<>(o);
    }

    /** {artist, title}, in the chart's order */
    static List<String[]> profm(String html) {
        return songs(html, "chart-item-song-artist\">(.*?)</h2>.*?chart-item-song-title\">(.*?)</h3>", 1, 2);
    }
    /** (its "Hit2Be" songs have no place in the chart: left out) */
    static List<String[]> kiss(String html) {
        return songs(html, "top-item-count\">\\s*\\d+\\s*</h4>.*?<h2[^>]*>(.*?)</h2>\\s*<h3[^>]*>(.*?)</h3>", 2, 1);
    }
    /** 1.19.0: Shazam's Top 50 for Bucharest (its CSV: a date line, "Rank,Artist,Title", then quoted rows) */
    static final String SHAZAM_BUC = "https://www.shazam.com/services/charts/csv/city/romania/bucharest";
    static List<String[]> shazam(String csv) {
        List<String[]> o = new ArrayList<>();
        for (String line : csv.split("\\r?\\n")) {
            List<String> f = new ArrayList<>();
            StringBuilder b = new StringBuilder();
            boolean q = false;
            for (int i = 0; i < line.length(); i++) {
                char c = line.charAt(i);
                if (c == '"') { if (q && i + 1 < line.length() && line.charAt(i + 1) == '"') { b.append('"'); i++; } else q = !q; }
                else if (c == ',' && !q) { f.add(b.toString()); b.setLength(0); }
                else b.append(c);
            }
            f.add(b.toString());
            if (f.size() >= 3 && f.get(0).trim().matches("\\d+") && !f.get(1).trim().isEmpty() && !f.get(2).trim().isEmpty())
                o.add(new String[] { f.get(1).trim(), f.get(2).trim() });
            if (o.size() >= 50) break;
        }
        return o;
    }
    private static List<String[]> songs(String html, String re, int artist, int title) {
        List<String[]> o = new ArrayList<>();
        Matcher m = Pattern.compile(re, Pattern.DOTALL).matcher(html);
        while (m.find() && o.size() < 40) {
            String a = text(m.group(artist)), t = text(m.group(title));
            if (!a.isEmpty() && !t.isEmpty()) o.add(new String[] { a, t });
        }
        return o;
    }

    static class Song { String artist, title, id; int points, best = 99; final List<String[]> names = new ArrayList<>(); }

    static final int W_KISS = 2, W_ZU = 2, W_PROFM = 1;   // 40%, 40%, 20% of the chart

    /** One chart from several ({artist, title[, video id]}): 40 points for the first place, 1 for the 40th, times the station's weight, added up. */
    static List<Song> merge(List<List<String[]>> charts, List<Integer> weights, int max) {
        List<Song> o = new ArrayList<>();
        for (int k = 0; k < charts.size(); k++) {
            List<String[]> c = charts.get(k);
            java.util.Set<Song> had = new java.util.HashSet<>();
            for (int i = 0; i < c.size() && i < 40; i++) {
                String[] x = c.get(i);
                Song s = null;
                for (Song y : o) { if (had.contains(y)) continue; for (String[] n : y.names) if (same(n, x)) { s = y; break; } if (s != null) break; }
                if (s == null) { s = new Song(); s.artist = x[0]; s.title = x[1]; o.add(s); }
                had.add(s);
                s.names.add(x);
                if (x.length > 2 && s.id == null) s.id = x[2];
                s.points += (40 - i) * weights.get(k);
                s.best = Math.min(s.best, i + 1);
            }
        }
        java.util.Collections.sort(o, new java.util.Comparator<Song>() { public int compare(Song a, Song b) { return a.points != b.points ? b.points - a.points : a.best - b.best; } });
        return o.size() > max ? new ArrayList<>(o.subList(0, max)) : o;
    }

    /** The same song as two stations write it ({artist, title}). */
    static boolean same(String[] x, String[] y) {
        String a = bare(x[1]), b = bare(y[1]);
        if (!(a.equals(b) || a.length() >= 6 && near(a, b) || within(norm(y[1]), a) || within(norm(x[1]), b))) return false;
        return by(x[0], y[0] + " " + y[1]) || by(y[0], x[0] + " " + x[1]);
    }
    /** One of the artists is named in `in`. */
    static boolean by(String artists, String in) {
        String all = norm(in);
        for (String a : artists.split("(?i)\\s(feat|ft)\\.?\\s|\\s*[&,]\\s*|\\sx\\s")) if (within(all, norm(a))) return true;
        return false;
    }

    static String text(String h) {
        h = h.replaceAll("<[^>]*>", "");
        Matcher m = Pattern.compile("&#(x?)([0-9a-fA-F]{1,6});").matcher(h);
        StringBuffer b = new StringBuffer();
        while (m.find()) {
            int c = 32;
            try { c = Integer.parseInt(m.group(2), m.group(1).isEmpty() ? 10 : 16); } catch (NumberFormatException e) { }
            m.appendReplacement(b, Matcher.quoteReplacement(Character.isValidCodePoint(c) ? new String(Character.toChars(c)) : " "));
        }
        m.appendTail(b);
        return b.toString().replace("&quot;", "\"").replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ").replace("&lpar;", "(").replace("&rpar;", ")").replace("&comma;", ",").replace("&period;", ".").replace("&excl;", "!").replace("&quest;", "?").replace("&amp;", "&").replaceAll("&[A-Za-z]{2,12};", " ").replaceAll("\\s+", " ").trim();
    }

    static String norm(String t) {
        return java.text.Normalizer.normalize(t, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }
    /** "TOTUL PE NIMIC feat. Smiley", "SO EASY (DJ DARK REMIX)": the song's own name */
    static String bare(String t) {
        String s = norm(t.replaceAll("\\([^)]*\\)|\\[[^\\]]*\\]", " ").replaceAll("(?i)\\s(feat|ft)\\.?\\s.*$", ""));
        return s.isEmpty() ? norm(t) : s;
    }
    static boolean within(String all, String part) { return !part.isEmpty() && (" " + all + " ").contains(" " + part + " "); }

    static String query(String artist, String title) { return artist.replaceAll("(?i)\\s(feat|ft)\\.?\\s", " ") + " " + title; }

    /** The song among the results {id, title, artist}: one of its artists and its name (one letter may differ); else null. */
    static String pick(List<String[]> got, String artist, String title) {
        for (int pass = 0; pass < 3; pass++)
            for (String[] x : got) {
                if (!by(artist, x[2] + " " + x[1])) continue;
                String n = bare(x[1]), t = bare(title);
                if (pass == 0 ? norm(x[1]).equals(norm(title)) : pass == 1 ? n.equals(t) || within(norm(x[1]), t) : t.length() >= 8 && near(n, t)) return x[0];
            }
        return null;
    }

    /** At most one letter added, missing or changed. */
    static boolean near(String a, String b) {
        if (Math.abs(a.length() - b.length()) > 1) return false;
        int i = 0, j = a.length(), k = b.length();
        while (i < j && i < k && a.charAt(i) == b.charAt(i)) i++;
        while (j > i && k > i && a.charAt(j - 1) == b.charAt(k - 1)) { j--; k--; }
        return j - i <= 1 && k - i <= 1;
    }

    /** YouTube makes a list of its own from these songs (at most 50): its id, so that the next song follows; null if not. */
    static String tempList(List<String> ids) throws Exception {
        StringBuilder u = new StringBuilder("https://www.youtube.com/watch_videos?video_ids=");
        for (int i = 0; i < ids.size() && i < 50; i++) u.append(i == 0 ? "" : ",").append(ids.get(i));
        java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(u.toString()).openConnection();
        try {
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36");
            c.getResponseCode();
            String to = c.getHeaderField("Location");
            Matcher m = Pattern.compile("[?&]list=([A-Za-z0-9_-]{12,64})").matcher(to == null ? "" : to);
            return m.find() ? m.group(1) : null;
        } finally { c.disconnect(); }
    }
}
