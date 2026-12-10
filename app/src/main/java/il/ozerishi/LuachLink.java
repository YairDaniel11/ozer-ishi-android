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
}
