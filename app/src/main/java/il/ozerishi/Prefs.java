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

    /** חיוג מיד כשנמצא איש קשר אחד (בלי שאלת אישור). */
    static boolean autoCall(Context c) { return sp(c).getBoolean("auto_call", false); }
    static void setAutoCall(Context c, boolean v) { sp(c).edit().putBoolean("auto_call", v).apply(); }

    static final int OPEN_CONTINUE = 0, OPEN_NEW = 1;
    static final String[] OPEN_NAMES = {"להמשיך את השיחה הקודמת", "שיחה חדשה עם הצעות"};

    /** מה מוצג בכל פתיחה של האפליקציה. */
    static int openMode(Context c) { return sp(c).getInt("open_mode", OPEN_CONTINUE); }
    static void setOpenMode(Context c, int v) { sp(c).edit().putInt("open_mode", v).apply(); }

    /** עיר לזמני היום (אינדקס ב-Zmanim.CITIES). ברירת מחדל: בני ברק. */
    static int city(Context c) { return sp(c).getInt("city", 0); }
    static void setCity(Context c, int v) { sp(c).edit().putInt("city", v).apply(); }

    /** הדלקת נרות: אינדקס ב-Zmanim.CANDLE_NAMES. */
    static int candles(Context c) { return sp(c).getInt("candles", 0); }
    static void setCandles(Context c, int v) { sp(c).edit().putInt("candles", v).apply(); }

    // ---------- מציאת הטלפון ומצב לילה ----------

    /** אותו מספר מתקשר 3 פעמים תוך 5 דקות -> צלצול חזק גם במצב שקט. */
    static boolean findCalls(Context c) { return sp(c).getBoolean("find_calls", false); }
    static void setFindCalls(Context c, boolean v) { sp(c).edit().putBoolean("find_calls", v).apply(); }

    /** SMS עם מילת הקוד -> צלצול חזק. */
    static boolean findSms(Context c) { return sp(c).getBoolean("find_sms", false); }
    static void setFindSms(Context c, boolean v) { sp(c).edit().putBoolean("find_sms", v).apply(); }

    static String findCode(Context c) { return sp(c).getString("find_code", "איפה אתה"); }
    static void setFindCode(Context c, String v) { sp(c).edit().putString("find_code", v).apply(); }

    /** לשלוח בחזרה SMS עם המיקום. */
    static boolean findLocation(Context c) { return sp(c).getBoolean("find_loc", false); }
    static void setFindLocation(Context c, boolean v) { sp(c).edit().putBoolean("find_loc", v).apply(); }

    static boolean night(Context c) { return sp(c).getBoolean("night", false); }
    static void setNight(Context c, boolean v) { sp(c).edit().putBoolean("night", v).apply(); }

    /** שעות מצב הלילה, בדקות מחצות. */
    static final int[] NIGHT_FROM = {20 * 60, 21 * 60, 22 * 60, 22 * 60 + 30, 23 * 60, 23 * 60 + 30, 0};
    static final int[] NIGHT_TO = {5 * 60, 5 * 60 + 30, 6 * 60, 6 * 60 + 30, 7 * 60, 7 * 60 + 30, 8 * 60};

    static int nightFrom(Context c) { return sp(c).getInt("night_from", 4); }
    static void setNightFrom(Context c, int v) { sp(c).edit().putInt("night_from", v).apply(); }
    static int nightTo(Context c) { return sp(c).getInt("night_to", 3); }
    static void setNightTo(Context c, int v) { sp(c).edit().putInt("night_to", v).apply(); }

    static String[] timeNames(int[] mins) {
        String[] n = new String[mins.length];
        for (int i = 0; i < mins.length; i++) n[i] = String.format(java.util.Locale.ROOT, "%02d:%02d", mins[i] / 60, mins[i] % 60);
        return n;
    }

    /** מצב הצלצול לפני שמצב הלילה השתיק (-1 = לא השתקנו). */
    static int nightSaved(Context c) { return sp(c).getInt("night_saved", -1); }
    static void setNightSaved(Context c, int v) { sp(c).edit().putInt("night_saved", v).apply(); }

    /** עוצמת ההתראות לפני צלצול "מצא את הטלפון" (-1 = אין מה לשחזר). */
    static int alarmSaved(Context c) { return sp(c).getInt("alarm_saved", -1); }
    static void setAlarmSaved(Context c, int v) { sp(c).edit().putInt("alarm_saved", v).apply(); }

    /** שיחות נכנסות אחרונות לזיהוי חיוג חוזר: "מספר@זמן;..." */
    static String recentCalls(Context c) { return sp(c).getString("recent_calls", ""); }
    static void setRecentCalls(Context c, String v) { sp(c).edit().putString("recent_calls", v).apply(); }

    // ---------- כינויים ואיש קשר לחירום ----------

    /** כינויים לאנשי קשר ("אמא" -> "רחל כהן"), לפי סדר ההוספה. נשמר כ"כינוי\tשם\n...". */
    static java.util.LinkedHashMap<String, String> nicknames(Context c) {
        java.util.LinkedHashMap<String, String> m = new java.util.LinkedHashMap<>();
        for (String line : sp(c).getString("nicknames", "").split("\n")) {
            int tab = line.indexOf('\t');
            if (tab <= 0 || tab == line.length() - 1) continue;
            m.put(line.substring(0, tab), line.substring(tab + 1));
        }
        return m;
    }

    /** name ריק/null = מחיקת הכינוי. כינוי קיים (גם בכתיב מעט שונה) מוחלף. */
    static void setNickname(Context c, String nick, String name) {
        String n = clean(nick);
        if (n.length() == 0) return;
        java.util.LinkedHashMap<String, String> m = nicknames(c);
        String key = Contacts.norm(n);
        java.util.Iterator<String> it = m.keySet().iterator();
        while (it.hasNext()) if (Contacts.norm(it.next()).equals(key)) it.remove();
        if (name != null && clean(name).length() > 0) m.put(n, clean(name));
        StringBuilder sb = new StringBuilder();
        for (java.util.Map.Entry<String, String> e : m.entrySet()) sb.append(e.getKey()).append('\t').append(e.getValue()).append('\n');
        sp(c).edit().putString("nicknames", sb.toString()).apply();
    }

    /** השם שהכינוי מפנה אליו, או null. */
    static String nickname(Context c, String nick) {
        String key = Contacts.norm(nick);
        if (key.length() == 0) return null;
        for (java.util.Map.Entry<String, String> e : nicknames(c).entrySet()) {
            if (Contacts.norm(e.getKey()).equals(key)) return e.getValue();
        }
        return null;
    }

    private static String clean(String s) {
        return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ').replaceAll("\\s+", " ").trim();
    }

    /** איש קשר לחירום: שם (או כינוי) של איש קשר, או מספר. ריק = לא הוגדר. */
    static String emergency(Context c) { return sp(c).getString("emergency", ""); }
    static void setEmergency(Context c, String v) { sp(c).edit().putString("emergency", clean(v)).apply(); }

    static boolean askedPermissions(Context c) { return sp(c).getBoolean("asked_perm", false); }
    static void setAskedPermissions(Context c) { sp(c).edit().putBoolean("asked_perm", true).apply(); }

    /** מפתח שמשתנה כשמשהו שמשפיע על המראה משתנה - כדי לבנות את המסך מחדש. */
    static String looksKey(Context c) {
        return palette(c) + "/" + mode(c) + "/" + textSize(c) + "/" + Ui.systemDark(c);
    }
}
