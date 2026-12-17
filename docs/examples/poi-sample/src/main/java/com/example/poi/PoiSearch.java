package com.example.poi;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * הלוגיקה של אפליקציית הדוגמה: מאגר קטן בזיכרון, ניתוח "מה + איפה" וחיפוש.
 * בלי אנדרואיד (רק org.json), כדי שאפשר לבדוק אותה ב-JUnit.
 * אפליקציה אמיתית תחליף את PLACES במאגר שלה (SQLite וכו') ותשאיר את מבנה התשובה כמו שהוא.
 * כל העסקים, הטלפונים והמספרים כאן מומצאים.
 */
public final class PoiSearch {
    private PoiSearch() { }

    public static final class Place {
        public final long id;
        public final String name, kind, street, number, city, phone, hours;
        public final double lat, lon;

        Place(long id, String name, String kind, String street, String number, String city, String phone, String hours,
              double lat, double lon) {
            this.id = id; this.name = name; this.kind = kind; this.street = street; this.number = number;
            this.city = city; this.phone = phone; this.hours = hours; this.lat = lat; this.lon = lon;
        }

        String address() { return street + " " + number + ", " + city; }
    }

    static final List<Place> PLACES = new ArrayList<>();

    static {
        add(1, "פיצה הדוגמה", "פיצה", "חזון איש", "12", "בני ברק", "03-5550101", "פתוח עד 23:00", 32.0853, 34.8348);
        add(2, "פיצה בדיקה", "פיצה", "חזון איש", "40", "בני ברק", "03-5550102", "פתוח עד 22:00", 32.0821, 34.8361);
        add(3, "מאפיית הניסיון", "מאפיה", "רבי עקיבא", "88", "בני ברק", "03-5550103", "סגור בשבת", 32.0870, 34.8330);
        add(4, "פיצה לדוגמה", "פיצה", "רבי עקיבא", "5", "בני ברק", null, "פתוח עד 00:00", 32.0899, 34.8299);
        add(5, "פיצה מומצאת", "פיצה", "הרצל", "3", "פתח תקווה", "03-5550105", null, 32.0890, 34.8860);
    }

    private static void add(long id, String n, String k, String s, String no, String c, String ph, String h, double la, double lo) {
        PLACES.add(new Place(id, n, k, s, no, c, ph, h, la, lo));
    }

    /** מה המשתמש מחפש ואיפה. where = null אם לא נאמר. */
    public static final class Query {
        public String what, where;
        public boolean exact;
    }

    static String norm(String s) {
        if (s == null) return "";
        return s.replaceAll("[\u0591-\u05C7\"'׳״]", "").replace('-', ' ')
                .replace('ך', 'כ').replace('ם', 'מ').replace('ן', 'נ').replace('ף', 'פ').replace('ץ', 'צ')
                .replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
    }

    /** העוזר שולח hint_what / hint_where כשיש לו ניחוש; בלעדיהם האפליקציה מנתחת בעצמה. */
    public static Query parse(String q, String hintWhat, String hintWhere) {
        Query r = new Query();
        if (hintWhat != null && hintWhat.trim().length() > 0) {
            r.what = hintWhat.trim();
            r.where = hintWhere != null && hintWhere.trim().length() > 0 && !"קרוב".equals(hintWhere.trim()) ? hintWhere.trim() : null;
        } else {
            String s = q == null ? "" : q.trim();
            int i = s.indexOf(" ברחוב ");
            if (i < 0) i = s.indexOf(" ב");
            r.what = i > 0 ? s.substring(0, i).trim() : s;
            r.where = i > 0 ? s.substring(i + 1).trim() : null;
        }
        if (r.where != null) r.where = r.where.replaceFirst("^ב?רחוב\\s+", "").replaceFirst("^ב(?=\\S)", "");
        if (r.what.length() == 0) return null;
        // האם "מה" הוא סוג עסק שאנחנו מכירים
        for (Place p : PLACES) if (norm(p.kind).equals(norm(r.what))) { r.exact = true; break; }
        if (!r.exact) {
            boolean any = false;
            for (Place p : PLACES) if (matches(p, r.what, null)) { any = true; break; }
            if (!any) return null; // לא בתחום שלנו - handled=false
        }
        return r;
    }

    static boolean matches(Place p, String what, String where) {
        String w = norm(what);
        boolean whatOk = norm(p.kind).equals(w) || norm(p.name).contains(w);
        if (!whatOk) return false;
        if (where == null) return true;
        String all = norm(p.street + " " + p.city);
        for (String part : norm(where).split(" ")) {
            String x = part.startsWith("ב") && part.length() > 2 && !all.contains(part) ? part.substring(1) : part;
            if (!all.contains(x)) return false;
        }
        return true;
    }

    public static double distance(double lat1, double lon1, double lat2, double lon2) {
        double r = 6371000, dLat = Math.toRadians(lat2 - lat1), dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * r * Math.asin(Math.sqrt(a));
    }

    /** תשובת search לפי סעיף 5.2 של האפיון. */
    public static JSONObject search(String text, String q, String hintWhat, String hintWhere, final double lat, final double lon,
                                    int offset, int limit, String requestId) throws JSONException {
        limit = Math.max(1, Math.min(50, limit));
        offset = Math.max(0, offset);
        JSONObject res = new JSONObject().put("request_id", requestId == null ? "" : requestId);
        Query parsed = parse(q != null ? q : text, hintWhat, hintWhere);
        if (parsed == null) return res.put("handled", false).put("results", new JSONArray());

        List<Place> found = new ArrayList<>();
        for (Place p : PLACES) if (matches(p, parsed.what, parsed.where)) found.add(p);
        final boolean near = !Double.isNaN(lat) && !Double.isNaN(lon);
        if (near) {
            Collections.sort(found, new Comparator<Place>() {
                @Override public int compare(Place a, Place b) {
                    return Double.compare(distance(lat, lon, a.lat, a.lon), distance(lat, lon, b.lat, b.lon));
                }
            });
        }
        JSONArray arr = new JSONArray();
        for (int i = offset; i < found.size() && i < offset + limit; i++) {
            Place p = found.get(i);
            JSONObject r = new JSONObject()
                    .put("id", "biz/" + p.id)
                    .put("title", p.name)
                    .put("subtitle", p.address())
                    .put("speech", p.name + ", " + p.street + " " + p.number)
                    .put("lat", p.lat).put("lon", p.lon);
            if (p.phone != null) r.put("phone", p.phone);
            if (p.hours != null) r.put("detail", p.hours);
            if (near) r.put("distance_m", (int) distance(lat, lon, p.lat, p.lon));
            arr.put(r);
        }
        boolean more = found.size() > offset + limit;
        String title = parsed.what + (parsed.where != null ? " ב" + parsed.where : "");
        res.put("handled", true)
                .put("confidence", parsed.exact ? 90 : 60)
                .put("title", title)
                .put("total", found.size())
                .put("next_offset", more ? offset + limit : -1)
                .put("results", arr);
        if (offset == 0) {
            res.put("speech", found.isEmpty() ? "לא מצאתי " + title + "."
                    : found.size() == 1 ? "מצאתי מקום אחד." : "מצאתי " + found.size() + " מקומות.");
        }
        return res;
    }

    public static Place get(String id) {
        if (id == null || !id.startsWith("biz/")) return null;
        long n;
        try {
            n = Long.parseLong(id.substring(4));
        } catch (NumberFormatException e) {
            return null;
        }
        for (Place p : PLACES) if (p.id == n) return p;
        return null;
    }

    /** תשובת item לפי סעיף 5.3. null = לא נמצא. */
    public static JSONObject item(String id) throws JSONException {
        Place p = get(id);
        if (p == null) return null;
        JSONArray lines = new JSONArray().put(p.address());
        if (p.hours != null) lines.put(p.hours);
        if (p.phone != null) lines.put("טלפון: " + p.phone);
        JSONObject r = new JSONObject().put("id", id).put("title", p.name).put("lines", lines)
                .put("lat", p.lat).put("lon", p.lon);
        if (p.phone != null) r.put("phone", p.phone);
        return r;
    }

    /** תשובת vocab לפי סעיף 5.4: ביטויים שהעוזר יוסיף לזיהוי הדיבור (עברית, ספרות ורווחים, עד 4 מילים). */
    public static JSONObject vocab(int limit) throws JSONException {
        JSONArray w = new JSONArray();
        List<String> seen = new ArrayList<>();
        for (Place p : PLACES) {
            for (String s : new String[]{p.kind, p.street, p.city, p.name}) {
                String c = s.replaceAll("[^\u05D0-\u05EA0-9 ]", " ").replaceAll("\\s+", " ").trim();
                if (c.length() < 2 || c.split(" ").length > 4 || seen.contains(c)) continue;
                seen.add(c);
                w.put(c);
                if (w.length() >= Math.max(1, Math.min(500, limit))) return new JSONObject().put("phrases", w);
            }
        }
        return new JSONObject().put("phrases", w);
    }
}
