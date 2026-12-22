// מקור: efrul/ozer-ishi-android ozer13/app/src/main/java/il/ozer/assistant/sys/RuleRunner.java (וגם CallReceiver, AlarmReceiver, Notify.rule, Core.automation)
package il.ozerishi;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.telephony.TelephonyManager;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * הצד של אנדרואיד בכללי האוטומציה ({@link Rules}): מקבל אירועים (טעינה, שיחה נכנסת, התראה), מפעיל כללים מיד או
 * בשעון, ומריץ את הפעולה בעוזר. האפליקציה פתוחה - התשובה בשיחה כמו כל תשובה; אחרת - הקראה והתראה, ופעולה שצריכה
 * מסך (חיוג, פתיחת אפליקציה, טיימר) מחכה ללחיצה על ההתראה.
 * באנדרואיד 4.4 חיבור/ניתוק מטען מגיעים ל-receiver שבמניפסט גם כשהאפליקציה סגורה; מאנדרואיד 8 לא - שם נרשמים
 * בזמן ריצה, כל עוד התהליך חי (העוזר פתוח, "פעולה ברקע" או גישה להתראות).
 * ה-receiver כבוי כשאין כללים (setComponentEnabledSetting), כדי שבלי כללים שום שיחה/טעינה לא תעיר את התהליך.
 */
final class RuleRunner {
    private RuleRunner() {}

    static final String ACTION_DUE = "il.ozerishi.RULE_DUE";
    /** לחיצה על התראה של כלל: מזהה התשובה שמחכה, והבקשה של הכלל (אם התהליך התחלף בינתיים). */
    static final String EXTRA_WAIT = "rule_wait", EXTRA_ASK = "rule_ask";
    private static final String CHANNEL = "rules";
    /** מזהה התראה של כלל = NOTIFY_BASE + מספר הכלל (הפעלה חוזרת מחליפה את הקודמת). */
    private static final int NOTIFY_BASE = 5100000;

    // ---------- Host: שמירה בהעדפות, שעונים, אנשי קשר ----------

    static final class AndroidHost implements Rules.Host {
        private final Context c;

        AndroidHost(Context c) {
            this.c = c.getApplicationContext();
        }

        @Override public String rules() { return Prefs.rules(c); }
        @Override public void setRules(String s) { Prefs.setRules(c, s); }
        @Override public String due() { return Prefs.rulesDue(c); }
        @Override public void setDue(String s) { Prefs.setRulesDue(c, s); }
        @Override public long now() { return System.currentTimeMillis(); }

        @Override public void schedule(int alarmId, long at) {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            PendingIntent pi = duePending(c, alarmId);
            // מאנדרואיד 12 התראה מדויקת דורשת הרשאה מיוחדת; שם מסתפקים בתזמון רגיל (כמו בתזכורות)
            if (Build.VERSION.SDK_INT >= 31) am.set(AlarmManager.RTC_WAKEUP, at, pi);
            else am.setExact(AlarmManager.RTC_WAKEUP, at, pi);
        }

        @Override public void unschedule(int alarmId) {
            ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).cancel(duePending(c, alarmId));
        }

        @Override public boolean callerIs(String name, String number) {
            String n = nickname(name);
            try {
                for (Contacts.Person p : Contacts.find(c, n != null ? n : name, 3)) {
                    for (String x : p.numbers) if (Rules.sameNumber(x, number)) return true;
                }
            } catch (Throwable e) {
                Files.log("כללים: אנשי קשר: " + e);
            }
            return false;
        }

        @Override public String nickname(String name) {
            return Prefs.nickname(c, name);
        }
    }

    private static PendingIntent duePending(Context c, int alarmId) {
        Intent i = new Intent(c, Receiver.class).setAction(ACTION_DUE).putExtra("id", alarmId);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, alarmId, i, flags);
    }

    // ---------- הפעלה ----------

    private static boolean listening;

    /** מהפתיחה של התהליך (Core) ומהגישה להתראות: ה-receiver לפי הכללים, והאזנה למטען באנדרואיד 8+. */
    static void start(Context c) {
        try {
            sync(c);
            if (Build.VERSION.SDK_INT >= 26) listen(c);
            MacroRunner.apply(c);
        } catch (Throwable e) {
            Files.log("כללים: " + e);
        }
    }

    /** ה-receiver שבמניפסט דולק רק כשיש כללים. אחרי שמירה/מחיקה של כלל. */
    static void sync(Context c) {
        // גם מאקרו של טעינה או שיחה נשען על ה-receiver הזה
        boolean any = !Rules.load(new AndroidHost(c)).isEmpty() || MacroRunner.has(c, Macros.CHARGE_ON, Macros.CHARGE_OFF, Macros.CALL);
        PackageManager pm = c.getPackageManager();
        ComponentName cn = new ComponentName(c, Receiver.class);
        int want = any ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED : PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
        if (pm.getComponentEnabledSetting(cn) != want) pm.setComponentEnabledSetting(cn, want, PackageManager.DONT_KILL_APP);
    }

    /** אנדרואיד 8+: חיבור/ניתוק מטען לא מגיע למניפסט - רישום בזמן ריצה (פעם אחת לתהליך). */
    private static synchronized void listen(Context c) {
        if (listening) return;
        listening = true;
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_POWER_CONNECTED);
        f.addAction(Intent.ACTION_POWER_DISCONNECTED);
        c.getApplicationContext().registerReceiver(new BroadcastReceiver() {
            @Override public void onReceive(Context ctx, Intent i) {
                power(ctx, i);
            }
        }, f);
    }

    private static void power(Context c, Intent i) {
        event(c, Intent.ACTION_POWER_CONNECTED.equals(i.getAction()) ? Rules.CHARGE_ON : Rules.CHARGE_OFF, "");
    }

    /** שידורים: טעינה (אנדרואיד עד 7), שיחה נכנסת, שעון של כלל עם המתנה, הפעלה מחדש של הטלפון. */
    public static final class Receiver extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent intent) {
            String a = intent.getAction();
            if (a == null) return;
            try {
                if (Intent.ACTION_POWER_CONNECTED.equals(a) || Intent.ACTION_POWER_DISCONNECTED.equals(a)) {
                    if (Build.VERSION.SDK_INT < 26) power(c, intent); // ב-8+ מגיע מהרישום בזמן ריצה
                } else if (TelephonyManager.ACTION_PHONE_STATE_CHANGED.equals(a)) {
                    call(c, intent);
                } else if (ACTION_DUE.equals(a)) {
                    Rules.Rule r = Rules.due(new AndroidHost(c), intent.getIntExtra("id", 0));
                    if (r != null) fire(c, r, "");
                } else if (Intent.ACTION_BOOT_COMPLETED.equals(a)) {
                    Rules.rescheduleAll(new AndroidHost(c));
                }
            } catch (Throwable e) {
                Files.initLog(c);
                Files.log("כללים: " + e);
            }
        }
    }

    /** שיחה נכנסת. מאנדרואיד 9 עם הרשאת יומן שיחות השידור מגיע פעמיים (בלי מספר ועם מספר) - מחכים לשני. */
    private static void call(Context c, Intent intent) {
        if (!TelephonyManager.EXTRA_STATE_RINGING.equals(intent.getStringExtra(TelephonyManager.EXTRA_STATE))) return;
        @SuppressWarnings("deprecation")
        String number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER);
        if (number == null) number = "";
        if (number.length() == 0 && Build.VERSION.SDK_INT >= 28
                && c.checkCallingOrSelfPermission(android.Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED) {
            return;
        }
        String name = null;
        if (number.length() > 0) {
            try {
                name = Phone.contactName(c, number);
            } catch (Throwable ignored) {
            }
        }
        event(c, Rules.CALL, number + "\n" + (name == null ? "" : name));
    }

    /** אירוע בטלפון. אפשר לקרוא מכל תהליכון. */
    static void event(Context c, String kind, String data) {
        Context app = c.getApplicationContext();
        List<Rules.Rule> now = Rules.event(new AndroidHost(app), kind, data);
        for (Rules.Rule r : now) fire(app, r, data);
        MacroRunner.event(app, kind, data);
    }

    /** מניעת כפל: אותו כלל עם אותו אירוע (התראה שמתעדכנת, שני שידורים של אותה שיחה). */
    private static final Map<Integer, String> lastData = new HashMap<>();
    private static final Map<Integer, Long> lastTime = new HashMap<>();
    private static final long SAME_MS = 5 * 60 * 1000L, ANY_MS = 3000L;

    static void fire(final Context c, final Rules.Rule r, final String data) {
        final Context app = c.getApplicationContext();
        long now = System.currentTimeMillis();
        final String d = data == null ? "" : data;
        synchronized (RuleRunner.class) {
            Long t = lastTime.get(r.id);
            if (t != null && (now - t < ANY_MS || d.length() > 0 && d.equals(lastData.get(r.id)) && now - t < SAME_MS)) return;
            lastTime.put(r.id, now);
            lastData.put(r.id, d);
        }
        Files.initLog(app);
        Files.log("כלל " + r.id + " פעל: " + r.action);
        String remind = Rules.reminderText(r);
        if (remind != null) {
            // "תזכיר לי לנתק" - תזכורת עכשיו, כמו תזכורת שהגיע זמנה (התראה, ופתיחת העוזר שמקריא אותה)
            try {
                Reminders.add(app, System.currentTimeMillis(), remind);
            } catch (Throwable e) {
                Files.log("כללים: תזכורת: " + e);
            }
            return;
        }
        // Core נוצר ומשתמש ב-Handler של התהליכון הראשי
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override public void run() { execute(app, r, d); }
        });
    }

    /** העוזר השני: לכללים שפועלים כשהראשי באמצע שיחה (רשימה, הכתבה, שאלת אישור, בחירה). רק בתהליכון של המוח. */
    private static Assistant spare;

    private static void execute(final Context app, final Rules.Rule r, final String data) {
        final Core core = Core.get(app);
        core.onBrain(new Runnable() {
            @Override public void run() {
                AssistantBase.Reply direct = Rules.eventReply(r, data);
                Assistant.Reply reply;
                if (direct != null) {
                    reply = direct;
                } else {
                    Assistant a = core.assistant;
                    if (a.inList() || a.hasPending() || a.namingId != 0 || a.noteAsking() || a.offering()) {
                        if (spare == null) spare = new Assistant(app);
                        a = spare;
                    }
                    try {
                        reply = a.handle(r.action);
                    } catch (Throwable e) {
                        Files.log("כלל " + r.id + ": " + e);
                        reply = new Assistant.Reply("הכלל \"" + r.action + "\" נכשל.");
                        reply.error = true;
                    }
                }
                final Assistant.Reply out = reply;
                final boolean aloud = direct != null;
                new Handler(Looper.getMainLooper()).post(new Runnable() {
                    @Override public void run() { show(app, core, r, out, aloud); }
                });
            }
        });
    }

    /** תשובות של כללים שפעלו בלי מסך ויש בהן פעולה שצריכה מסך: מזהה -> התשובה (עד הלחיצה על ההתראה). */
    private static final Map<Integer, Assistant.Reply> waiting = new HashMap<>();
    private static int nextWait = 1;

    /** תהליכון ראשי. */
    private static void show(Context app, Core core, Rules.Rule r, Assistant.Reply reply, boolean aloud) {
        if (MainActivity.foreground) {
            core.deliver(reply);
            return;
        }
        boolean auto = false;
        for (Assistant.Action a : reply.actions) if (a.label == null) auto = true;
        // בשיחה (לפתיחה הבאה): בלי הפעולות האוטומטיות ובלי הקראה - ההקראה כאן, הפעולה בלחיצה
        Assistant.Reply copy = new Assistant.Reply(reply.text);
        copy.title = reply.title;
        copy.error = reply.error;
        copy.speech = "";
        for (Assistant.Action a : reply.actions) if (a.label != null) copy.actions.add(a);
        core.deliver(copy);
        if (aloud || Prefs.output(app) != Prefs.OUT_SHOW) core.speaker.speak(reply.speakText());
        int wait = 0;
        if (auto) {
            if (waiting.size() > 20) waiting.clear();
            wait = nextWait++;
            waiting.put(wait, reply);
        }
        notify(app, r, reply, wait);
    }

    /** כלל פעל בלי מסך פתוח: התשובה בהתראה. wait != 0 - יש פעולה שמחכה, והלחיצה מבצעת אותה. */
    @SuppressWarnings("deprecation")
    private static void notify(Context c, Rules.Rule r, Assistant.Reply reply, int wait) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "כללים", NotificationManager.IMPORTANCE_DEFAULT));
            b = new Notification.Builder(c, CHANNEL);
        } else {
            b = new Notification.Builder(c);
        }
        StringBuilder body = new StringBuilder();
        if (reply.title != null) body.append(reply.title);
        if (reply.text != null && reply.text.length() > 0 && !reply.text.equals(reply.title)) {
            body.append(body.length() > 0 ? "\n" : "").append(reply.text);
        }
        if (wait != 0) body.append("\n").append("לחץ כדי לבצע");
        int nid = NOTIFY_BASE + r.id;
        Intent open = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (wait != 0) open.putExtra(EXTRA_WAIT, wait).putExtra(EXTRA_ASK, r.action);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        String text = body.toString();
        b.setSmallIcon(R.drawable.ic_notify)
                .setContentTitle("כלל " + r.id + ": " + r.action)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(c, nid, open, flags));
        try {
            nm.notify(nid, b.build());
        } catch (Throwable e) {
            Files.log("כללים: התראה: " + e);
        }
    }

    /**
     * MainActivity: לחיצה על התראה של כלל עם פעולה שמחכה - התשובה נכנסת לשיחה והפעולה מתבצעת (המסך מחובר).
     * אם התהליך התחלף בינתיים - הבקשה של הכלל רצה שוב. false = זו לא לחיצה כזו.
     */
    static boolean tapped(Core core, Intent intent) {
        if (intent == null || !intent.hasExtra(EXTRA_WAIT)) return false;
        int wait = intent.getIntExtra(EXTRA_WAIT, 0);
        String ask = intent.getStringExtra(EXTRA_ASK);
        intent.removeExtra(EXTRA_WAIT);
        intent.removeExtra(EXTRA_ASK);
        Assistant.Reply r = waiting.remove(wait);
        if (r != null) core.deliver(r);
        else if (ask != null && ask.length() > 0) core.ask(ask);
        return true;
    }
}
