package il.ozerishi;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

import java.io.File;

/**
 * הכיוון ההפוך של Link (ecosystem 2.3 שלב ב'): שירותי העוזר לאפליקציות הנלוות, ב-content://il.ozerishi.link
 * דרך call() בלבד. החוזה המלא: docs/ecosystem.md 2.3.
 * <ul>
 * <li>{@code info} - ok, api=1, version, transcribe=true.</li>
 * <li>{@code transcribe} - extras path (נתיב מלא לקובץ שמע: wav/m4a/aac/mp3/ogg). התמלול רץ ברקע (בערך באורך
 *     ההקלטה ב-Qin); מחזיר מיד ok, queued (כמה לפניו בתור), out (נתיב קובץ ה-txt שייכתב).
 *     בסיום: broadcast {@link #ACTION_TRANSCRIBED} מוגן בהרשאת LINK, עם path, out, ok, text (עד 4000 תווים), error.
 *     התמלול לא נכנס לשיחה בעוזר.</li>
 * <li>{@code transcript} - extras path: ready (האם יש תמלול), out, text.</li>
 * </ul>
 * call() לא נבדק מול android:permission של ה-Provider - ההרשאה נבדקת כאן.
 */
public class LinkProvider extends ContentProvider {
    static final String PERMISSION = "il.ozerishi.permission.LINK";
    static final String ACTION_TRANSCRIBED = "il.ozerishi.action.TRANSCRIBED";

    @Override public boolean onCreate() { return true; }

    @Override public Bundle call(String method, String arg, Bundle extras) {
        Context c = getContext();
        Bundle r = new Bundle();
        if (c == null) return fail(r, "העוזר לא מוכן.");
        if (c.checkCallingOrSelfPermission(PERMISSION) != PackageManager.PERMISSION_GRANTED) {
            return fail(r, "אין הרשאת חיבור לעוזר.");
        }
        String path = extras != null ? extras.getString("path") : null;
        if (path == null) path = arg;
        try {
            switch (method == null ? "" : method) {
                case "info": {
                    r.putBoolean("ok", true);
                    r.putInt("api", 1);
                    r.putString("version", SettingsActivity.versionName(c));
                    r.putBoolean("transcribe", true);
                    r.putString("summary", "עוזר אישי");
                    return r;
                }
                case "transcribe": {
                    File f = path == null ? null : new File(path);
                    if (f == null || !f.isFile()) return fail(r, "קובץ ההקלטה לא נמצא.");
                    if (!f.canRead()) return fail(r, "לעוזר אין הרשאה לקרוא את קובץ ההקלטה.");
                    Core core = Core.get(c);
                    int pos = core.transcribe(f, false);
                    r.putBoolean("ok", true);
                    r.putInt("queued", pos);
                    r.putString("out", core.transcriptFile(f).getAbsolutePath());
                    return r;
                }
                case "transcript": {
                    if (path == null) return fail(r, "חסר path.");
                    File out = Core.get(c).transcriptFile(new File(path));
                    r.putBoolean("ok", true);
                    r.putString("out", out.getAbsolutePath());
                    boolean ready = out.isFile();
                    r.putBoolean("ready", ready);
                    if (ready) r.putString("text", Files.readUtf8(out));
                    return r;
                }
                default:
                    return fail(r, "פעולה לא מוכרת: " + method);
            }
        } catch (Throwable t) {
            return fail(r, Files.why(t));
        }
    }

    /** הודעה לאפליקציות הנלוות שהתמלול הסתיים (נשלח מ-Core). */
    static void announce(Context c, File audio, File out, String text, String error) {
        Intent i = new Intent(ACTION_TRANSCRIBED)
                .putExtra("path", audio.getAbsolutePath())
                .putExtra("out", out.getAbsolutePath())
                .putExtra("ok", error == null)
                .putExtra("text", text == null ? "" : text.length() > 4000 ? text.substring(0, 4000) : text);
        if (error != null) i.putExtra("error", error);
        try {
            c.sendBroadcast(i, PERMISSION);
        } catch (Throwable t) {
            Files.log("הודעת תמלול: " + t);
        }
    }

    private static Bundle fail(Bundle r, String error) {
        r.putBoolean("ok", false);
        r.putString("error", error);
        return r;
    }

    @Override public Cursor query(Uri uri, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues v) { return null; }
    @Override public int delete(Uri uri, String s, String[] a) { return 0; }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
}
