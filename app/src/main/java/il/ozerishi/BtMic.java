package il.ozerishi;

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

    /** כמה לחכות שהאוזנייה תתחבר לשמע (בדרך כלל פחות משנייה). */
    private static final int WAIT_MS = 2500;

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
    static boolean start(Context c) {
        if (!Prefs.btMic(c)) return false;
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (am == null || !am.isBluetoothScoAvailableOffCall() || !headsetConnected(c, am)) return false;
        long t0 = System.currentTimeMillis();
        try {
            am.startBluetoothSco();
            am.setBluetoothScoOn(true);
            Context app = c.getApplicationContext();
            while (System.currentTimeMillis() - t0 < WAIT_MS) {
                Intent st = app.registerReceiver(null, new IntentFilter(AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED));
                int state = st == null ? -1 : st.getIntExtra(AudioManager.EXTRA_SCO_AUDIO_STATE, -1);
                if (state == AudioManager.SCO_AUDIO_STATE_CONNECTED) {
                    Files.log("מיקרופון: אוזניות בלוטות' (" + (System.currentTimeMillis() - t0) + "ms)");
                    return true;
                }
                Thread.sleep(100);
            }
        } catch (Throwable t) {
            Files.log("מעבר לאוזניות בלוטות' נכשל: " + t);
        }
        Files.log("מיקרופון: האוזניות לא התחברו לשמע בזמן - מקליט מהטלפון");
        stop(c);
        return false;
    }

    static void stop(Context c) {
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        try {
            am.setBluetoothScoOn(false);
            am.stopBluetoothSco();
        } catch (Throwable t) {
            Files.log("סגירת אוזניות בלוטות': " + t);
        }
    }
}
