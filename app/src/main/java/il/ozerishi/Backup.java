package il.ozerishi;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * גיבוי ושחזור של כל הגדרות המשתמש (ההעדפות "ozer" של Prefs) לקובץ JSON בתיקיית העבודה.
 * כולל גם את "פקודות שלי", תיקוני השמיעה, הכינויים ואיש הקשר לחירום - כולם נשמרים בהעדפות.
 * לא כולל נתונים שאינם הגדרות: פתקים, רשימת קניות, הקלטות (קבצים ב-Ozer), תזכורות והיסטוריית השיחה.
 *
 * כל הגדרה נשמרת עם הסוג שלה ({"type": "int", "value": 3}) כדי שהשחזור יהיה מדויק.
 * בשחזור: רק מפתחות שהגרסה הזו מכירה (KEYS), בסוג הנכון ובטווח תקין; כל השאר - מדלגים.
 * החלק בלי Context (toJson / parse / JSON) נבדק ב-BackupTest.
 */
final class Backup {
    private Backup() { }

    /** גרסת מבנה הקובץ. */
    static final int FORMAT = 1;
    static final String APP = "il.ozerishi";
    /**
     * שם הקובץ בתיקיית העבודה. באנגלית (כמו hearing-fixes.txt): קובץ מצורף עם שם עברי
     * משתבש בחלק מאפליקציות המייל/השיתוף הישנות, ובתיקיית FAT שם ASCII בטוח יותר.
     */
    static final String FILE = "settings-backup.json";

    static final String T_BOOL = "boolean", T_INT = "int", T_LONG = "long", T_FLOAT = "float",
            T_STRING = "string", T_SET = "set";

    /** הגדרה מוכרת: שם המפתח, הסוג, ולמספר שלם - טווח תקין (אינדקס במערך; ערך מחוץ לטווח עלול להקריס). */
    static final class Key {
        final String name;
        final String type;
        final long min, max;

        Key(String name, String type) {
            this(name, type, Long.MIN_VALUE, Long.MAX_VALUE);
        }

        Key(String name, String type, long min, long max) {
            this.name = name;
            this.type = type;
            this.min = min;
            this.max = max;
        }
    }

    private static Key b(String n) { return new Key(n, T_BOOL); }
    private static Key s(String n) { return new Key(n, T_STRING); }
    private static Key i(String n, int count) { return new Key(n, T_INT, 0, count - 1); }

    /** כל הגדרות המשתמש ב-Prefs (מפתח חדש ב-Prefs - להוסיף כאן או ל-EXCLUDED; BackupTest בודק). */
    static final Key[] KEYS = {
            // מראה
            new Key("palette", T_INT, 0, 99), // Ui מגביל לבד למספר ערכות הצבע
            i("mode", Prefs.MODE_NAMES.length),
            i("size", Prefs.SIZES.length),
            b("hide_keys"), b("group_books"), b("compact_bar"), b("keep_screen"), b("new_look"), // new_look - efrul-port: design
            // פעולה ברקע
            b("background"), b("keep_loaded"), i("shortcut_key", Prefs.KEY_CODES.length), b("fieldDictation"), b("float_mic"), i("float_icon", Prefs.FLOAT_ICON_NAMES.length),
            // תשובות וקול
            i("output", Prefs.OUT_NAMES.length), i("rate", Prefs.RATES.length),
            // הכתבה
            b("fastLoad"), b("beep"), b("near_only"), b("bt_mic"), b("wake_word"), s("wake_phrase"), b("pause_music"), i("pause", Prefs.PAUSES.length), i("hotwords", Prefs.HOTWORDS_NAMES.length), b("autosend"), b("listen_open"),
            s("hearingFixes"),
            // שיחה ואנשי קשר
            i("open_mode", Prefs.OPEN_NAMES.length), s("musicApp"), s("navApp"), s("homeAddress"), i("calls", Prefs.CALLS.length), b("auto_call"),
            s("nicknames"), s("emergency"),
            // פקודות שלי
            s("commands"),
            s("rules"), // efrul-port: rules
            s("macros"),
            s("learned"), // efrul-port: learned
            // זמני היום
            i("city", Zmanim.CITIES.length), i("candles", Zmanim.CANDLE_NAMES.length),
            // תזכורות שנתיות עבריות
            i("adar_rule", Prefs.ADAR_NAMES.length), i("day30_rule", Prefs.DAY30_NAMES.length),
            i("reminder_show", Prefs.REMINDER_SHOW_NAMES.length),
            // מציאת הטלפון
            b("find_calls"), b("find_sms"), s("find_code"), b("find_loc"),
            // מצב לילה (דקות מחצות)
            b("night"), new Key("night_from_m", T_INT, 0, 24 * 60 - 1), new Key("night_to_m", T_INT, 0, 24 * 60 - 1),
            // מצב שבת
            b("shabbat"), i("shabbat_before", Prefs.SHABBAT_BEFORE.length), i("shabbat_mode", Prefs.SHABBAT_MODE_NAMES.length),
            b("shabbat_remind"), new Key("shabbat_remind_m", T_INT, 10, 120),
            // עדכונים
            b("auto_update"),
    };

    /**
     * מפתחות ב-Prefs שאינם הגדרות ולא עוברים בגיבוי (מצב של המכשיר הזה / של רגע מסוים):
     * crash_at, crash_shown - זמני קריסה ודיווח עליה;
     * night_saved, shabbat_saved, alarm_saved - מצב הצלצול/העוצמה שהושתק ושצריך להחזיר במכשיר הזה;
     * shabbat_until, shabbat_reminded - השבת הנוכחית ותזכורת שכבר נשלחה;
     * recent_calls - שיחות נכנסות אחרונות (זיהוי "מצא את הטלפון");
     * asked_perm - שאלה חד-פעמית על הרשאות;
     * asr_load_ms - זמן טעינת המודל שנמדד במכשיר הזה;
     * asr_flags - ניסוי מנוע למדידה במכשיר הזה (לא הגדרה שעוברת למכשיר אחר);
     * update_check, update_later_tag, update_later_at - מתי נבדק עדכון ואיזו גרסה נדחתה;
     * tts_help_count, books_help_count, pound_help_count - כמה פעמים הוצגו ההסבר על קול עברי להקראה וההסבר במסך הספרים;
     * root_key - שם מקש של המכשיר הזה (getevent), ו-root לא בהכרח קיים במכשיר שמשחזרים אליו;
     * migrate_offered_<חבילה> - הצעת העברת נתונים שכבר הוצגה (קידומת: מסתיים ב-_);
     * seforim_db, seforim_dir - נתיב מאגר הספרים (אוצריא) ותיקיית החלקים במכשיר הזה.
     */
    static final String[] EXCLUDED = {
            "crash_at", "crash_shown", "night_saved", "shabbat_saved", "alarm_saved", "shabbat_until",
            "shabbat_reminded", "recent_calls", "asked_perm", "asr_load_ms", "asr_flags", "update_check",
            "update_later_tag", "update_later_at", "tts_help_count", "books_help_count", "pound_help_count", "root_key", "migrate_offered_", "seforim_db", "seforim_dir",
            "root_card", "doc_search", // root והמסמכים של המכשיר הזה
            "learned_check", // הגרסה שבה נוקו הניסוחים במכשיר הזה
            "otzaria_open", // מה פתוח עכשיו להורדה
            "lists_fail", // איך הנגן שבמכשיר הזה מקבל רשימה
            "float_icon_pos", // מקום האייקון הצף במסך הזה
            "macros_due", "macros_wait", "macro_wifi", // מאקרו: מה שמחכה עכשיו במכשיר הזה
            "rules_due", // efrul-port: rules - שעונים ממתינים של כללים במכשיר הזה
            ModelImport.PREF_OFFERED, // efrul-port: lite - מה כבר הוצע לייבוא במכשיר הזה
    };

    /** שמות הקבוצות של ההגדרות, לתשובה "אילו הגדרות שוחזרו". */
    private static final String[][] GROUPS = {
            {"מראה", "palette", "mode", "size", "hide_keys", "compact_bar", "keep_screen", "new_look"},
            {"פעולה ברקע וקיצור מקש", "background", "keep_loaded", "shortcut_key", "fieldDictation", "float_mic", "float_icon"},
            {"תשובות וקול", "output", "rate"},
            {"הכתבה", "fastLoad", "beep", "near_only", "bt_mic", "wake_word", "wake_phrase", "pause_music", "pause", "hotwords", "autosend", "listen_open"},
            {"תיקוני שמיעה", "hearingFixes"},
            {"שיחות, מוזיקה וניווט", "open_mode", "musicApp", "navApp", "homeAddress", "calls", "auto_call"},
            {"כינויים ואיש קשר לחירום", "nicknames", "emergency"},
            {"פקודות שלי, מאקרו, כללים ומה שנלמד", "commands", "macros", "rules", "learned"},
            {"זמנים, לוח ותזכורות", "city", "candles", "adar_rule", "day30_rule", "reminder_show"},
            {"ספרים", "group_books"},
            {"מציאת הטלפון", "find_calls", "find_sms", "find_code", "find_loc"},
            {"מצב לילה ומצב שבת", "night", "night_from_m", "night_to_m", "shabbat", "shabbat_before", "shabbat_mode", "shabbat_remind", "shabbat_remind_m"},
            {"עדכונים", "auto_update"},
    };

    /** "• מראה: 5\n• הכתבה: 8..." - כמה הגדרות מכל קבוצה. */
    static String groups(java.util.Collection<String> keys) {
        StringBuilder b = new StringBuilder();
        int left = keys.size();
        for (String[] g : GROUPS) {
            int n = 0;
            for (int i = 1; i < g.length; i++) if (keys.contains(g[i])) n++;
            if (n == 0) continue;
            left -= n;
            b.append(b.length() > 0 ? "\n" : "").append("• ").append(g[0]).append(": ").append(n);
        }
        if (left > 0) b.append(b.length() > 0 ? "\n" : "").append("• אחר: ").append(left);
        return b.toString();
    }

    static boolean excluded(String key) {
        for (String e : EXCLUDED) if (e.equals(key) || (e.endsWith("_") && key.startsWith(e))) return true;
        return false;
    }

    static Key key(Key[] keys, String name) {
        for (Key k : keys) if (k.name.equals(name)) return k;
        return null;
    }

    /** הסוג של ערך מההעדפות, או null אם הוא לא נתמך. */
    static String typeOf(Object v) {
        if (v instanceof Boolean) return T_BOOL;
        if (v instanceof Integer) return T_INT;
        if (v instanceof Long) return T_LONG;
        if (v instanceof Float) return T_FLOAT;
        if (v instanceof String) return T_STRING;
        if (v instanceof Set) return T_SET;
        return null;
    }

    // ---------- כתיבה ----------

    /**
     * כל ההעדפות (חוץ מ-EXCLUDED) -> טקסט JSON מסודר. קודם המפתחות המוכרים לפי הסדר ב-keys,
     * ואחריהם מפתחות שלא מופיעים שם (לפי א"ב) - כך הגדרה שנשכחה ברשימה עדיין נשמרת.
     */
    static String toJson(Map<String, ?> prefs, Key[] keys, String version, long now, int sdk) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n");
        sb.append("  \"app\": ").append(quote(APP)).append(",\n");
        sb.append("  \"format\": ").append(FORMAT).append(",\n");
        sb.append("  \"version\": ").append(quote(version == null ? "" : version)).append(",\n");
        sb.append("  \"date\": ").append(quote(dateText(now))).append(",\n");
        sb.append("  \"time\": ").append(now).append(",\n");
        sb.append("  \"sdk\": ").append(sdk).append(",\n");
        sb.append("  \"settings\": {");
        List<String> order = new ArrayList<>();
        for (Key k : keys) if (prefs.containsKey(k.name)) order.add(k.name);
        TreeMap<String, Object> rest = new TreeMap<>();
        for (Map.Entry<String, ?> e : prefs.entrySet()) {
            if (e.getKey() != null && key(keys, e.getKey()) == null) rest.put(e.getKey(), e.getValue());
        }
        order.addAll(rest.keySet());
        boolean first = true;
        for (String name : order) {
            if (excluded(name)) continue;
            Object v = prefs.get(name);
            String type = typeOf(v);
            if (type == null) continue;
            if (v instanceof Float && (((Float) v).isNaN() || ((Float) v).isInfinite())) continue; // לא חוקי ב-JSON
            sb.append(first ? "\n" : ",\n");
            first = false;
            sb.append("    ").append(quote(name)).append(": {\"type\": ").append(quote(type)).append(", \"value\": ");
            appendValue(sb, v);
            sb.append('}');
        }
        sb.append(first ? "}\n" : "\n  }\n");
        sb.append("}\n");
        return sb.toString();
    }

    private static void appendValue(StringBuilder sb, Object v) {
        if (v instanceof Set) {
            // סדר קבוע (קובץ זהה לאותן הגדרות)
            TreeSet<String> sorted = new TreeSet<>();
            for (Object o : (Set<?>) v) if (o != null) sorted.add(o.toString());
            sb.append('[');
            boolean first = true;
            for (String x : sorted) {
                if (!first) sb.append(", ");
                first = false;
                sb.append(quote(x));
            }
            sb.append(']');
        } else if (v instanceof String) {
            sb.append(quote((String) v));
        } else {
            sb.append(String.valueOf(v)); // boolean / int / long / float
        }
    }

    static String dateText(long t) {
        return new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(new java.util.Date(t));
    }

    /** מחרוזת JSON במירכאות (תווים שאינם ASCII נשארים כמו שהם - הקובץ ב-UTF-8). */
    static String quote(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 2);
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                case '\b': sb.append("\\b"); break;
                case '\f': sb.append("\\f"); break;
                default:
                    if (c < 0x20 || c == ' ' || c == ' ') {
                        sb.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.append('"').toString();
    }

    // ---------- קריאה ----------

    /** קובץ גיבוי אחרי קריאה ובדיקה. */
    static final class Parsed {
        int format;
        String version = "";
        String date = "";
        int sdk;
        /** ההגדרות התקינות, בסוג הנכון (Boolean / Integer / Long / Float / String / Set&lt;String&gt;). */
        final LinkedHashMap<String, Object> values = new LinkedHashMap<>();
        /** מפתחות שדילגנו עליהם: לא מוכרים (גרסה חדשה יותר), לא בגיבוי, או סוג/ערך לא תקין. */
        final List<String> skipped = new ArrayList<>();
    }

    /** טקסט הקובץ -> הגדרות. IllegalArgumentException (עם הודעה בעברית) אם זה לא קובץ גיבוי של העוזר. */
    static Parsed parse(String text, Key[] keys) {
        if (text == null) throw new IllegalArgumentException("הקובץ ריק.");
        if (text.length() > 0 && text.charAt(0) == '﻿') text = text.substring(1);
        Object root;
        try {
            root = new Json(text).document();
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("זה לא קובץ גיבוי תקין (" + Files.why(e) + ").");
        }
        if (!(root instanceof Map)) throw new IllegalArgumentException("זה לא קובץ גיבוי של העוזר.");
        Map<?, ?> m = (Map<?, ?>) root;
        Object app = m.get("app");
        Object settings = m.get("settings");
        if (app != null && !APP.equals(app)) throw new IllegalArgumentException("זה קובץ גיבוי של אפליקציה אחרת.");
        if (!(settings instanceof Map)) throw new IllegalArgumentException("זה לא קובץ גיבוי של העוזר.");
        Parsed p = new Parsed();
        if (m.get("format") instanceof BigDecimal) p.format = ((BigDecimal) m.get("format")).intValue();
        if (m.get("version") instanceof String) p.version = (String) m.get("version");
        if (m.get("date") instanceof String) p.date = (String) m.get("date");
        if (m.get("sdk") instanceof BigDecimal) p.sdk = ((BigDecimal) m.get("sdk")).intValue();
        for (Map.Entry<?, ?> e : ((Map<?, ?>) settings).entrySet()) {
            String name = String.valueOf(e.getKey());
            Key k = excluded(name) ? null : key(keys, name);
            Object v = k == null ? null : value(k, e.getValue());
            if (v == null) p.skipped.add(name);
            else p.values.put(name, v);
        }
        return p;
    }

    static Parsed parse(String text) {
        return parse(text, KEYS);
    }

    /** הערך של רשומה {"type", "value"} לפי הסוג שהגרסה הזו מצפה לו, או null אם לא מתאים. */
    private static Object value(Key k, Object entry) {
        if (!(entry instanceof Map)) return null;
        Map<?, ?> e = (Map<?, ?>) entry;
        if (!k.type.equals(e.get("type"))) return null;
        Object v = e.get("value");
        try {
            if (T_BOOL.equals(k.type)) return v instanceof Boolean ? v : null;
            if (T_STRING.equals(k.type)) return v instanceof String ? v : null;
            if (T_SET.equals(k.type)) {
                if (!(v instanceof List)) return null;
                Set<String> out = new HashSet<>();
                for (Object o : (List<?>) v) {
                    if (!(o instanceof String)) return null;
                    out.add((String) o);
                }
                return out;
            }
            if (!(v instanceof BigDecimal)) return null;
            BigDecimal d = (BigDecimal) v;
            if (T_FLOAT.equals(k.type)) {
                float f = d.floatValue();
                return Float.isInfinite(f) ? null : Float.valueOf(f);
            }
            long n = d.longValueExact(); // ArithmeticException אם לא שלם / גדול מדי
            if (n < k.min || n > k.max) return null;
            if (T_LONG.equals(k.type)) return Long.valueOf(n);
            if (T_INT.equals(k.type)) return n < Integer.MIN_VALUE || n > Integer.MAX_VALUE ? null : Integer.valueOf((int) n);
        } catch (ArithmeticException ex) {
            return null;
        }
        return null;
    }

    /** "גיבוי מ-2026-12-09 14:30, גרסה v1.2, 34 הגדרות". */
    static String summary(Parsed p) {
        StringBuilder sb = new StringBuilder("גיבוי");
        if (p.date.length() > 0) sb.append(" מ-").append(p.date);
        if (p.version.length() > 0) sb.append(", גרסה ").append(p.version);
        sb.append(", ").append(p.values.size()).append(p.values.size() == 1 ? " הגדרה" : " הגדרות");
        return sb.toString();
    }

    /**
     * מפענח JSON קטן (בלי org.json: בבדיקות ה-JVM הוא רק סטאב).
     * אובייקט -> LinkedHashMap, מערך -> ArrayList, מספר -> BigDecimal (מדויק גם ל-long), true/false -> Boolean, null -> null.
     */
    static final class Json {
        private final String s;
        private int i;

        Json(String s) {
            this.s = s;
        }

        Object document() {
            Object v = value();
            ws();
            if (i < s.length()) throw err("תווים מיותרים בסוף");
            return v;
        }

        private IllegalArgumentException err(String what) {
            return new IllegalArgumentException(what + " במקום " + i);
        }

        private void ws() {
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c == ' ' || c == '\n' || c == '\r' || c == '\t') i++;
                else break;
            }
        }

        private Object value() {
            ws();
            if (i >= s.length()) throw err("הקובץ נגמר באמצע");
            char c = s.charAt(i);
            if (c == '{') return object();
            if (c == '[') return array();
            if (c == '"') return string();
            if (s.startsWith("true", i)) {
                i += 4;
                return Boolean.TRUE;
            }
            if (s.startsWith("false", i)) {
                i += 5;
                return Boolean.FALSE;
            }
            if (s.startsWith("null", i)) {
                i += 4;
                return null;
            }
            if (c == '-' || (c >= '0' && c <= '9')) return number();
            throw err("תו לא צפוי");
        }

        private Map<String, Object> object() {
            LinkedHashMap<String, Object> m = new LinkedHashMap<>();
            i++; // {
            ws();
            if (i < s.length() && s.charAt(i) == '}') {
                i++;
                return m;
            }
            while (true) {
                ws();
                if (i >= s.length() || s.charAt(i) != '"') throw err("חסר שם שדה");
                String k = string();
                ws();
                if (i >= s.length() || s.charAt(i) != ':') throw err("חסרות נקודתיים");
                i++;
                m.put(k, value());
                ws();
                if (i >= s.length()) throw err("הקובץ נגמר באמצע");
                char c = s.charAt(i++);
                if (c == '}') return m;
                if (c != ',') throw err("חסר פסיק");
            }
        }

        private List<Object> array() {
            List<Object> l = new ArrayList<>();
            i++; // [
            ws();
            if (i < s.length() && s.charAt(i) == ']') {
                i++;
                return l;
            }
            while (true) {
                l.add(value());
                ws();
                if (i >= s.length()) throw err("הקובץ נגמר באמצע");
                char c = s.charAt(i++);
                if (c == ']') return l;
                if (c != ',') throw err("חסר פסיק");
            }
        }

        private String string() {
            StringBuilder sb = new StringBuilder();
            i++; // "
            while (true) {
                if (i >= s.length()) throw err("מחרוזת לא נסגרה");
                char c = s.charAt(i++);
                if (c == '"') return sb.toString();
                if (c != '\\') {
                    sb.append(c);
                    continue;
                }
                if (i >= s.length()) throw err("מחרוזת לא נסגרה");
                char e = s.charAt(i++);
                switch (e) {
                    case '"': sb.append('"'); break;
                    case '\\': sb.append('\\'); break;
                    case '/': sb.append('/'); break;
                    case 'b': sb.append('\b'); break;
                    case 'f': sb.append('\f'); break;
                    case 'n': sb.append('\n'); break;
                    case 'r': sb.append('\r'); break;
                    case 't': sb.append('\t'); break;
                    case 'u':
                        if (i + 4 > s.length()) throw err("קוד תו לא שלם");
                        try {
                            sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                        } catch (NumberFormatException ex) {
                            throw err("קוד תו לא תקין");
                        }
                        i += 4;
                        break;
                    default:
                        throw err("תו בריחה לא תקין");
                }
            }
        }

        private BigDecimal number() {
            int start = i;
            if (s.charAt(i) == '-') i++;
            while (i < s.length()) {
                char c = s.charAt(i);
                if ((c >= '0' && c <= '9') || c == '.' || c == 'e' || c == 'E' || c == '+' || c == '-') i++;
                else break;
            }
            try {
                return new BigDecimal(s.substring(start, i));
            } catch (NumberFormatException ex) {
                throw err("מספר לא תקין");
            }
        }
    }

    // ---------- עם Context ----------

    /** קובץ הגיבוי הקבוע בתיקיית העבודה (Ozer). */
    static File file(Context c) {
        return new File(Files.dataDir(c), FILE);
    }

    /** ה-versionName של האפליקציה ("v1.2"), או "" אם לא ידוע. */
    static String version(Context c) {
        try {
            String v = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
            return v == null ? "" : v;
        } catch (Exception e) {
            return "";
        }
    }

    /** ההגדרות הנוכחיות כטקסט JSON. */
    static String json(Context c) {
        return toJson(Prefs.store(c).getAll(), KEYS, version(c), System.currentTimeMillis(), android.os.Build.VERSION.SDK_INT);
    }

    /** כותב את הגיבוי לקובץ הקבוע (דרך קובץ זמני - גיבוי קודם לא נהרס באמצע) ומחזיר אותו. */
    static synchronized File save(Context c) throws IOException {
        String text = json(c);
        File f = file(c);
        File tmp = new File(f.getParentFile(), FILE + ".tmp");
        Files.writeUtf8(tmp, text, false);
        if (!tmp.renameTo(f)) {
            f.delete();
            if (!tmp.renameTo(f)) {
                tmp.delete();
                throw new IOException("לא הצלחתי לשמור את " + f.getAbsolutePath());
            }
        }
        Files.log("גיבוי הגדרות: " + f.getAbsolutePath());
        return f;
    }

    /** קורא ובודק את הקובץ הקבוע. IOException אם אין קובץ או שאי אפשר לקרוא. */
    static Parsed readFile(Context c) throws IOException {
        File f = file(c);
        if (!f.isFile()) throw new java.io.FileNotFoundException(f.getAbsolutePath());
        return parse(Files.readUtf8(f));
    }

    /**
     * מחליף את ההגדרות בהגדרות שבגיבוי ומחיל אותן מחדש. הגדרה מוכרת שלא נמצאת בגיבוי חוזרת לברירת המחדל
     * (כך השחזור מדויק); מפתחות EXCLUDED ומפתחות לא מוכרים - לא נוגעים בהם. מחזיר כמה הגדרות שוחזרו.
     */
    static synchronized int restore(Context c, Parsed p) {
        boolean fastBefore = Prefs.fastLoad(c);
        SharedPreferences.Editor e = Prefs.store(c).edit();
        for (Key k : KEYS) e.remove(k.name);
        for (Map.Entry<String, Object> x : p.values.entrySet()) put(e, x.getKey(), x.getValue());
        e.commit(); // מיד: ההחלה שאחרי קוראת את הערכים החדשים
        Files.log("שחזור הגדרות: " + p.values.size() + " הגדרות (" + summary(p) + ")"
                + (p.skipped.isEmpty() ? "" : ", דילגתי על: " + p.skipped));
        reapply(c, fastBefore);
        return p.values.size();
    }

    @SuppressWarnings("unchecked")
    private static void put(SharedPreferences.Editor e, String k, Object v) {
        if (v instanceof Boolean) e.putBoolean(k, (Boolean) v);
        else if (v instanceof Integer) e.putInt(k, (Integer) v);
        else if (v instanceof Long) e.putLong(k, (Long) v);
        else if (v instanceof Float) e.putFloat(k, (Float) v);
        else if (v instanceof String) e.putString(k, (String) v);
        else if (v instanceof Set) e.putStringSet(k, (Set<String>) v);
    }

    /** מה שקורה גם כשמשנים כל הגדרה בנפרד: תזמונים, שירות הרקע, מהירות ההקראה. */
    private static void reapply(Context c, boolean fastBefore) {
        try {
            Guard.applyNight(c);
        } catch (Throwable t) {
            Files.log("שחזור: מצב לילה - " + t);
        }
        try {
            Shabbat.apply(c);
        } catch (Throwable t) {
            Files.log("שחזור: מצב שבת - " + t);
        }
        try {
            Reminders.rescheduleAll(c); // תזכורות לפי זמני היום תלויות בעיר
        } catch (Throwable t) {
            Files.log("שחזור: תזכורות - " + t);
        }
        Background.apply(c);
        if (fastBefore && !Prefs.fastLoad(c)) ModelInstaller.dropOptCache(c);
        try {
            Core core = Core.get(c);
            core.speaker.setRate(Prefs.RATES[Prefs.rate(c)]);
            core.assistant.clearPending(); // פקודה שחיכתה לשם/למחיקה - אולי כבר לא קיימת
        } catch (Throwable t) {
            Files.log("שחזור: " + t);
        }
    }
}
