package il.ozerishi;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** תזכורות: נשמרות בקובץ פרטי, מתוזמנות ב-AlarmManager, ומתוזמנות מחדש אחרי הפעלה מחדש של המכשיר. */
final class Reminders {
    private Reminders() {}

    static final String EXTRA_TEXT = "reminder_text";
    private static final String CHANNEL = "reminders";

    static final class Item {
        final int id;
        final long at;
        final String text;
        /** חזרה: "" = חד פעמית; אחרת ימים@שעה, ראו next(). */
        final String rule;

        Item(int id, long at, String text) {
            this(id, at, text, "");
        }

        Item(int id, long at, String text, String rule) {
            this.id = id;
            this.at = at;
            this.text = text;
            this.rule = rule == null ? "" : rule;
        }

        boolean repeats() {
            return rule.length() > 0;
        }

        /** "היום ב-08:00", ובתזכורת חוזרת: "כל יום ב-08:00 (הבאה: מחר ב-08:00)". */
        String when(Calendar now) {
            String next = once(now);
            return repeats() ? ruleText(rule) + " (הבאה: " + next + ")" : next;
        }

        private String once(Calendar now) {
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(at);
            String time = new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date(at));
            if (sameDay(c, now)) return "היום ב-" + time;
            Calendar t = (Calendar) now.clone();
            t.add(Calendar.DAY_OF_MONTH, 1);
            if (sameDay(c, t)) return "מחר ב-" + time;
            return new SimpleDateFormat("d/M", Locale.ROOT).format(new Date(at)) + " ב-" + time;
        }

        private static boolean sameDay(Calendar a, Calendar b) {
            return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
        }
    }

    private static File file(Context c) {
        return new File(c.getFilesDir(), "reminders.txt");
    }

    static synchronized List<Item> all(Context c) {
        List<Item> out = new ArrayList<>();
        File f = file(c);
        if (!f.isFile()) return out;
        try {
            for (String line : Files.readUtf8(f).split("\n")) {
                // id \t זמן \t טקסט [\t חזרה] - שורות ישנות בלי חזרה עדיין נקראות
                String[] p = line.split("\t", 4);
                if (p.length < 3) continue;
                try {
                    out.add(new Item(Integer.parseInt(p[0]), Long.parseLong(p[1]), p[2].trim(), p.length > 3 ? p[3].trim() : ""));
                } catch (NumberFormatException ignored) {
                }
            }
        } catch (java.io.IOException ignored) {
        }
        return out;
    }

    private static void save(Context c, List<Item> items) throws java.io.IOException {
        StringBuilder sb = new StringBuilder();
        for (Item i : items) {
            sb.append(i.id).append('\t').append(i.at).append('\t').append(i.text);
            if (i.repeats()) sb.append('\t').append(i.rule);
            sb.append('\n');
        }
        Files.writeUtf8(file(c), sb.toString(), false);
    }

    static synchronized Item add(Context c, long at, String text) throws java.io.IOException {
        return add(c, at, text, "");
    }

    /** rule = "" לתזכורת חד פעמית, או כלל חזרה (ראו next). */
    static synchronized Item add(Context c, long at, String text, String rule) throws java.io.IOException {
        List<Item> items = all(c);
        int id = 1;
        for (Item i : items) id = Math.max(id, i.id + 1);
        Item it = new Item(id, at, text.replace('\n', ' ').replace('\t', ' ').trim(), rule);
        items.add(it);
        save(c, items);
        schedule(c, it);
        return it;
    }

    static synchronized void remove(Context c, int id) {
        List<Item> items = all(c);
        List<Item> keep = new ArrayList<>();
        for (Item i : items) {
            if (i.id == id) cancel(c, i);
            else keep.add(i);
        }
        try {
            save(c, keep);
        } catch (java.io.IOException ignored) {
        }
    }

    static synchronized void clear(Context c) {
        for (Item i : all(c)) cancel(c, i);
        file(c).delete();
    }

    private static PendingIntent pending(Context c, Item it) {
        Intent i = new Intent(c, Receiver.class);
        i.putExtra("id", it.id);
        i.putExtra(EXTRA_TEXT, it.text);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, it.id, i, flags);
    }

    private static void schedule(Context c, Item it) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent pi = pending(c, it);
        long at = Math.max(it.at, System.currentTimeMillis() + 1000);
        exact(am, at, pi);
    }

    /** בשעה המדויקת, גם כשהמכשיר במצב שינה. מאנדרואיד 12 צריך אישור (ניתן בהתקנה; מי שביטל אותו מקבל תזמון מקורב). */
    static void exact(AlarmManager am, long at, PendingIntent pi) {
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) am.set(AlarmManager.RTC_WAKEUP, at, pi);
        else if (Build.VERSION.SDK_INT >= 23) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        else am.setExact(AlarmManager.RTC_WAKEUP, at, pi);
    }

    private static void cancel(Context c, Item it) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(pending(c, it));
    }

    /** אחרי הפעלה מחדש של המכשיר - תזמון מחדש של כל התזכורות (חוזרת שהוחמצה - למועד הבא שלה). */
    static synchronized void rescheduleAll(Context c) {
        long now = System.currentTimeMillis();
        for (Item i : all(c)) {
            if (i.repeats() && i.at < now - 60000) {
                long n = next(c, i.rule, now);
                if (n > 0) {
                    advance(c, i, n);
                    continue;
                }
            }
            schedule(c, i);
        }
        MacroRunner.apply(c); // גם מאקרו לפי זמני היום תלוי בעיר ובשעה
    }

    /** תזכורת חוזרת: עוברת למועד הבא (אותו מזהה). */
    private static synchronized void advance(Context c, Item it, long at) {
        List<Item> items = all(c);
        Item moved = new Item(it.id, at, it.text, it.rule);
        for (int k = 0; k < items.size(); k++) if (items.get(k).id == it.id) items.set(k, moved);
        try {
            save(c, items);
        } catch (java.io.IOException ignored) {
        }
        schedule(c, moved);
    }

    private static synchronized Item find(Context c, int id) {
        for (Item i : all(c)) if (i.id == id) return i;
        return null;
    }

    /** אחרי שהתזכורת הופעלה: חד פעמית נמחקת, חוזרת מתוזמנת למועד הבא. */
    static synchronized void fired(Context c, int id) {
        Item it = find(c, id);
        if (it != null && it.repeats()) {
            long n = next(c, it.rule, Math.max(System.currentTimeMillis(), it.at) + 60000);
            if (n > 0) {
                advance(c, it, n);
                return;
            }
        }
        remove(c, id);
    }

    // ---------- חזרה וזמני היום ----------

    /** "זמן" מיוחד: הדלקת נרות = שקיעה פחות הדקות שבהגדרות (משמש רק ביום שישי). */
    static final int CANDLES = 99;

    /** שמות הזמנים לתזכורות (לפי האינדקסים של Zmanim.NAMES). */
    static String zmanName(int idx) {
        if (idx == CANDLES) return "הדלקת נרות";
        String[] n = {"עלות השחר", "עלות השחר (72 דקות)", "הנץ", "סוף זמן קריאת שמע (מג\"א)", "סוף זמן קריאת שמע",
                "סוף זמן תפילה (מג\"א)", "סוף זמן תפילה", "חצות היום", "מנחה גדולה", "מנחה קטנה", "פלג המנחה",
                "השקיעה", "צאת הכוכבים", "צאת הכוכבים לר\"ת"};
        return idx >= 0 && idx < n.length ? n[idx] : "?";
    }

    /** הזמן ביום הנתון בדקות מחצות לפי העיר שבהגדרות, או null. */
    static Integer zmanMinutes(Context c, Calendar day, int idx) {
        Zmanim.City city = Zmanim.city(Prefs.city(c));
        int[] z = Zmanim.of(day, city);
        if (z == null) return null;
        if (idx == CANDLES) return z[Zmanim.SHKIA] - Zmanim.candleMinutes(city, Prefs.candles(c));
        if (idx < 0 || idx >= z.length) return null;
        return z[idx];
    }

    /** מועד ביום day לפי "HH:MM" או "z<אינדקס><+/-דקות>". -1 אם אי אפשר. */
    static long timeOn(Context c, Calendar day, String time) {
        int minutes;
        try {
            if (time.startsWith("z")) {
                int sign = Math.max(time.indexOf('+'), time.indexOf('-'));
                if (sign < 0) return -1;
                int idx = Integer.parseInt(time.substring(1, sign));
                int off = Integer.parseInt(time.substring(sign + 1));
                if (time.charAt(sign) == '-') off = -off;
                Integer z = zmanMinutes(c, day, idx);
                if (z == null) return -1;
                minutes = z + off;
            } else {
                String[] p = time.split(":");
                minutes = Integer.parseInt(p[0]) * 60 + Integer.parseInt(p[1]);
            }
        } catch (RuntimeException e) {
            return -1;
        }
        Calendar x = (Calendar) day.clone();
        x.set(Calendar.HOUR_OF_DAY, 0);
        x.set(Calendar.MINUTE, 0);
        x.set(Calendar.SECOND, 0);
        x.set(Calendar.MILLISECOND, 0);
        int dayShift = minutes >= 0 ? minutes / 1440 : -((-minutes + 1439) / 1440);
        minutes -= dayShift * 1440;
        x.add(Calendar.DAY_OF_MONTH, dayShift);
        // שעה ודקה בשדות (ולא הוספת דקות) - כדי שביום המעבר לשעון קיץ הזמן לא יזוז בשעה
        x.set(Calendar.HOUR_OF_DAY, minutes / 60);
        x.set(Calendar.MINUTE, minutes % 60);
        return x.getTimeInMillis();
    }

    /**
     * המועד הבא אחרי after לפי כלל: "D@08:00" כל יום, "W6@z99-10" כל יום שישי 10 דקות לפני הדלקת נרות,
     * "W7@z12+0" כל שבת בצאת הכוכבים. הימים לפי Calendar.DAY_OF_WEEK (1=ראשון ... 7=שבת). -1 אם אין.
     */
    static long next(Context c, String rule, long after) {
        int at = rule.indexOf('@');
        if (at < 0) return -1;
        String days = rule.substring(0, at), time = rule.substring(at + 1);
        int[] yr = yearly(days);
        if (yr != null) {
            // שנתי עברי: המועד הקרוב מבין המופעים של השנה הזו ושתי הבאות (כלל אדר ויום ל' - מההגדרות)
            Calendar a = Calendar.getInstance();
            a.setTimeInMillis(after);
            int y0 = HebDate.yearOf(HebDate.rdOf(a));
            long best = -1;
            for (int y = y0; y <= y0 + 2 && best < 0; y++) {
                for (long rd : yearlyRds(yr[0], yr[1], y, Prefs.adarRule(c), Prefs.day30Rule(c))) {
                    long t = timeOn(c, HebDate.toCalendar(rd), time);
                    if (t > after && (best < 0 || t < best)) best = t;
                }
            }
            return best;
        }
        Calendar d = Calendar.getInstance();
        d.setTimeInMillis(after);
        d.set(Calendar.HOUR_OF_DAY, 0);
        d.set(Calendar.MINUTE, 0);
        d.set(Calendar.SECOND, 0);
        d.set(Calendar.MILLISECOND, 0);
        for (int k = 0; k < 9; k++) {
            int dow = d.get(Calendar.DAY_OF_WEEK);
            if (days.equals("D") || (days.startsWith("W") && days.indexOf((char) ('0' + dow), 1) > 0)) {
                long t = timeOn(c, d, time);
                if (t > after) return t;
            }
            d.add(Calendar.DAY_OF_MONTH, 1);
        }
        return -1;
    }

    private static final String[] DAY_NAMES = {"", "ראשון", "שני", "שלישי", "רביעי", "חמישי", "שישי", "שבת"};

    /** אחרי שינוי כלל אדר / יום ל' בהגדרות: המועד הבא של כל תזכורת שנתית מחושב מחדש. */
    static synchronized void recomputeYearly(Context c) {
        long now = System.currentTimeMillis();
        for (Item i : all(c)) {
            int at = i.rule.indexOf('@');
            if (at < 0 || yearly(i.rule.substring(0, at)) == null) continue;
            long n = next(c, i.rule, now);
            if (n > 0 && n != i.at) advance(c, i, n);
        }
    }

    // ---------- שנתי עברי: "Y<סוג חודש>.<יום>@HH:MM" (סוג החודש כמו ב-DateTalk: 1-5, 50-52 אדר, 100+ ניסן..אלול) ----------

    static String yearlyRule(int kind, int day, String time) {
        return "Y" + kind + "." + day + "@" + time;
    }

    /** {סוג חודש, יום} מתוך חלק הימים של הכלל, או null אם הכלל לא שנתי. */
    static int[] yearly(String days) {
        if (!days.startsWith("Y")) return null;
        int dot = days.indexOf('.');
        if (dot < 0) return null;
        try {
            return new int[]{Integer.parseInt(days.substring(1, dot)), Integer.parseInt(days.substring(dot + 1))};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * המופעים (RD) של תאריך שנתי עברי בשנה y. פונקציה טהורה (נבדקת ב-YearlyTest).
     * adarRule: 0 = "אדר" סתם בשנה מעוברת - גם א' וגם ב', 1 = אדר א', 2 = אדר ב'.
     * day30Rule: 0 = יום ל' שחסר השנה - גם כ"ט וגם א' בחודש הבא, 1 = כ"ט, 2 = א' בחודש הבא.
     */
    static long[] yearlyRds(int kind, int day, int y, int adarRule, int day30Rule) {
        int[] months;
        if (kind == DateTalk.ADAR && HebDate.isLeap(y)) {
            months = adarRule == 1 ? new int[]{6} : adarRule == 2 ? new int[]{7} : new int[]{6, 7};
        } else {
            months = new int[]{DateTalk.month(kind, y)};
        }
        List<Long> out = new ArrayList<>();
        for (int m : months) {
            int len = HebDate.daysInMonth(y, m);
            if (day <= len) {
                out.add(HebDate.rdOf(y, m, day));
                continue;
            }
            long last = HebDate.rdOf(y, m, len);
            if (day30Rule != 2) out.add(last);
            if (day30Rule != 1) out.add(last + 1);
        }
        long[] a = new long[out.size()];
        for (int i = 0; i < a.length; i++) a[i] = out.get(i);
        return a;
    }

    /** שם החודש לפי הסוג: "שבט", "אדר", "אדר א'", "ניסן". */
    static String kindName(int kind) {
        if (kind == DateTalk.ADAR) return "אדר";
        if (kind == DateTalk.ADAR1) return "אדר א'";
        if (kind == DateTalk.ADAR2) return "אדר ב'";
        String[] first = {"תשרי", "חשוון", "כסלו", "טבת", "שבט"};
        String[] last = {"ניסן", "אייר", "סיוון", "תמוז", "אב", "אלול"};
        if (kind >= 1 && kind <= 5) return first[kind - 1];
        if (kind >= DateTalk.NISAN && kind < DateTalk.NISAN + 6) return last[kind - DateTalk.NISAN];
        return "?";
    }

    /** תיאור הכלל: "כל יום ב-08:00", "כל ערב שבת, 10 דקות לפני הדלקת נרות". */
    static String ruleText(String rule) {
        int at = rule.indexOf('@');
        if (at < 0) return rule;
        String days = rule.substring(0, at), time = rule.substring(at + 1);
        String d;
        int[] y = yearly(days);
        if (y != null) d = "כל שנה ב" + HebDate.gematria(y[1]) + " ב" + kindName(y[0]);
        else if (days.equals("D")) d = "כל יום";
        else if (days.equals("W6") && time.startsWith("z" + CANDLES)) d = "כל ערב שבת";
        else if (days.equals("W7")) d = "כל שבת";
        else if (days.length() == 2 && days.charAt(1) >= '1' && days.charAt(1) <= '7') d = "כל יום " + DAY_NAMES[days.charAt(1) - '0'];
        else d = "כל שבוע";
        if (!time.startsWith("z")) return d + " ב-" + time;
        int sign = Math.max(time.indexOf('+'), time.indexOf('-'));
        if (sign < 0) return d;
        int idx, off;
        try {
            idx = Integer.parseInt(time.substring(1, sign));
            off = Integer.parseInt(time.substring(sign + 1));
        } catch (NumberFormatException e) {
            return d;
        }
        return d + ", " + offsetText(off, time.charAt(sign) == '-') + zmanName(idx);
    }

    /** "10 דקות לפני " / "רבע שעה אחרי " / "בזמן ". */
    static String offsetText(int minutes, boolean before) {
        if (minutes == 0) return "בזמן ";
        String len = minutes == 1 ? "דקה" : minutes == 15 ? "רבע שעה" : minutes == 30 ? "חצי שעה" : minutes == 60 ? "שעה"
                : minutes % 60 == 0 ? (minutes / 60) + " שעות" : minutes + " דקות";
        return len + (before ? " לפני " : " אחרי ");
    }

    /** מקבל את ההתראה: מסיר מהרשימה, מציג התראה ופותח את האפליקציה שתקריא את התזכורת. */
    public static final class Receiver extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent intent) {
            if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
                rescheduleAll(c);
                try {
                    Guard.applyNight(c);
                } catch (Throwable ignored) {
                }
                Background.apply(c);
                RootKeys.apply(c);
                return;
            }
            int id = intent.getIntExtra("id", 0);
            String text = intent.getStringExtra(EXTRA_TEXT);
            if (text == null) text = "";
            fired(c, id); // חד פעמית נמחקת, חוזרת עוברת למועד הבא
            Files.initLog(c);
            Files.log("תזכורת: " + text);
            boolean popup = ReminderPopup.on(c);
            notify(c, id, text, popup);
            if (popup && ReminderPopup.show(c, id, text, false)) return;
            Intent open = new Intent(c, MainActivity.class);
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            open.putExtra(EXTRA_TEXT, text);
            try {
                c.startActivity(open);
            } catch (Throwable ignored) {
                // אנדרואיד חדש חוסם פתיחה מהרקע - ההתראה מספיקה
            }
        }

        @SuppressWarnings("deprecation")
        /** quiet: יש חלונית משלנו - צליל וסמל, בלי החלון הקופץ של המערכת (הוא כיסה את החלונית). */
        private static void notify(Context c, int id, String text, boolean quiet) {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            Notification.Builder b;
            if (Build.VERSION.SDK_INT >= 26) {
                String ch = quiet ? CHANNEL + "_popup" : CHANNEL;
                nm.createNotificationChannel(new NotificationChannel(ch, quiet ? "תזכורות (עם חלונית)" : "תזכורות",
                        quiet ? NotificationManager.IMPORTANCE_DEFAULT : NotificationManager.IMPORTANCE_HIGH));
                b = new Notification.Builder(c, ch);
            } else {
                b = new Notification.Builder(c);
                b.setDefaults(Notification.DEFAULT_ALL);
                b.setPriority(quiet ? Notification.PRIORITY_DEFAULT : Notification.PRIORITY_HIGH);
            }
            Intent open = new Intent(c, MainActivity.class);
            open.putExtra(EXTRA_TEXT, text);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
            b.setSmallIcon(R.drawable.ic_notify)
                    .setContentTitle("תזכורת")
                    .setContentText(text)
                    .setAutoCancel(true)
                    .setContentIntent(PendingIntent.getActivity(c, 10000 + id, open, flags));
            nm.notify(id, b.build());
        }
    }
}
