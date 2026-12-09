package il.ozerishi;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;

import java.util.ArrayList;
import java.util.List;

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
        Uri.Builder b = Uri.parse(BASE + "next").buildUpon().appendQueryParameter("count", String.valueOf(count));
        if (slot >= 0) b.appendQueryParameter("profile", String.valueOf(slot));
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

    private static String str(Cursor c, String col) {
        int i = c.getColumnIndex(col);
        if (i < 0 || c.isNull(i)) return "";
        String s = c.getString(i);
        return s == null ? "" : s;
    }
}
