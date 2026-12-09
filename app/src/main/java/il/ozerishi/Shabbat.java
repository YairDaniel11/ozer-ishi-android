package il.ozerishi;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.Build;

import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;

/**
 * מצב שבת: השתקה אוטומטית בהדלקת הנרות (או כמה דקות לפני) והחזרת הצלצול בצאת השבת/החג.
 * שבת וחג סמוכים (למשל חג ביום שישי, או ראש השנה בחמישי-שישי) - רצף אחד: לא מחזירים צלצול באמצע.
 * ימים טובים לפי מנהג ארץ ישראל (יום אחד). צאת השבת = צאת הכוכבים (8.5°), כמו "מתי יוצאת שבת".
 *
 * תזמון: התראה אחת בכל פעם, למעבר הבא (תזכורת / השתקה / החזרה), והיא מתזמנת את הבאה.
 * מתזמנים מחדש גם בהפעלת הטלפון, בשינוי שעה/אזור זמן, בעדכון האפליקציה ובשינוי הגדרות.
 *
 * מצב לילה: לכל אחד שמור "מצב הצלצול הקודם" משלו, והם מעבירים אותו זה לזה:
 * - שבת נכנסת כשמצב הלילה כבר השתיק - מצב שבת לוקח ממנו את המצב השמור (והלילה לא יחזיר צלצול בשבת).
 * - הלילה נגמר באמצע שבת - הוא לא מחזיר צלצול מעבר לרמה של מצב שבת (Guard.applyNight -> limit).
 * - שבת יוצאת בתוך שעות הלילה - הטלפון נשאר שקט, ומצב הלילה יחזיר את הצלצול בסוף הלילה.
 */
final class Shabbat {
    private Shabbat() { }

    private static final String ACTION = "il.ozerishi.SHABBAT";
    private static final String CHANNEL = "shabbat";
    private static final int NOTIFY_ID = 7101;
    static final long REMIND_BEFORE = 30 * 60 * 1000L;

    /** רצף של שבת/חג: מתי משתיקים, מתי הדלקת הנרות, ומתי מחזירים (מילישניות), והימים (RD). */
    static final class Span {
        final long start, candle, end;
        final long firstRd, lastRd;

        Span(long start, long candle, long end, long firstRd, long lastRd) {
            this.start = start;
            this.candle = candle;
            this.end = end;
            this.firstRd = firstRd;
            this.lastRd = lastRd;
        }
    }

    // ---------- חישוב (בלי Context - נבדק ב-ShabbatTest) ----------

    /** יום טוב בארץ ישראל: ר"ה (2 ימים), יוה"כ, סוכות, שמיני עצרת, פסח ראשון ושביעי, שבועות. */
    static boolean yomTov(long rd) {
        int y = HebDate.yearOf(rd);
        int n = HebDate.nisan(y);
        return rd == HebDate.rdOf(y, 1, 1) || rd == HebDate.rdOf(y, 1, 2) || rd == HebDate.rdOf(y, 1, 10)
                || rd == HebDate.rdOf(y, 1, 15) || rd == HebDate.rdOf(y, 1, 22)
                || rd == HebDate.rdOf(y, n, 15) || rd == HebDate.rdOf(y, n, 21) || rd == HebDate.rdOf(y, n + 2, 6);
    }

    /** שבת (RD%7==6) או יום טוב. */
    static boolean restDay(long rd) {
        return rd % 7 == 6 || yomTov(rd);
    }

    /** חצות (מקומי, באזור הזמן tz) של היום rd. */
    static Calendar day(long rd, TimeZone tz) {
        Calendar g = HebDate.toCalendar(rd);
        Calendar c = Calendar.getInstance(tz);
        c.clear();
        c.set(g.get(Calendar.YEAR), g.get(Calendar.MONTH), g.get(Calendar.DAY_OF_MONTH));
        return c;
    }

    /** הרגע שבו השעון המקומי מראה minutes (דקות מחצות) ביום rd - נכון גם בימי מעבר שעון קיץ. */
    static long at(long rd, int minutes, TimeZone tz) {
        Calendar c = day(rd, tz);
        c.set(Calendar.HOUR_OF_DAY, minutes / 60);
        c.set(Calendar.MINUTE, minutes % 60);
        return c.getTimeInMillis();
    }

    /**
     * השבת/החג שעוד לא הסתיימו ב-now (ייתכן שכבר התחילו): השתקה = הדלקת נרות בערב שלפני היום הראשון
     * פחות beforeMin, החזרה = צאת הכוכבים ביום האחרון. null אם אי אפשר לחשב את הזמנים.
     */
    static Span next(long now, Zmanim.City city, int candleMin, int beforeMin, TimeZone tz) {
        Calendar n = Calendar.getInstance(tz);
        n.setTimeInMillis(now);
        long today = HebDate.rdOf(n);
        // רצף ארוך ביותר: 3 ימים - מתחילים 3 ימים אחורה כדי למצוא גם רצף שכבר התחיל
        for (long d = today - 3; d <= today + 60; d++) {
            if (!restDay(d) || restDay(d - 1)) continue;
            long last = d;
            while (restDay(last + 1)) last++;
            int[] ze = Zmanim.of(day(last, tz), city);
            if (ze == null) return null;
            long end = at(last, ze[Zmanim.TZEIT], tz);
            if (end <= now) {
                d = last;
                continue;
            }
            int[] zs = Zmanim.of(day(d - 1, tz), city);
            if (zs == null) return null;
            long candle = at(d - 1, zs[Zmanim.SHKIA] - candleMin, tz);
            return new Span(candle - beforeMin * 60000L, candle, end, d, last);
        }
        return null;
    }

    /** "השבת הקרובה" / "החג הקרוב" / "השבת והחג הקרובים". */
    static String label(Span s) {
        boolean sh = false, yt = false;
        for (long d = s.firstRd; d <= s.lastRd; d++) {
            if (d % 7 == 6) sh = true;
            if (yomTov(d)) yt = true;
        }
        if (sh && yt) return "השבת והחג הקרובים";
        return yt ? "החג הקרוב" : "השבת הקרובה";
    }

    private static final String[] DAYS = {"", "ראשון", "שני", "שלישי", "רביעי", "חמישי", "שישי", "שבת"};

    /** "יום שישי 16:05" / "שבת 17:02" (שעון הטלפון). */
    static String when(long ms) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        int dow = c.get(Calendar.DAY_OF_WEEK);
        return (dow == Calendar.SATURDAY ? "שבת" : "יום " + DAYS[dow])
                + String.format(Locale.ROOT, " %d:%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
    }

    // ---------- לפי ההגדרות ----------

    static Span next(Context c, long now) {
        Zmanim.City city = Zmanim.city(Prefs.city(c));
        return next(now, city, Zmanim.candleMinutes(city, Prefs.candles(c)),
                Prefs.SHABBAT_BEFORE[Prefs.shabbatBefore(c)], TimeZone.getDefault());
    }

    /** מצב הצלצול שמצב שבת קובע: שקט או רטט. */
    static int target(Context c) {
        return Prefs.shabbatMode(c) == 1 ? AudioManager.RINGER_MODE_VIBRATE : AudioManager.RINGER_MODE_SILENT;
    }

    /** האם מצב שבת השתיק עכשיו (אנחנו בתוך שבת/חג). */
    static boolean holding(Context c) {
        return Prefs.shabbatUntil(c) > System.currentTimeMillis();
    }

    /**
     * למצב הלילה: לאיזה מצב מותר להחזיר עכשיו. בתוך שבת - לא יותר "רועש" ממצב שבת
     * (SILENT=0 < VIBRATE=1 < NORMAL=2), והמצב המקורי נשמר כדי שיחזור בצאת השבת.
     */
    static int limit(Context c, int mode) {
        if (!holding(c)) return mode;
        int t = target(c);
        if (mode > t && Prefs.shabbatSaved(c) < 0) Prefs.setShabbatSaved(c, mode);
        return Math.min(mode, t);
    }

    /** שורת מצב: {כותרת, פירוט}, למשל {"השבת הקרובה", "השתקה ביום שישי 16:05 · חזרה בשבת 17:02"}. */
    static String[] status(Context c) {
        long now = System.currentTimeMillis();
        Span s = next(c, now);
        if (s == null) return new String[]{"מצב שבת", "לא ניתן לחשב את הזמנים לעיר שנבחרה"};
        if (Prefs.shabbat(c) && now >= s.start) {
            return new String[]{"מצב שבת פעיל", "הצלצול יחזור ב" + when(s.end)};
        }
        return new String[]{label(s), "השתקה ב" + when(s.start) + " · חזרה ב" + when(s.end)};
    }

    // ---------- ביצוע ותזמון ----------

    private static PendingIntent intent(Context c) {
        Intent i = new Intent(c, Receiver.class).setAction(ACTION);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, 7002, i, flags);
    }

    /** מחיל את המצב הנוכחי (השתקה / החזרה / תזכורת) ומתזמן את המעבר הבא (או מבטל, אם מצב שבת כבוי). */
    static synchronized void apply(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pi = intent(c);
        am.cancel(pi);
        long now = System.currentTimeMillis();
        boolean on = Prefs.shabbat(c);
        Span s = on ? next(c, now) : null;
        boolean inside = s != null && now >= s.start && now < s.end;
        AudioManager audio = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        long until = Prefs.shabbatUntil(c);
        if (until > 0 && (!inside || now >= until)) leave(c, audio);
        if (inside) {
            if (Prefs.shabbatUntil(c) == 0) enter(c, audio);
            Prefs.setShabbatUntil(c, s.end); // גם אם השעות השתנו (עיר אחרת) באמצע
        }
        if (s == null) return;

        boolean remind = Prefs.shabbatRemind(c);
        if (remind && now >= s.candle - REMIND_BEFORE - 60000L && now < s.candle
                && Prefs.shabbatReminded(c) != s.candle) {
            Prefs.setShabbatReminded(c, s.candle);
            notifyCandles(c, s);
        }

        long next = Long.MAX_VALUE;
        if (remind && Prefs.shabbatReminded(c) != s.candle && s.candle - REMIND_BEFORE > now) {
            next = s.candle - REMIND_BEFORE;
        }
        if (now < s.start) next = Math.min(next, s.start + 2000);
        else next = Math.min(next, s.end + 2000);
        // AllowWhileIdle: כדי שהמעבר יקרה גם כשהטלפון במצב שינה (Doze). כמו במצב לילה:
        // מאנדרואיד 12 התראה מדויקת דורשת הרשאה מיוחדת - שם תזמון רגיל (עלול לאחר בכמה דקות)
        if (Build.VERSION.SDK_INT >= 31) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi);
        else if (Build.VERSION.SDK_INT >= 23) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi);
        else am.setExact(AlarmManager.RTC_WAKEUP, next, pi);
    }

    private static void enter(Context c, AudioManager audio) {
        int cur = audio.getRingerMode();
        int t = target(c);
        int saved = -1;
        if (cur == AudioManager.RINGER_MODE_SILENT && Prefs.nightSaved(c) >= 0) {
            // מצב הלילה כבר השתיק: לוקחים ממנו את המצב השמור, כדי שלא יחזיר צלצול באמצע השבת
            saved = Prefs.nightSaved(c);
            Prefs.setNightSaved(c, -1);
            Files.log("מצב שבת: ממשיך את השקט של מצב הלילה");
        } else if (cur > t) {
            String err = Device.ringer(c, t);
            if (err == null) {
                saved = cur;
                Files.log("מצב שבת: השתקה");
            } else {
                Files.log("מצב שבת: אין הרשאה להשתיק (" + err + ")");
            }
        }
        Prefs.setShabbatSaved(c, saved);
    }

    private static void leave(Context c, AudioManager audio) {
        int saved = Prefs.shabbatSaved(c);
        Prefs.setShabbatSaved(c, -1);
        Prefs.setShabbatUntil(c, 0);
        if (saved < 0) {
            Files.log("מצב שבת: סיום");
            return;
        }
        if (Prefs.night(c) && Guard.inNight(c, Calendar.getInstance())) {
            // יוצאים בתוך שעות הלילה: נשאר שקט, ומצב הלילה יחזיר את הצלצול בסוף הלילה
            Prefs.setNightSaved(c, saved);
            if (audio.getRingerMode() != AudioManager.RINGER_MODE_SILENT) Device.ringer(c, AudioManager.RINGER_MODE_SILENT);
            Files.log("מצב שבת: סיום, הצלצול יחזור בסוף מצב הלילה");
            return;
        }
        int cur = audio.getRingerMode();
        // מחזירים רק אם המשתמש לא החזיר צלצול בעצמו
        if (cur == AudioManager.RINGER_MODE_NORMAL || cur == saved) {
            Files.log("מצב שבת: סיום");
            return;
        }
        String err = Device.ringer(c, saved);
        Files.log(err == null ? "מצב שבת: הצלצול הוחזר" : "מצב שבת: לא הצלחתי להחזיר את הצלצול (" + err + ")");
    }

    @SuppressWarnings("deprecation")
    private static void notifyCandles(Context c, Span s) {
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            Notification.Builder b;
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(new NotificationChannel(CHANNEL, "מצב שבת", NotificationManager.IMPORTANCE_HIGH));
                b = new Notification.Builder(c, CHANNEL);
            } else {
                b = new Notification.Builder(c);
                b.setDefaults(Notification.DEFAULT_ALL);
                b.setPriority(Notification.PRIORITY_HIGH);
            }
            boolean yt = label(s).contains("חג");
            Calendar k = Calendar.getInstance();
            k.setTimeInMillis(s.candle);
            String candle = String.format(Locale.ROOT, "%d:%02d", k.get(Calendar.HOUR_OF_DAY), k.get(Calendar.MINUTE));
            Intent open = new Intent(c, MainActivity.class);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
            b.setSmallIcon(R.drawable.ic_notify)
                    .setContentTitle(yt ? "ערב חג" : "ערב שבת")
                    .setContentText("הדלקת נרות בשעה " + candle + " · הטלפון יושתק ב" + when(s.start))
                    .setAutoCancel(true)
                    .setContentIntent(PendingIntent.getActivity(c, NOTIFY_ID, open, flags));
            nm.notify(NOTIFY_ID, b.build());
            Files.log("מצב שבת: תזכורת להדלקת נרות");
        } catch (Throwable t) {
            Files.log("מצב שבת: התזכורת נכשלה: " + t);
        }
    }

    /** ההתראה המתוזמנת, הפעלת הטלפון, שינוי שעה/אזור זמן ועדכון האפליקציה. */
    public static final class Receiver extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent intent) {
            Files.initLog(c);
            String a = intent.getAction();
            if (Intent.ACTION_TIME_CHANGED.equals(a) || Intent.ACTION_TIMEZONE_CHANGED.equals(a)) {
                try {
                    Guard.applyNight(c); // גם מצב הלילה תלוי בשעה
                } catch (Throwable ignored) {
                }
            }
            try {
                apply(c);
            } catch (Throwable t) {
                Files.log("מצב שבת: שגיאה: " + t);
            }
        }
    }
}
