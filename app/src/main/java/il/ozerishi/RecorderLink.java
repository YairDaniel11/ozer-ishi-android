package il.ozerishi;

import android.content.Context;

/**
 * המקליט (il.ozerishi.recorder): הקלטות ארוכות בשירות קדמי. החוזה - docs/link.md במאגר ozer-recorder-android.
 * מצב (בתשובות start/pause/resume/status/bookmark): state = idle / recording / paused / saving, elapsed_ms, bookmarks, name, path.
 */
final class RecorderLink {
    private RecorderLink() {}

    static boolean available(Context c) { return Link.available(c, Link.RECORDER); }

    private static Link.Result call(Context c, String m, Object... kv) { return Link.call(c, Link.RECORDER, m, Link.args(kv)); }

    /**
     * מתחיל הקלטה. באנדרואיד 11+ כשהמקליט לא בחזית: ok=false ו-need_activity=true - אז פותחים את recordIntent.
     * כבר מקליט: ok=false, "כבר מקליט.".
     */
    static Link.Result start(Context c, String name) { return call(c, "start", "name", name); }

    /** המסך שמתחיל להקליט מיד (activity-alias מוגן בהרשאת החיבור) - כשהמקליט לא יכול להתחיל מהרקע. */
    static android.content.Intent recordIntent(String name) {
        android.content.Intent i = new android.content.Intent("il.ozerishi.recorder.action.RECORD").setPackage(Link.RECORDER)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
        if (name != null) i.putExtra("name", name);
        return i;
    }

    static Link.Result bookmark(Context c) { return call(c, "bookmark"); }
    static Link.Result pause(Context c) { return call(c, "pause"); }
    static Link.Result resume(Context c) { return call(c, "resume"); }
    /** state; אם נשמר תוך 800ms: id, name, path (או uri באנדרואיד 10+), duration_ms. אחרת state=saving. */
    static Link.Result stop(Context c) { return call(c, "stop"); }
    /** מצב ההקלטה + last (JSON של ההקלטה האחרונה שנשמרה). */
    static Link.Result status(Context c) { return call(c, "status"); }
    /** count, json = [{id, name, title, path, uri, size, date, duration_ms, format, source, bookmarks}], החדשה קודם. source = own / stock / all. */
    static Link.Result list(Context c, int limit, String source) { return call(c, "list", "limit", limit, "source", source); }
    /** id = שם הקובץ (כמו ב-list). הקלטות "stock/..." לא נמחקות. */
    static Link.Result delete(Context c, String id) { return call(c, "delete", "id", id); }
}
