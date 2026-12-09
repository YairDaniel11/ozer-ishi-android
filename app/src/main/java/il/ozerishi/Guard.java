package il.ozerishi;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.telephony.SmsMessage;
import android.telephony.TelephonyManager;

import java.util.Calendar;
import java.util.Locale;

/**
 * מציאת הטלפון ומצב לילה.
 * - חיוג חוזר: אותו מספר מתקשר 3 פעמים תוך 5 דקות -> צלצול חזק (גם במכשירים/קווים בלי SMS).
 * - SMS עם מילת קוד -> צלצול חזק, ואם הוגדר - תשובה עם המיקום.
 * - מצב לילה: השתקה אוטומטית בשעות שנבחרו.
 */
final class Guard {
    private Guard() { }

    static final int CALLS_NEEDED = 3;
    static final long CALLS_WINDOW = 5 * 60 * 1000L;
    private static final long RING_MS = 60 * 1000L;

    private static MediaPlayer player;
    private static int savedAlarmVolume = -1;
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final Runnable stopper = new Runnable() {
        @Override public void run() { stopRinging(null); }
    };

    // ---------- צלצול ----------

    /** צלצול בעוצמה מלאה בערוץ ההתראות (נשמע גם במצב שקט), עד דקה או עד שפותחים את העוזר. */
    static synchronized void ring(Context c, String why) {
        final Context app = c.getApplicationContext();
        Files.initLog(app);
        Files.log("מציאת הטלפון: " + why);
        main.post(new Runnable() {
            @Override public void run() { startPlayer(app); }
        });
    }

    @SuppressWarnings("deprecation")
    private static synchronized void startPlayer(Context c) {
        if (player != null) {
            main.removeCallbacks(stopper);
            main.postDelayed(stopper, RING_MS);
            return;
        }
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        try {
            savedAlarmVolume = am.getStreamVolume(AudioManager.STREAM_ALARM);
            // נשמר גם בקובץ ההגדרות - אם התהליך ייהרג באמצע, העוצמה תשוחזר בפתיחה הבאה
            if (Prefs.alarmSaved(c) < 0) Prefs.setAlarmSaved(c, savedAlarmVolume);
            am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0);
        } catch (Throwable ignored) {
            savedAlarmVolume = -1;
        }
        Uri uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        if (uri == null) uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
        MediaPlayer p = new MediaPlayer();
        try {
            p.setDataSource(c, uri);
            if (Build.VERSION.SDK_INT >= 21) {
                p.setAudioAttributes(new android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_ALARM)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            } else {
                p.setAudioStreamType(AudioManager.STREAM_ALARM);
            }
            p.setLooping(true);
            p.prepare();
            p.start();
            player = p;
            main.postDelayed(stopper, RING_MS);
        } catch (Throwable t) {
            Files.log("הצלצול נכשל: " + t);
            p.release();
            restoreVolume(c);
        }
    }

    static boolean isRinging() {
        return player != null;
    }

    /** עוצר את הצלצול (נקרא גם כשפותחים את העוזר). c יכול להיות null. */
    static synchronized void stopRinging(Context c) {
        main.removeCallbacks(stopper);
        if (player == null) {
            if (c != null) restoreVolume(c); // צלצול קודם שנקטע (התהליך נהרג)
            return;
        }
        try {
            player.stop();
        } catch (Throwable ignored) {
        }
        player.release();
        player = null;
        if (c != null) restoreVolume(c);
        else if (appCtx != null) restoreVolume(appCtx);
    }

    private static Context appCtx;

    private static void restoreVolume(Context c) {
        int v = savedAlarmVolume >= 0 ? savedAlarmVolume : Prefs.alarmSaved(c);
        if (v < 0) return;
        try {
            ((AudioManager) c.getSystemService(Context.AUDIO_SERVICE)).setStreamVolume(AudioManager.STREAM_ALARM, v, 0);
        } catch (Throwable ignored) {
        }
        savedAlarmVolume = -1;
        Prefs.setAlarmSaved(c, -1);
    }

    // ---------- שיחות נכנסות: חיוג חוזר ----------

    public static final class CallReceiver extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent intent) {
            appCtx = c.getApplicationContext();
            String state = intent.getStringExtra(TelephonyManager.EXTRA_STATE);
            if (TelephonyManager.EXTRA_STATE_OFFHOOK.equals(state)) {
                if (isRinging()) stopRinging(c); // ענו לשיחה
                return;
            }
            if (!Prefs.findCalls(c)) return;
            if (!TelephonyManager.EXTRA_STATE_RINGING.equals(state)) return;
            @SuppressWarnings("deprecation")
            String num = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER);
            if (num == null || num.length() == 0) {
                // באנדרואיד חדש השידור מגיע פעמיים - פעם אחת בלי מספר; בלי הרשאה אין מספר בכלל
                if (c.checkCallingOrSelfPermission(android.Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED
                        && Build.VERSION.SDK_INT >= 28) return;
                num = "?";
            }
            String key = num.replaceAll("\\D", "");
            if (key.length() > 9) key = key.substring(key.length() - 9);
            if (key.length() == 0) key = "?";
            long now = System.currentTimeMillis();
            StringBuilder keep = new StringBuilder();
            int count = 1;
            for (String e : Prefs.recentCalls(c).split(";")) {
                int at = e.indexOf('@');
                if (at <= 0) continue;
                long t;
                try {
                    t = Long.parseLong(e.substring(at + 1));
                } catch (NumberFormatException x) {
                    continue;
                }
                if (now - t > CALLS_WINDOW) continue;
                String k = e.substring(0, at);
                if (k.equals(key) && now - t < 4000) return; // אותה שיחה, שידור כפול
                if (k.equals(key)) count++;
                keep.append(e).append(';');
            }
            keep.append(key).append('@').append(now);
            Prefs.setRecentCalls(c, keep.toString());
            if (count >= CALLS_NEEDED) {
                Prefs.setRecentCalls(c, "");
                ring(c, "שיחה " + count + " מאותו מספר");
            }
        }
    }

    // ---------- SMS עם מילת קוד ----------

    static String normCode(String s) {
        return s == null ? "" : s.replaceAll("[\\p{Punct}״׳]", " ").replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
    }

    public static final class SmsReceiver extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent intent) {
            if (!Prefs.findSms(c)) return;
            appCtx = c.getApplicationContext();
            String code = normCode(Prefs.findCode(c));
            if (code.length() < 3) return;
            SmsMessage[] msgs;
            try {
                msgs = android.provider.Telephony.Sms.Intents.getMessagesFromIntent(intent);
            } catch (Throwable t) {
                return;
            }
            if (msgs == null || msgs.length == 0) return;
            StringBuilder body = new StringBuilder();
            for (SmsMessage m : msgs) if (m != null && m.getMessageBody() != null) body.append(m.getMessageBody());
            if (!normCode(body.toString()).equals(code)) return;
            String from = msgs[0].getOriginatingAddress();
            ring(c, "SMS עם מילת הקוד");
            if (Prefs.findLocation(c) && from != null) sendLocation(c.getApplicationContext(), from);
        }
    }

    private static void sendLocation(final Context c, final String to) {
        if (!Device.canSendSms(c)) return;
        Location l = null;
        try {
            l = Phone.lastLocation(c);
        } catch (Throwable ignored) {
        }
        if (l != null && System.currentTimeMillis() - l.getTime() < 10 * 60 * 1000L) {
            reply(to, l);
            return;
        }
        final Location fallback = l;
        try {
            Phone.requestLocation(c, new Phone.OnLocation() {
                @Override public void done(Location fresh) { reply(to, fresh != null ? fresh : fallback); }
            });
        } catch (Throwable t) {
            reply(to, fallback);
        }
    }

    private static void reply(String to, Location l) {
        String text;
        if (l == null) {
            text = "עוזר אישי: הטלפון מצלצל. המיקום לא ידוע (ה-GPS כבוי או אין הרשאה).";
        } else {
            long ago = (System.currentTimeMillis() - l.getTime()) / 60000;
            text = String.format(Locale.ROOT, "עוזר אישי: הטלפון כאן: https://maps.google.com/?q=%.5f,%.5f (דיוק %d מ'%s)",
                    l.getLatitude(), l.getLongitude(), Math.round(l.getAccuracy()), ago > 1 ? ", לפני " + ago + " דקות" : "");
        }
        try {
            Device.sendSms(to, text);
            Files.log("נשלח מיקום ל-" + to);
        } catch (Throwable t) {
            Files.log("שליחת המיקום נכשלה: " + t);
        }
    }

    // ---------- מצב לילה ----------

    static boolean inNight(Context c, Calendar now) {
        int from = Prefs.nightFrom(c), to = Prefs.nightTo(c);
        int m = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        return from <= to ? m >= from && m < to : m >= from || m < to;
    }

    private static PendingIntent nightIntent(Context c) {
        Intent i = new Intent(c, NightReceiver.class).setAction("il.ozerishi.NIGHT");
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, 7001, i, flags);
    }

    /** מחיל את המצב הנוכחי ומתזמן את המעבר הבא (או מבטל, אם מצב הלילה כבוי). */
    static void applyNight(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pi = nightIntent(c);
        am.cancel(pi);
        Calendar now = Calendar.getInstance();
        boolean on = Prefs.night(c);
        boolean night = on && inNight(c, now);
        AudioManager audio = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        int saved = Prefs.nightSaved(c);
        if (night && saved < 0) {
            int cur = audio.getRingerMode();
            if (cur != AudioManager.RINGER_MODE_SILENT) {
                String err = Device.ringer(c, AudioManager.RINGER_MODE_SILENT);
                if (err == null) {
                    Prefs.setNightSaved(c, cur);
                    Files.log("מצב לילה: השתקה");
                } else {
                    Files.log("מצב לילה: אין הרשאה להשתיק (" + err + ")");
                }
            }
        } else if (!night && saved >= 0) {
            // מחזירים רק אם המשתמש לא שינה בעצמו בינתיים.
            // בשבת/חג (מצב שבת) - לא יותר מהרמה של מצב שבת; הצלצול המקורי יחזור בצאת השבת
            int back = Shabbat.limit(c, saved);
            int curMode = audio.getRingerMode();
            String err = curMode == AudioManager.RINGER_MODE_SILENT && back != curMode ? Device.ringer(c, back) : null;
            if (err == null) {
                Prefs.setNightSaved(c, -1);
                Files.log("מצב לילה: סיום");
            } else {
                Files.log("מצב לילה: לא הצלחתי להחזיר את הצלצול (" + err + ")");
            }
        }
        if (!on) return;
        int from = Prefs.nightFrom(c), to = Prefs.nightTo(c);
        long next = Math.min(nextAt(now, from), nextAt(now, to));
        // AllowWhileIdle: כדי שהמעבר יקרה בזמן גם כשהטלפון במצב שינה (Doze)
        if (Build.VERSION.SDK_INT >= 31) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi);
        else if (Build.VERSION.SDK_INT >= 23) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi);
        else am.setExact(AlarmManager.RTC_WAKEUP, next, pi);
    }

    private static long nextAt(Calendar now, int minutes) {
        Calendar c = (Calendar) now.clone();
        c.set(Calendar.HOUR_OF_DAY, minutes / 60);
        c.set(Calendar.MINUTE, minutes % 60);
        c.set(Calendar.SECOND, 5);
        c.set(Calendar.MILLISECOND, 0);
        if (c.getTimeInMillis() <= now.getTimeInMillis()) c.add(Calendar.DAY_OF_MONTH, 1);
        return c.getTimeInMillis();
    }

    public static final class NightReceiver extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent intent) {
            Files.initLog(c);
            applyNight(c);
        }
    }
}
