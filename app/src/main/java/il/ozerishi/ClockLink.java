package il.ozerishi;

import android.content.Context;

/** השעון (il.ozerishi.clock): שעונים מעוררים וטיימרים. החוזה - docs/ecosystem.md 2.4. */
final class ClockLink {
    private ClockLink() {}

    static boolean available(Context c) { return Link.available(c, Link.CLOCK); }

    private static Link.Result call(Context c, String m, Object... kv) { return Link.call(c, Link.CLOCK, m, Link.args(kv)); }

    /** [{id, hour, minute, days (ביטים), days_text, label, enabled, next_at, when?, zman?, zman_text?, offset?, skip?}] */
    static Link.Result list(Context c) { return call(c, "list"); }

    /** found, ואם נמצא: id, hour, minute, label, next_at, when, until. */
    static Link.Result next(Context c) { return call(c, "next"); }

    /** ימים: ביטים לפי Calendar.DAY_OF_WEEK - 1 (ראשון=1 ... שבת=64), 0 = פעם אחת, 127 = כל יום. */
    static int daysMask(String calendarDays) {
        int mask = 0;
        if (calendarDays != null) for (String d : calendarDays.split(",")) {
            String x = d.trim();
            if (x.matches("[1-7]")) mask |= 1 << (Integer.parseInt(x) - 1);
        }
        return mask;
    }

    /** days = מסכת ביטים (daysMask). מחזיר id, next_at, when, until, existing. */
    static Link.Result set(Context c, int hour, int minute, int days, String label) {
        return call(c, "set", "hour", hour, "minute", minute, "days", days, "label", label);
    }

    /** שעון לפי זמני היום: zman = אינדקס ב-Zmanim, offset בדקות (שלילי = לפני). */
    static Link.Result setZman(Context c, int zman, int offset, int days, String label) {
        return call(c, "set", "zman", zman, "offset", offset, "days", days, "label", label);
    }

    static Link.Result enable(Context c, long id) { return call(c, "enable", "id", id); }
    static Link.Result disable(Context c, long id) { return call(c, "disable", "id", id); }
    static Link.Result delete(Context c, long id) { return call(c, "delete", "id", id); }
    /** מוחק את כל השעונים. מחזיר count. */
    static Link.Result deleteAll(Context c) { return call(c, "delete", "all", true); }
    static Link.Result skipNext(Context c, long id) { return call(c, "skip_next", "id", id); }
    static Link.Result dismiss(Context c) { return call(c, "dismiss"); }
    static Link.Result snooze(Context c, int minutes) { return call(c, "snooze", "minutes", minutes); }

    /** מחזיר id, end_at. */
    static Link.Result timerSet(Context c, int seconds, String label) { return call(c, "timer_set", "seconds", seconds, "label", label); }

    /** [{id, label, length, left, state, end_at?}] - שניות; state = running / paused / fired. */
    static Link.Result timerList(Context c) { return call(c, "timer_list"); }

    /** id = 0 - כל הטיימרים. מחזיר count. */
    static Link.Result timerCancel(Context c, long id) {
        return id == 0 ? call(c, "timer_cancel", "all", true) : call(c, "timer_cancel", "id", id);
    }
}
