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
import android.net.NetworkInfo;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.view.KeyEvent;

import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * הצד של אנדרואיד במאקרו ({@link Macros}): אירועים, שעונים והרצת הצעדים אחד אחרי השני.
 * טעינה, שיחה והודעה מגיעות מ-{@link RuleRunner} (אותו מקור כמו הכללים); בלוטות', רשת וסוללה - מה-Receiver כאן.
 *
 * מה מתבצע לבד: כל מה שהעוזר עושה בעצמו (פנס, עוצמה, מצב שקט), פתיחת אפליקציה, מוזיקה, טיימר ושעון מעורר.
 * מה לא: חיוג, הודעה, וכל בקשה שהעוזר עונה עליה בשאלה - אלה מוצגים בהתראה ומחכים ללחיצה (needsYou).
 */
final class MacroRunner {
    private MacroRunner() { }

    private static final String ACTION_TIME = "il.ozerishi.MACRO_TIME", ACTION_STEP = "il.ozerishi.MACRO_STEP";
    private static final String CHANNEL = "macros";
    private static final int NOTIFY_BASE = 5300000;
    /** המתנה קצרה נספרת בתוך האפליקציה (המעבד נשאר ער); ארוכה - בשעון של הטלפון, ונשמרת גם אחרי כיבוי. */
    private static final int SHORT_WAIT = 60;
    /** מאקרו שמפעיל את עצמו (ישירות או דרך אחר) נעצר: לא יותר מזה בדקה. */
    private static final int MAX_PER_MINUTE = 5;

    static List<Macros.Macro> load(Context c) {
        return Macros.decode(Prefs.macros(c));
    }

    /** שמירה (id=0 - חדש). */
    static synchronized void save(Context c, Macros.Macro m) {
        List<Macros.Macro> all = load(c);
        if (m.id == 0) {
            m.id = Macros.freeId(all);
            all.add(m);
        } else {
            for (int i = 0; i < all.size(); i++) if (all.get(i).id == m.id) all.set(i, m);
        }
        Prefs.setMacros(c, Macros.encode(all));
        stopWaiting(c, m.id);
        apply(c);
    }

    static synchronized void remove(Context c, int id) {
        List<Macros.Macro> all = load(c);
        Macros.Macro m = Macros.byId(all, id);
        if (m == null) return;
        all.remove(m);
        Prefs.setMacros(c, Macros.encode(all));
        stopWaiting(c, id);
        apply(c);
    }

    // ---------- הפעלה לפי השמור ----------

    private static boolean listening;

    /** אחרי שינוי, בהפעלת התהליך, אחרי הדלקת הטלפון ושינוי שעה או עיר: מה להאזין לו, ומתי השעון הבא. */
    static synchronized void apply(Context ctx) {
        Context c = ctx.getApplicationContext();
        List<Macros.Macro> all = load(c);
        boolean any = has(c, Macros.TIME, Macros.BATTERY, Macros.BT_ON, Macros.BT_OFF, Macros.WIFI_ON, Macros.WIFI_OFF);
        PackageManager pm = c.getPackageManager();
        ComponentName cn = new ComponentName(c, Receiver.class);
        // בלי מאקרו שצריך את זה, או המתנה פתוחה - אף שידור לא מעיר את האפליקציה
        int want = any || Prefs.macrosWait(c).length() > 0 ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                : PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
        if (pm.getComponentEnabledSetting(cn) != want) pm.setComponentEnabledSetting(cn, want, PackageManager.DONT_KILL_APP);
        if (Build.VERSION.SDK_INT >= 26 && any && !listening) {
            // מאנדרואיד 8 רוב השידורים לא מגיעים למניפסט - רישום כל עוד התהליך חי
            listening = true;
            IntentFilter f = new IntentFilter(Intent.ACTION_BATTERY_LOW);
            f.addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION);
            c.registerReceiver(new BroadcastReceiver() {
                @Override public void onReceive(Context x, Intent i) { signal(x, i); }
            }, f);
        }
        RuleRunner.sync(c);
        times(c, all);
    }

    static boolean has(Context c, String... kinds) {
        for (Macros.Macro m : load(c)) if (m.on) for (String k : kinds) if (k.equals(m.trigger)) return true;
        return false;
    }

    /** השעון הבא של כל מאקרו עם שעה או זמן ביום. */
    private static void times(Context c, List<Macros.Macro> all) {
        for (String line : Prefs.macrosDue(c).split("\n")) {
            String[] p = line.split("\t");
            if (p.length == 2) alarm(c, ACTION_TIME, Integer.parseInt(p[0]), 0);
        }
        StringBuilder due = new StringBuilder();
        for (Macros.Macro m : all) {
            long at = m.on ? next(c, m, System.currentTimeMillis()) : -1;
            if (at < 0) continue;
            due.append(m.id).append('\t').append(at).append('\n');
            alarm(c, ACTION_TIME, m.id, at);
        }
        Prefs.setMacrosDue(c, due.toString());
    }

    /** הפעם הבאה שהמאקרו יפעל לפי השעה והתנאים, או -1. */
    static long next(Context c, Macros.Macro m, long now) {
        if (!Macros.TIME.equals(m.trigger)) return -1;
        long t = now;
        for (int k = 0; k < 40; k++) {
            t = Reminders.next(c, "D@" + m.arg, t);
            if (t < 0) return -1;
            if (allowed(c, m, t)) return t;
        }
        return -1;
    }

    static boolean allowed(Context c, Macros.Macro m, long at) {
        Calendar d = Calendar.getInstance();
        d.setTimeInMillis(at);
        return Macros.allowed(m, d.get(Calendar.DAY_OF_WEEK), d.get(Calendar.HOUR_OF_DAY) * 60 + d.get(Calendar.MINUTE),
                m.notShabbat && rest(c, at));
    }

    /** בתוך שבת או יום טוב: מדקה אחרי הדלקת נרות (כדי שמאקרו של הדלקת נרות עצמה יפעל) ועד צאת הכוכבים. */
    private static boolean rest(Context c, long at) {
        Shabbat.Span s = Shabbat.next(c, at);
        return s != null && at >= s.candle + 60000L && at < s.end;
    }

    private static void alarm(Context c, String action, int id, long at) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getBroadcast(c, id, new Intent(c, Alarm.class).setAction(action).putExtra("id", id), flags);
        if (at <= 0) am.cancel(pi);
        else if (Build.VERSION.SDK_INT >= 31) am.set(AlarmManager.RTC_WAKEUP, at, pi);
        else am.setExact(AlarmManager.RTC_WAKEUP, at, pi);
    }

    // ---------- אירועים ----------

    /** השעונים שלנו. לא פתוח לאפליקציות אחרות. */
    public static final class Alarm extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            try {
                int id = i.getIntExtra("id", 0);
                Files.initLog(c);
                if (ACTION_STEP.equals(i.getAction())) resume(c, id);
                else if (ACTION_TIME.equals(i.getAction())) time(c, id);
            } catch (Throwable e) {
                Files.log("מאקרו: שעון: " + e);
            }
        }
    }

    private static void time(Context c, int id) {
        Macros.Macro m = Macros.byId(load(c), id);
        apply(c); // קודם השעון הבא, גם אם ההפעלה הזו תיכשל
        if (m != null && m.on && Macros.TIME.equals(m.trigger) && allowed(c, m, System.currentTimeMillis())) start(c, m, "");
    }

    /** שידורי המערכת. */
    public static final class Receiver extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            try {
                String a = i.getAction();
                if (Intent.ACTION_BOOT_COMPLETED.equals(a) || Intent.ACTION_TIME_CHANGED.equals(a) || Intent.ACTION_TIMEZONE_CHANGED.equals(a)) {
                    apply(c);
                    if (Intent.ACTION_BOOT_COMPLETED.equals(a)) afterBoot(c);
                } else {
                    signal(c, i);
                }
            } catch (Throwable e) {
                Files.initLog(c);
                Files.log("מאקרו: " + e);
            }
        }
    }

    private static final String BT_ON = "android.bluetooth.device.action.ACL_CONNECTED",
            BT_OFF = "android.bluetooth.device.action.ACL_DISCONNECTED";

    private static void signal(Context c, Intent i) {
        String a = i.getAction();
        if (Intent.ACTION_BATTERY_LOW.equals(a)) {
            event(c, Macros.BATTERY, "");
        } else if (BT_ON.equals(a) || BT_OFF.equals(a)) {
            String name = "";
            try {
                android.bluetooth.BluetoothDevice d = i.getParcelableExtra(android.bluetooth.BluetoothDevice.EXTRA_DEVICE);
                if (d != null && d.getName() != null) name = d.getName();
            } catch (Throwable ignored) {
                // מאנדרואיד 12 השם דורש הרשאה
            }
            event(c, BT_ON.equals(a) ? Macros.BT_ON : Macros.BT_OFF, name);
        } else if (WifiManager.NETWORK_STATE_CHANGED_ACTION.equals(a)) {
            NetworkInfo n = i.getParcelableExtra(WifiManager.EXTRA_NETWORK_INFO);
            if (n == null) return;
            String was = Prefs.macroWifi(c);
            if (n.getState() == NetworkInfo.State.CONNECTED) {
                String now = ssid(c);
                // השידור חוזר כמה פעמים באותו חיבור
                if (now.equals(was)) return;
                Prefs.setMacroWifi(c, now);
                event(c, Macros.WIFI_ON, now);
            } else if (n.getState() == NetworkInfo.State.DISCONNECTED && was.length() > 0) {
                Prefs.setMacroWifi(c, "");
                event(c, Macros.WIFI_OFF, was);
            }
        }
    }

    /** שם הרשת הנוכחית; "?" - מחובר, והשם לא ידוע (מאנדרואיד 8.1 הוא דורש הרשאת מיקום). */
    static String ssid(Context c) {
        try {
            WifiInfo w = ((WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE)).getConnectionInfo();
            String s = w == null || w.getSSID() == null ? "" : w.getSSID().replaceAll("^\"|\"$", "").trim();
            return s.length() == 0 || s.contains("unknown ssid") || s.equals("0x") ? "?" : s;
        } catch (Throwable e) {
            return "?";
        }
    }

    /** אירוע בטלפון (גם מ-RuleRunner). אפשר לקרוא מכל תהליכון. */
    static void event(Context ctx, String kind, String data) {
        Context c = ctx.getApplicationContext();
        List<Macros.Macro> all = load(c);
        if (all.isEmpty()) return;
        RuleRunner.AndroidHost h = new RuleRunner.AndroidHost(c);
        long now = System.currentTimeMillis();
        for (Macros.Macro m : all) if (Macros.matches(h, m, kind, data) && allowed(c, m, now)) start(c, m, data);
    }

    // ---------- הרצה ----------

    /** הרצה אחת של מאקרו. רק הרצה אחת לכל מאקרו: הפעלה חדשה מחליפה הרצה שעוד מחכה. */
    private static final class Run {
        final Macros.Macro m;
        final String data;
        int step;
        final List<String> did = new ArrayList<>();

        Run(Macros.Macro m, String data, int step) {
            this.m = m;
            this.data = data == null ? "" : data;
            this.step = step;
        }
    }

    private static final Map<Integer, Run> running = new HashMap<>();
    private static final Map<Integer, List<Long>> starts = new HashMap<>();
    private static final Map<Integer, String> lastData = new HashMap<>();
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static PowerManager.WakeLock awake;

    /** false = לא התחיל (אותו אירוע שוב, או שהוא מפעיל את עצמו). */
    static boolean start(Context ctx, Macros.Macro m, String data) {
        Context c = ctx.getApplicationContext();
        long now = System.currentTimeMillis();
        synchronized (MacroRunner.class) {
            List<Long> l = starts.get(m.id);
            if (l == null) starts.put(m.id, l = new ArrayList<>());
            while (!l.isEmpty() && now - l.get(0) > 60000L) l.remove(0);
            // התראה שמתעדכנת או שידור כפול של אותה שיחה
            if (data.length() > 0 && !l.isEmpty() && data.equals(lastData.get(m.id))) return false;
            if (l.size() >= MAX_PER_MINUTE) {
                Files.log("מאקרו " + m.id + ": הופעל יותר מדי פעמים בדקה - נעצר");
                return false;
            }
            l.add(now);
            lastData.put(m.id, data);
        }
        Files.initLog(c);
        Files.log("מאקרו " + m.id + " פעל: " + m.when());
        stopWaiting(c, m.id);
        go(c, new Run(m, data, 0));
        return true;
    }

    private static void go(final Context c, final Run r) {
        synchronized (running) {
            running.put(r.m.id, r);
        }
        hold(c, 30000);
        main.post(new Runnable() {
            @Override public void run() { step(c, r); }
        });
    }

    /** המעבד נשאר ער בזמן שצעדים רצים (הטלפון במצב שינה אחרי שעון). תמיד עם זמן סיום. */
    private static void hold(Context c, long ms) {
        try {
            if (awake == null) {
                awake = ((PowerManager) c.getSystemService(Context.POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ozer:macro");
                awake.setReferenceCounted(false);
            }
            awake.acquire(ms);
        } catch (Throwable e) {
            Files.log("מאקרו: " + e);
        }
    }

    private static boolean current(Run r) {
        synchronized (running) {
            return running.get(r.m.id) == r;
        }
    }

    /** תהליכון ראשי: הצעד הבא, ואחריו הבאים. */
    private static void step(final Context c, final Run r) {
        if (!current(r)) return;
        if (r.step >= r.m.steps.size()) {
            finish(c, r);
            return;
        }
        final Macros.Step s = r.m.steps.get(r.step++);
        if (s.type == Macros.WAIT) {
            int sec = s.seconds();
            if (sec <= SHORT_WAIT) {
                hold(c, sec * 1000L + 30000);
                main.postDelayed(new Runnable() {
                    @Override public void run() { step(c, r); }
                }, sec * 1000L);
            } else {
                long at = System.currentTimeMillis() + sec * 1000L;
                setWaiting(c, r.m.id, r.step + "\t" + at);
                alarm(c, ACTION_STEP, r.m.id, at);
                synchronized (running) {
                    running.remove(r.m.id);
                }
                apply(c); // ה-Receiver דולק כל עוד יש המתנה, כדי שתחזור אחרי כיבוי
            }
            return;
        }
        final Core core = Core.get(c);
        if (s.type == Macros.SAY) {
            Assistant.Reply say = new Assistant.Reply(s.arg);
            say.title = r.m.name;
            say.speech = "";
            core.deliver(say);
            core.speaker.speak(s.arg);
            r.did.add(s.arg);
            // הצעד הבא אחרי ההקראה (עוצמה או מצב שקט שמשתנים באמצע המשפט)
            afterSpeech(c, r, core, 0);
            return;
        }
        core.onBrain(new Runnable() {
            @Override public void run() {
                final Assistant.Reply direct = Rules.eventReply(r.m.asRule(s.arg), r.data);
                final Assistant.Reply reply = direct != null ? direct : ask(c, r, s.arg);
                main.post(new Runnable() {
                    @Override public void run() {
                        if (!current(r)) return;
                        try {
                            show(c, core, r, s.arg, reply, direct != null);
                        } catch (Throwable e) {
                            Files.log("מאקרו " + r.m.id + ": " + e);
                        }
                        afterSpeech(c, r, core, 0);
                    }
                });
            }
        });
    }

    private static void afterSpeech(final Context c, final Run r, final Core core, final int n) {
        // עד דקה וחצי; ההקראה מתחילה רגע אחרי speak
        main.postDelayed(new Runnable() {
            @Override public void run() {
                if (n < 180 && core.speaker.isSpeaking()) {
                    if (n % 40 == 0) hold(c, 40000);
                    afterSpeech(c, r, core, n + 1);
                } else {
                    step(c, r);
                }
            }
        }, 500);
    }

    /** העוזר של המאקרו: נפרד מהשיחה, כדי שלא יענה במקומך על שאלה פתוחה. רק בתהליכון של המוח. */
    private static Assistant own;

    private static Assistant.Reply ask(Context c, Run r, String request) {
        String remind = Rules.reminderText(r.m.asRule(request));
        if (remind != null) {
            // "תזכיר לי לנתק" בלי שעה - תזכורת עכשיו, כמו בכללים
            try {
                Reminders.add(c, System.currentTimeMillis(), remind);
                return new Assistant.Reply("תזכורת: " + remind);
            } catch (Throwable e) {
                return AssistantBase.fail("לא הצלחתי להזכיר: " + Files.why(e));
            }
        }
        try {
            if (own == null || own.hasPending() || own.inList() || own.noteAsking() || own.offering()) own = new Assistant(c);
            Files.log("מאקרו " + r.m.id + ": " + request);
            return own.handle(request);
        } catch (Throwable e) {
            Files.log("מאקרו " + r.m.id + ": " + e);
            return AssistantBase.fail("הפעולה \"" + request + "\" נכשלה.");
        }
    }

    /** התשובה צריכה אדם: שאלה, בחירה, הרשאה, חיוג או הודעה. */
    static boolean needsYou(Assistant.Reply r) {
        if (!r.choices.isEmpty()) return true;
        for (Assistant.Action a : r.actions) {
            switch (a.kind) {
                case CONFIRM:
                case CANCEL:
                case PERMIT:
                    return true;
                case CALL:
                case SMS_APP:
                case SHARE:
                case PHOTO:
                case MEMO:
                case LOCATE:
                case OPEN:
                case SAVE_FILE:
                case CLEAR_CHAT:
                case CLEAR_LAST:
                    if (a.label == null) return true;
                    break;
                case INTENT:
                    if (a.label == null && a.arg != null && (a.arg.contains("android.intent.action.CALL") || a.arg.contains("SENDTO")
                            || a.arg.contains("android.intent.action.SEND") || a.arg.contains("wa.me") || a.arg.contains("api.whatsapp"))) return true;
                    break;
                default:
                    break;
            }
        }
        return false;
    }

    private static void show(Context c, Core core, Run r, String request, Assistant.Reply reply, boolean aloud) {
        String line = (reply.title != null ? reply.title : reply.text == null ? "" : reply.text).replace('\n', ' ');
        if (needsYou(reply)) {
            Assistant.Reply card = new Assistant.Reply("הפעולה \"" + request + "\" מחכה לאישור שלך.");
            card.title = r.m.name;
            card.speech = "";
            card.act(Assistant.Action.Kind.ASK, "בצע", request);
            core.deliver(card);
            notify(c, r.m, request, request);
            r.did.add("\"" + request + "\" - מחכה לאישור");
            return;
        }
        Assistant.Reply copy = new Assistant.Reply(reply.text);
        copy.title = reply.title;
        copy.error = reply.error;
        copy.speech = "";
        for (Assistant.Action a : reply.actions) {
            if (a.label != null) copy.actions.add(a);
            else if (!perform(c, core, a)) notify(c, r.m, request, request);
        }
        core.deliver(copy);
        if (aloud || r.m.aloud) core.speaker.speak(reply.speakText());
        if (reply.error || reply.notUnderstood) notify(c, r.m, "הפעולה \"" + request + "\" לא הצליחה: " + line, null);
        r.did.add(line);
    }

    /** הפעולות שהמסך של העוזר מבצע בדרך כלל, בלי מסך. false = לא התאפשר. */
    private static boolean perform(Context c, Core core, Assistant.Action a) {
        try {
            switch (a.kind) {
                case INTENT: {
                    // מאנדרואיד 10 אי אפשר לפתוח מסך מהרקע - נשארת ההתראה
                    if (Build.VERSION.SDK_INT >= 29 && !MainActivity.foreground) return false;
                    Intent i = Intent.parseUri(a.arg, Intent.URI_INTENT_SCHEME);
                    c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    return true;
                }
                case VIEW:
                    return false;
                case COPY:
                    ((android.content.ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE))
                            .setPrimaryClip(android.content.ClipData.newPlainText("עוזר אישי", a.arg));
                    return true;
                case TIMER:
                    Reminders.add(c, System.currentTimeMillis() + Integer.parseInt(a.arg.substring(0, a.arg.indexOf('|'))) * 1000L, "הטיימר הסתיים");
                    return true;
                case ALARM: {
                    Intent i = MainActivity.alarmIntent(a.arg);
                    if (i.resolveActivity(c.getPackageManager()) == null || Build.VERSION.SDK_INT >= 29 && !MainActivity.foreground) return false;
                    c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    return true;
                }
                case PLAY:
                    return play(c, core, a.arg == null ? "" : a.arg);
                default:
                    return false;
            }
        } catch (Throwable e) {
            Files.log("מאקרו: פעולה: " + e);
            return false;
        }
    }

    private static boolean play(Context c, Core core, String arg) {
        if (arg.length() == 0) Capture.stopPlay();
        else if (AssistantPhone.PLAY_NEXT.equals(arg)) return Capture.next();
        else if (AssistantPhone.PLAY_PREV.equals(arg)) return Capture.prev();
        else if (AssistantPhone.PLAY_PAUSE.equals(arg)) Capture.pause();
        else if (AssistantPhone.PLAY_RESUME.equals(arg)) return Capture.resume();
        else if (arg.startsWith(">ext-")) {
            int code = AssistantPhone.PLAY_EXT_NEXT.equals(arg) ? KeyEvent.KEYCODE_MEDIA_NEXT
                    : AssistantPhone.PLAY_EXT_PREV.equals(arg) ? KeyEvent.KEYCODE_MEDIA_PREVIOUS
                    : AssistantPhone.PLAY_EXT_PAUSE.equals(arg) ? KeyEvent.KEYCODE_MEDIA_PAUSE : KeyEvent.KEYCODE_MEDIA_PLAY;
            android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
            am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
        } else {
            core.speaker.stop();
            List<File> files = new ArrayList<>();
            for (String p : arg.split("\n")) files.add(new File(p));
            Runnable end = new Runnable() {
                @Override public void run() { }
            };
            return (files.size() == 1 ? Capture.play(files.get(0), end) : Capture.playList(files, 0, end)) >= 0;
        }
        return true;
    }

    private static void finish(Context c, Run r) {
        synchronized (running) {
            running.remove(r.m.id);
        }
        Files.log("מאקרו " + r.m.id + " הסתיים (" + r.did.size() + " פעולות)");
        try {
            if (awake != null && awake.isHeld()) awake.release();
        } catch (Throwable ignored) {
        }
    }

    // ---------- המתנה ארוכה ----------

    private static synchronized void setWaiting(Context c, int id, String value) {
        StringBuilder sb = new StringBuilder();
        for (String l : Prefs.macrosWait(c).split("\n")) if (l.length() > 0 && !l.startsWith(id + "\t")) sb.append(l).append('\n');
        if (value != null) sb.append(id).append('\t').append(value).append('\n');
        Prefs.setMacrosWait(c, sb.toString());
    }

    /** {הצעד הבא, הזמן} או null. */
    private static long[] waiting(Context c, int id) {
        for (String l : Prefs.macrosWait(c).split("\n")) {
            String[] p = l.split("\t");
            if (p.length == 3 && p[0].equals(String.valueOf(id))) return new long[]{Long.parseLong(p[1]), Long.parseLong(p[2])};
        }
        return null;
    }

    static void stopWaiting(Context c, int id) {
        synchronized (running) {
            running.remove(id);
        }
        if (waiting(c, id) == null) return;
        setWaiting(c, id, null);
        alarm(c, ACTION_STEP, id, 0);
    }

    static boolean isActive(Context c, int id) {
        synchronized (running) {
            if (running.containsKey(id)) return true;
        }
        return waiting(c, id) != null;
    }

    private static void resume(Context c, int id) {
        long[] w = waiting(c, id);
        Macros.Macro m = Macros.byId(load(c), id);
        if (w == null) return;
        setWaiting(c, id, null);
        if (m != null) go(c.getApplicationContext(), new Run(m, "", (int) w[0]));
        apply(c);
    }

    /** אחרי הדלקת הטלפון: המתנות שעוד לא עברו (או שעברו בשעה האחרונה) ממשיכות. */
    private static void afterBoot(Context c) {
        long now = System.currentTimeMillis();
        for (Macros.Macro m : load(c)) {
            long[] w = waiting(c, m.id);
            if (w == null) continue;
            if (w[1] < now - 3600000L) setWaiting(c, m.id, null);
            else alarm(c, ACTION_STEP, m.id, Math.max(w[1], now + 60000L));
        }
    }

    // ---------- התראה ----------

    /** request != null: לחיצה פותחת את העוזר עם הבקשה (והוא שואל כרגיל). */
    @SuppressWarnings("deprecation")
    private static void notify(Context c, Macros.Macro m, String text, String request) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "מאקרו", NotificationManager.IMPORTANCE_DEFAULT));
            b = new Notification.Builder(c, CHANNEL);
        } else {
            b = new Notification.Builder(c);
        }
        Intent open = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (request != null) open.putExtra(RuleRunner.EXTRA_WAIT, 0).putExtra(RuleRunner.EXTRA_ASK, request);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        // כמה פעולות של אותו מאקרו שמחכות: התראה לכל אחת
        int nid = NOTIFY_BASE + m.id * 1000 + (text.hashCode() & 0x1FF);
        String body = request == null ? text : text + "\nלחץ כדי לבצע";
        b.setSmallIcon(R.drawable.ic_notify).setContentTitle("מאקרו: " + m.name).setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body)).setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(c, nid, open, flags));
        try {
            nm.notify(nid, b.build());
        } catch (Throwable e) {
            Files.log("מאקרו: התראה: " + e);
        }
    }
}
