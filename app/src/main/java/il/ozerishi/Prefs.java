package il.ozerishi;

import android.content.Context;
import android.content.SharedPreferences;

/** העדפות המשתמש. */
final class Prefs {
    private Prefs() {}

    static final int MODE_SYSTEM = 0, MODE_LIGHT = 1, MODE_DARK = 2;
    static final int OUT_BOTH = 0, OUT_SHOW = 1, OUT_SPEAK = 2;

    static final String[] MODE_NAMES = {"לפי המערכת", "בהיר", "כהה"};
    static final String[] OUT_NAMES = {"להציג ולהקריא", "להציג בלבד", "להקריא (ולהציג בקצרה)"};
    static final String[] RATE_NAMES = {"איטית", "רגילה", "מהירה", "מהירה מאוד"};
    static final float[] RATES = {0.8f, 1.0f, 1.25f, 1.5f};
    static final String[] SIZE_NAMES = {"רגיל", "גדול", "גדול מאוד"};
    static final float[] SIZES = {1.0f, 1.18f, 1.36f};

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("ozer", Context.MODE_PRIVATE);
    }

    static int palette(Context c) { return sp(c).getInt("palette", 0); }
    static void setPalette(Context c, int v) { sp(c).edit().putInt("palette", v).apply(); }

    static int mode(Context c) { return sp(c).getInt("mode", MODE_SYSTEM); }
    static void setMode(Context c, int v) { sp(c).edit().putInt("mode", v).apply(); }

    static int output(Context c) { return sp(c).getInt("output", OUT_BOTH); }
    static void setOutput(Context c, int v) { sp(c).edit().putInt("output", v).apply(); }

    static int rate(Context c) { return sp(c).getInt("rate", 1); }
    static void setRate(Context c, int v) { sp(c).edit().putInt("rate", v).apply(); }

    static int textSize(Context c) { return sp(c).getInt("size", 0); }
    static void setTextSize(Context c, int v) { sp(c).edit().putInt("size", v).apply(); }

    static boolean beep(Context c) { return sp(c).getBoolean("beep", true); }
    static void setBeep(Context c, boolean v) { sp(c).edit().putBoolean("beep", v).apply(); }

    /** אחרי הכתבה - לשלוח מיד (אחרת הטקסט נשאר בשדה לעריכה). */
    static boolean autoSend(Context c) { return sp(c).getBoolean("autosend", true); }
    static void setAutoSend(Context c, boolean v) { sp(c).edit().putBoolean("autosend", v).apply(); }

    /** להתחיל להקשיב מיד כשהאפליקציה נפתחת. */
    static boolean listenOnOpen(Context c) { return sp(c).getBoolean("listen_open", false); }
    static void setListenOnOpen(Context c, boolean v) { sp(c).edit().putBoolean("listen_open", v).apply(); }

    static boolean askedPermissions(Context c) { return sp(c).getBoolean("asked_perm", false); }
    static void setAskedPermissions(Context c) { sp(c).edit().putBoolean("asked_perm", true).apply(); }

    /** מפתח שמשתנה כשמשהו שמשפיע על המראה משתנה - כדי לבנות את המסך מחדש. */
    static String looksKey(Context c) {
        return palette(c) + "/" + mode(c) + "/" + textSize(c) + "/" + Ui.systemDark(c);
    }
}
