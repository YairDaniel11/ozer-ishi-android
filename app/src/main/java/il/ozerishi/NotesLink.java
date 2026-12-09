package il.ozerishi;

import android.content.Context;
import android.content.Intent;

/** הפנקס (il.ozerishi.notes): פתקים. החוזה - docs/ecosystem.md 2.4. */
final class NotesLink {
    private NotesLink() {}

    static boolean available(Context c) { return Link.available(c, Link.NOTES); }

    private static Link.Result call(Context c, String m, Object... kv) { return Link.call(c, Link.NOTES, m, Link.args(kv)); }

    /** [{uid, title, display, preview, folder, created, updated, pinned, ...}], החדש קודם. q = חיפוש (או null). */
    static Link.Result list(Context c, String q, int limit) { return call(c, "list", "q", q, "limit", limit); }

    /** index 1 = הפתק האחרון. מחזיר uid, title, display, text, updated, folder. אין פתק: ok=false. */
    static Link.Result get(Context c, String uid, int index) {
        return uid != null ? call(c, "get", "uid", uid) : call(c, "get", "index", index);
    }

    /** מחזיר uid. */
    static Link.Result add(Context c, String text, String title) { return call(c, "add", "text", text, "title", title, "source", "ozer"); }
    static Link.Result append(Context c, String uid, String text) { return call(c, "append", "uid", uid, "text", text); }
    /** לסל המחזור. */
    static Link.Result delete(Context c, String uid) { return call(c, "delete", "uid", uid); }
    static Link.Result restore(Context c, String uid) { return call(c, "restore", "uid", uid); }
    /** count. */
    static Link.Result count(Context c) { return call(c, "count"); }

    /** פתיחת פתק בעורך (Activity מיוצא שמוגן בהרשאת החיבור). */
    static Intent open(String uid) {
        return new Intent().setClassName(Link.NOTES, "il.ozerishi.notes.OpenNote").putExtra("uid", uid)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }
}
