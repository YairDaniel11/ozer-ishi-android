package il.ozerishi;

import android.content.Context;

/** המקליט (il.ozerishi.recorder): הקלטות ארוכות בשירות קדמי. החוזה - docs/ecosystem.md 2.4. */
final class RecorderLink {
    private RecorderLink() {}

    static boolean available(Context c) { return Link.available(c, Link.RECORDER); }

    private static Link.Result call(Context c, String m, Object... kv) { return Link.call(c, Link.RECORDER, m, Link.args(kv)); }

    /** מחזיר path. */
    static Link.Result start(Context c, String name) { return call(c, "start", "name", name); }
    static Link.Result pause(Context c) { return call(c, "pause"); }
    static Link.Result resume(Context c) { return call(c, "resume"); }
    /** מחזיר path, duration_ms. */
    static Link.Result stop(Context c) { return call(c, "stop"); }
    /** state = idle / recording / paused, path, elapsed_ms. */
    static Link.Result status(Context c) { return call(c, "status"); }
    /** [{path, name, duration_ms, date}], החדשה קודם. */
    static Link.Result list(Context c, int limit) { return call(c, "list", "limit", limit); }
    static Link.Result delete(Context c, String path) { return call(c, "delete", "path", path); }
}
