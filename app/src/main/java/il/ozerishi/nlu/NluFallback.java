// מקור: efrul/ozer-ishi-android ozer13/app/src/main/java/il/ozer/assistant/core/NluFallback.kt
package il.ozerishi.nlu;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * גיבוי סטטיסטי לכללים - החלק הטהור (בלי Context): כשאף כלל לא תפס בקשה, המסווג מזהה את הכוונה ו-SlotExtractor
 * את המשבצות, וכאן הן הופכות לבקשה בניסוח שהכללים שלנו מכירים ("תעשה לי שעון שיעיר אותי עוד רבע שעה" ->
 * "תעיר אותי בעוד 15 דקות"). הבקשה המנוסחת נשלחת שוב לכללים (ראו il.ozerishi.NluHook), כך שהביצוע, האישורים
 * והתשובה נשארים של הכללים.
 *
 * מדיניות: "לא מבצעים לפי ניחוש". מבצעים רק מהביטחון של הכוונה ({@link #sureAt}); בין סף הביצוע של המודל
 * ({@link Nlu#executeAt()}, 0.56) לבין sureAt - רק הצעה בכפתור ("התכוונת ל...?"); מתחת - כלום (ההצעות של
 * "לא הבנתי" מקבלות עד שתי כוונות מ-{@link Nlu#askAt()}, ראו {@link #suggestions}).
 */
public final class NluFallback {
    private NluFallback() {
    }

    /** מה לעשות עם בקשה שהכללים לא הבינו. */
    public static final class Decision {
        public static final int NONE = 0, RUN = 1, OFFER = 2;
        public final int kind;
        public final String intent;
        public final double confidence;
        /** הבקשה בניסוח של הכללים (null כש-NONE). */
        public final String canon;

        Decision(int kind, String intent, double confidence, String canon) {
            this.kind = kind;
            this.intent = intent;
            this.confidence = confidence;
            this.canon = canon;
        }

        static final Decision NOTHING = new Decision(NONE, null, 0, null);

        @Override
        public String toString() {
            return (kind == RUN ? "RUN" : kind == OFFER ? "OFFER" : "NONE") + " " + intent + " "
                    + String.format(Locale.ROOT, "%.3f", confidence) + " \"" + canon + "\"";
        }
    }

    /**
     * הביטחון שממנו מבצעים לבד (ToolBook של המקור, ozer-tools.json "sure"). שיחה והודעה - מהסף הרגיל, כי הכלל
     * שואל "להתקשר ל...?" / "לשלוח?" לפני הביצוע. שאלה שרק עונים עליה (שעה, סוללה) - מ-0.9. פעולה שמשנה משהו
     * בלי לשאול - רק מ-0.95, וגם מזג אוויר ("ירושלים" לבד נשמע למסווג כמו מזג אוויר ב-0.8). פנס - אף פעם:
     * "תדליק את האור בסלון" נשמע למסווג כמו פנס.
     */
    private static final Map<String, Double> SURE = new HashMap<String, Double>();
    static final double SURE_DEFAULT = 0.95;

    static {
        SURE.put("MAKE_CALL", 0.56);
        SURE.put("SEND_SMS", 0.56);
        SURE.put("GET_TIME_DATE", 0.9);
        SURE.put("BATTERY_STATUS", 0.9);
        SURE.put("FLASHLIGHT", 2.0);
    }

    public static double sureAt(String intent) {
        Double v = SURE.get(intent);
        return Math.max(v != null ? v : SURE_DEFAULT, Nlu.executeAt());
    }

    /** ההחלטה לבקשה t (אחרי normalize של העוזר). */
    public static Decision decide(String t, Day today) {
        if (t == null || TextNorm.isBlank(t)) return Decision.NOTHING;
        Prediction p = Nlu.classify(t);
        String intent = p.intent();
        double conf = p.confidence();
        if ("OUT_OF_SCOPE".equals(intent) || conf < Nlu.executeAt()) return Decision.NOTHING;
        if (opposite(t, intent)) return Decision.NOTHING;
        String canon = canonical(intent, Nlu.slots(t, intent, today), today);
        if (canon == null || canon.equals(t.trim())) return Decision.NOTHING;
        boolean sure = conf >= sureAt(intent) && !shaky(t, intent, canon);
        return new Decision(sure ? Decision.RUN : Decision.OFFER, intent, conf, canon);
    }

    /** עד max הצעות ל"לא הבנתי": הניסוח המובן של הכוונות הסבירות (גם מתחת לסף הביצוע, מ-askAt). */
    public static List<String> suggestions(String t, Day today, int max) {
        List<String> out = new ArrayList<String>();
        if (t == null || TextNorm.isBlank(t)) return out;
        Prediction pred = Nlu.classify(t);
        for (String intent : pred.top(3)) {
            if (pred.prob(intent) < Nlu.askAt() || "OUT_OF_SCOPE".equals(intent)) continue;
            if (opposite(t, intent)) continue;
            String c = canonical(intent, Nlu.slots(t, intent, today), today);
            if (c == null || c.equals(t.trim()) || out.contains(c)) continue;
            out.add(c);
            if (out.size() >= max) break;
        }
        return out;
    }

    // ---------------------------------------------------------------- הפך ומשפט רעוע

    private static final Pattern NEGATION = Pattern.compile("^(אל(?! תשכח| תיתן לי לשכוח| תתן לי לשכוח)|לא|בלי|אסור) ");
    private static final Set<String> CREATES = set("SET_ALARM", "SET_TIMER", "SET_REMINDER", "MAKE_CALL", "SEND_SMS", "OPEN_APP");
    // הפועל של הבקשה (בתחילתה), לא "לכבות" בתוך מה שצריך להזכיר: "תזכיר לי לכבות את התנור" היא תזכורת
    private static final Pattern UNDO_VERB = Pattern.compile(
            "^(?:בבקשה |אפשר |אני רוצה |אני צריך |אני צריכה )?(?:מחק|תמחק|תמחוק|למחוק|בטל|תבטל|לבטל|הסר|תסיר|להסיר|כבה|תכבה|לכבות|תפסיק|הפסק|"
                    + "להפסיק|תעצור|עצור|לעצור|תסגור|סגור|לסגור|תנתק|נתק|לנתק|תשתיק|השתק)( |$)");
    private static final Set<String> CLOCK = set("SET_ALARM", "SET_TIMER", "SET_REMINDER");
    private static final String NUM = "(?:\\d+|אחד|אחת|שתיים|שתים|שניים|שלוש|שלושה|ארבע|ארבעה|חמש|חמישה|שש|שישה|שבע|שבעה|שמונה|"
            + "תשע|תשעה|עשר|עשרה|עשרים|שלושים|ארבעים|חמישים|מאה)";
    private static final Pattern LOST = Pattern.compile(
            "(^| )(כל (יום|שבוע|חודש|בוקר|ערב|לילה|שעה|שעתיים|כמה)|לפני (ה?שבת|ה?חג|ה?שקיעה|ה?זריחה|הדלקת נרות|צאת))( |$)");
    private static final Pattern SUM = Pattern.compile("(^| )" + NUM + " (ועוד|פלוס|פחות|מינוס|כפול|חלקי) " + NUM + "( |$)");
    private static final Pattern EMAIL = Pattern.compile("(^| )(ב|ל|ה)?(מייל|אימייל|אי מייל|דוא\"ל|דואל|מיילים)( |$)");
    /** "תשלח חבילה לאמא", "שלח פקס למשרד": שולחים דבר שהוא לא הודעה. */
    private static final Pattern PARCEL = Pattern.compile(
            "^(שלח|תשלח|שלחי|תשלחי|תשלחו|לשלוח)( לי)? (ה)?(חבילה|חבילות|פקס|מכתב|מכתבים|גלויה|פרחים|זר|משלוח|מתנה|דואר)( |$)");
    /** DeviceSkills.notSound של המקור: "הגבר את האש", "תנמיך את המזגן" - פועל של עוצמה על דבר שאינו קול. */
    private static final Pattern NOT_SOUND_VERB = Pattern.compile(
            "^(הגבר|תגביר|הנמך|תנמיך|הרם|תרים|העלה|תעלה|הורד|תוריד|החלש|תחליש)( לי)?( קצת)? את (ה)?[א-ת]+.*");
    private static final Pattern SOUND_WORD = Pattern.compile(
            ".*(עוצמ|ווליום|וליום|קול|צלצול|רמקול|סאונד|שמע|מוזיקה|מדיה|שיר|רדיו|שיעור|פודקאסט|התראות|שעון|מעורר|שיחה|טלפון|מכשיר| זה( |$)).*");

    /**
     * בקשה שהפועל שלה הפוך ממה שהמסווג זיהה: "אל תעיר אותי", "תמחק את התזכורת", "תכבה את הטיימר". המסווג רואה
     * רק את הנושא ולא את השלילה - אז לא מבצעים וגם לא מציעים את ההפך.
     */
    public static boolean opposite(String t, String intent) {
        if (NEGATION.matcher(t).find()) return true;
        if (CREATES.contains(intent) && UNDO_VERB.matcher(t).find()) return true;
        if ("SEND_SMS".equals(intent) && (EMAIL.matcher(t).find() || PARCEL.matcher(t).find())) return true;
        if ("SET_VOLUME".equals(intent) && NOT_SOUND_VERB.matcher(t).matches() && !SOUND_WORD.matcher(t).matches()) return true;
        return false;
    }

    /**
     * משפט שהמסווג בטוח בו אבל השעה שבו לא באמת שעה ("אחד ועוד אחד תעיר" - חשבון), או בקשה קבועה ("כל יום
     * שישי", "שעה לפני שבת") שהניסוח איבד: לא קובעים שעון, טיימר או תזכורת לבד - רק מציעים.
     */
    public static boolean shaky(String t, String intent, String canon) {
        if (!CLOCK.contains(intent)) return false;
        if (SUM.matcher(t).find()) return true;
        return LOST.matcher(t).find() && (canon == null || !LOST.matcher(canon).find());
    }

    // ---------------------------------------------------------------- הניסוח של הכללים שלנו

    /**
     * הבקשה בניסוח שהכללים של העוזר מכירים (Assistant.handleInner, extra, transit), או null כשחסר מה שצריך או
     * כשהכללים שלנו לא יודעים לבצע את מה שנאמר בלי לאבד חלק ממנו (יום בשבוע, שניות, עוצמה באחוזים, תחנה בשם).
     */
    public static String canonical(String intent, SlotResult s, Day today) {
        if (intent == null) return null;
        if ("SET_ALARM".equals(intent)) {
            String in = duration(s.get("in"));
            if (in != null) return "תעיר אותי בעוד " + in;
            String day = day(s.get("date"), today);
            String at = at(s);
            return day == null || at == null ? null : "תעיר אותי " + day + at;
        }
        if ("SET_TIMER".equals(intent)) {
            String d = duration(s.get("duration"));
            return d == null ? null : "טיימר " + le(d);
        }
        if ("SET_REMINDER".equals(intent)) {
            String task = s.get("task");
            if (task == null || TextNorm.isBlank(task)) return null;
            String w;
            String in = duration(s.get("in"));
            if (in != null) {
                w = "בעוד " + in;
            } else {
                String day = day(s.get("date"), today);
                if (day == null) return null;
                String at = at(s);
                if (at != null) w = day + at;
                else if (day.length() > 0) w = day.trim(); // "מחר" לבד - הכלל מזכיר ב-9:00
                else return null; // בלי זמן הכלל רק שואל "מתי להזכיר?"
            }
            return "תזכיר לי " + w + " " + task.trim();
        }
        if ("MAKE_CALL".equals(intent)) {
            String to = who(s);
            return to == null ? null : "תתקשר ל" + to;
        }
        if ("SEND_SMS".equals(intent)) {
            String to = who(s);
            if (to == null) return null;
            String msg = s.get("message");
            return "שלח הודעה " + le(to) + (msg != null && !TextNorm.isBlank(msg) ? " " + msg.trim() : "");
        }
        if ("GET_TIME_DATE".equals(intent)) {
            String what = s.get("what");
            if ("hebrew_date".equals(what)) return "מה התאריך העברי";
            if ("date".equals(what) || "weekday".equals(what) || what == null && s.has("date")) return "מה התאריך";
            return "מה השעה";
        }
        if ("BATTERY_STATUS".equals(intent)) return "מצב הסוללה";
        if ("FLASHLIGHT".equals(intent)) return "off".equals(s.get("state")) ? "כבה פנס" : "הדלק פנס";
        if ("SET_VOLUME".equals(intent)) {
            String dir = s.get("vol_dir");
            if ("down".equals(dir)) return "הנמך את הקול";
            if ("up".equals(dir)) return "הגבר את הקול";
            if ("mute".equals(dir)) return "השתק";
            if ("vibrate".equals(dir)) return "מצב רטט";
            if ("max".equals(dir)) return "עוצמה מקסימלית";
            return null; // "set" (אחוזים) - אין לנו כלל כזה; בלי כיוון לא מנחשים
        }
        if ("TOGGLE_WIFI".equals(intent)) return "הגדרות WiFi";
        if ("TOGGLE_BLUETOOTH".equals(intent)) return "הגדרות בלוטות'";
        if ("OPEN_APP".equals(intent)) {
            String app = s.get("app");
            if (app == null || TextNorm.isBlank(app)) return null;
            String he = APP_NAMES.get(app);
            return "פתח את " + (he != null ? he : app);
        }
        if ("WEATHER_QUERY".equals(intent)) return "מזג אוויר";
        return transit(intent, s);
    }

    /**
     * תחבורה ציבורית - בניסוח של transit() שלנו (AssistantLinks, מובידוס): תחנה רק כמספר ("בתחנה 2186"), קו רק
     * בספרות, ומסלול "איך מגיעים מ... ל...". תחנה בשם, "תחנות קרובות" ו"מכאן/מהבית" - אין לנו כלל, אז null.
     */
    static String transit(String intent, SlotResult s) {
        String code = digits(s.get("stop_code"));
        String line = digits(s.get("line"));
        if ("GET_DEPARTURES".equals(intent) || "LINE_SCHEDULE".equals(intent)) {
            if (s.has("time") || s.has("date")) return null; // הכלל שלנו עונה רק על "עכשיו"
            if (code != null) return "מתי " + (line != null ? "קו " + line : "האוטובוס") + " בתחנה " + code;
            if (line != null && !s.has("stop")) return "מתי קו " + line;
            return null;
        }
        if ("SEARCH_STOP".equals(intent) || "TRANSIT_DIAL".equals(intent)) {
            return code == null ? null : "תחנה " + code;
        }
        if ("LINE_INFO".equals(intent)) return line == null ? null : "לאן נוסע קו " + line;
        if ("FIND_ROUTE".equals(intent)) {
            if (s.has("time") || s.has("date") || s.has("arrive_by")) return null;
            String to = s.get("to"), from = s.get("from");
            if (to == null || TextNorm.isBlank(to) || to.startsWith("@")) return null;
            if ("@HERE".equals(from)) from = null;
            if (from != null && (from.startsWith("@") || TextNorm.isBlank(from))) return null;
            return "איך מגיעים " + (from != null ? "מ" + from.trim() + " " : "") + "ל" + to.trim();
        }
        return null; // NEARBY_STOPS ושאר
    }

    // ---------------------------------------------------------------- עזרים

    private static String digits(String v) {
        return v != null && v.matches("\\d+") ? v : null;
    }

    /** איש קשר או מספר. מספר - בלי מקף ("ל0501234567"), כי "ל-" אחרי "תתקשר" לא נקרא אצלנו כמספר. */
    private static String who(SlotResult s) {
        String phone = s.get("phone");
        if (phone != null && phone.matches("\\+?\\d{3,}")) return phone;
        String c = s.get("contact");
        if (c == null || TextNorm.isBlank(c) || c.startsWith("@")) return null;
        return c.trim();
    }

    /** "ל" לפני מילה, "ל-" לפני ספרה. */
    private static String le(String x) {
        return !x.isEmpty() && Character.isDigit(x.charAt(0)) ? "ל-" + x : "ל" + x;
    }

    /**
     * שניות -> "15 דקות", "90 דקות", "דקה". הטיימר והזמנים שלנו לא יודעים שניות - אז מה שאינו דקות שלמות: null.
     * יחידה אחת תמיד ("90 דקות" ולא "שעה ו-30 דקות").
     */
    static String duration(String v) {
        if (v == null || !v.matches("\\d{1,7}")) return null;
        long sec = Long.parseLong(v);
        if (sec <= 0 || sec % 60 != 0) return null;
        return sec == 60 ? "דקה" : (sec / 60) + " דקות";
    }

    /**
     * השעה בניסוח שלנו. שעה שנאמרה בלי בוקר/ערב ("בשבע") - "ב-7:00", והכלל בוחר את המופע הקרוב. שעה מפורשת -
     * עם בוקר/צהריים/לילה, כי "ב-7:00" לבד הוא 19:00 כשכבר אחרי 7 בבוקר.
     */
    static String at(SlotResult s) {
        String t = s.get("time");
        if (t == null) return null;
        String[] p = t.split(":", -1);
        int h, m = 0;
        try {
            h = Integer.parseInt(p[0]);
            if (p.length > 1) m = Integer.parseInt(p[1]);
        } catch (NumberFormatException e) {
            return null;
        }
        if (h < 0 || h > 23 || m < 0 || m > 59) return null;
        String hm = String.format(Locale.ROOT, "%d:%02d", h, m);
        if ("true".equals(s.meta.get("time_ambiguous"))) return "ב-" + hm;
        if (h <= 4) return "ב-" + hm + " בלילה";
        if (h <= 11) return "ב-" + hm + " בבוקר";
        if (h == 12) return "ב-" + hm + " בצהריים";
        return "ב-" + hm;
    }

    /**
     * היום בניסוח שלנו: "" (היום), "מחר ". HebNum.parseWhen שלנו לא מכיר ימים בשבוע ו"מחרתיים" - אז null
     * (עדיף לא לקבוע מאשר לקבוע ליום הלא נכון).
     */
    static String day(String code, Day today) {
        if (code == null || "today".equals(code)) return "";
        if ("tomorrow".equals(code)) return "מחר ";
        Day d = Day.parse(code);
        if (d != null && today != null) {
            if (d.equals(today)) return "";
            if (d.equals(today.plusDays(1))) return "מחר ";
        }
        return null;
    }

    private static final Map<String, String> APP_NAMES = new HashMap<String, String>();

    static {
        String[] kv = {
                "whatsapp", "וואטסאפ", "moovidos", "מובידוס", "camera", "המצלמה", "gallery", "הגלריה",
                "settings", "ההגדרות", "calculator", "המחשבון", "clock", "השעון", "calendar", "היומן",
                "contacts", "אנשי הקשר", "phone", "החייגן", "messages", "ההודעות", "chrome", "כרום", "youtube", "יוטיוב",
                "gmail", "ג'ימייל", "maps", "מפות", "waze", "וייז", "play_store", "חנות Play", "files", "הקבצים",
                "recorder", "הרשמקול", "notes", "הפתקים", "music", "המוזיקה", "radio", "הרדיו", "telegram", "טלגרם",
                "zoom", "זום", "spotify", "ספוטיפיי", "facebook", "פייסבוק", "instagram", "אינסטגרם", "moovit", "מוביט",
                "gett", "גט", "pango", "פנגו", "bit", "ביט"};
        for (int i = 0; i + 1 < kv.length; i += 2) APP_NAMES.put(kv[i], kv[i + 1]);
    }

    private static Set<String> set(String... a) {
        return Collections.unmodifiableSet(new HashSet<String>(Arrays.asList(a)));
    }
}
