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

    /** כל ההעדפות - לגיבוי ולשחזור (Backup). מפתח חדש כאן - להוסיף ל-Backup.KEYS או ל-Backup.EXCLUDED. */
    static SharedPreferences store(Context c) {
        return sp(c);
    }

    /** קיצור המקש כשהסמן בשדה כתיבה של אפליקציה אחרת: הכתבה לתוך השדה (true) או פתיחת העוזר. */
    /** כפתור מיקרופון צף ליד שדה כתיבה באפליקציות אחרות (שירות הנגישות Keys, אנדרואיד 5.1+). ברירת מחדל: כבוי. */
    static boolean floatMic(Context c) { return sp(c).getBoolean("float_mic", false); }
    static void setFloatMic(Context c, boolean v) { sp(c).edit().putBoolean("float_mic", v).apply(); }

    /** אייקון צף שפותח את העוזר: FloatIcon.OFF / OPEN / LISTEN, והמקום שלו במסך הזה. */
    static final String[] FLOAT_ICON_NAMES = {"כבוי", "פותח את העוזר", "פותח ומתחיל להקשיב"};
    static int floatIcon(Context c) { return sp(c).getInt("float_icon", 0); }
    static void setFloatIcon(Context c, int v) { sp(c).edit().putInt("float_icon", v).apply(); }
    static String floatIconPos(Context c) { return sp(c).getString("float_icon_pos", ""); }
    static void setFloatIconPos(Context c, String v) { sp(c).edit().putString("float_icon_pos", v).apply(); }

    /** תזכורת שהגיע זמנה: 0 = העוזר נפתח ומקריא, 1 = חלונית קטנה עם פעמון. ברירת מחדל: חלונית במסך מגע, ובמכשיר מקשים כמו תמיד. */
    static final String[] REMINDER_SHOW_NAMES = {"העוזר נפתח", "חלונית קטנה עם פעמון"};
    static int reminderShow(Context c) {
        int touch = c.getResources().getConfiguration().touchscreen;
        return sp(c).getInt("reminder_show", touch == android.content.res.Configuration.TOUCHSCREEN_FINGER ? 1 : 0);
    }
    static void setReminderShow(Context c, int v) { sp(c).edit().putInt("reminder_show", v).apply(); }

    static boolean fieldDictation(Context c) { return sp(c).getBoolean("fieldDictation", true); }
    static void setFieldDictation(Context c, boolean v) { sp(c).edit().putBoolean("fieldDictation", v).apply(); }

    /** טעינה מהירה של מודל ההכתבה: שומרים עותק אחרי אופטימיזציה (כ-70MB). */
    static boolean fastLoad(Context c) { return sp(c).getBoolean("fastLoad", true); }
    static void setFastLoad(Context c, boolean v) { sp(c).edit().putBoolean("fastLoad", v).apply(); }

    /** חבילת נגן המוזיקה לשירים; "" = השמעה בתוך העוזר. */
    static String musicApp(Context c) { return sp(c).getString("musicApp", ""); }
    static void setMusicApp(Context c, String v) { sp(c).edit().putString("musicApp", v).apply(); Phone.playersChanged(); }
    /** נגן שקיבל רשימת שירים ולא השמיע אותה: פותחים בו את השיר הראשון. */
    /** הגרסה שבה נבדקו לאחרונה הניסוחים שנלמדו. */
    static int learnedCheck(Context c) { return sp(c).getInt("learned_check", 0); }
    static void setLearnedCheck(Context c, int v) { sp(c).edit().putInt("learned_check", v).apply(); }
    static String listsFail(Context c) { return sp(c).getString("lists_fail", ""); }
    static void setListsFail(Context c, String v) { sp(c).edit().putString("lists_fail", v).apply(); }
    /** אפליקציית הניווט ("" = עוד לא נבחרה: שואלים בפעם הראשונה; "geo" = אנדרואיד שואל בכל פעם). */
    static String navApp(Context c) { return sp(c).getString("navApp", ""); }
    static void setNavApp(Context c, String v) { sp(c).edit().putString("navApp", v).apply(); }
    /** כתובת הבית ל"תנווט הביתה". */
    static String homeAddress(Context c) { return sp(c).getString("homeAddress", ""); }
    static void setHomeAddress(Context c, String v) { sp(c).edit().putString("homeAddress", v).apply(); }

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

    /** ניסויי מנוע ההכתבה למדידה במכשיר הזה (לא בגיבוי). סיביות כמו ב-Native.asrSetFlags. */
    /** העדפת שמות ופקודות בזיהוי (Hotwords): כבוי (greedy), רגיל, חזק. */
    static final String[] HOTWORDS_NAMES = {"כבוי", "רגיל", "חזק"};
    static final float[] HOTWORDS_BOOST = {0f, 1.5f, 2.5f};
    /** log-הסתברות: טוקן שהמודל שמע פחות מזה לא מקבל בונוס, כדי שלא ייכתבו שמות שלא נאמרו. */
    static final float[] HOTWORDS_GATE = {0f, -3f, -4f};
    static final int HOTWORDS_BEAM = 4;
    static int hotwords(Context c) { return Math.max(0, Math.min(sp(c).getInt("hotwords", 1), HOTWORDS_NAMES.length - 1)); }
    static void setHotwords(Context c, int v) { sp(c).edit().putInt("hotwords", v).apply(); }

    static final String[] ASR_FLAG_NAMES = {"רגיל", "זיכרון מתוכנן ל-encoder", "בלי אריזת משקלים (prepacking)", "שניהם"};
    /** הניסוי כבוי ומוסתר מההגדרות (18.12.2026): ערך שנשמר קודם לא משפיע. true = לחזור למדידה. */
    static final boolean ASR_FLAGS_ENABLED = false;
    static int asrFlags(Context c) { if (!ASR_FLAGS_ENABLED) return 0; return Math.max(0, Math.min(sp(c).getInt("asr_flags", 0), ASR_FLAG_NAMES.length - 1)); }
    static void setAsrFlags(Context c, int v) { sp(c).edit().putInt("asr_flags", v).apply(); }
    static void setBeep(Context c, boolean v) { sp(c).edit().putBoolean("beep", v).apply(); }

    /** לעצור מוזיקה (של אפליקציות אחרות) בזמן שהעוזר מקשיב - מיקוד שמע זמני. */
    static boolean pauseMusic(Context c) { return sp(c).getBoolean("pause_music", true); }
    static void setPauseMusic(Context c, boolean v) { sp(c).edit().putBoolean("pause_music", v).apply(); }

    /** דיווח קריסה: מתי האפליקציה נסגרה בגלל שגיאה, ומתי זה כבר הוצג למשתמש. */
    static long crashAt(Context c) { return sp(c).getLong("crash_at", 0); }
    /** commit (לא apply): התהליך עומד להיסגר מיד אחרי הכתיבה. */
    static void setCrashAt(Context c, long t) { sp(c).edit().putLong("crash_at", t).commit(); }
    static long crashShown(Context c) { return sp(c).getLong("crash_shown", 0); }
    static void setCrashShown(Context c, long t) { sp(c).edit().putLong("crash_shown", t).apply(); }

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

    // ---------- תזכורות שנתיות עבריות (יום זיכרון, יום הולדת) ----------
    // ההכרעה למשתמש: ברירת המחדל מזכירה בשני המועדים, ולא מכריעה בשבילו.

    /** "אדר" סתם בשנה מעוברת. */
    static final String[] ADAR_NAMES = {"גם באדר א' וגם באדר ב'", "באדר א'", "באדר ב'"};
    static int adarRule(Context c) { return sp(c).getInt("adar_rule", 0); }
    static void setAdarRule(Context c, int v) { sp(c).edit().putInt("adar_rule", v).apply(); }

    /** יום ל' בחודש שבשנה הזו יש בו רק 29 יום (חשוון, כסלו, אדר א'). */
    static final String[] DAY30_NAMES = {"גם בכ\"ט וגם בא' בחודש הבא", "בכ\"ט (היום האחרון בחודש)", "בא' בחודש הבא"};
    static int day30Rule(Context c) { return sp(c).getInt("day30_rule", 0); }
    static void setDay30Rule(Context c, int v) { sp(c).edit().putInt("day30_rule", v).apply(); }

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

    /** שעות מצב הלילה, בדקות מחצות (ברירת מחדל 23:00 עד 06:30). */
    static int nightFrom(Context c) { return sp(c).getInt("night_from_m", 23 * 60); }
    static void setNightFrom(Context c, int v) { sp(c).edit().putInt("night_from_m", v).apply(); }
    static int nightTo(Context c) { return sp(c).getInt("night_to_m", 6 * 60 + 30); }
    static void setNightTo(Context c, int v) { sp(c).edit().putInt("night_to_m", v).apply(); }

    static String hm(int mins) {
        return String.format(java.util.Locale.ROOT, "%02d:%02d", mins / 60, mins % 60);
    }

    /** "23:30" / "23.30" / "2330" / "7" -> דקות מחצות, או -1 אם לא תקין. */
    static int parseTime(String s) {
        String t = s.trim().replace('.', ':').replace(' ', ':');
        int h, m = 0;
        try {
            if (t.contains(":")) {
                String[] p = t.split(":+");
                h = Integer.parseInt(p[0]);
                if (p.length > 1 && p[1].length() > 0) m = Integer.parseInt(p[1]);
            } else if (t.matches("\\d{3,4}")) {
                int v = Integer.parseInt(t);
                h = v / 100;
                m = v % 100;
            } else {
                h = Integer.parseInt(t);
            }
        } catch (NumberFormatException e) {
            return -1;
        }
        if (h == 24 && m == 0) h = 0;
        if (h < 0 || h > 23 || m < 0 || m > 59) return -1;
        return h * 60 + m;
    }

    /** מצב הצלצול לפני שמצב הלילה השתיק (-1 = לא השתקנו). */
    static int nightSaved(Context c) { return sp(c).getInt("night_saved", -1); }
    static void setNightSaved(Context c, int v) { sp(c).edit().putInt("night_saved", v).apply(); }

    // ---------- מצב שבת ----------

    /** השתקה אוטומטית בכניסת שבת וחג והחזרת הצלצול בצאתם (כבוי כברירת מחדל). */
    static boolean shabbat(Context c) { return sp(c).getBoolean("shabbat", false); }
    static void setShabbat(Context c, boolean v) { sp(c).edit().putBoolean("shabbat", v).apply(); }

    /** כמה דקות לפני הדלקת הנרות להשתיק: אינדקס ב-SHABBAT_BEFORE. */
    static final int[] SHABBAT_BEFORE = {0, 10, 20, 30};
    static final String[] SHABBAT_BEFORE_NAMES = {"בזמן הדלקת הנרות", "10 דקות לפני הדלקת הנרות",
            "20 דקות לפני הדלקת הנרות", "30 דקות לפני הדלקת הנרות"};
    static int shabbatBefore(Context c) {
        int i = sp(c).getInt("shabbat_before", 0);
        return i >= 0 && i < SHABBAT_BEFORE.length ? i : 0;
    }
    static void setShabbatBefore(Context c, int v) { sp(c).edit().putInt("shabbat_before", v).apply(); }

    /** 0 = שקט, 1 = רטט. */
    static final String[] SHABBAT_MODE_NAMES = {"שקט", "רטט"};
    static int shabbatMode(Context c) { return sp(c).getInt("shabbat_mode", 0) == 1 ? 1 : 0; }
    static void setShabbatMode(Context c, int v) { sp(c).edit().putInt("shabbat_mode", v).apply(); }

    /** כמה דקות לפני הדלקת הנרות להתריע (31.12.2026: "אני רוצה לאפשר כמה זמנים לבחירה"). 0 = כבוי. */
    static final int[] CANDLES = {0, 10, 15, 20, 30, 45, 60, 90, 120};
    static final String[] CANDLES_NAMES = {"כבויה", "10 דקות לפני", "רבע שעה לפני", "20 דקות לפני", "חצי שעה לפני", "שלושת רבעי שעה לפני",
            "שעה לפני", "שעה וחצי לפני", "שעתיים לפני"};
    /** תזכורת שהייתה פעילה לפני שהיה אפשר לבחור נשארת חצי שעה. */
    static int candlesMinutes(Context c) {
        if (!shabbatRemind(c)) return 0;
        int m = sp(c).getInt("shabbat_remind_m", 30);
        for (int x : CANDLES) if (x == m && x > 0) return m;
        return 30;
    }
    static int candlesChoice(Context c) {
        int m = candlesMinutes(c);
        for (int i = 0; i < CANDLES.length; i++) if (CANDLES[i] == m) return i;
        return 0;
    }
    static void setCandlesChoice(Context c, int i) {
        android.content.SharedPreferences.Editor e = sp(c).edit().putBoolean("shabbat_remind", i > 0);
        if (i > 0) e.putInt("shabbat_remind_m", CANDLES[i]);
        e.apply();
    }
    static boolean shabbatRemind(Context c) { return sp(c).getBoolean("shabbat_remind", false); }

    /** מצב הצלצול לפני שמצב שבת השתיק (-1 = אין מה להחזיר). */
    static int shabbatSaved(Context c) { return sp(c).getInt("shabbat_saved", -1); }
    static void setShabbatSaved(Context c, int v) { sp(c).edit().putInt("shabbat_saved", v).apply(); }

    /** סוף השבת/החג שבתוכו מצב שבת פעל (מילישניות; 0 = לא בתוך שבת). */
    static long shabbatUntil(Context c) { return sp(c).getLong("shabbat_until", 0); }
    static void setShabbatUntil(Context c, long v) { sp(c).edit().putLong("shabbat_until", v).apply(); }

    /** תחילת השבת/החג שעליה כבר נשלחה תזכורת (כדי לא להתריע פעמיים). */
    static long shabbatReminded(Context c) { return sp(c).getLong("shabbat_reminded", 0); }
    static void setShabbatReminded(Context c, long v) { sp(c).edit().putLong("shabbat_reminded", v).apply(); }

    /** עוצמת ההתראות לפני צלצול "מצא את הטלפון" (-1 = אין מה לשחזר). */
    static int alarmSaved(Context c) { return sp(c).getInt("alarm_saved", -1); }
    static void setAlarmSaved(Context c, int v) { sp(c).edit().putInt("alarm_saved", v).apply(); }

    /** שיחות נכנסות אחרונות לזיהוי חיוג חוזר: "מספר@זמן;..." */
    static String recentCalls(Context c) { return sp(c).getString("recent_calls", ""); }
    static void setRecentCalls(Context c, String v) { sp(c).edit().putString("recent_calls", v).apply(); }

    /** כמה שקט מסיים הכתבה (עשיריות שניה); 0 = רק בלחיצה על המיקרופון / ✱. */
    /** בעשיריות שנייה. המספר השמור הוא המקום ברשימה - תוספות רק בסוף (גיבויים ישנים); הסדר להצגה ב-PAUSE_ORDER. */
    static final int[] PAUSES = {9, 15, 25, 7, 5, 3, 40};
    static final String[] PAUSE_NAMES = {"קצרה (כשנייה)", "בינונית (שנייה וחצי)", "ארוכה (2.5 שניות)",
            "קצרה מאוד (0.7 שנייה)", "חצי שנייה", "הכי קצרה (0.3 שנייה, עלולה לחתוך באמצע משפט)",
            "ארוכה מאוד (4 שניות)"};
    static final int[] PAUSE_ORDER = {5, 4, 3, 0, 1, 2, 6};
    /** להכתבה חופשית (שדה, פתק): באמצע משפט עוצרים לחשוב. */
    static final int LONG_PAUSE = 25;
    /**
     * סינון דיבור רחוק: קטעים חלשים בהרבה מהדיבור של המשתמש (אנשים ליד) מונמכים לפני הזיהוי,
     * ומסנן הרעשים של המכשיר (NoiseSuppressor) מופעל אם יש. ברירת מחדל: כבוי (לבדיקה).
     */
    static boolean nearOnly(Context c) { return sp(c).getBoolean("near_only", false); }
    static void setNearOnly(Context c, boolean v) { sp(c).edit().putBoolean("near_only", v).apply(); }

    /** אנדרואיד 4.4: כתיבה לכרטיס הזיכרון עם root. כבוי עד שמדליקים. */
    static boolean rootCard(Context c) { return sp(c).getBoolean("root_card", false); }
    static void setRootCard(Context c, boolean v) { sp(c).edit().putBoolean("root_card", v).apply(); }

    /** חיפוש בתוך מסמכים: נדלק בבקשה הראשונה, ואז המסמכים נקראים גם בטעינה. */
    static boolean docSearch(Context c) { return sp(c).getBoolean("doc_search", false); }
    static void setDocSearch(Context c, boolean v) { sp(c).edit().putBoolean("doc_search", v).apply(); }

    /** מיקרופון האוזנייה כשמחוברות אוזניות בלוטות' (SCO). ברירת מחדל: פעיל. */
    static boolean btMic(Context c) { return sp(c).getBoolean("bt_mic", true); }
    static void setBtMic(Context c, boolean v) { sp(c).edit().putBoolean("bt_mic", v).apply(); }

    /** מיקום מאגר הספרים של אוצריא (seforim.db) שנמצא או נבחר - מיוחד למכשיר הזה. */
    static String seforimDb(Context c) { return sp(c).getString("seforim_db", ""); }
    static void setSeforimDb(Context c, String v) { sp(c).edit().putString("seforim_db", v == null ? "" : v).apply(); }
    /** תיקייה שהמשתמש בחר לקובצי הספרים (חלקים) - נוספת לחיפוש. מיוחדת למכשיר הזה (Backup.EXCLUDED). */
    static String seforimDir(Context c) { return sp(c).getString("seforim_dir", ""); }
    static void setSeforimDir(Context c, String v) { sp(c).edit().putString("seforim_dir", v == null ? "" : v).apply(); }

    /** מילת הפעלה (WakeWord, מאנדרואיד 4.4): הקשבה ברקע. ברירת מחדל: כבוי. */
    static boolean wakeWord(Context c) { return sp(c).getBoolean("wake_word", false); }
    static void setWakeWord(Context c, boolean v) { sp(c).edit().putBoolean("wake_word", v).apply(); }
    static String wakePhrase(Context c) {
        String p = sp(c).getString("wake_phrase", "");
        return p == null || p.trim().length() < 2 ? WakeWord.DEFAULT_PHRASE : p.trim();
    }
    static void setWakePhrase(Context c, String v) { sp(c).edit().putString("wake_phrase", v == null ? "" : v.trim()).apply(); }

    /** בהכתבה: ההפסקה הארוכה, או זו שנבחרה אם היא ארוכה ממנה. */
    static int dictPause(Context c) { return Math.max(LONG_PAUSE, PAUSES[pause(c)]); }
    static int pause(Context c) { return Math.min(sp(c).getInt("pause", 1), PAUSES.length - 1); }
    static void setPause(Context c, int v) { sp(c).edit().putInt("pause", v).apply(); }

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

    /** "פקודות שלי" (בפורמט של Commands.format). בהעדפות הפרטיות - לא בתיקייה Ozer. */
    static String commands(Context c) { return sp(c).getString("commands", ""); }

    // efrul-port: rules - כללי אוטומציה (Rules.encode), והשעונים הממתינים שלהם (מצב של המכשיר, לא בגיבוי)
    static String rules(Context c) { return sp(c).getString("rules", ""); }
    static void setRules(Context c, String v) { sp(c).edit().putString("rules", v).apply(); }
    static String rulesDue(Context c) { return sp(c).getString("rules_due", ""); }
    static void setRulesDue(Context c, String v) { sp(c).edit().putString("rules_due", v).apply(); }

    // מאקרו (Macros.encode), ומה שמחכה עכשיו במכשיר הזה: שעונים, המתנות והרשת האחרונה (לא בגיבוי)
    static String macros(Context c) { return sp(c).getString("macros", ""); }
    static void setMacros(Context c, String v) { sp(c).edit().putString("macros", v).apply(); }
    static String macrosDue(Context c) { return sp(c).getString("macros_due", ""); }
    static void setMacrosDue(Context c, String v) { sp(c).edit().putString("macros_due", v).apply(); }
    static String macrosWait(Context c) { return sp(c).getString("macros_wait", ""); }
    static void setMacrosWait(Context c, String v) { sp(c).edit().putString("macros_wait", v).apply(); }
    static String macroWifi(Context c) { return sp(c).getString("macro_wifi", ""); }
    static void setMacroWifi(Context c, String v) { sp(c).edit().putString("macro_wifi", v).apply(); }
    static void setCommands(Context c, String v) { sp(c).edit().putString("commands", v).apply(); }

    // efrul-port: learned - "התכוונת ל..." שנלמד (Learned): שורה לכל ניסוח, "בקשה\tבחירה"
    static String learned(Context c) { return sp(c).getString("learned", ""); }
    static void setLearned(Context c, String v) { sp(c).edit().putString("learned", v).apply(); }

    /** "תיקוני שמיעה" (בפורמט של HearingFixes.format). */
    static String hearingFixes(Context c) { return sp(c).getString("hearingFixes", ""); }
    static void setHearingFixes(Context c, String v) { sp(c).edit().putString("hearingFixes", v).apply(); }

    /** איש קשר לחירום: שם (או כינוי) של איש קשר, או מספר. ריק = לא הוגדר. */
    static String emergency(Context c) { return sp(c).getString("emergency", ""); }
    static void setEmergency(Context c, String v) { sp(c).edit().putString("emergency", clean(v)).apply(); }

    static boolean askedPermissions(Context c) { return sp(c).getBoolean("asked_perm", false); }
    static void setAskedPermissions(Context c) { sp(c).edit().putBoolean("asked_perm", true).apply(); }

    /** מסך קטן: להסתיר את שורת המקשים (✱ דיבור · # הגדרות...). */
    static boolean hideKeyHints(Context c) { return sp(c).getBoolean("hide_keys", false); }
    static void setHideKeyHints(Context c, boolean v) { sp(c).edit().putBoolean("hide_keys", v).apply(); }

    /** מסך קטן: שורת הקלדה נמוכה (כפתורים ושדה קטנים יותר). */
    static boolean compactBar(Context c) { return sp(c).getBoolean("compact_bar", false); }
    static void setCompactBar(Context c, boolean v) { sp(c).edit().putBoolean("compact_bar", v).apply(); }

    /** efrul-port: design - "מראה חדש" (העיצוב של efrul: שורת בקשה אחת, ערך בולט, צ'יפים). כבוי = המראה הקודם. */
    static boolean newLook(Context c) { return sp(c).getBoolean("new_look", true); }
    static void setNewLook(Context c, boolean v) { sp(c).edit().putBoolean("new_look", v).apply(); }

    /** פעולה ברקע: סמל קבוע בשורת ההתראות, המודל נשאר טעון. */
    /** המודל נשאר טעון כשהעוזר סגור, בלי סמל. כבוי כברירת מחדל: בלי סמל אנדרואיד סוגר את התהליך כשחסר זיכרון. */
    static boolean keepLoaded(Context c) { return sp(c).getBoolean("keep_loaded", false); }
    static void setKeepLoaded(Context c, boolean v) { sp(c).edit().putBoolean("keep_loaded", v).apply(); }
    /** ספרי אוצריא פתוחים להורדה: נבדק בכל כניסה למסך ההורדות. */
    static boolean otzariaOpen(Context c) { return sp(c).getBoolean("otzaria_open", false); }
    static void setOtzariaOpen(Context c, boolean v) { sp(c).edit().putBoolean("otzaria_open", v).apply(); }

    static boolean background(Context c) { return sp(c).getBoolean("background", false); }
    static void setBackground(Context c, boolean v) { sp(c).edit().putBoolean("background", v).apply(); }

    /** קיצור מקש מכל מקום (לחיצה ארוכה) - דרך שירות הנגישות. */
    static final String[] KEY_NAMES = {"כבוי", "הגברת עוצמה", "הנמכת עוצמה", "✱", "#",
            "0", "1", "2", "3", "4", "5", "6", "7", "8", "9"};
    static final int[] KEY_CODES = {0, android.view.KeyEvent.KEYCODE_VOLUME_UP, android.view.KeyEvent.KEYCODE_VOLUME_DOWN,
            android.view.KeyEvent.KEYCODE_STAR, android.view.KeyEvent.KEYCODE_POUND,
            android.view.KeyEvent.KEYCODE_0, android.view.KeyEvent.KEYCODE_1, android.view.KeyEvent.KEYCODE_2,
            android.view.KeyEvent.KEYCODE_3, android.view.KeyEvent.KEYCODE_4, android.view.KeyEvent.KEYCODE_5,
            android.view.KeyEvent.KEYCODE_6, android.view.KeyEvent.KEYCODE_7, android.view.KeyEvent.KEYCODE_8,
            android.view.KeyEvent.KEYCODE_9};
    static int shortcutKey(Context c) { return Math.min(sp(c).getInt("shortcut_key", 0), KEY_CODES.length - 1); }
    static void setShortcutKey(Context c, int v) { sp(c).edit().putInt("shortcut_key", v).apply(); }

    /** קיצור מקש עם root (RootKeys): שם המקש כפי ש-getevent מדווח ("KEY_VOLUMEDOWN"), ריק = כבוי. */
    /** הצעת העברת נתונים לאפליקציה נלווית (Migrate.offer) כבר הוצגה - לא שואלים שוב. */
    static boolean migrateOffered(Context c, String pkg) { return sp(c).getBoolean("migrate_offered_" + pkg, false); }
    static void setMigrateOffered(Context c, String pkg) { sp(c).edit().putBoolean("migrate_offered_" + pkg, true).apply(); }

    static String rootKey(Context c) { return sp(c).getString("root_key", ""); }
    static void setRootKey(Context c, String v) { sp(c).edit().putString("root_key", v == null ? "" : v).apply(); }

    /** עדכון גרסה: בדיקה אוטומטית כשיש רשת. */
    static boolean autoUpdate(Context c) { return sp(c).getBoolean("auto_update", true); }
    static void setAutoUpdate(Context c, boolean v) { sp(c).edit().putBoolean("auto_update", v).apply(); }
    /** כמה זמן לקחה טעינת מודל ההכתבה בפעם הקודמת (להערכת אחוזים בזמן הטעינה). */
    static long asrLoadMs(Context c) { return sp(c).getLong("asr_load_ms", 35000); }
    static void setAsrLoadMs(Context c, long v) { sp(c).edit().putLong("asr_load_ms", v).apply(); }

    /** כמה שיחות להציג (ולהקריא) ב"מי התקשר". */
    static final int[] CALLS = {3, 6, 10, 20};
    static final String[] CALLS_NAMES = {"3", "6", "10", "20"};
    static int callsChoice(Context c) { return Math.min(sp(c).getInt("calls", 1), CALLS.length - 1); }
    static void setCallsChoice(Context c, int v) { sp(c).edit().putInt("calls", v).apply(); }
    static int callsCount(Context c) { return CALLS[callsChoice(c)]; }
    static long lastUpdateCheck(Context c) { return sp(c).getLong("update_check", 0); }
    static void setLastUpdateCheck(Context c, long t) { sp(c).edit().putLong("update_check", t).apply(); }
    /** כמה פעמים הוצג לבד ההסבר "אין קול עברי להקראה" (מוצג לבד עד 3 פעמים; מכפתור "הקרא" - תמיד). */
    static int ttsHelpCount(Context c) { return sp(c).getInt("tts_help_count", 0); }
    static void addTtsHelpCount(Context c) { sp(c).edit().putInt("tts_help_count", ttsHelpCount(c) + 1).apply(); }
    /** כמה פעמים הוצג במסך הספרים ההסבר איך עוברים קטע (מוצג בשתי הפתיחות הראשונות). */
    static int booksHelpCount(Context c) { return sp(c).getInt("books_help_count", 0); }
    /** תוצאות החיפוש במסך הספרים: שורה לכל ספר עם מספר המקומות. */
    static boolean groupBooks(Context c) { return sp(c).getBoolean("group_books", false); }
    static void setGroupBooks(Context c, boolean v) { sp(c).edit().putBoolean("group_books", v).apply(); }
    static void addBooksHelpCount(Context c) { sp(c).edit().putInt("books_help_count", booksHelpCount(c) + 1).apply(); }
    static String postponedTag(Context c) { return sp(c).getString("update_later_tag", ""); }
    static long postponedAt(Context c) { return sp(c).getLong("update_later_at", 0); }
    static void setPostponed(Context c, String tag, long t) {
        sp(c).edit().putString("update_later_tag", tag).putLong("update_later_at", t).apply();
    }

    /** המסך לא כבה כל עוד העוזר פתוח. */
    static boolean keepScreenOn(Context c) { return sp(c).getBoolean("keep_screen", false); }
    static void setKeepScreenOn(Context c, boolean v) { sp(c).edit().putBoolean("keep_screen", v).apply(); }

    /** מפתח שמשתנה כשמשהו שמשפיע על המראה משתנה - כדי לבנות את המסך מחדש. */
    static String looksKey(Context c) {
        return palette(c) + "/" + mode(c) + "/" + textSize(c) + "/" + Ui.systemDark(c) + "/" + hideKeyHints(c) + "/" + compactBar(c) + "/" + newLook(c); // efrul-port: design
    }
}
