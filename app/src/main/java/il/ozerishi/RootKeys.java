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
 * ולחיצה ארוכה על המקש שנלמד פותחת את העוזר ומקשיבה. המקש עצמו ממשיך לעבוד כרגיל (לא "נבלע"),
 * ולכן עדיף מקש שלחיצה ארוכה עליו לא עושה כלום (למשל ✱). בלי הכתבה לתוך שדה - זה דורש נגישות.
 */
public class RootKeys extends Service {
    private static final long LONG_MS = 600;
    /** "/dev/input/event2: EV_KEY  KEY_VOLUMEDOWN  DOWN" (getevent -l). */
    private static final Pattern KEY = Pattern.compile("EV_KEY\\s+(\\S+)\\s+(DOWN|UP|REPEAT|0+1|0+0|0+2)\\b");

    private final Handler h = new Handler(Looper.getMainLooper());
    private volatile Process proc;
    private volatile boolean stop;

    private final Runnable longPress = new Runnable() {
        @Override public void run() {
            if (Keys.running()) return; // שירות הנגישות כבר מטפל במקש
            Intent i = new Intent(RootKeys.this, MainActivity.class);
            i.setAction(Widget.ACTION_LISTEN);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            try {
                startActivity(i);
            } catch (Throwable t) {
                Files.log("קיצור מקש (root): " + t);
            }
        }
    };

    /** מפעיל/עוצר את השירות לפי ההגדרות. */
    static void apply(Context c) {
        Intent i = new Intent(c, RootKeys.class);
        try {
            if (Prefs.rootKey(c).length() > 0 && Link.hasSu()) c.startService(i);
            else c.stopService(i);
        } catch (Throwable t) {
            Files.log("קיצור מקש (root) לא הופעל: " + t);
        }
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (proc == null) {
            stop = false;
            new Thread(new Runnable() {
                @Override public void run() { loop(); }
            }, "root-keys").start();
        }
        return START_STICKY;
    }

    private void loop() {
        final String want = Prefs.rootKey(this);
        int fails = 0;
        while (!stop && fails < 5) {
            long t0 = System.currentTimeMillis();
            try {
                Process p = Runtime.getRuntime().exec(new String[]{"su", "-c", "getevent -ql"});
                proc = p;
                Files.log("קיצור מקש (root): מאזין ל-" + want);
                BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), "UTF-8"));
                String line;
                while (!stop && (line = r.readLine()) != null) {
                    Matcher m = KEY.matcher(line);
                    if (!m.find() || !want.equals(m.group(1))) continue;
                    String v = m.group(2);
                    if (v.equals("DOWN") || v.matches("0+1")) {
                        h.removeCallbacks(longPress);
                        h.postDelayed(longPress, LONG_MS);
                    } else if (v.equals("UP") || v.matches("0+0")) {
                        h.removeCallbacks(longPress);
                    }
                }
                p.destroy();
            } catch (Throwable t) {
                Files.log("קיצור מקש (root): " + t);
            }
            proc = null;
            // getevent נסגר (או su סירב) - מנסים שוב, אבל לא בלולאה מהירה
            fails = System.currentTimeMillis() - t0 < 5000 ? fails + 1 : 0;
            if (!stop) try { Thread.sleep(2000); } catch (InterruptedException e) { break; }
        }
        if (fails >= 5) Files.log("קיצור מקש (root): getevent לא עובד - הפסקתי לנסות");
    }

    @Override public void onDestroy() {
        stop = true;
        h.removeCallbacks(longPress);
        Process p = proc;
        if (p != null) p.destroy();
        super.onDestroy();
    }

    /**
     * לימוד המקש: מחכה עד ms ללחיצה הראשונה ומחזיר את שם המקש (KEY_...), או null.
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
            while ((line = r.readLine()) != null) {
                Matcher m = KEY.matcher(line);
                if (m.find() && (m.group(2).equals("DOWN") || m.group(2).matches("0+1"))) {
                    p.destroy();
                    return m.group(1);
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
