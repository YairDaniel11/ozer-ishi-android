package il.ozerishi;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;

/**
 * הסרה של חלון צף (חלונית התזכורת, האייקון הצף) גם במקום שבו removeView לא עובד. בתוכנה שמריצה אפליקציות אנדרואיד
 * על מחשב החלון נשאר על המסך וכפתור הסגירה לא עשה כלום (23.12.2026): השגיאה נבלעה, והחלון כבר נחשב סגור.
 */
final class Overlay {
    private Overlay() {}

    /** מסתיר מיד, מסיר, ובודק אחר כך שהחלון באמת ירד. תהליכון ראשי; אפשר לקרוא שוב על אותו חלון. */
    static void remove(final Context c, final View v, final WindowManager.LayoutParams p, final String name) {
        v.clearAnimation();
        v.setVisibility(View.GONE);
        final WindowManager wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
        boolean ok = false;
        try {
            wm.removeView(v);
            ok = true;
        } catch (IllegalArgumentException e) {
            ok = v.getWindowToken() == null; // כבר לא מוצג
            if (!ok) Files.log("סגירת " + name + ": " + e);
        } catch (Throwable t) {
            Files.log("סגירת " + name + ": " + t);
        }
        if (!ok) {
            disarm(wm, v, p);
            return;
        }
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override public void run() {
                if (v.getWindowToken() == null) return;
                Files.log("סגירת " + name + ": החלון נשאר, ולכן הוסתר");
                disarm(wm, v, p);
            }
        }, 500);
    }

    /** החלון לא יורד: נשאר בגודל נקודה אחת, שקוף, ולא תופס מגע או מקשים. */
    private static void disarm(WindowManager wm, View v, WindowManager.LayoutParams p) {
        try {
            p.width = 1;
            p.height = 1;
            p.alpha = 0f;
            p.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            wm.updateViewLayout(v, p);
        } catch (Throwable t) {
            Files.log("הסתרת חלון צף: " + t);
        }
    }
}
