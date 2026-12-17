package il.ozerishi;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * חיבור לאפליקציה "מניינים קרובים" (אם מותקנת): שואל את הממשק שלה מה המניינים הבאים,
 * לפי המיקומים השמורים שם (בית/עבודה/...) והגדרות האזור. רק קריאה - לא משנה שם כלום.
 */
final class Minyanim {
    private Minyanim() {}

    static final String PKG = "com.meir.minyanimkrovim";
    private static final String BASE = "content://com.meir.minyanimkrovim.query/";
    static final String ACTION_NEXT = "com.meir.minyanimkrovim.action.NEXT_MINYAN";
    static final String EXTRA_PROFILE = "com.meir.minyanimkrovim.extra.PROFILE";
    /** false = לפתוח את המסך הראשי בלי גיליון הפרטים של בית הכנסת (מניינים קרובים 1.17+; גרסה ישנה מתעלמת). */
    static final String EXTRA_SHEET = "com.meir.minyanimkrovim.extra.SHEET";

    static final class Profile {
        int slot;
        String label;
        boolean active;
    }

    static final class Row {
        String shul, nusach, prayerLabel, time, note, day, profileLabel, area;
        int minutes;
    }

    /** מקום שנמצא בחיפוש אופליין של "מניינים קרובים". */
    static final class Place {
        double lat, lon;
        String label;
    }

    static boolean installed(Context c) {
        try {
            c.getPackageManager().getPackageInfo(PKG, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** null = האפליקציה מותקנת אבל בגרסה בלי הממשק. */
    static List<Profile> profiles(Context c) {
        Cursor cur = null;
        try {
            cur = c.getContentResolver().query(Uri.parse(BASE + "profiles"), null, null, null, null);
            if (cur == null) return null;
            List<Profile> out = new ArrayList<>();
            while (cur.moveToNext()) {
                Profile p = new Profile();
                p.slot = cur.getInt(cur.getColumnIndex("slot"));
                p.label = cur.getString(cur.getColumnIndex("label"));
                p.active = cur.getInt(cur.getColumnIndex("active")) == 1;
                out.add(p);
            }
            return out;
        } catch (Throwable t) {
            Files.log("מניינים קרובים (מיקומים): " + t);
            return null;
        } finally {
            if (cur != null) cur.close();
        }
    }

    /** slot < 0 = המיקום הפעיל; prayer = shacharit/mincha/arvit או null. null = שגיאה. */
    static List<Row> next(Context c, int slot, String prayer, int count) {
        return next(c, slot, null, prayer, count);
    }

    /** כמו למעלה, אבל סביב מקום שנמצא ב-{@link #geocode} (אם at לא null). */
    static List<Row> next(Context c, int slot, Place at, String prayer, int count) {
        Uri.Builder b = Uri.parse(BASE + "next").buildUpon().appendQueryParameter("count", String.valueOf(count));
        if (at != null) {
            b.appendQueryParameter("lat", String.valueOf(at.lat));
            b.appendQueryParameter("lon", String.valueOf(at.lon));
            if (at.label != null) b.appendQueryParameter("place", at.label);
        } else if (slot >= 0) b.appendQueryParameter("profile", String.valueOf(slot));
        if (prayer != null) b.appendQueryParameter("prayer", prayer);
        Cursor cur = null;
        try {
            cur = c.getContentResolver().query(b.build(), null, null, null, null);
            if (cur == null) return null;
            List<Row> out = new ArrayList<>();
            while (cur.moveToNext()) {
                Row r = new Row();
                r.shul = str(cur, "shul");
                r.nusach = str(cur, "nusach");
                r.prayerLabel = str(cur, "prayer_label");
                r.time = str(cur, "time");
                r.note = str(cur, "note");
                r.day = str(cur, "day");
                r.profileLabel = str(cur, "profile_label");
                r.area = str(cur, "area");
                r.minutes = cur.getInt(cur.getColumnIndex("minutes"));
                out.add(r);
            }
            return out;
        } catch (Throwable t) {
            Files.log("מניינים קרובים: " + t);
            return null;
        } finally {
            if (cur != null) cur.close();
        }
    }

    /**
     * חיפוש עיר/שכונה/כתובת בלי אינטרנט, דרך "מניינים קרובים".
     * null = גרסה ישנה בלי החיפוש (או שגיאה); רשימה ריקה = לא נמצא.
     */
    static List<Place> geocode(Context c, String q) {
        Cursor cur = null;
        try {
            Uri u = Uri.parse(BASE + "geocode").buildUpon().appendQueryParameter("q", q).build();
            cur = c.getContentResolver().query(u, null, null, null, null);
            if (cur == null) return null;
            List<Place> out = new ArrayList<>();
            while (cur.moveToNext()) {
                Place p = new Place();
                p.lat = cur.getDouble(cur.getColumnIndex("lat"));
                p.lon = cur.getDouble(cur.getColumnIndex("lon"));
                p.label = str(cur, "label");
                if (p.label.length() == 0) p.label = q;
                out.add(p);
            }
            return out;
        } catch (Throwable t) {
            Files.log("מניינים קרובים (חיפוש מקום): " + t);
            return null;
        } finally {
            if (cur != null) cur.close();
        }
    }

    private static final Pattern AFTER_WORD = Pattern.compile(
            "(?<![א-ת])(ה|ב|ל|מ)?(מניין|מנין|מניינים|מנינים|מנייני|שחרית|מנחה|ערבית|מעריב)(?![א-ת])(.*)$");
    private static final String FILLER = "(הקרוב|הקרובה|הקרובים|קרוב|קרובה|קרובים|הכי קרוב|הבא|הבאה|הבאים|הראשון|האחרון"
            + "|היום|מחר|הערב|עכשיו|כעת|הלילה|בבוקר|בערב|בצהריים|יש|לי|של|את|ל?שחרית|ל?מנחה|ל?ערבית|ל?מעריב|בנוסח \\S+|נוסח \\S+)";
    private static final Pattern PREFIX = Pattern.compile(
            "^(ליד|קרוב ל|באזור|באיזור|בסביבת|בסביבה של|בסביבות|ברחוב|ברח'|בעיר|בעיר של|בשכונת|בשכונה|בכתובת|ב|ל)\\s*(.+)$");
    /** מילים שאחרי ב- אינן מקום. */
    private static final Pattern NOT_PLACE = Pattern.compile(
            "^(שעה|שעות|עוד|זמן|מחר|היום|ה?ערב|ה?תפילה|ה?תפלה|בית|ה?בית( ה)?כנסת|ביהכ\\S*|עבודה|ה?עבודה|ה?ישיבה|ה?אזור|ה?איזור|ה?סביבה|ה?שכונה|נוסח|ספרד|אשכנז|"
            + "ה?בוקר|ה?ערב|ה?צהריים|ה?לילה|יום|ימי|שבת|ה?שבוע|תאריך|מקום|מיקום|ה?מיקום שלי|איזה|איזו|כמה|ה?מניין|ה?מנין)(?![א-ת]).*");

    /**
     * המקום שנשאל עליו אחרי מילת המניין/התפילה: "מה המניין הקרוב בבני ברק" -> "בני ברק",
     * "מתי מנחה ליד רבי עקיבא 100 בני ברק" -> "רבי עקיבא 100 בני ברק". null = לא נאמר מקום.
     */
    static String place(String t) {
        if (t == null) return null;
        Matcher m = AFTER_WORD.matcher(t);
        if (!m.find()) return null;
        String rest = m.group(3).replaceAll("[?!.,]", " ").replaceAll("\\s+", " ").trim();
        String prev;
        do {
            prev = rest;
            rest = rest.replaceFirst("^" + FILLER + "(?![א-ת])\\s*", "").trim();
        } while (!rest.equals(prev) && rest.length() > 0);
        do {
            prev = rest;
            rest = rest.replaceFirst("\\s*(?<![א-ת])" + FILLER + "$", "").trim();
        } while (!rest.equals(prev) && rest.length() > 0);
        Matcher p = PREFIX.matcher(rest);
        if (!p.find()) return null;
        String place = p.group(2).trim();
        if (place.length() < 2 || NOT_PLACE.matcher(place).matches()) return null;
        return place;
    }

    private static String str(Cursor c, String col) {
        int i = c.getColumnIndex(col);
        if (i < 0 || c.isNull(i)) return "";
        String s = c.getString(i);
        return s == null ? "" : s;
    }
}
