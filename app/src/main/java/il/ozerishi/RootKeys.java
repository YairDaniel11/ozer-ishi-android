package il.ozerishi;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * קיצור מקש עם root, בלי שירות נגישות: קורא את אירועי המקשים ישירות מהמערכת (su -c getevent)
 * ולחיצה ארוכה על המקש שנלמד: בשדה כתיבה - הכתבה לתוך השדה (TypeIme), אחרת - פותחת את העוזר ומקשיבה.
 * המקש עצמו ממשיך לעבוד כרגיל (לא "נבלע"), ולכן עדיף מקש שלחיצה ארוכה עליו לא עושה כלום.
 */
public class RootKeys extends Service {
    private static final long LONG_MS = 600;
    /** "/dev/input/event2: EV_KEY  KEY_VOLUMEDOWN  DOWN" (getevent -l). */
    private static final Pattern KEY = Pattern.compile("EV_KEY\\s+(\\S+)\\s+(DOWN|UP|REPEAT|0+1|0+0|0+2)\\b");
    /** "[   1234.567890] /dev/input/..." (getevent -t): זמן האירוע בשניות. */
    private static final Pattern TIME = Pattern.compile("^\\[\\s*(\\d+)\\.(\\d{1,6})\\]");

    private final Handler h = new Handler(Looper.getMainLooper());
    private volatile Process proc;
    private volatile boolean stop;

    /** זמן הלחיצה לפי getevent (מילישניות), ואם כבר הופעלה הלחיצה הארוכה הנוכחית. */
    private long downAt = -1;
    private volatile boolean fired;

    private final Runnable longPress = new Runnable() {
        @Override public void run() {
            if (fired) return;
            fired = true;
            // שירות הנגישות מטפל במקש רק אם נבחר בו מקש קיצור; אחרת הוא לא סיבה לוותר
            if (Keys.running() && Prefs.KEY_CODES[Prefs.shortcutKey(RootKeys.this)] != 0) {
                Files.log("קיצור מקש (root): לחיצה ארוכה - שירות הנגישות כבר מטפל במקש");
                return;
            }
            // העוזר עצמו פתוח (גם ההגדרות): שם יש לו מקשים משלו, ולחיצה כאן רק הייתה פותחת חלונית
            if (Core.ownScreenInFront()) {
                Files.log("קיצור מקש (root): לחיצה ארוכה בתוך העוזר - מתעלם");
                return;
            }
            Files.log("קיצור מקש (root): לחיצה ארוכה");
            Keys.stillDown(-1);
            TypeIme.begin(RootKeys.this); // שדה כתיבה בפוקוס - הכתבה אליו; אחרת - העוזר
        }
    };

    /** מפעיל/עוצר את השירות לפי ההגדרות. */
    static void apply(Context c) {
        Intent i = new Intent(c, RootKeys.class);
        try {
            String k = Prefs.rootKey(c);
            if (k.length() > 0 && unsafeKey(k)) {
                // מקש ניווט/מערכת שנשמר בגרסה ישנה (למשל חץ למטה): לחיצה ארוכה עליו היא גלילה רגילה,
                // והעוזר נפתח "לבד" (18.12.2026). מכבים, וצריך ללמד מקש אחר.
                Files.log("קיצור מקש (root): " + k + " הוא מקש ניווט/מערכת - הקיצור כובה, צריך ללמד מקש אחר");
                Prefs.setRootKey(c, "");
                k = "";
            }
            if (k.length() > 0 && Link.hasSu()) c.startService(i);
            else c.stopService(i);
        } catch (Throwable t) {
            Files.log("קיצור מקש (root) לא הופעל: " + t);
        }
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    private volatile Thread worker;

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        // תהליכון אחד בלבד (קודם proc עוד היה null בזמן ש-su עולה, וקריאה שנייה פתחה עוד getevent)
        Thread w = worker;
        if (w == null || !w.isAlive()) {
            stop = false;
            w = new Thread(new Runnable() {
                @Override public void run() { loop(); }
            }, "root-keys");
            worker = w;
            w.start();
        }
        return START_STICKY;
    }

    private void loop() {
        int fails = 0;
        String flags = "-tql";
        while (!stop && fails < 5) {
            int lines = 0;
            long t0 = System.currentTimeMillis();
            try {
                // -t: זמן לכל אירוע. בחלק מהמכשירים הפלט של getevent מגיע באיחור (נאגר) - ואז הלחיצה והשחרור
                // מגיעים יחד, והטיימר לבד לא יזהה לחיצה ארוכה (נראה שזה מה שקרה ב-Qin: "נלמד" אבל לא עובד).
                // לכן מחליטים גם לפי הזמנים שבשורות עצמן: אירוע חזרה (REPEAT) או שחרור אחרי LONG_MS.
                Process p = Runtime.getRuntime().exec(new String[]{"su", "-c", "getevent " + flags});
                proc = p;
                String want = Prefs.rootKey(this);
                Files.log("קיצור מקש (root): מאזין ל-" + want);
                BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), "UTF-8"));
                String line;
                int logged = 0;
                while (!stop && (line = r.readLine()) != null) {
                    lines++;
                    Matcher m = KEY.matcher(line);
                    if (!m.find()) continue;
                    want = Prefs.rootKey(this); // מקש שנלמד מחדש - בלי להפעיל את השירות מחדש
                    if (!want.equals(m.group(1)) || unsafeKey(want)) continue;
                    String v = m.group(2);
                    long at = eventMs(line);
                    // אירוע ישן שהגיע באיחור (הפלט של getevent נאגר ומגיע במנות): לא מפעילים עליו כלום,
                    // אחרת לחיצה מלפני כמה שניות פותחת את העוזר כשלוחצים על מקש אחר
                    if (stale(at, android.os.SystemClock.uptimeMillis(), System.currentTimeMillis())) {
                        downAt = -1;
                        continue;
                    }
                    if (logged < 6) { // יומן קצר לאבחון (בלי להציף): מתי הגיעה כל שורה ביחס לזמן האירוע
                        logged++;
                        Files.log("קיצור מקש (root): " + v + (at >= 0 ? " t=" + at : ""));
                    }
                    if (v.equals("DOWN") || v.matches("0+1")) {
                        fired = false;
                        downAt = at;
                        h.removeCallbacks(longPress);
                        // מחליטים רק לפי האירועים עצמם, בלי טיימר. ב-Qin הפלט של getevent מגיע באיחור ובמנות:
                        // שורת השחרור של לחיצה קצרה הגיעה לפעמים אחרי יותר מ-600ms, והטיימר "זיהה" לחיצה ארוכה
                        // על כל לחיצה על המקש (18.12.2026: חזור/המקש הימני פתחו הכתבה והקשבה בכל אפליקציה).
                    } else if (v.equals("REPEAT") || v.matches("0+2")) {
                        // חזרה של המקש נוצרת רק כשהוא באמת מוחזק. בלי זמנים (getevent ישן) - היא לבדה מספיקה
                        if (!fired && (at < 0 || heldLong(downAt, at))) fire();
                    } else if (v.equals("UP") || v.matches("0+0")) {
                        h.removeCallbacks(longPress);
                        if (!fired && heldLong(downAt, at)) fire();
                        downAt = -1;
                    }
                }
                p.destroy();
            } catch (Throwable t) {
                Files.log("קיצור מקש (root): " + t);
            }
            proc = null;
            // getevent ישן שלא מכיר -t יוצא מיד בלי פלט: חוזרים לדגלים הישנים (בלי זמנים - רק הטיימר)
            if (lines == 0 && flags.equals("-tql")) {
                flags = "-ql";
                Files.log("קיצור מקש (root): getevent בלי -t");
            }
            // getevent נסגר (או su סירב) - מנסים שוב, אבל לא בלולאה מהירה
            fails = System.currentTimeMillis() - t0 < 5000 ? fails + 1 : 0;
            if (!stop) try { Thread.sleep(2000); } catch (InterruptedException e) { break; }
        }
        if (fails >= 5) Files.log("קיצור מקש (root): getevent לא עובד - הפסקתי לנסות");
    }

    private void fire() {
        h.removeCallbacks(longPress);
        h.post(longPress);
    }

    /** אירוע שהגיע יותר מ-STALE_MS אחרי שקרה. זמן לא מוכר (או שעון אחר) - לא נחשב ישן. */
    static boolean stale(long at, long uptime, long wall) {
        if (at < 0) return false;
        long now = at > 100000000000L ? wall : uptime; // חלק מהמכשירים נותנים זמן אמת ולא זמן מאז ההפעלה
        long lag = now - at;
        return lag > STALE_MS && lag < 3600000L;
    }

    static final long STALE_MS = 1500;

    /**
     * מקשי ניווט ומערכת לא מתאימים לקיצור: לחיצה ארוכה עליהם היא שימוש רגיל (גלילה, חזור, אישור),
     * והקיצור "נדלק" בלי כוונה.
     */
    static boolean unsafeKey(String key) {
        if (key == null) return true;
        String k = key.startsWith("KEY_") ? key.substring(4) : key;
        return k.matches("UP|DOWN|LEFT|RIGHT|ENTER|KPENTER|OK|SELECT|BACK|HOME|MENU|POWER|SLEEP|WAKEUP|SEND|END|ENDCALL|CALL|PHONE"
                + "|TAB|ESC|SPACE|BACKSPACE|DELETE|PAGEUP|PAGEDOWN|DPAD_.*|BTN_.*|ABS_.*|COMPOSE|APPSELECT");
    }

    /** שם המקש לתצוגה: "KEY_0" -> "0", "KEY_BACK" -> "חזור". */
    static String label(String key) {
        if (key == null || key.length() == 0) return "כבוי";
        String k = key.startsWith("KEY_") ? key.substring(4) : key;
        if (k.matches("\\d")) return k;
        if (k.equals("BACK")) return "חזור";
        if (k.equals("STAR") || k.equals("KPASTERISK")) return "✱";
        if (k.equals("POUND") || k.equals("NUMERIC_POUND")) return "#";
        if (k.equals("VOLUMEUP")) return "הגברת עוצמה";
        if (k.equals("VOLUMEDOWN")) return "הנמכת עוצמה";
        if (k.equals("UP") || k.equals("DOWN") || k.equals("LEFT") || k.equals("RIGHT")) return "חץ / מקש מערכת (" + key + ")";
        return key;
    }

    /** האם המקש הוחזק לפחות LONG_MS לפי זמני האירועים (-1 = לא ידוע). */
    static boolean heldLong(long down, long now) {
        return down >= 0 && now >= 0 && now - down >= LONG_MS;
    }

    /** זמן האירוע במילישניות מתוך שורת getevent -t, או -1. */
    static long eventMs(String line) {
        Matcher t = TIME.matcher(line);
        if (!t.find()) return -1;
        String frac = (t.group(2) + "000000").substring(0, 6);
        return Long.parseLong(t.group(1)) * 1000 + Long.parseLong(frac) / 1000;
    }

    @Override public void onDestroy() {
        stop = true;
        h.removeCallbacks(longPress);
        Process p = proc;
        if (p != null) p.destroy();
        super.onDestroy();
    }

    /**
     * לימוד המקש: מחכה עד ms לשתי לחיצות ברצף על אותו מקש ומחזיר את שמו (KEY_...), או null.
     * נקרא מתהליכון רקע. בפעם הראשונה ה-root מבקש אישור - גם הזמן הזה בתוך ms.
     */
    static String learn(final long ms) {
        final Process[] box = new Process[1];
        try {
            final Process p = Runtime.getRuntime().exec(new String[]{"su", "-c", "getevent -ql"});
            box[0] = p;
            Thread killer = new Thread(new Runnable() {
                @Override public void run() {
                    try { Thread.sleep(ms); } catch (InterruptedException ignored) { }
                    p.destroy();
                }
            });
            killer.start();
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), "UTF-8"));
            String line;
            // אותו מקש פעמיים ברצף: לחיצה אחת מקרית (חץ, אישור, חזור) נלמדה פעם כמקש הקיצור,
            // ואז כל לחיצה רגילה עליו פתחה את העוזר (18.12.2026)
            String first = null;
            while ((line = r.readLine()) != null) {
                Matcher m = KEY.matcher(line);
                if (m.find() && (m.group(2).equals("DOWN") || m.group(2).matches("0+1"))) {
                    String k = m.group(1);
                    if (unsafeKey(k)) continue; // חצים, אישור, חזור וכו' לא נלמדים
                    if (k.equals(first)) {
                        p.destroy();
                        return k;
                    }
                    first = k;
                }
            }
        } catch (Throwable t) {
            Files.log("לימוד מקש (root): " + t);
        } finally {
            if (box[0] != null) box[0].destroy();
        }
        return null;
    }
}
