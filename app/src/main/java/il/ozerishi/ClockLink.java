package il.ozerishi;

import android.content.Context;

/** השעון (il.ozerishi.clock): שעונים מעוררים וטיימרים. החוזה - docs/ecosystem.md 2.4. */
final class ClockLink {
    private ClockLink() {}

    static boolean available(Context c) { return Link.available(c, Link.CLOCK); }

    private static Link.Result call(Context c, String m, Object... kv) { return Link.call(c, Link.CLOCK, m, Link.args(kv)); }

    /** [{id, hour, minute, days, label, enabled, next_at, zman?}] */
    static Link.Result list(Context c) { return call(c, "list"); }

    /** next_at (0 = אין), id, label. */
    static Link.Result next(Context c) { return call(c, "next"); }

    /** days = "1,2,3" לפי Calendar.DAY_OF_WEEK (ריק = פעם אחת). מחזיר id, next_at. */
    static Link.Result set(Context c, int hour, int minute, String days, String label) {
        return call(c, "set", "hour", hour, "minute", minute, "days", days, "label", label);
    }

    /** שעון לפי זמני היום: zman = אינדקס ב-Zmanim, offset בדקות (שלילי = לפני). */
    static Link.Result setZman(Context c, int zman, int offset, String days, String label) {
        return call(c, "set", "zman", zman, "offset", offset, "days", days, "label", label);
    }

    static Link.Result enable(Context c, long id) { return call(c, "enable", "id", id); }
    static Link.Result disable(Context c, long id) { return call(c, "disable", "id", id); }
    static Link.Result delete(Context c, long id) { return call(c, "delete", "id", id); }
    static Link.Result skipNext(Context c, long id) { return call(c, "skip_next", "id", id); }
    static Link.Result dismiss(Context c) { return call(c, "dismiss"); }
    static Link.Result snooze(Context c, int minutes) { return call(c, "snooze", "minutes", minutes); }

    /** מחזיר id, end_at. */
    static Link.Result timerSet(Context c, int seconds, String label) { return call(c, "timer_set", "seconds", seconds, "label", label); }

    /** [{id, end_at, label, running}] */
    static Link.Result timerList(Context c) { return call(c, "timer_list"); }

    /** id = 0 - כל הטיימרים. */
    static Link.Result timerCancel(Context c, long id) { return call(c, "timer_cancel", "id", id); }
}
