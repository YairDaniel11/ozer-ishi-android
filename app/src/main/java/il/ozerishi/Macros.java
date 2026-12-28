package il.ozerishi;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * מאקרו: שם, מתי הוא פועל (אירוע אחד, או רק כשאומרים את השם), תנאים (ימים, שעות, לא בשבת ובחג) ורצף צעדים.
 * צעד = בקשה רגילה לעוזר, המתנה, או משפט שהעוזר אומר. חיוג ושליחת הודעה לא מתבצעים לבד - {@link MacroRunner}.
 * כאן רק הנתונים והחישוב, בלי אנדרואיד (נבדק ב-MacrosTest); האירועים והביצוע ב-MacroRunner.
 */
final class Macros {
    private Macros() { }

    // ---------- מתי ----------

    /** רק כשאומרים את השם, או מ"הפעל עכשיו". */
    static final String MANUAL = "manual";
    /** arg = "HH:MM" או "z<זמן>+/-<דקות>" (כמו בתזכורות, Reminders.timeOn). */
    static final String TIME = "time";
    static final String CHARGE_ON = Rules.CHARGE_ON, CHARGE_OFF = Rules.CHARGE_OFF, CALL = Rules.CALL, NOTIF = Rules.NOTIF;
    static final String BATTERY = "battery";
    /** arg = שם המכשיר / הרשת, או ריק - כל אחד. */
    static final String BT_ON = "bt_on", BT_OFF = "bt_off", WIFI_ON = "wifi_on", WIFI_OFF = "wifi_off";

    static final String[] TRIGGERS = {MANUAL, TIME, CHARGE_ON, CHARGE_OFF, BATTERY, BT_ON, BT_OFF, WIFI_ON, WIFI_OFF, CALL, NOTIF};

    // ---------- צעדים ----------

    static final char ASK = 'a', WAIT = 'w', SAY = 's';

    static final class Step {
        final char type;
        /** ASK: הבקשה; WAIT: שניות; SAY: המשפט. */
        final String arg;

        Step(char type, String arg) {
            this.type = type;
            this.arg = arg == null ? "" : arg;
        }

        int seconds() {
            try {
                return Math.max(1, Math.min(MAX_WAIT, Integer.parseInt(arg.trim())));
            } catch (NumberFormatException e) {
                return 1;
            }
        }

        String describe() {
            if (type == WAIT) return "המתנה: " + waitText(seconds());
            if (type == SAY) return "לומר: \"" + arg + "\"";
            return "\"" + arg + "\"";
        }
    }

    static final int MAX_MACROS = 50, MAX_STEPS = 20, MAX_WAIT = 24 * 3600, MAX_NAME = 40;
    static final int ALL_DAYS = 0x7F;

    static final class Macro {
        int id;
        String name = "";
        boolean on = true;
        String trigger = MANUAL;
        String arg = "";
        /** notif: החבילה, כשנבחרה אפליקציה ולא שולח. */
        String pkg = "";
        /** סיבית לכל יום: 1 = ראשון ... 64 = שבת. */
        int days = ALL_DAYS;
        /** דקות מחצות; from == to - כל היום. from > to - עובר את חצות. */
        int from, to;
        boolean notShabbat;
        /** להקריא את התשובות של הצעדים (ברירת המחדל: רק משפטים שביקשו לומר). */
        boolean aloud;
        final List<Step> steps = new ArrayList<>();

        String when() {
            String who = arg.length() == 0 ? "" : " " + arg;
            if (TIME.equals(trigger)) return timeText(arg);
            if (CHARGE_ON.equals(trigger)) return "כשהטלפון מתחיל להיטען";
            if (CHARGE_OFF.equals(trigger)) return "כשהטלפון מתנתק מהמטען";
            if (BATTERY.equals(trigger)) return "כשהסוללה חלשה";
            if (BT_ON.equals(trigger)) return arg.length() == 0 ? "כשמכשיר בלוטות' מתחבר" : "כשמתחבר בבלוטות':" + who;
            if (BT_OFF.equals(trigger)) return arg.length() == 0 ? "כשמכשיר בלוטות' מתנתק" : "כשמתנתק מבלוטות':" + who;
            if (WIFI_ON.equals(trigger)) return arg.length() == 0 ? "כשמתחברים לרשת אלחוטית" : "כשמתחברים לרשת:" + who;
            if (WIFI_OFF.equals(trigger)) return arg.length() == 0 ? "כשמתנתקים מרשת אלחוטית" : "כשמתנתקים מהרשת:" + who;
            if (CALL.equals(trigger)) return arg.length() == 0 ? "כשמישהו מתקשר" : "כשמתקשר:" + who;
            if (NOTIF.equals(trigger)) return "כשמגיעה הודעה מ:" + who;
            return "רק כשאומרים את השם";
        }

        /** "ימים א ב ג · 08:00 עד 22:00 · לא בשבת ובחג", או "תמיד". */
        String conditions() {
            StringBuilder sb = new StringBuilder();
            if ((days & ALL_DAYS) != ALL_DAYS) sb.append(daysText(days));
            if (from != to) {
                if (sb.length() > 0) sb.append(" · ");
                sb.append("בשעות ").append(hm(from)).append(" עד ").append(hm(to));
            }
            if (notShabbat) {
                if (sb.length() > 0) sb.append(" · ");
                sb.append("לא בשבת ובחג");
            }
            return sb.length() == 0 ? "תמיד" : sb.toString();
        }

        String stepsText() {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < steps.size(); i++) sb.append(i > 0 ? "\n" : "").append(i + 1).append(". ").append(steps.get(i).describe());
            return sb.toString();
        }

        /** אותו כלל התאמה של "כללים": מי מתקשר, ממי ההודעה. */
        Rules.Rule asRule(String action) {
            Rules.Rule r = new Rules.Rule();
            r.id = id;
            r.trigger = trigger;
            r.arg = arg;
            r.pkg = pkg;
            r.action = action;
            return r;
        }
    }

    // ---------- טקסט ----------

    private static final String[] DAY = {"ראשון", "שני", "שלישי", "רביעי", "חמישי", "שישי", "שבת"};

    static String daysText(int mask) {
        mask &= ALL_DAYS;
        if (mask == ALL_DAYS) return "כל יום";
        // רוב הימים: קצר יותר לומר מה חסר ("כל יום חוץ מיום ראשון")
        int off = ALL_DAYS & ~mask;
        if (Integer.bitCount(off) == 1) return "כל יום חוץ מ" + (off == 64 ? "" : "יום ") + DAY[Integer.numberOfTrailingZeros(off)];
        if (mask == 0b0011111) return "ימים: ראשון עד חמישי";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 7; i++) if ((mask & 1 << i) != 0) sb.append(sb.length() > 0 ? ", " : "").append(DAY[i]);
        return sb.length() == 0 ? "אף יום" : "ימים: " + sb;
    }

    static String hm(int m) {
        return (m / 60 < 10 ? "0" : "") + m / 60 + ":" + (m % 60 < 10 ? "0" : "") + m % 60;
    }

    static String waitText(int sec) {
        if (sec < 60) return sec == 1 ? "שנייה" : sec == 2 ? "שתי שניות" : sec + " שניות";
        if (sec % 60 == 0) return Rules.minutesText(sec / 60);
        return Rules.minutesText(sec / 60) + " ו-" + sec % 60 + " שניות";
    }

    static String timeText(String time) {
        if (!time.startsWith("z")) return "בשעה " + time;
        int sign = Math.max(time.indexOf('+'), time.indexOf('-'));
        try {
            return Reminders.offsetText(Integer.parseInt(time.substring(sign + 1)), time.charAt(sign) == '-')
                    + Reminders.zmanName(Integer.parseInt(time.substring(1, sign)));
        } catch (RuntimeException e) {
            return "בשעה לא ידועה";
        }
    }

    private static final Pattern CLOCK = Pattern.compile("^\\s*(\\d{1,2})\\s*(?:[:.,*#\\s]\\s*)?([0-5]\\d)?\\s*$");

    /** "7", "7:30", "0730", "19*30" (במקשים אין נקודתיים) -> "07:30"; null = לא שעה. */
    static String clock(String s) {
        Matcher m = CLOCK.matcher(s == null ? "" : s);
        if (!m.matches()) return null;
        int h = Integer.parseInt(m.group(1)), min = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
        return h > 23 ? null : hm(h * 60 + min);
    }

    static int minutes(String clock) {
        return Integer.parseInt(clock.substring(0, 2)) * 60 + Integer.parseInt(clock.substring(3));
    }

    // ---------- שמירה ----------

    /** שורה למאקרו: id שם פעיל אירוע ארגומנט חבילה ימים מ- עד דגלים, ואחריהם הצעדים - מופרדים בטאב, כמו ב-Commands. */
    static String encode(List<Macro> all) {
        StringBuilder sb = new StringBuilder();
        for (Macro m : all) {
            sb.append(m.id).append('\t').append(Commands.esc(m.name)).append('\t').append(m.on ? 1 : 0).append('\t')
                    .append(m.trigger).append('\t').append(Commands.esc(m.arg)).append('\t').append(Commands.esc(m.pkg)).append('\t')
                    .append(m.days).append('\t').append(m.from).append('\t').append(m.to).append('\t')
                    .append((m.notShabbat ? 1 : 0) | (m.aloud ? 2 : 0));
            for (Step s : m.steps) sb.append('\t').append(s.type).append(Commands.esc(s.arg));
            sb.append('\n');
        }
        return sb.toString();
    }

    static List<Macro> decode(String s) {
        List<Macro> out = new ArrayList<>();
        if (s == null) return out;
        for (String line : s.split("\n")) {
            String[] p = line.split("\t", -1);
            if (p.length < 10) continue;
            try {
                Macro m = new Macro();
                m.id = Integer.parseInt(p[0]);
                m.name = Commands.unesc(p[1]);
                m.on = "1".equals(p[2]);
                m.trigger = p[3];
                m.arg = Commands.unesc(p[4]);
                m.pkg = Commands.unesc(p[5]);
                m.days = Integer.parseInt(p[6]) & ALL_DAYS;
                m.from = day(Integer.parseInt(p[7]));
                m.to = day(Integer.parseInt(p[8]));
                int f = Integer.parseInt(p[9]);
                m.notShabbat = (f & 1) != 0;
                m.aloud = (f & 2) != 0;
                for (int i = 10; i < p.length && m.steps.size() < MAX_STEPS; i++) {
                    if (p[i].length() < 2) continue;
                    char t = p[i].charAt(0);
                    if (t == ASK || t == WAIT || t == SAY) m.steps.add(new Step(t, Commands.unesc(p[i].substring(1))));
                }
                boolean known = false;
                for (String t : TRIGGERS) known |= t.equals(m.trigger);
                if (known && m.id > 0 && out.size() < MAX_MACROS) out.add(m);
            } catch (NumberFormatException ignored) {
                // שורה פגומה - מדלגים
            }
        }
        return out;
    }

    private static int day(int m) {
        return Math.max(0, Math.min(24 * 60 - 1, m));
    }

    static int freeId(List<Macro> all) {
        int id = 1;
        for (Macro m : all) id = Math.max(id, m.id + 1);
        return id;
    }

    static Macro byId(List<Macro> all, int id) {
        for (Macro m : all) if (m.id == id) return m;
        return null;
    }

    // ---------- התאמה ----------

    /** dow: 1 = ראשון ... 7 = שבת. minute = דקות מחצות. rest = עכשיו שבת או יום טוב. */
    static boolean allowed(Macro m, int dow, int minute, boolean rest) {
        if ((m.days & 1 << (dow - 1)) == 0 || m.notShabbat && rest) return false;
        if (m.from == m.to) return true;
        return m.from < m.to ? minute >= m.from && minute < m.to : minute >= m.from || minute < m.to;
    }

    /** האירוע מפעיל את המאקרו? בלוטות' ורשת: data = השם; שיחה והודעה - כמו בכללים. */
    static boolean matches(Rules.Host h, Macro m, String kind, String data) {
        if (!m.on || m.steps.isEmpty() || !kind.equals(m.trigger)) return false;
        if (CALL.equals(kind) || NOTIF.equals(kind)) return Rules.matches(h, m.asRule(""), data);
        if (BT_ON.equals(kind) || BT_OFF.equals(kind) || WIFI_ON.equals(kind) || WIFI_OFF.equals(kind)) {
            return m.arg.length() == 0 || m.arg.equalsIgnoreCase(data == null ? "" : data.trim());
        }
        return true;
    }

    private static final Pattern RUN = Pattern.compile(
            "^(?:(?:תפעיל|הפעל|תפעילי|הפעילי|להפעיל|תריץ|הרץ|להריץ|תעשה|בצע|תבצע)(?: לי)?(?: את)? )?(?:ה)?(?:מאקרו|מקרו) (?:(?:של|בשם) )?(.+)$");
    private static final Pattern RUN_NAME = Pattern.compile(
            "^(?:תפעיל|הפעל|תפעילי|הפעילי|להפעיל|תריץ|הרץ|להריץ)(?: לי)?(?: את)? (.+)$");
    static final Pattern LIST = Pattern.compile(
            "^(?:(?:מה|הצג|תציג|תראה|הראה|פתח|תפתח|אילו|איזה)(?: לי)?(?: את)? )?(?:ה)?(?:מאקרו|מקרו|מאקרואים|מקרואים|רשימת המאקרו|רשימת המאקרואים)(?: שלי| שיש לי| יש לי)?$");

    /**
     * המאקרו שביקשו להפעיל בשמו: השם לבד, "הפעל X" או "הפעל מאקרו X". null = אין כזה (ואז "הפעל מאקרו X" הולך למאקרו דרואיד).
     * גם מאקרו כבוי פועל כשמבקשים אותו בשמו: הכיבוי הוא של ההפעלה לבד.
     */
    static Macro named(List<Macro> all, String t) {
        String full = Rules.fold(t).trim();
        Macro hit = exact(all, full);
        if (hit != null) return hit;
        Matcher m = RUN.matcher(t);
        if (m.matches() && (hit = exact(all, Rules.fold(m.group(1)).trim())) != null) return hit;
        m = RUN_NAME.matcher(t);
        return m.matches() ? exact(all, Rules.fold(m.group(1)).trim()) : null;
    }

    private static Macro exact(List<Macro> all, String q) {
        if (q.length() == 0) return null;
        for (Macro m : all) if (m.name.length() > 0 && Rules.fold(m.name).trim().equals(q)) return m;
        return null;
    }

    /** תיאור של פחות מהמינימום: null = המאקרו מוכן לשמירה, אחרת מה חסר. */
    static String missing(List<Macro> all, Macro m) {
        if (m.steps.isEmpty()) return "עוד אין פעולות. מוסיפים ב\"הוספת פעולה\".";
        if (m.name.trim().length() == 0) return "עוד אין שם למאקרו.";
        if ((m.days & ALL_DAYS) == 0) return "לא נבחר אף יום.";
        String n = Rules.fold(m.name).trim();
        for (Macro x : all) if (x.id != m.id && Rules.fold(x.name).trim().equals(n)) return "כבר יש מאקרו בשם \"" + m.name + "\".";
        return null;
    }
}
