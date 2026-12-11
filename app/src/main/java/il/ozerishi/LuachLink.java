package il.ozerishi;

import android.content.Context;

/**
 * הלוח (il.ozerishi.luach): אירועים עבריים ולועזיים. החוזה - docs/link.md במאגר ozer-luach-android
 * (הלוח מקבל גם את הצורה של ecosystem 2.4 שבה העוזר שולח את add). מופע ב-json:
 * {id, uid, title, label (טקסט מוכן להצגה, עם שנים ושעה), type, kind, date (yyyy-MM-dd), hebrew/heb, time, years}.
 */
final class LuachLink {
    private LuachLink() {}

    static final String YAHRZEIT = "yahrzeit", BIRTHDAY = "birthday";

    static boolean available(Context c) { return Link.available(c, Link.LUACH); }

    private static Link.Result call(Context c, String m, Object... kv) { return Link.call(c, Link.LUACH, m, Link.args(kv)); }

    /** date = "yyyy-MM-dd". מחזיר hebrew/heb, weekday, holiday, parasha, omer, holy, daf, json = המופעים של היום. */
    static Link.Result day(Context c, String date) { return call(c, "day", "date", date); }

    /** count, json = המופעים בטווח (עד 400 יום), לפי תאריך. */
    static Link.Result events(Context c, String from, String to) { return call(c, "events", "from", from, "to", to); }

    /** count, json = המופע הקרוב של כל אירוע (n עד 50). type = yahrzeit / birthday / other, או null לכולם. */
    static Link.Result upcoming(Context c, int n, String type) { return call(c, "upcoming", "n", n, "type", type); }

    /**
     * אירוע שנתי עברי. month = שם החודש כפי שנאמר ("שבט", "אדר", "אדר א'", "אדר ב'").
     * kind = yahrzeit / birthday / other. כלל אדר ויום 30 - לפי ההגדרות של הלוח. מחזיר id, date (המופע הקרוב).
     */
    static Link.Result addHebrewYearly(Context c, String title, String kind, int day, String month) {
        return call(c, "add", "repeat", "heb_year", "title", title, "type", kind, "heb_day", day, "heb_month", month, "source", "ozer");
    }

    static Link.Result delete(Context c, long id) { return call(c, "delete", "id", id); }

    /** אירוע חד-פעמי. date = "yyyy-MM-dd", time = "H:mm" או null (כל היום). מחזיר id, next (yyyy-MM-dd). */
    static Link.Result addOnce(Context c, String title, String date, String time) {
        return call(c, "add", "title", title, "kind", "general", "type", "once", "date", date, "time", time, "source", "ozer");
    }

    /**
     * פתיחת הלוח ביום מסוים: ה-MainActivity של הלוח מקבל extra "rd" (מספר יום, RD: 1.1.0001 = 1)
     * גם בפתיחה וגם ב-onNewIntent. iso = "yyyy-MM-dd"; לא תקין - פתיחה רגילה. null אם הלוח לא מותקן.
     */
    static android.content.Intent openAt(Context c, String iso) {
        android.content.Intent i = Link.launch(c, Link.LUACH);
        if (i == null) return null;
        long rd = rd(iso);
        if (rd > 0) i.putExtra("rd", rd);
        return i;
    }

    static long rd(String iso) {
        if (iso == null || !iso.matches("\\d{4}-\\d{2}-\\d{2}")) return -1;
        java.util.Calendar u = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"));
        u.clear();
        u.set(Integer.parseInt(iso.substring(0, 4)), Integer.parseInt(iso.substring(5, 7)) - 1, Integer.parseInt(iso.substring(8, 10)));
        return u.getTimeInMillis() / 86400000L + 719163L; // 1.1.1970 = RD 719163
    }
}
