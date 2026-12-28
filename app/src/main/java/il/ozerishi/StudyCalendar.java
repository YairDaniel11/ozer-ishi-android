package il.ozerishi;

import android.content.Context;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;

/**
 * לוחות הלימוד של דרשו: "העמוד היומי" (גמרא, עמוד ליום) ו"הדף היומי בהלכה" (משנה ברורה).
 * <p>
 * הדף היומי בהלכה לא הולך בקצב קבוע (סימן, חצי סימן, ימי חזרה), ולכן נלקח מקובץ הלוח של דרשו
 * (study_calendar.json - המבנה שפורסם בפורום: schedule[] עם gregorianDate, amud_yomi, daf_yomi_halacha).
 * הקובץ נקרא מ-assets (אם נארז עם האפליקציה), מתיקיית Ozer, או מתיקיית ההורדות/בלוטות' - הראשון שמכסה את התאריך.
 * <p>
 * העמוד היומי הולך עמוד אחד בכל יום, כל יום (נבדק מול הלוח: יומא ע. ב-12.9.2026 עד מגילה יח: ב-1.10.2027,
 * 384 ימים ו-384 עמודים). בלי קובץ - מחושב מהעוגן הזה, אבל רק מיומא ב. עד סוף חגיגה, שבהם ידוע באיזה עמוד מסתיימת כל מסכת.
 * החלק הטהור (parse / amud / amudText) נבדק ב-StudyCalendarTest.
 */
final class StudyCalendar {
    private StudyCalendar() { }

    static final String FILE = "study_calendar.json";

    /** תאריך (yyyy-MM-dd) -> {עמוד יומי, דף יומי בהלכה}. */
    static TreeMap<String, String[]> parse(String json) {
        TreeMap<String, String[]> out = new TreeMap<>();
        try {
            org.json.JSONObject o = new org.json.JSONObject(json);
            org.json.JSONArray a = o.optJSONArray("schedule");
            if (a == null) return out;
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject e = a.optJSONObject(i);
                if (e == null) continue;
                String d = e.optString("gregorianDate", "");
                if (!d.matches("\\d{4}-\\d{2}-\\d{2}")) continue;
                out.put(d, new String[]{e.optString("amud_yomi", "").trim(), e.optString("daf_yomi_halacha", "").trim()});
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    static String key(Calendar c) {
        return String.format(Locale.ROOT, "%04d-%02d-%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    // ---------- העמוד היומי בחישוב ----------

    /** יומא ע. = 12 בספטמבר 2026 (א' תשרי תשפ"ז). */
    private static final long ANCHOR = HebDate.fixedFromGregorian(2026, 9, 12);
    /** המסכתות שבטווח החישוב: אינדקס ב-DafYomi.NAMES, ועמוד הסיום (דף*2 + 0 לעמוד א / 1 לעמוד ב). */
    private static final int[][] RANGE = {
            {5, 88 * 2},      // יומא - פח.
            {6, 56 * 2 + 1},  // סוכה - נו:
            {7, 40 * 2 + 1},  // ביצה - מ:
            {8, 35 * 2},      // ראש השנה - לה.
            {9, 31 * 2},      // תענית - לא.
            {10, 32 * 2},     // מגילה - לב.
            {11, 29 * 2},     // מועד קטן - כט.
            {12, 27 * 2},     // חגיגה - כז.
    };
    /** מספר העמוד של יומא ע. מתחילת הטווח (יומא ב.). */
    private static final int ANCHOR_INDEX = 70 * 2 - 4;

    /** [מסכת, דף, 0=א/1=ב], או null מחוץ לטווח הבטוח. */
    static int[] amud(long rd) {
        long n = ANCHOR_INDEX + (rd - ANCHOR);
        if (n < 0) return null;
        for (int[] m : RANGE) {
            int count = m[1] - 4 + 1; // מ-ב. (4) עד עמוד הסיום
            if (n < count) {
                int x = (int) n + 4;
                return new int[]{m[0], x / 2, x % 2};
            }
            n -= count;
        }
        return null;
    }

    /** "יומא ע." / "יומא ע:" - כמו בלוח. */
    static String amudText(int[] a) {
        return DafYomi.NAMES[a[0]] + " " + HebDate.gematria(a[1]).replaceAll("[\"'׳״]", "") + (a[2] == 0 ? "." : ":");
    }

    /** "יומא ע:" -> "יומא דף ע עמוד ב" (להקראה ולתצוגה). */
    static String spoken(String amud) {
        String s = amud.trim();
        if (s.endsWith(".")) return s.substring(0, s.length() - 1).replaceFirst(" (\\S+)$", " דף $1 עמוד א");
        if (s.endsWith(":")) return s.substring(0, s.length() - 1).replaceFirst(" (\\S+)$", " דף $1 עמוד ב");
        return s;
    }

    // ---------- טעינת הקובץ ----------

    private static TreeMap<String, String[]> cache;
    private static long cacheAt;

    /** הלוח שמכסה את היום (או הלוח החדש ביותר שנמצא); ריק אם אין קובץ. */
    static synchronized TreeMap<String, String[]> load(Context c, String day) {
        if (cache != null && System.currentTimeMillis() - cacheAt < 10 * 60 * 1000L && cache.containsKey(day)) return cache;
        TreeMap<String, String[]> best = null;
        for (TreeMap<String, String[]> t : candidates(c)) {
            if (t.isEmpty()) continue;
            if (t.containsKey(day)) {
                best = t;
                break;
            }
            if (best == null || t.lastKey().compareTo(best.lastKey()) > 0) best = t;
        }
        cache = best != null ? best : new TreeMap<String, String[]>();
        cacheAt = System.currentTimeMillis();
        return cache;
    }

    private static List<TreeMap<String, String[]>> candidates(Context c) {
        List<TreeMap<String, String[]>> out = new ArrayList<>();
        try {
            InputStream in = c.getAssets().open(FILE);
            out.add(parse(Files.readUtf8(in)));
        } catch (Exception ignored) {
        }
        List<File> files = new ArrayList<>();
        files.add(new File(Files.dataDir(c), FILE));
        for (File root : Files.storageRoots(c)) {
            for (String sub : new String[]{"Download", "Download/Bluetooth", "bluetooth", "Bluetooth"}) {
                File[] l = new File(root, sub).listFiles();
                if (l == null) continue;
                for (File f : l) {
                    String n = f.getName().toLowerCase(Locale.ROOT);
                    if (n.endsWith(".json") && n.contains("study_calendar")) files.add(f);
                }
            }
        }
        for (File f : files) {
            if (!f.isFile() || f.length() > 2_000_000) continue;
            try {
                out.add(parse(Files.readUtf8(f)));
            } catch (Exception ignored) {
            }
        }
        return out;
    }
}
