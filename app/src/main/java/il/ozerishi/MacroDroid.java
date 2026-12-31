package il.ozerishi;

import android.app.ActivityManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * הפעלת מאקרו במאקרו דרואיד (MacroDroid) - בלי רשת: שידור לחבילה של מאקרו דרואיד בלבד.
 * במאקרו דרואיד: טריגר "Intent Received" עם הפעולה il.ozerishi.MACRO והפרמטר name = שם המאקרו.
 * מגיעים גם text (המילים שאחרי שם הפקודה) ו-reply_id (קוד חד-פעמי לתשובה).
 * תשובה (לא חובה): פעולה "Send Intent" מסוג Broadcast עם הפעולה il.ozerishi.REPLY, החבילה il.ozerishi,
 * ופרמטרים reply_id (הקוד שהתקבל) ו-text (מה לענות). מקבלים רק קוד ששלחנו בדקה האחרונה, ופעם אחת -
 * כך אפליקציה אחרת לא יכולה "לענות" בשם המאקרו.
 */
final class MacroDroid {
    private MacroDroid() { }

    static final String PKG = "com.arlosoft.macrodroid";
    /** מאקרו דרואיד של היום דורש אנדרואיד 6. זו גרסה ממרץ 2020 שמתאימה לאנדרואיד 4.2 ומעלה (נבדק באתר ב-22.12.2026). */
    static final String OLD_VERSION = "4.9.8.3";
    static final String OLD_URL = "https://www.apkmirror.com/apk/arlosoft/macrodroid-device-automation-2/macrodroid-device-automation-2-4-9-8-3-release/";
    /** אנדרואיד 6: החנות מציעה רק גרסה שדורשת אנדרואיד 7. */
    static final String VERSION_6 = "5.64.11";
    static final String URL_6 = "https://www.apkmirror.com/apk/arlosoft/macrodroid-device-automation-2/macrodroid-device-automation-5-64-11-release/";
    static final String STORE_URL = "https://play.google.com/store/apps/details?id=" + PKG;
    static final String ACTION = "il.ozerishi.MACRO";
    static final String ACTION_REPLY = "il.ozerishi.REPLY";
    static final String EXTRA_NAME = "name", EXTRA_TEXT = "text", EXTRA_REPLY_ID = "reply_id";
    /** כמה זמן קוד התשובה בתוקף. */
    static final long VALID_MS = 60 * 1000L;
    /** כמה מחכים לתשובה ממאקרו שמסומן "עונה" לפני שאומרים שהיא לא הגיעה. */
    static final long WAIT_MS = 8000L;

    /** לאן נשלחות התשובות (Core.deliver). */
    interface Sink {
        void reply(Assistant.Reply r);
    }

    private static final class Pending {
        final String title;
        final long at;

        Pending(String title, long at) {
            this.title = title;
            this.at = at;
        }
    }

    private static final Map<String, Pending> pending = new HashMap<>();
    private static final SecureRandom random = new SecureRandom();
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static Sink sink;
    private static Context appCtx;
    private static boolean registered;

    private static final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (i != null && ACTION_REPLY.equals(i.getAction())) onReply(i);
        }
    };

    /** נקרא פעם אחת (מ-Core): מאזין לתשובות כל עוד האפליקציה בזיכרון. */
    static synchronized void init(Context app, Sink s) {
        sink = s;
        appCtx = app.getApplicationContext();
        if (registered) return;
        registered = true;
        IntentFilter f = new IntentFilter(ACTION_REPLY);
        try {
            if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(receiver, f, Context.RECEIVER_EXPORTED);
            else app.registerReceiver(receiver, f);
        } catch (Throwable t) {
            Files.log("מאקרו דרואיד: רישום המאזין לתשובות נכשל: " + t);
        }
    }

    static boolean installed(Context c) {
        try {
            c.getPackageManager().getPackageInfo(PKG, 0);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Intent לפתיחת מאקרו דרואיד, או null. */
    static Intent launch(Context c) {
        try {
            Intent i = c.getPackageManager().getLaunchIntentForPackage(PKG);
            if (i != null) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            return i;
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * האם מאקרו דרואיד רץ כרגע. באנדרואיד ישן אפשר לבדוק (במכשיר עם מעט זיכרון המערכת סוגרת אותו לפעמים,
     * ואז המאקרו לא יקבל את הבקשה). מאנדרואיד 8 אי אפשר לדעת - מחזיר null.
     */
    @SuppressWarnings("deprecation")
    static Boolean running(Context c) {
        try {
            ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null || Build.VERSION.SDK_INT >= 26) return null;
            if (Build.VERSION.SDK_INT < 22) {
                // עד אנדרואיד 5.0 הרשימה כוללת את כל התהליכים
                List<ActivityManager.RunningAppProcessInfo> ps = am.getRunningAppProcesses();
                if (ps != null) {
                    for (ActivityManager.RunningAppProcessInfo p : ps) {
                        if (p.processName != null && p.processName.startsWith(PKG)) return true;
                        if (p.pkgList != null) for (String s : p.pkgList) if (PKG.equals(s)) return true;
                    }
                }
            }
            // עד אנדרואיד 7.1 הרשימה כוללת שירותים של כל האפליקציות
            List<ActivityManager.RunningServiceInfo> ss = am.getRunningServices(300);
            if (ss != null) {
                for (ActivityManager.RunningServiceInfo s : ss) {
                    if (s.service != null && PKG.equals(s.service.getPackageName())) return true;
                }
            }
            return false;
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * שולח למאקרו דרואיד בקשה להפעיל את המאקרו. title = כותרת כרטיס התשובה.
     * wait = המאקרו מסומן "עונה": אם תוך WAIT_MS לא הגיעה תשובה - נשלחת הודעה על כך.
     */
    static void send(Context c, String macro, String text, final String title, boolean wait) {
        final String code = Long.toString(random.nextLong() & Long.MAX_VALUE, 36);
        long now = System.currentTimeMillis();
        synchronized (MacroDroid.class) {
            expire(now);
            pending.put(code, new Pending(title, now));
        }
        Intent i = new Intent(ACTION).setPackage(PKG)
                .putExtra(EXTRA_NAME, macro)
                .putExtra(EXTRA_TEXT, text == null ? "" : text)
                .putExtra(EXTRA_REPLY_ID, code)
                .addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES | Intent.FLAG_RECEIVER_FOREGROUND);
        c.sendBroadcast(i);
        Files.log("מאקרו דרואיד: נשלח \"" + macro + "\"" + (text != null && text.length() > 0 ? " עם \"" + text + "\"" : ""));
        if (!wait) return;
        main.postDelayed(new Runnable() {
            @Override public void run() {
                boolean still;
                synchronized (MacroDroid.class) {
                    still = pending.containsKey(code);
                }
                if (!still) return; // כבר ענה
                // תשובה מאוחרת (עד דקה) עדיין תצטרף לכרטיס - לכן "עדיין"
                Assistant.Reply r = new Assistant.Reply("עדיין לא הגיעה תשובה מהמאקרו. אולי מאקרו דרואיד לא פועל כרגע, "
                        + "או שהמאקרו לא מוגדר לשלוח תשובה (בהגדרות > פקודות ומאקרו > חיבור למאקרו דרואיד).");
                r.title = title;
                r.append = true;
                r.speech = "עדיין אין תשובה מהמאקרו.";
                Context app = appCtx;
                Intent open = app != null ? launch(app) : null;
                if (open != null) r.act(Assistant.Action.Kind.INTENT, "פתח את מאקרו דרואיד", AssistantBase.uri(open));
                deliver(r);
            }
        }, WAIT_MS);
    }

    private static void expire(long now) {
        Iterator<Map.Entry<String, Pending>> it = pending.entrySet().iterator();
        while (it.hasNext()) if (now - it.next().getValue().at > VALID_MS) it.remove();
    }

    private static String str(Intent i, String key) {
        try {
            Object o = i.getExtras() != null ? i.getExtras().get(key) : null;
            return o == null ? null : String.valueOf(o);
        } catch (Throwable t) {
            return null; // Bundle פגום
        }
    }

    static void onReply(Intent i) {
        String code = str(i, EXTRA_REPLY_ID), text = str(i, EXTRA_TEXT);
        Pending p;
        synchronized (MacroDroid.class) {
            expire(System.currentTimeMillis());
            p = code == null ? null : pending.remove(code.trim());
        }
        if (p == null) {
            Files.log("מאקרו דרואיד: התקבלה תשובה בלי קוד תקף - לא הוצגה");
            return;
        }
        String t = text == null ? "" : text.trim();
        if (t.length() > 2000) t = t.substring(0, 2000) + "...";
        Assistant.Reply r = new Assistant.Reply(t.length() > 0 ? t : "המאקרו סיים.");
        r.title = p.title;
        r.append = true; // מצטרף לכרטיס "שלחתי" אם הוא עדיין האחרון
        r.speech = r.text;
        deliver(r);
    }

    private static void deliver(Assistant.Reply r) {
        Sink s;
        synchronized (MacroDroid.class) {
            s = sink;
        }
        if (s != null) s.reply(r);
    }
}
