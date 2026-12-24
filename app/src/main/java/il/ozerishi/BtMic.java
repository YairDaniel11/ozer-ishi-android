package il.ozerishi;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;
import android.os.Build;

/**
 * הקלטה ממיקרופון של אוזניות בלוטות' (SCO). בלי זה אנדרואיד מקליט תמיד מהמיקרופון של הטלפון,
 * גם כשהאוזניות מחוברות - והטלפון רחוק מהפה לא שומע כלום (מהיומן, 17.12.2026).
 */
final class BtMic {
    private BtMic() { }

    /** כמה לחכות שהאוזנייה תתחבר לשמע (ביומנים: 0.1 עד 0.5 שנייה). */
    private static final int WAIT_MS = 2500;
    /**
     * אחרי חיבור שנכשל: בלחיצות הבאות מחכים רק כזה זמן. מספיק לאוזנייה שחזרה לעבוד, ולא מרגישים כשהיא לא
     * (23.12.2026: אוזנייה מחוברת שלא נפתחה לשמע, וכל לחיצה על ✱ חיכתה 2.5 שניות בלי סימן - נראה כאילו ההכתבה לא עובדת).
     */
    private static final int WAIT_AGAIN_MS = 700;
    private static final long FORGET_MS = 30 * 60 * 1000L;
    /** מתי החיבור נכשל לאחרונה (elapsedRealtime), 0 = עבד. */
    private static volatile long failedAt;

    /** האם עדיין רוצים להקשיב (לחיצה נוספת מבטלת, ואז אין למה לחכות). */
    interface Wanted {
        boolean go();
    }

    static int waitFor(long failedAt, long now) {
        return failedAt > 0 && now - failedAt < FORGET_MS ? WAIT_AGAIN_MS : WAIT_MS;
    }

    /** מחוברת אוזנייה והאפשרות פועלת: הפתיחה עלולה לקחת רגע, ואומרים את זה על המסך. */
    static boolean wanted(Context c) {
        if (!Prefs.btMic(c)) return false;
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        return am != null && am.isBluetoothScoAvailableOffCall() && headsetConnected(c, am);
    }

    /** האם מחוברות אוזניות בלוטות' עם מיקרופון. */
    static boolean headsetConnected(Context c, AudioManager am) {
        try {
            if (Build.VERSION.SDK_INT >= 23) {
                for (android.media.AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_INPUTS)) {
                    if (d.getType() == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO) return true;
                }
                return false;
            }
            android.bluetooth.BluetoothAdapter a = android.bluetooth.BluetoothAdapter.getDefaultAdapter();
            return a != null && a.isEnabled()
                    && a.getProfileConnectionState(android.bluetooth.BluetoothProfile.HEADSET) == android.bluetooth.BluetoothProfile.STATE_CONNECTED;
        } catch (Throwable t) {
            Files.log("בדיקת אוזניות בלוטות': " + t);
            return false;
        }
    }

    /** מעביר את ההקלטה לאוזנייה. true = הצליח (ואז צריך stop בסוף); false = נשאר המיקרופון של הטלפון. */
    static boolean start(Context c, Wanted want) {
        if (connect(c, want)) return true;
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        // אפליקציה אחרת השאירה את השמע במצב "שיחה" (3): אנדרואיד מחבר אוזנייה רק במצב רגיל, או למי שקבע את המצב.
        // קובעים אותו בעצמנו ומנסים שוב (יומן 24.12.2026). בשיחת טלפון (2) לא נוגעים
        if (!refused || am == null || am.getMode() != AudioManager.MODE_IN_COMMUNICATION || !want.go()) return false;
        try {
            am.setMode(AudioManager.MODE_IN_COMMUNICATION);
            ownMode = true;
        } catch (Throwable t) {
            return false;
        }
        Files.log("מיקרופון: מנסה שוב את האוזניות, אחרי שהמערכת סירבה");
        return connect(c, want);
    }

    /** החיבור האחרון נענה בסירוב מיידי של המערכת. */
    private static volatile boolean refused;
    /** מצב השמע נקבע כאן, ויש לשחרר אותו ב-stop. */
    private static volatile boolean ownMode;

    private static boolean connect(Context c, Wanted want) {
        refused = false;
        if (!wanted(c)) return false;
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        Context app = c.getApplicationContext();
        long t0 = android.os.SystemClock.elapsedRealtime();
        int wait = waitFor(failedAt, t0);
        // המערכת סירבה: "מתחבר" ומיד "מנותק" - אין למה לחכות עד הסוף
        final boolean[] seen = new boolean[2];
        BroadcastReceiver watch = new BroadcastReceiver() {
            @Override public void onReceive(Context x, Intent i) {
                if (isInitialStickyBroadcast()) return;
                int st = i.getIntExtra(AudioManager.EXTRA_SCO_AUDIO_STATE, -1);
                if (st == AudioManager.SCO_AUDIO_STATE_CONNECTING) seen[0] = true;
                else if (seen[0] && (st == AudioManager.SCO_AUDIO_STATE_DISCONNECTED || st == AudioManager.SCO_AUDIO_STATE_ERROR)) seen[1] = true;
            }
        };
        boolean watching = false, go = true;
        try {
            app.registerReceiver(watch, new IntentFilter(AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED));
            watching = true;
            am.startBluetoothSco();
            am.setBluetoothScoOn(true);
            while ((go = want.go()) && !seen[1] && android.os.SystemClock.elapsedRealtime() - t0 < wait) {
                Intent st = app.registerReceiver(null, new IntentFilter(AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED));
                int state = st == null ? -1 : st.getIntExtra(AudioManager.EXTRA_SCO_AUDIO_STATE, -1);
                if (state == AudioManager.SCO_AUDIO_STATE_CONNECTED) {
                    Files.log("מיקרופון: אוזניות בלוטות' (" + (android.os.SystemClock.elapsedRealtime() - t0) + "ms)");
                    failedAt = 0;
                    return true;
                }
                Thread.sleep(50);
            }
        } catch (Throwable t) {
            Files.log("מעבר לאוזניות בלוטות' נכשל: " + t);
        } finally {
            if (watching) try { app.unregisterReceiver(watch); } catch (Throwable ignored) { }
        }
        refused = go && seen[1];
        if (go) {
            failedAt = android.os.SystemClock.elapsedRealtime();
            Files.log("מיקרופון: האוזניות לא התחברו לשמע " + (seen[1] ? "(המערכת סירבה)" : "בזמן") + " אחרי " + (failedAt - t0)
                    + "ms, מצב השמע " + am.getMode() + " - מקליט מהטלפון");
        }
        stop(c);
        return false;
    }

    static void stop(Context c) {
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        try {
            am.setBluetoothScoOn(false);
            am.stopBluetoothSco();
            if (ownMode) {
                ownMode = false;
                am.setMode(AudioManager.MODE_NORMAL);
            }
        } catch (Throwable t) {
            Files.log("סגירת אוזניות בלוטות': " + t);
        }
    }
}
