package il.ozerishi;

import android.content.Context;

/** הלוח (il.ozerishi.luach): אירועים עבריים ולועזיים. החוזה - docs/ecosystem.md 2.4. */
final class LuachLink {
    private LuachLink() {}

    static final String YAHRZEIT = "yahrzeit", BIRTHDAY = "birthday";

    static boolean available(Context c) { return Link.available(c, Link.LUACH); }

    private static Link.Result call(Context c, String m, Object... kv) { return Link.call(c, Link.LUACH, m, Link.args(kv)); }

    /** date = "yyyy-MM-dd". מחזיר heb, holiday, parasha, json = האירועים ביום [{id, title, type}]. */
    static Link.Result day(Context c, String date) { return call(c, "day", "date", date); }

    /** [{id, title, type, date, heb}] בטווח (כולל). */
    static Link.Result events(Context c, String from, String to) { return call(c, "events", "from", from, "to", to); }

    /** [{id, title, type, date, heb}] - n המופעים הקרובים, type = null לכל הסוגים. */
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
