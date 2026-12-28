package il.ozerishi;

import android.content.ContentProviderClient;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Bundle;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

/**
 * חיפוש באפליקציות של מפתחים אחרים (נקודות עניין, ספרי טלפונים...). החוזה: docs/assistant-app-integration.md, גרסה 1.
 * <ul>
 * <li>אפליקציה תומכת מצהירה על Provider עם intent-filter לפעולה {@link #ACTION_PROVIDER}. מוצאים אותה ב-
 *     queryIntentContentProviders (API 19), בלי לפנות אליה.</li>
 * <li>הפנייה: ContentProviderClient.call (unstable - קריסה של האפליקציה לא מפילה את העוזר), עם זמן קצוב.</li>
 * <li>התשובה: Bundle עם ok, api, json (אובייקט JSON כמחרוזת), error, message.</li>
 * <li>פתיחת פריט: {@link #ACTION_OPEN} עם id, רק ל-Activity מיוצא של אותה חבילה.</li>
 * </ul>
 * המצב (אילו אפליקציות אושרו, ה-info האחרון, שליחת מיקום) - בקובץ apps.json בתיקייה הפרטית, לא בהעדפות:
 * זה מצב של המכשיר (אילו אפליקציות מותקנות), לא הגדרה לגיבוי.
 * נקרא מתהליכון העוזר או מתהליכון משלו - לא מהממשק.
 */
final class AppSearch {
    private AppSearch() { }

    static final String ACTION_PROVIDER = "il.ozerishi.action.ASSISTANT_PROVIDER";
    static final String ACTION_OPEN = "il.ozerishi.action.OPEN_ITEM";
    static final int API = 1;
    /** כמה מחכים לחיפוש (כולל עליית התהליך של האפליקציה במכשיר חלש). */
    static final long SEARCH_MS = 2500;
    /**
     * הפעלה קרה: האפליקציה עוד לא רצה, ובטלפון איטי עליית התהליך לוקחת יותר מ-2.5 שניות
     * (יומן 20.12.2026: הבקשה הראשונה אחרי פתיחה - "לא ענתה בזמן", השנייה הצליחה).
     */
    static final long COLD_MS = 8000;
    /** מתי כל אפליקציה ענתה לאחרונה (חבילה -> זמן). */
    private static final Map<String, Long> answeredAt = new java.util.HashMap<>();

    /** האפליקציה לא ענתה בדקות האחרונות - כנראה התהליך שלה לא רץ. */
    static boolean cold(String pkg) {
        synchronized (answeredAt) {
            Long t = answeredAt.get(pkg);
            return t == null || System.currentTimeMillis() - t > 5 * 60 * 1000L;
        }
    }

    /**
     * "השכמה" של האפליקציות הפעילות שלא ענו לאחרונה: פתיחת ה-Provider מעלה את התהליך שלהן, בזמן שהמשתמש עוד מדבר.
     * 20.12.2026: כש"נקודות עניין" לא פתוחה ברקע, הבקשה הראשונה נכשלה ב"לא ענתה בזמן". ברקע, בלי לחכות.
     */
    static void warm(final Context c) {
        final List<App> l = new ArrayList<>();
        for (App a : cached(c)) if (a.on() && a.authority != null && cold(a.pkg) && !warming(a.pkg)) l.add(a);
        for (final App a : l) {
            POOL.submit(new Runnable() {
                @Override public void run() {
                    long t0 = System.currentTimeMillis();
                    ContentProviderClient cl = null;
                    try {
                        cl = c.getContentResolver().acquireUnstableContentProviderClient(a.authority);
                        if (cl != null) answered(a.pkg);
                    } catch (Throwable ignored) {
                    } finally {
                        if (cl != null) {
                            try {
                                cl.release();
                            } catch (Throwable ignored) {
                            }
                        }
                        synchronized (answeredAt) {
                            warmingSince.remove(a.pkg);
                        }
                    }
                    Files.log("אפליקציות חיצוניות: הוער " + a.pkg + " ב-" + (System.currentTimeMillis() - t0) + "ms");
                }
            });
        }
    }

    private static final Map<String, Long> warmingSince = new java.util.HashMap<>();

    private static boolean warming(String pkg) {
        synchronized (answeredAt) {
            Long t = warmingSince.get(pkg);
            if (t != null && System.currentTimeMillis() - t < 30000) return true;
            warmingSince.put(pkg, System.currentTimeMillis());
            return false;
        }
    }

    private static void answered(String pkg) {
        synchronized (answeredAt) {
            answeredAt.put(pkg, System.currentTimeMillis());
        }
    }
    static final long INFO_MS = 3000;
    static final long ITEM_MS = 2000;
    static final long VOCAB_MS = 3000;
    /** מגבלת קריאות לאפליקציה (סעיף 8). */
    static final int PER_MINUTE = 30;
    static final int MAX_RESULTS = 50;
    /** גודל תשובה מקסימלי שמקבלים (תווים). */
    static final int MAX_JSON = 200_000;
    static final long VOCAB_EVERY_MS = 24 * 60 * 60 * 1000L;
    static final int VOCAB_PER_APP = 500, VOCAB_TOTAL = 1500;

    /** מצב אפליקציה בעוזר. */
    static final String ON = "on", OFF = "off", NEW = "new", ASKED = "asked";

    // ---------- מבנים ----------

    /** אפליקציה תומכת, עם מה שהצהירה ב-info. */
    static final class App {
        String pkg, authority, name = "", version = "";
        long versionCode;
        int api = 1;
        final List<String> domains = new ArrayList<>(), triggers = new ArrayList<>(), examples = new ArrayList<>();
        boolean wantsLocation, hasItem, hasVocab, needsConsent;
        /** on / off / new / asked - ראו למעלה. */
        String state = NEW;
        /** המשתמש אישר לשלוח לה את המיקום. */
        boolean location;
        /** info נכשל - יש רק שם מהמערכת. */
        boolean broken;

        boolean on() { return ON.equals(state) && !broken; }

        JSONObject toJson() {
            JSONObject o = new JSONObject();
            try {
                o.put("pkg", pkg).put("authority", authority).put("name", name).put("version", version)
                        .put("versionCode", versionCode).put("api", api)
                        .put("domains", new JSONArray(domains)).put("triggers", new JSONArray(triggers))
                        .put("examples", new JSONArray(examples))
                        .put("wants_location", wantsLocation).put("has_item", hasItem).put("has_vocab", hasVocab)
                        .put("needs_consent", needsConsent).put("state", state).put("location", location).put("broken", broken);
            } catch (Throwable ignored) {
            }
            return o;
        }

        static App fromJson(JSONObject o) {
            App a = new App();
            a.pkg = o.optString("pkg", null);
            a.authority = o.optString("authority", null);
            a.versionCode = o.optLong("versionCode");
            a.state = o.optString("state", NEW);
            a.location = o.optBoolean("location");
            a.broken = o.optBoolean("broken");
            a.readInfo(o);
            return a;
        }

        /** שדות ה-info (סעיף 5.1). שדה לא תקין - מתעלמים ממנו. */
        void readInfo(JSONObject o) {
            String n = clip(o.optString("name", null), 40);
            if (n != null) name = n;
            String v = clip(o.optString("version", null), 30);
            if (v != null) version = v;
            api = o.optInt("api", api);
            strings(o.optJSONArray("domains"), domains, 10, 20);
            strings(o.optJSONArray("triggers"), triggers, 20, 40);
            strings(o.optJSONArray("examples"), examples, 5, 100);
            wantsLocation = o.optBoolean("wants_location");
            hasItem = o.optBoolean("has_item");
            hasVocab = o.optBoolean("has_vocab");
            needsConsent = o.optBoolean("needs_consent");
        }
    }

    /** תוצאה אחת. */
    static final class Hit {
        String id, title, subtitle, detail, speech, phone, open;
        int distance = -1;
        double lat = Double.NaN, lon = Double.NaN;

        boolean hasPlace() { return !Double.isNaN(lat) && !Double.isNaN(lon); }
    }

    /** תשובה לחיפוש. */
    static final class Answer {
        App app;
        boolean ok, handled;
        String error, message;
        int confidence = 50;
        String title, speech, consent, answer;
        int total = -1, nextOffset = -1;
        final List<Hit> results = new ArrayList<>();
        /** item: שורות להצגה. */
        final List<String> lines = new ArrayList<>();
        /** ה-json כפי שהגיע, גרסת הממשק, וכמה זמן לקח. */
        JSONObject raw;
        int api;
        long ms;

        boolean found() { return ok && handled && !results.isEmpty(); }
    }

    // ---------- טקסט (נבדק ב-AppSearchTest) ----------

    /** להשוואה: בלי ניקוד וגרשיים, מקף = רווח, אותיות סופיות כרגילות, רווח אחד. */
    static String norm(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '\u0591' && c <= '\u05C7') continue; // ניקוד וטעמים
            switch (c) {
                case '\'': case '"': case '\u05F3': case '\u05F4': case '\u2019': case '\u201D': case '\u201C': case '`':
                    continue;
                case '-': case '\u05BE': case '_': case ',': case '.': case '?': case '!': case ':': case ';':
                    b.append(' ');
                    continue;
                case 'ך': b.append('כ'); continue;
                case 'ם': b.append('מ'); continue;
                case 'ן': b.append('נ'); continue;
                case 'ף': b.append('פ'); continue;
                case 'ץ': b.append('צ'); continue;
                default: b.append(Character.toLowerCase(c));
            }
        }
        return b.toString().trim().replaceAll("\\s+", " ");
    }

    static String[] words(String t) {
        String s = t == null ? "" : t.trim().replace('-', ' ').replaceAll("\\s+", " ");
        return s.length() == 0 ? new String[0] : s.split(" ");
    }

    static String join(String[] w, int from, int to) {
        StringBuilder b = new StringBuilder();
        for (int i = from; i < to && i < w.length; i++) b.append(b.length() > 0 ? " " : "").append(w[i]);
        return b.toString();
    }

    /** כמה מילים בתחילת t שוות (אחרי norm) ל-prefix. 0 = לא מתחיל בו. */
    static int prefixWords(String[] w, String prefix) {
        String p = norm(prefix);
        if (p.length() == 0) return 0;
        int n = p.split(" ").length;
        if (n > w.length) return 0;
        return norm(join(w, 0, n)).equals(p) ? n : 0;
    }

    /** ביטוי הפתיחה הארוך ביותר שהבקשה מתחילה בו, ומה שאחריו. ביטוי של מילה אחת - לא מספיק. null = אין. */
    static String[] matchTrigger(String t, List<String> triggers) {
        String[] w = words(t);
        String best = null;
        int bestN = 0;
        for (String tr : triggers) {
            if (norm(tr).split(" ").length < 2) continue;
            int n = prefixWords(w, tr);
            if (n > bestN) {
                bestN = n;
                best = tr;
            }
        }
        if (best == null) return null;
        return new String[]{best, join(w, bestN, w.length)};
    }

    static final java.util.regex.Pattern ASK_APP = java.util.regex.Pattern.compile(
            "^(חפש|תחפש|חפשי|תחפשי|מצא|תמצא|תמצאי|בדוק|תבדוק|תבדקי|שאל|תשאל|תשאלי)( לי)?( גם)?\\s+(.+)$");

    /**
     * "חפש בנקודות עניין פיצה", "תבדוק ב-X ...", "תשאל את X ...": {החלק שאחרי השם} אם השם הוא name. null = לא.
     * "" = נאמר רק השם ("חפש בנקודות עניין").
     */
    static String matchName(String t, String name) {
        java.util.regex.Matcher m = ASK_APP.matcher(t == null ? "" : t.trim());
        if (!m.find()) return null;
        String[] w = words(m.group(4));
        String[] pre = {"", "ב", "ב ", "את ", "את ה", "ב" + "אפליקציית ", "באפליקציה ", "מ", "אצל "};
        for (String p : pre) {
            int n = prefixWords(w, p + name);
            if (n == 0) continue;
            String rest = join(w, n, w.length);
            rest = rest.replaceFirst("^(את|על|אם|לגבי|מה)\\s+", "");
            return rest.trim();
        }
        return null;
    }

    private static final String[] PLACE_WORDS = {"ברחוב", "בשכונת", "בשדרות", "בשד", "בכיכר", "בכביש", "ליד", "קרוב ל", "באזור", "בסביבת", "בעיר", "במרכז"};

    /** ניחוש: {מה, איפה} לפי מילת מקום ("פיצה ברחוב חזון איש בבני ברק" -> פיצה / רחוב חזון איש בבני ברק). null = אין רמז. */
    static String[] hints(String q) {
        if (q == null) return null;
        String s = " " + q.trim() + " ";
        int at = -1;
        String hit = null;
        for (String p : PLACE_WORDS) {
            int i = s.indexOf(" " + p + (p.endsWith(" ") ? "" : " "));
            if (p.equals("קרוב ל")) i = s.indexOf(" קרוב ל");
            if (i >= 0 && (at < 0 || i < at)) {
                at = i;
                hit = p;
            }
        }
        if (at <= 0) {
            if (s.matches(".* (קרוב אליי|קרוב אלי|לידי|בסביבה|באזור שלי|קרוב|בקרבת מקום) $")) {
                return new String[]{q.trim().replaceFirst("\\s+(קרוב אליי|קרוב אלי|לידי|בסביבה|באזור שלי|קרוב|בקרבת מקום)$", ""), "קרוב"};
            }
            return null;
        }
        String what = s.substring(0, at).trim();
        String where = s.substring(at + 1).trim();
        if (hit.startsWith("ב") && hit.length() > 2) where = where.substring(1); // "ברחוב X" -> "רחוב X"
        if (what.length() == 0 || where.length() == 0) return null;
        return new String[]{what, where};
    }

    /** מספר טלפון בטוח לחיוג: ספרות ו-+ בלבד. כוכבית או סולמית (קודי מערכת) - null. */
    static String safePhone(String p) {
        if (p == null) return null;
        String s = p.replaceAll("[\\s\\-().\u200f\u200e]", "");
        if (!s.matches("^\\+?[0-9]{3,16}$")) return null;
        return s;
    }

    static String distance(int m) {
        if (m < 0) return null;
        if (m < 1000) return m + " מ'";
        if (m < 10000) return String.format(Locale.ROOT, "%.1f ק\"מ", m / 1000.0);
        return (m / 1000) + " ק\"מ";
    }

    /** השורה ברשימה: "2. פיצה X" ומתחת "חזון איש 12 · פתוח עד 23:00 · 350 מ'". */
    static String label(int n, Hit h) {
        StringBuilder b = new StringBuilder();
        b.append(n).append(". ").append(h.title);
        StringBuilder sub = new StringBuilder();
        if (h.subtitle != null) sub.append(h.subtitle);
        if (h.detail != null) sub.append(sub.length() > 0 ? " · " : "").append(h.detail);
        String d = distance(h.distance);
        if (d != null) sub.append(sub.length() > 0 ? " · " : "").append(d);
        if (sub.length() > 0) b.append('\n').append(sub);
        return b.toString();
    }

    static String clip(String s, int max) {
        if (s == null) return null;
        s = s.replaceAll("[\\u0000-\\u0008\\u000b\\u000c\\u000e-\\u001f\\u202a-\\u202e\\u2066-\\u2069]", "").trim();
        if (s.length() == 0) return null;
        return s.length() > max ? s.substring(0, max - 1) + "…" : s;
    }

    private static void strings(JSONArray a, List<String> out, int max, int len) {
        if (a == null) return;
        out.clear();
        for (int i = 0; i < a.length() && out.size() < max; i++) {
            String s = clip(a.optString(i, null), len);
            if (s != null) out.add(s);
        }
    }

    private static double dbl(JSONObject o, String k) {
        if (!o.has(k) || o.isNull(k)) return Double.NaN;
        double d = o.optDouble(k, Double.NaN);
        return Double.isInfinite(d) ? Double.NaN : d;
    }

    /** תוכן ה-json של search או item (סעיפים 5.2, 5.3). שדה חסר או לא תקין - מדלגים עליו, לא נכשלים. */
    static void readAnswer(Answer a, JSONObject o, int limit) {
        a.handled = o.optBoolean("handled", true);
        a.confidence = Math.max(0, Math.min(100, o.optInt("confidence", 50)));
        a.title = clip(o.optString("title", null), 80);
        a.speech = clip(o.optString("speech", null), 400);
        a.answer = clip(o.optString("answer", null), 400);
        a.total = o.optInt("total", -1);
        a.nextOffset = o.optInt("next_offset", -1);
        JSONArray lines = o.optJSONArray("lines");
        if (lines != null) for (int i = 0; i < lines.length() && a.lines.size() < 15; i++) {
            String s = clip(lines.optString(i, null), 200);
            if (s != null) a.lines.add(s);
        }
        JSONArray r = o.optJSONArray("results");
        if (r == null) return;
        for (int i = 0; i < r.length() && a.results.size() < Math.min(limit, MAX_RESULTS); i++) {
            JSONObject x = r.optJSONObject(i);
            if (x == null) continue;
            Hit h = hit(x);
            if (h != null) a.results.add(h);
        }
    }

    static Hit hit(JSONObject x) {
        Hit h = new Hit();
        h.id = x.optString("id", null);
        if (h.id != null && h.id.length() > 200) h.id = null;
        h.title = clip(x.optString("title", null), 60);
        if (h.id == null || h.title == null) return null;
        h.subtitle = clip(x.optString("subtitle", null), 80);
        h.detail = clip(x.optString("detail", null), 80);
        h.speech = clip(x.optString("speech", null), 200);
        h.phone = safePhone(x.optString("phone", null));
        h.open = x.optString("open", null);
        if (h.open != null && (h.open.length() > 2000 || h.open.length() == 0)) h.open = null;
        int d = x.optInt("distance_m", -1);
        h.distance = d >= 0 && d < 50_000_000 ? d : -1;
        double lat = dbl(x, "lat"), lon = dbl(x, "lon");
        if (!Double.isNaN(lat) && !Double.isNaN(lon) && Math.abs(lat) <= 90 && Math.abs(lon) <= 180 && !(lat == 0 && lon == 0)) {
            h.lat = lat;
            h.lon = lon;
        }
        return h;
    }

    /** קודם מי שמצאה תוצאות, אחר כך מי שטיפלה בבקשה, ובתוך כל קבוצה - לפי confidence. */
    static void rank(List<Answer> l) {
        Collections.sort(l, new Comparator<Answer>() {
            @Override public int compare(Answer a, Answer b) {
                int x = score(b) - score(a);
                return x != 0 ? x : b.confidence - a.confidence;
            }

            private int score(Answer a) {
                return a.found() ? 2 : a.ok && a.handled ? 1 : 0;
            }
        });
    }

    /** הודעה בעברית לקוד שגיאה. message מהאפליקציה (בעברית) - עדיפה. */
    static String errorText(String name, String error, String message) {
        if (message != null && message.length() > 0 && message.matches(".*[א-ת].*")) return message;
        String e = error == null ? "" : error;
        switch (e) {
            case "not_ready": return name + " עוד לא מוכנה (אולי צריך להוריד בה נתונים או לפתוח אותה פעם אחת).";
            case "busy": return name + " עסוקה כרגע. כדאי לנסות שוב עוד מעט.";
            case "denied": return name + " לא מאשרת לעוזר לחפש בה. אפשר לשנות את זה בהגדרות שלה.";
            case "consent_required": return name + " מבקשת אישור לפני שהיא עונה.";
            case "unsupported": return "הגרסה של " + name + " לא תומכת בזה.";
            case "bad_request": return name + " לא הבינה את הבקשה.";
            case "not_found": return name + " לא מצאה את הפריט. אולי הוא נמחק.";
            case "timeout": return name + " לא ענתה בזמן.";
            case "rate": return "יותר מדי שאלות ל" + name + " בזמן קצר. כדאי לנסות שוב בעוד דקה.";
            case "gone": return name + " כבר לא מותקנת.";
            default: return "משהו השתבש ב" + name + ".";
        }
    }

    /** הפרמטרים לחיפוש (סעיף 5.2) - JSON, כדי שאפשר לבדוק בלי אנדרואיד. מיקום - רק אם lat אינו NaN. */
    static JSONObject searchArgs(String text, String q, String trigger, String[] hint, double lat, double lon, int acc, long ageS,
                                 int limit, int offset, boolean voice, long deadline, String reqId) throws org.json.JSONException {
        JSONObject o = new JSONObject();
        o.put("api", API).put("text", text).put("q", q).put("limit", Math.max(1, Math.min(MAX_RESULTS, limit)))
                .put("offset", Math.max(0, offset)).put("voice", voice).put("deadline_ms", deadline).put("request_id", reqId);
        if (trigger != null) o.put("trigger", trigger);
        if (hint != null) o.put("hint_what", hint[0]).put("hint_where", hint[1]);
        if (!Double.isNaN(lat) && !Double.isNaN(lon)) {
            o.put("lat", lat).put("lon", lon);
            if (acc > 0) o.put("accuracy_m", acc);
            if (ageS >= 0) o.put("location_age_s", (int) Math.min(Integer.MAX_VALUE, ageS));
        }
        return o;
    }

    static Bundle bundle(JSONObject o) {
        Bundle b = new Bundle();
        Iterator<String> it = o.keys();
        while (it.hasNext()) {
            String k = it.next();
            Object v = o.opt(k);
            if (v instanceof Integer) b.putInt(k, (Integer) v);
            else if (v instanceof Long) b.putLong(k, (Long) v);
            else if (v instanceof Double) b.putDouble(k, (Double) v);
            else if (v instanceof Float) b.putDouble(k, ((Float) v).doubleValue());
            else if (v instanceof Boolean) b.putBoolean(k, (Boolean) v);
            else if (v != null && v != JSONObject.NULL) b.putString(k, v.toString());
        }
        return b;
    }

    // ---------- מצב ----------

    private static final Object LOCK = new Object();
    private static Map<String, App> apps;
    private static long scannedAt;
    private static long vocabAt;
    private static final Map<String, List<Long>> calls = new HashMap<>();

    private static File stateFile(Context c) {
        return new File(c.getFilesDir(), "apps.json");
    }

    static File vocabFile(Context c) {
        return new File(c.getFilesDir(), "apps-vocab.txt");
    }

    private static void load(Context c) {
        if (apps != null) return;
        apps = new LinkedHashMap<>();
        File f = stateFile(c);
        if (!f.isFile()) return;
        try {
            JSONObject o = new JSONObject(Files.readUtf8(f));
            vocabAt = o.optLong("vocabAt");
            JSONArray a = o.optJSONArray("apps");
            if (a != null) for (int i = 0; i < a.length(); i++) {
                JSONObject x = a.optJSONObject(i);
                if (x == null) continue;
                App app = App.fromJson(x);
                if (app.pkg != null && app.authority != null) apps.put(app.pkg, app);
            }
        } catch (Throwable t) {
            Files.log("אפליקציות חיצוניות: קריאת המצב נכשלה: " + Files.why(t));
        }
    }

    private static void save(Context c) {
        try {
            JSONArray a = new JSONArray();
            for (App app : apps.values()) a.put(app.toJson());
            Files.writeUtf8(stateFile(c), new JSONObject().put("vocabAt", vocabAt).put("apps", a).toString(), false);
        } catch (Throwable t) {
            Files.log("אפליקציות חיצוניות: שמירת המצב נכשלה: " + Files.why(t));
        }
    }

    /** האפליקציות כפי שנשמרו בפעם האחרונה (בלי לפנות אליהן) - למסך ההגדרות. */
    static List<App> cached(Context c) {
        synchronized (LOCK) {
            load(c);
            return new ArrayList<>(apps.values());
        }
    }

    static App get(Context c, String pkg) {
        synchronized (LOCK) {
            load(c);
            return apps.get(pkg);
        }
    }

    static void setState(Context c, String pkg, String state) {
        synchronized (LOCK) {
            load(c);
            App a = apps.get(pkg);
            if (a == null) return;
            a.state = state;
            save(c);
        }
        Files.log("אפליקציות חיצוניות: " + pkg + " -> " + state);
    }

    static void setLocation(Context c, String pkg, boolean on) {
        synchronized (LOCK) {
            load(c);
            App a = apps.get(pkg);
            if (a == null) return;
            a.location = on;
            save(c);
        }
    }

    private static long versionCode(PackageInfo p) {
        if (Build.VERSION.SDK_INT >= 28) return p.getLongVersionCode();
        return p.versionCode;
    }

    /**
     * מוצא את האפליקציות התומכות. info נשאל רק מאפליקציה חדשה או שהתעדכנה. force=false - לכל היותר פעם בדקה.
     * מחזיר את כולן (גם כבויות).
     */
    static List<App> scan(final Context c, boolean force) {
        synchronized (LOCK) {
            load(c);
            if (!force && System.currentTimeMillis() - scannedAt < 60_000) return new ArrayList<>(apps.values());
        }
        PackageManager pm = c.getPackageManager();
        List<ResolveInfo> found;
        try {
            found = pm.queryIntentContentProviders(new Intent(ACTION_PROVIDER), 0);
        } catch (Throwable t) {
            Files.log("אפליקציות חיצוניות: חיפוש נכשל: " + t);
            found = new ArrayList<>();
        }
        Map<String, App> now = new LinkedHashMap<>();
        List<App> ask = new ArrayList<>();
        synchronized (LOCK) {
            for (ResolveInfo ri : found) {
                ProviderInfo pi = ri.providerInfo;
                if (pi == null || pi.packageName == null || pi.authority == null) continue;
                if (pi.packageName.equals(c.getPackageName()) || now.containsKey(pi.packageName) || !pi.exported) continue;
                String auth = pi.authority.split(";")[0];
                long vc;
                try {
                    vc = versionCode(pm.getPackageInfo(pi.packageName, 0));
                } catch (Throwable t) {
                    continue;
                }
                App old = apps.get(pi.packageName);
                App a = old != null ? old : new App();
                boolean fresh = old == null || old.versionCode != vc || !auth.equals(old.authority) || old.broken;
                a.pkg = pi.packageName;
                a.authority = auth;
                a.versionCode = vc;
                if (a.name == null || a.name.length() == 0) {
                    try {
                        a.name = clip(String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(a.pkg, 0))), 40);
                    } catch (Throwable ignored) {
                    }
                }
                if (fresh) ask.add(a);
                now.put(a.pkg, a);
            }
        }
        // info במקביל, מחוץ לנעילה
        if (!ask.isEmpty()) {
            List<Future<Answer>> fs = new ArrayList<>();
            for (App a : ask) fs.add(submit(c, a, "info", new Bundle(), INFO_MS, false));
            for (int i = 0; i < ask.size(); i++) {
                App a = ask.get(i);
                Answer r = await(fs.get(i), a, INFO_MS);
                if (r.ok && r.raw != null && clip(r.raw.optString("name", null), 40) != null) {
                    a.readInfo(r.raw);
                    a.api = r.api > 0 ? r.api : a.api;
                    a.broken = false;
                    Files.log("אפליקציות חיצוניות: " + a.pkg + " - " + a.name + " " + a.version);
                } else {
                    a.broken = true;
                    Files.log("אפליקציות חיצוניות: info נכשל ב-" + a.pkg + ": " + r.error);
                }
            }
        }
        synchronized (LOCK) {
            apps = now;
            scannedAt = System.currentTimeMillis();
            save(c);
            return new ArrayList<>(apps.values());
        }
    }

    // ---------- פנייה ----------

    private static final ExecutorService POOL = Executors.newCachedThreadPool(new ThreadFactory() {
        @Override public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "app-search");
            t.setDaemon(true);
            return t;
        }
    });

    private static boolean allow(String pkg) {
        synchronized (calls) {
            List<Long> l = calls.get(pkg);
            if (l == null) calls.put(pkg, l = new ArrayList<>());
            long now = System.currentTimeMillis();
            while (!l.isEmpty() && now - l.get(0) > 60_000) l.remove(0);
            if (l.size() >= PER_MINUTE) return false;
            l.add(now);
            return true;
        }
    }

    static Future<Answer> submit(final Context c, final App a, final String method, final Bundle extras, long timeoutMs, boolean limited) {
        if (limited && !allow(a.pkg)) {
            Answer r = new Answer();
            r.app = a;
            r.error = "rate";
            return done(r);
        }
        extras.putInt("api", API);
        return POOL.submit(new Callable<Answer>() {
            @Override public Answer call() {
                return callNow(c, a, method, extras);
            }
        });
    }

    private static Future<Answer> done(final Answer r) {
        return POOL.submit(new Callable<Answer>() {
            @Override public Answer call() { return r; }
        });
    }

    static Answer await(Future<Answer> f, App a, long timeoutMs) {
        try {
            return f.get(Math.max(1, timeoutMs), TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.TimeoutException e) {
            f.cancel(true);
            Answer r = new Answer();
            r.app = a;
            r.error = "timeout";
            Files.log("אפליקציות חיצוניות: " + a.pkg + " לא ענתה בזמן");
            return r;
        } catch (Throwable t) {
            Answer r = new Answer();
            r.app = a;
            r.error = "internal";
            return r;
        }
    }

    @SuppressWarnings("deprecation")
    private static Answer callNow(Context c, App a, String method, Bundle extras) {
        Answer r = new Answer();
        r.app = a;
        long t0 = System.currentTimeMillis();
        ContentProviderClient cl = null;
        try {
            cl = c.getContentResolver().acquireUnstableContentProviderClient(a.authority);
            if (cl == null) {
                r.error = "gone";
                return r;
            }
            Bundle b = cl.call(method, null, extras);
            answered(a.pkg);
            if (b == null) {
                r.error = "internal";
                return r;
            }
            r.ok = b.getBoolean("ok", false);
            r.api = b.getInt("api", 0);
            r.error = b.getString("error");
            r.message = clip(b.getString("message"), 300);
            String json = b.getString("json");
            if (json != null && json.length() <= MAX_JSON) {
                try {
                    r.raw = new JSONObject(json);
                } catch (Throwable t) {
                    if (r.ok) {
                        r.ok = false;
                        r.error = "internal";
                    }
                }
            } else if (json != null) {
                r.ok = false;
                r.error = "internal";
                Files.log("אפליקציות חיצוניות: תשובה גדולה מדי מ-" + a.pkg);
            }
            if (r.ok && r.raw == null) r.raw = new JSONObject();
            if (!r.ok && r.error == null) r.error = "internal";
            if (!r.ok && r.raw != null) r.consent = r.raw.optString("consent", null);
            return r;
        } catch (SecurityException e) {
            r.error = "denied";
            Files.log("אפליקציות חיצוניות: " + a.pkg + "/" + method + ": " + e);
            return r;
        } catch (Throwable t) {
            // DeadObjectException (האפליקציה קרסה), IllegalArgumentException (אין Provider) ועוד
            r.error = "internal";
            Files.log("אפליקציות חיצוניות: " + a.pkg + "/" + method + ": " + t);
            return r;
        } finally {
            r.ms = System.currentTimeMillis() - t0;
            if (cl != null) {
                try {
                    cl.release();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    /** חיפוש בכמה אפליקציות במקביל, עם אותו זמן קצוב. התשובות - מסודרות (rank). */
    static List<Answer> search(Context c, List<App> targets, Map<String, JSONObject> args, int limit) {
        long wait = SEARCH_MS;
        for (App a : targets) if (cold(a.pkg)) wait = COLD_MS;
        long deadline = System.currentTimeMillis() + wait;
        List<Future<Answer>> fs = new ArrayList<>();
        for (App a : targets) fs.add(submit(c, a, "search", bundle(args.get(a.pkg)), wait, true));
        List<Answer> out = new ArrayList<>();
        for (int i = 0; i < targets.size(); i++) {
            App a = targets.get(i);
            Answer r = await(fs.get(i), a, deadline - System.currentTimeMillis());
            // הפעלה קרה: אם התהליך עלה בינתיים (ענה ל"השכמה") - עוד ניסיון אחד
            if ("timeout".equals(r.error) && !cold(a.pkg)) {
                Files.log("אפליקציות חיצוניות: " + a.pkg + " עלתה - מנסה שוב");
                try {
                    JSONObject o = args.get(a.pkg);
                    if (o != null && o.has("deadline_ms")) o.put("deadline_ms", System.currentTimeMillis() + SEARCH_MS * 2);
                } catch (Throwable ignored) {
                }
                r = await(submit(c, a, "search", bundle(args.get(a.pkg)), SEARCH_MS * 2, false), a, SEARCH_MS * 2);
            }
            if (r.ok && r.raw != null) readAnswer(r, r.raw, limit);
            Files.log("אפליקציות חיצוניות: חיפוש ב-" + a.pkg + ": " + (r.ok ? (r.handled ? r.results.size() + " תוצאות" : "לא שלה") : r.error)
                    + ", " + r.ms + "ms");
            out.add(r);
        }
        rank(out);
        return out;
    }

    static Answer item(Context c, App a, String id, String q) {
        Bundle b = new Bundle();
        b.putString("id", id);
        if (q != null) b.putString("q", q);
        b.putString("request_id", Long.toString(System.nanoTime(), 36));
        long wait = cold(a.pkg) ? COLD_MS : ITEM_MS;
        b.putLong("deadline_ms", System.currentTimeMillis() + wait);
        Answer r = await(submit(c, a, "item", b, wait, true), a, wait);
        if (r.ok && r.raw != null) {
            readAnswer(r, r.raw, 1);
            Hit h = hit(r.raw);
            if (h != null) r.results.add(0, h);
        }
        return r;
    }

    // ---------- פתיחה ----------

    /** Intent לפתיחת הפריט, או null אם האפליקציה לא תומכת. open מותאם - רק אם עבר את הבדיקות (סעיף 6). */
    static Intent open(Context c, App a, Hit h) {
        if (h.open != null) {
            Intent i = safeIntent(c, a.pkg, h.open);
            if (i != null) return i;
            Files.log("אפליקציות חיצוניות: open לא תקין מ-" + a.pkg + ", פותחים ב-OPEN_ITEM");
        }
        Intent i = new Intent(ACTION_OPEN).setPackage(a.pkg).putExtra("id", h.id).putExtra("source", c.getPackageName())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return resolves(c, a.pkg, i) ? i : null;
    }

    /** Intent מתוך מחרוזת של אפליקציה חיצונית: רק Activity מיוצא שלה, בלי הרשאות ל-URI ובלי selector. */
    static Intent safeIntent(Context c, String pkg, String uri) {
        try {
            Intent i = Intent.parseUri(uri, Intent.URI_INTENT_SCHEME);
            if (i.getSelector() != null) return null;
            int grants = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    | 0x40 /* PERSISTABLE */ | 0x80 /* PREFIX */;
            if ((i.getFlags() & grants) != 0) return null;
            if (i.getComponent() != null && !pkg.equals(i.getComponent().getPackageName())) return null;
            i.setClipData(null);
            i.setPackage(pkg);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            return resolves(c, pkg, i) ? i : null;
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean resolves(Context c, String pkg, Intent i) {
        try {
            ResolveInfo ri = c.getPackageManager().resolveActivity(i, 0);
            ActivityInfo ai = ri == null ? null : ri.activityInfo;
            return ai != null && pkg.equals(ai.packageName) && ai.exported;
        } catch (Throwable t) {
            return false;
        }
    }

    static Intent launch(Context c, String pkg) {
        try {
            Intent i = c.getPackageManager().getLaunchIntentForPackage(pkg);
            if (i != null) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            return i;
        } catch (Throwable t) {
            return null;
        }
    }

    // ---------- מילים להכתבה ----------

    /** הביטויים שהאפליקציות הפעילות החזירו ב-vocab (מהקובץ - בלי לפנות אליהן). */
    static List<String> vocab(Context c) {
        List<String> out = new ArrayList<>();
        File f = vocabFile(c);
        if (!f.isFile()) return out;
        try {
            for (String s : Files.readUtf8(f).split("\n")) {
                s = s.trim();
                if (s.length() > 0) out.add(s);
            }
        } catch (Throwable t) {
            Files.log("אפליקציות חיצוניות: קריאת המילים נכשלה: " + Files.why(t));
        }
        return out;
    }

    /** מרענן את רשימת המילים (פעם ביום, או מיד אם force). רץ בתהליכון רקע. */
    static void refreshVocab(final Context c, boolean force) {
        synchronized (LOCK) {
            load(c);
            if (!force && System.currentTimeMillis() - vocabAt < VOCAB_EVERY_MS) return;
            vocabAt = System.currentTimeMillis();
            save(c);
        }
        List<App> l = new ArrayList<>();
        for (App a : cached(c)) if (a.on() && a.hasVocab) l.add(a);
        java.util.LinkedHashSet<String> all = new java.util.LinkedHashSet<>();
        for (App a : l) {
            Bundle b = new Bundle();
            b.putInt("limit", VOCAB_PER_APP);
            Answer r = await(submit(c, a, "vocab", b, VOCAB_MS, true), a, VOCAB_MS);
            if (!r.ok || r.raw == null) continue;
            JSONArray p = r.raw.optJSONArray("phrases");
            if (p == null) continue;
            int n = 0;
            for (int i = 0; i < p.length() && n < VOCAB_PER_APP && all.size() < VOCAB_TOTAL; i++) {
                String s = Hotwords.clean(p.optString(i, ""));
                if (s.length() < 2 || s.split(" ").length > 4) continue;
                if (all.add(s)) n++;
            }
        }
        StringBuilder sb = new StringBuilder();
        for (String s : all) sb.append(s).append('\n');
        try {
            Files.writeUtf8(vocabFile(c), sb.toString(), false);
        } catch (Throwable t) {
            Files.log("אפליקציות חיצוניות: שמירת המילים נכשלה: " + Files.why(t));
        }
    }
}
