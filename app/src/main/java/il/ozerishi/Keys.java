package il.ozerishi;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/**
 * קיצור מקש מכל מקום בטלפון (שירות נגישות שמסנן מקשים, אנדרואיד 4.3+):
 * לחיצה ארוכה על מקש עוצמה -> העוזר נפתח ומקשיב.
 * לחיצה קצרה עדיין משנה את העוצמה (אנחנו משנים אותה בעצמנו, כי את המקש המקורי כבר "בלענו").
 * באנדרואיד 9+ אותו שירות יודע גם לצלם מסך.
 */
public class Keys extends AccessibilityService {
    private static final long LONG_MS = 600;

    private static volatile Keys instance;
    private final Handler h = new Handler(Looper.getMainLooper());
    private int downKey = -1;
    private boolean fired;

    private final Runnable longPress = new Runnable() {
        @Override public void run() {
            fired = true;
            Intent i = new Intent(Keys.this, MainActivity.class);
            i.setAction(Widget.ACTION_LISTEN);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            try {
                startActivity(i);
            } catch (Throwable t) {
                Files.log("קיצור מקש: " + t);
            }
        }
    };

    static boolean running() { return instance != null; }

    /** צילום מסך (אנדרואיד 9+ ושירות הנגישות פעיל). */
    static boolean screenshot() {
        Keys k = instance;
        if (k == null || Build.VERSION.SDK_INT < 28) return false;
        return k.performGlobalAction(9); // GLOBAL_ACTION_TAKE_SCREENSHOT
    }

    @Override protected void onServiceConnected() {
        instance = this;
    }

    @Override public boolean onUnbind(Intent intent) {
        instance = null;
        return super.onUnbind(intent);
    }

    @Override public void onDestroy() {
        instance = null;
        super.onDestroy();
    }

    @Override protected boolean onKeyEvent(KeyEvent e) {
        int key = Prefs.KEY_CODES[Prefs.shortcutKey(this)];
        if (key == 0 || e.getKeyCode() != key) return false;
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            if (e.getRepeatCount() == 0) {
                downKey = key;
                fired = false;
                h.postDelayed(longPress, LONG_MS);
            }
            return true;
        }
        if (e.getAction() == KeyEvent.ACTION_UP && downKey == key) {
            downKey = -1;
            h.removeCallbacks(longPress);
            if (!fired) {
                // לחיצה קצרה - שינוי העוצמה כרגיל
                AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
                if (am != null) {
                    am.adjustSuggestedStreamVolume(key == KeyEvent.KEYCODE_VOLUME_UP
                                    ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER,
                            AudioManager.USE_DEFAULT_STREAM_TYPE, AudioManager.FLAG_SHOW_UI);
                }
            }
            return true;
        }
        return true;
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) { }

    @Override public void onInterrupt() { }
}
