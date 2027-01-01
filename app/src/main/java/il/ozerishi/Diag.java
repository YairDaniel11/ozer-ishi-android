// מקור: efrul/ozer-ishi-android ozer13/app/src/main/java/il/ozer/assistant/sys/Diag.java
package il.ozerishi;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Build;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * יומן אבחון לכל בקשה. כל בקשה שעוברת ב-{@link Core} (ask, confirm) נרשמת ב-files/trace.jsonl (פרטי לאפליקציה;
 * עד כ-192KB, והקודם ב-trace.old.jsonl) - אחרי שהתשובה כבר נשלחה למסך, בתהליכון המוח:
 * מאיפה הגיעה (קול, הקלדה, הצעה, כפתור, מקש...), הטקסט, הזמן, כמה זמן לקח, מה ההכתבה שמעה (לפני ואחרי תיקוני
 * שמיעה, וזמני הפענוח), שורות היומן הפנימי ({@link Files#log}) שנכתבו בזמן הטיפול, מאיפה בקוד באה התשובה
 * (origin), התשובה, הפעולות והמצב (רשימה/הכתבה...).
 * "שליחת יומן תקלות" בהגדרות מצרפת את הפירוט: הבקשות האחרונות בטקסט ההודעה, והכול (גם ההגדרות, עם קודים
 * מוסתרים, והקריסות) בקובץ המצורף. "ניקוי השיחה" בהגדרות מוחק גם את הפירוט ואת עותק השליחה.
 * שום דבר לא יוצא מהטלפון בלי שהמשתמש שלח.
 */
final class Diag {
    private Diag() {}

    // מקורות הבקשה
    static final String VOICE = "קול", TYPED = "הקלדה", CHIP = "הצעה", BUTTON = "כפתור", KEY = "מקש",
            SETTINGS = "מההגדרות", RETRY = "שוב, אחרי הרשאה", TEST = "בדיקה אוטומטית", CONFIRM = "כפתור אישור";

    /** גודל קובץ הפירוט לפני החלפה (ועוד קובץ קודם אחד): עד כ-384KB בסך הכול - יש מכשירים עם מעט מקום. */
    static final long MAX_TRACE = 192 * 1024;
    static final String TRACE = "trace.jsonl";
    /** עותק השליחה (מצורף להודעה), בתיקיית העבודה - כמו ב-SettingsActivity.shareLog. */
    static final String SENT = "log-sent.txt";

    private static volatile File dir;
    private static final ThreadLocal<List<String>> NOTES = new ThreadLocal<>();

    /** מ-Core: איפה נשמר הפירוט (גם למחיקה אחרי שליחה, בלי Context). */
    static void init(Context c) {
        try {
            dir = c.getApplicationContext().getFilesDir();
        } catch (Throwable ignored) {
        }
    }

    private static File dir(Context c) {
        File d = dir;
        if (d == null && c != null) {
            init(c);
            d = dir;
        }
        return d;
    }

    // ---------- הכרעת המסווג (נקודת חיבור) ----------

    /**
     * TODO(efrul-port: nlu): כשהמסווג (il.ozerishi.nlu) ייכנס - להציב כאן מימוש שמחזיר שורה קצרה:
     * "הכוונה 0.93 · משבצות... · אחריה: X 0.04". נקרא בתהליכון המוח אחרי שהתשובה כבר נשלחה, גם כשהכללים
     * הבינו לבד - כדי לראות ביומן מה המסווג היה חושב. null = אין מסווג (לא נרשם כלום).
     */
    interface Verdict {
        String of(String text);
    }

    static volatile Verdict verdict;

    // ---------- מקור הבקשה ----------

    private static volatile String hint;
    private static volatile long hintAt;

    /** ממי שקורא ל-MainActivity.submit / Core.ask: מאיפה הבקשה הבאה. ברירת המחדל - הקלדה. */
    static void source(String s) {
        hint = s;
        hintAt = SystemClock.uptimeMillis();
    }

    /** המקור של הבקשה הנוכחית (פעם אחת; רמז ישן מ-5 שניות לא נחשב). */
    static String takeSource() {
        String s = hint;
        hint = null;
        if (s == null || SystemClock.uptimeMillis() - hintAt > 5000) return TYPED;
        return s;
    }

    // ---------- מה ההכתבה שמעה ----------

    private static String hRaw, hFixed, hStats, pendingStats;
    private static long hAt;

    /** מ-Recognizer, רגע לפני onFinal: זמני הפענוח של ההכתבה הזו. */
    static synchronized void asrStats(String s) {
        pendingStats = s;
    }

    /** מ-Core.onFinal: מה נשמע ומה נשאר אחרי תיקוני השמיעה. נצמד לבקשה הקולית הבאה ב-30 השניות הקרובות. */
    static synchronized void heard(String raw, String fixed) {
        hRaw = raw;
        hFixed = fixed;
        hStats = pendingStats;
        pendingStats = null;
        hAt = SystemClock.elapsedRealtime();
    }

    private static synchronized DiagText.Obj takeHeard(String source, String text) {
        if (hRaw == null) return null;
        if (!DiagText.heardFits(hAt, SystemClock.elapsedRealtime(), VOICE.equals(source), text, hRaw, hFixed)) return null;
        DiagText.Obj o = new DiagText.Obj().put("engine", "הכתבה מובנית").put("raw", hRaw);
        if (hFixed != null && !hFixed.equals(hRaw)) o.put("fixed", hFixed);
        o.put("stats", hStats);
        hRaw = hFixed = hStats = null;
        return o;
    }

    // ---------- בקשה בטיפול (תהליכון המוח) ----------

    static final class Req {
        final String source, text;
        final long at = System.currentTimeMillis(), start = SystemClock.elapsedRealtime();
        final List<String> notes = new ArrayList<>();
        long ms;
        Assistant.Reply reply;
        String mode;

        Req(String source, String text) {
            this.source = source;
            this.text = text;
        }
    }

    /** תחילת טיפול: מכאן ועד {@link #done} שורות היומן הפנימי בתהליכון הזה נאספות לבקשה. */
    static Req begin(String source, String text) {
        try {
            Req q = new Req(source, text);
            NOTES.set(q.notes);
            return q;
        } catch (Throwable t) {
            return null;
        }
    }

    /** מ-Files.log: השורה נצמדת גם לבקשה שבטיפול בתהליכון הזה, אם יש. */
    static void note(String msg) {
        List<String> l = NOTES.get();
        if (l != null && l.size() < 50) l.add(DiagText.clip(msg, 500));
    }

    /**
     * מ-Reply (בבנאי): מאיפה בקוד נוצרה התשובה. מחושב רק בזמן טיפול בבקשה בתהליכון הזה -
     * כך שתשובות אחרות (טעינת השיחה, תזכורות) לא משלמות על מחסנית הקריאות.
     */
    static String origin() {
        if (NOTES.get() == null) return null;
        try {
            return DiagText.origin(new Throwable().getStackTrace());
        } catch (Throwable t) {
            return null;
        }
    }

    /** התשובה מוכנה: עוצרים את השעון ואת האיסוף. */
    static void done(Req q, Assistant.Reply r, Assistant a) {
        NOTES.remove();
        if (q == null) return;
        q.ms = SystemClock.elapsedRealtime() - q.start;
        q.reply = r;
        try {
            if (a != null) {
                q.mode = a.inDict() ? "הכתבה" : a.inList() ? "רשימה" : a.naming() ? "מחכה לשם לפקודה"
                        : a.hasPending() ? "מחכה לאישור" : null;
            }
        } catch (Throwable ignored) {
        }
    }

    /** הבקשה ל-trace.jsonl - אחרי שהתשובה כבר נשלחה למסך (deliver), בתהליכון המוח. */
    static void record(Context c, Req q) {
        if (q == null) return;
        try {
            File d = dir(c);
            if (d == null) return;
            DiagText.append(new File(d, TRACE), MAX_TRACE, line(q) + "\n");
        } catch (Throwable t) {
            Files.log("יומן אבחון: " + t);
        }
    }

    static String line(Req q) {
        DiagText.Obj o = new DiagText.Obj().put("at", q.at).put("src", q.source)
                .put("text", DiagText.clip(DiagText.request(q.text), DiagText.MAX_FIELD)).put("ms", q.ms);
        DiagText.Obj heard = takeHeard(q.source, q.text);
        if (DiagText.request(q.text).equals(q.text)) o.put("heard", heard);
        Verdict v = verdict;
        if (v != null) {
            String n;
            try {
                n = v.of(q.text);
            } catch (Throwable t) {
                n = "שגיאה בסיווג: " + t;
            }
            o.put("nlu", n);
        }
        o.put("log", q.notes);
        if (q.reply != null) o.put("reply", reply(q.reply));
        o.put("mode", q.mode);
        return o.toString();
    }

    private static DiagText.Obj reply(Assistant.Reply r) {
        DiagText.Obj o = new DiagText.Obj().put("title", r.title).put("text", r.secret ? DiagText.PRIVATE : DiagText.clip(r.text, DiagText.MAX_FIELD));
        if (r.speech != null && !r.secret && !r.speech.equals(r.text)) o.put("speech", DiagText.clip(r.speech, DiagText.MAX_FIELD));
        o.flag("error", r.error).flag("miss", r.notUnderstood).flag("append", r.append);
        o.put("origin", r.origin);
        if (r.secret) return o;
        o.put("actions", actions(r.actions));
        o.put("choices", actions(r.choices));
        o.put("offer", actions(r.offer));
        return o;
    }

    private static List<String> actions(List<Assistant.Action> l) {
        List<String> out = new ArrayList<>();
        if (l == null) return out;
        // עותק: המסך מוסיף "ערוך בהקלדה" לאותה רשימה בזמן הכתיבה (ConcurrentModificationException, יומן 21.12.2026)
        for (Object o : l.toArray()) {
            Assistant.Action a = (Assistant.Action) o;
            if (a == null) continue;
            // הציטוט מתוך מסמך או ספר (בשורה השנייה) לא נרשם: יכול להיות בו תוכן פרטי
            String label = a.label == null ? "(בוצע)" : a.mark != null && a.markFrom > 0 ? a.label.substring(0, Math.min(a.markFrom, a.label.length())).trim() : a.label;
            out.add(a.kind + " " + label + (a.arg == null ? "" : " → " + DiagText.clip(a.arg, 200)));
        }
        return out;
    }

    // ---------- מחיקה ----------

    /** "ניקוי השיחה" בהגדרות: מוחק את פירוט הבקשות ואת עותק השליחה האחרון. */
    static void clear(Context c) {
        reset();
        try {
            //noinspection ResultOfMethodCallIgnored
            new File(Files.dataDir(c), SENT).delete();
        } catch (Throwable ignored) {
        }
    }

    /** אחרי שליחת היומן (Files.resetLog): גם הפירוט מתחיל מחדש - השליחה הבאה תכיל רק את מה שקרה מאז. */
    static void reset() {
        File d = dir;
        if (d == null) return;
        File f = new File(d, TRACE);
        //noinspection ResultOfMethodCallIgnored
        DiagText.oldOf(f).delete();
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    // ---------- ייצוא (שליחת יומן תקלות) ----------

    /** הבקשות האחרונות, קריאות, עד maxChars בערך - לטקסט ההודעה. "" אם אין. */
    static String recentText(Context c, int maxChars) {
        try {
            File d = dir(c);
            File f = d == null ? null : new File(d, TRACE);
            if (f == null || !f.isFile()) return "";
            StringBuilder sb = new StringBuilder("=== הבקשות האחרונות ===\n");
            for (String line : DiagText.tail(Files.readUtf8(f), maxChars)) render(line, sb);
            return sb.append("\n=== היומן ===\n").toString();
        } catch (Throwable t) {
            return "(שגיאה בפירוט הבקשות: " + t + ")\n\n";
        }
    }

    /** מה שפרטי בטלפון הזה ({@link DiagText#own}), מההגדרות של עכשיו. */
    static List<java.util.regex.Pattern> own(Context c) {
        List<String> saved = new ArrayList<>();
        for (Map.Entry<String, ?> e : c.getSharedPreferences("ozer", Context.MODE_PRIVATE).getAll().entrySet())
            if (DiagText.numbersIn(e.getKey())) saved.add(String.valueOf(e.getValue()));
        String code = Prefs.findCode(c);
        return DiagText.own(saved, "איפה אתה".equals(code) ? null : code, Prefs.homeAddress(c));
    }

    /** כל שורה עוברת {@link DiagText#hide} לפני שהיא נכתבת. */
    private static final class Hidden extends Writer {
        private final Writer to;
        private final List<java.util.regex.Pattern> own;
        private final StringBuilder line = new StringBuilder();

        Hidden(Writer to, List<java.util.regex.Pattern> own) {
            this.to = to;
            this.own = own;
        }

        @Override public void write(char[] c, int off, int len) throws IOException {
            for (int i = off; i < off + len; i++) {
                line.append(c[i]);
                if (c[i] == '\n' || line.length() > 8192 && c[i] == ' ') put();
            }
        }

        private void put() throws IOException {
            to.write(DiagText.hide(line.toString(), own));
            line.setLength(0);
        }

        @Override public void flush() throws IOException {
            to.flush();
        }

        @Override public void close() throws IOException {
            put();
            to.close();
        }
    }

    private interface Part {
        void write(Writer w) throws Exception;
    }

    /** פרק שנכשל לא מפיל את הייצוא: השגיאה נכתבת במקומו. */
    private static void section(Writer w, String title, Part p) throws IOException {
        w.write("\n========== " + title + " ==========\n");
        try {
            p.write(w);
        } catch (Throwable t) {
            w.write("(שגיאה בפרק הזה: " + t + ")\n");
        }
    }

    /** הקובץ המצורף לשליחה: מכשיר, הגדרות (קודים מוסתרים), כל פירוט הבקשות, קריסות והיומן הפנימי. */
    static void writeExport(final Context c, File out, final File log) throws IOException {
        Writer w = new Hidden(new BufferedWriter(new OutputStreamWriter(new FileOutputStream(out), "UTF-8")), own(c));
        try {
            w.write("יומן עוזר אישי - נוצר " + stamp(System.currentTimeMillis()) + "\n");
            w.write("כולל תוכן אישי: בקשות, תשובות והגדרות. לשתף רק עם מי שסומכים עליו. מספרי טלפון וקודים מוסתרים.\n");
            section(w, "אפליקציה ומכשיר", new Part() {
                @Override public void write(Writer w) throws Exception { device(c, w); }
            });
            section(w, "הגדרות", new Part() {
                @Override public void write(Writer w) throws Exception { settings(c, w); }
            });
            section(w, "פירוט הבקשות, מהישנה לחדשה", new Part() {
                @Override public void write(Writer w) throws Exception { requests(c, w); }
            });
            section(w, "קריסות", new Part() {
                @Override public void write(Writer w) throws Exception {
                    File f = new File(Files.dataDir(c), "crash.txt");
                    w.write(f.isFile() ? Files.readUtf8(f) + "\n" : "אין.\n");
                }
            });
            section(w, "היומן", new Part() {
                @Override public void write(Writer w) throws Exception {
                    w.write(log != null && log.isFile() ? Files.readUtf8(log) : "אין.\n");
                }
            });
        } finally {
            w.close();
        }
    }

    private static void device(Context c, Writer w) throws Exception {
        w.write(SettingsActivity.versionBuild(c) + "\n");
        w.write("מכשיר: " + Build.MANUFACTURER + " " + Build.MODEL + " (" + Build.DEVICE + ")\n");
        w.write("אנדרואיד: " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")\n");
        w.write("שפה: " + Locale.getDefault() + "\n");
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        if (am != null) {
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            Runtime rt = Runtime.getRuntime();
            w.write("זיכרון: פנוי " + mb(mi.availMem) + (Build.VERSION.SDK_INT >= 16 ? " מתוך " + mb(mi.totalMem) : "")
                    + (mi.lowMemory ? " (נמוך)" : "") + " · התהליך " + mb(rt.totalMemory() - rt.freeMemory())
                    + " מתוך " + mb(rt.maxMemory()) + "\n");
        }
        w.write("אחסון פנוי: " + mb(c.getFilesDir().getUsableSpace()) + "\n");
    }

    private static void settings(Context c, Writer w) throws Exception {
        Map<String, ?> all = c.getSharedPreferences("ozer", Context.MODE_PRIVATE).getAll();
        for (Map.Entry<String, ?> e : new TreeMap<String, Object>(all).entrySet()) {
            w.write(e.getKey() + ": " + (DiagText.numbersIn(e.getKey()) ? DiagText.hideAll(String.valueOf(e.getValue())) : DiagText.mask(e.getKey(), e.getValue())) + "\n");
        }
    }

    private static void requests(Context c, Writer w) throws Exception {
        File d = dir(c);
        int n = 0;
        for (String name : new String[]{DiagText.oldOf(new File(TRACE)).getName(), TRACE}) {
            File f = d == null ? null : new File(d, name);
            if (f == null || !f.isFile()) continue;
            StringBuilder sb = new StringBuilder();
            for (String line : Files.readUtf8(f).split("\n")) {
                if (line.trim().isEmpty()) continue;
                render(line, sb);
                n++;
                if (sb.length() > 16 * 1024) {
                    w.write(sb.toString());
                    sb.setLength(0);
                }
            }
            w.write(sb.toString());
        }
        if (n == 0) w.write("אין (מאז השליחה הקודמת או הניקוי).\n");
    }

    /** שורת JSON אחת -> כמה שורות קריאות. שורה פגומה נכתבת כמו שהיא. */
    static void render(String line, StringBuilder o) {
        JSONObject q;
        try {
            q = new JSONObject(line);
        } catch (JSONException e) {
            o.append(line).append('\n');
            return;
        }
        o.append("\n— ").append(stamp(q.optLong("at"))).append(" · ").append(q.optString("src"))
                .append(" · ").append(q.optLong("ms")).append("ms\n");
        o.append("  בקשה: ").append(q.optString("text")).append('\n');
        JSONObject h = q.optJSONObject("heard");
        if (h != null) {
            o.append("  נשמע (").append(h.optString("engine")).append("): ").append(h.optString("raw"));
            if (h.has("fixed")) o.append(" -> אחרי תיקוני שמיעה: ").append(h.optString("fixed"));
            if (h.has("stats")) o.append(" · ").append(h.optString("stats"));
            o.append('\n');
        }
        if (q.has("nlu")) o.append("  המסווג: ").append(q.optString("nlu")).append('\n');
        list(o, "  יומן: ", q.optJSONArray("log"));
        JSONObject r = q.optJSONObject("reply");
        if (r != null) {
            if (r.has("origin")) o.append("  מקור התשובה: ").append(r.optString("origin")).append('\n');
            StringBuilder t = new StringBuilder();
            if (r.has("title")) t.append('[').append(r.optString("title")).append("] ");
            t.append(r.optString("text"));
            o.append("  תשובה").append(r.optBoolean("error") ? " (שגיאה)" : "").append(r.optBoolean("miss") ? " (לא הבין)" : "")
                    .append(r.optBoolean("append") ? " (המשך)" : "").append(": ").append(oneLine(t.toString().trim())).append('\n');
            if (r.has("speech")) o.append("  הקראה: ").append(oneLine(r.optString("speech"))).append('\n');
            list(o, "  כפתור: ", r.optJSONArray("actions"));
            list(o, "  בחירה: ", r.optJSONArray("choices"));
            list(o, "  הצעה: ", r.optJSONArray("offer"));
        }
        if (q.has("mode")) o.append("  מצב: ").append(q.optString("mode")).append('\n');
    }

    private static void list(StringBuilder o, String prefix, JSONArray a) {
        for (int i = 0; a != null && i < a.length(); i++) o.append(prefix).append(oneLine(a.optString(i))).append('\n');
    }

    private static String stamp(long t) {
        return t <= 0 ? "-" : new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(new Date(t));
    }

    private static String mb(long bytes) {
        return String.format(Locale.ROOT, "%.0fMB", bytes / 1048576.0);
    }

    private static String oneLine(String s) {
        return s == null ? "" : s.replace("\n", " ⏎ ");
    }
}
