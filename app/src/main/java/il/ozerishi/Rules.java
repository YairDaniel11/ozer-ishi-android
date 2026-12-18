// מקור: efrul/ozer-ishi-android ozer13/app/src/main/java/il/ozer/assistant/core/Rules.java
package il.ozerishi;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import il.ozerishi.zim.HebText;

/**
 * כללי אוטומציה: "כש-Y (אחרי X דקות) תעשה Z". הטריגר = אירוע בטלפון (טעינה התחילה/נגמרה, שיחה נכנסת מאיש קשר
 * או מכל אחד, התראה מאפליקציה או מאדם); הפעולה = בקשה רגילה לעוזר, שרצה ב-{@link RuleRunner}. המתנה נקבעת
 * כשעון (מזהים מ-{@link #ALARM_BASE}) ונשמרת, כדי שתשרוד הפעלה מחדש. הפענוח מהדיבור - {@link #parse}.
 * Java טהור (בלי אנדרואיד): השמירה, השעונים ואנשי הקשר עוברים דרך {@link Host}, כדי שיהיה אפשר לבדוק ב-JUnit.
 */
final class Rules {
    private Rules() {}

    static final String CHARGE_ON = "charge_on", CHARGE_OFF = "charge_off", CALL = "call", NOTIF = "notif";
    /** מזהי השעונים של כללים: ALARM_BASE + מספר הכלל (כמו בגרסה של efrul). */
    static final int ALARM_BASE = 2000000;
    static final int MAX_RULES = 50, MAX_DELAY = 24 * 60;

    /** מה שהכללים צריכים מהטלפון. RuleRunner - אנדרואיד; בבדיקות - זיוף. */
    interface Host {
        /** הכללים השמורים (טקסט, ראו {@link #encode}). */
        String rules();
        void setRules(String s);
        /** ממתינים: id\tזמן בשורה. */
        String due();
        void setDue(String s);
        long now();
        void schedule(int alarmId, long at);
        void unschedule(int alarmId);
        /** האם המספר שייך לאיש הקשר הזה (שם או כינוי, "אמא" -> "רחל כהן"). */
        boolean callerIs(String name, String number);
        /** כינוי מההגדרות, או null. */
        String nickname(String name);
    }

    static final class Rule {
        int id;
        /** null = טריגר שלא נתמך (ב-arg הטריגר שנאמר) - רק בתוצאה של parse. */
        String trigger;
        /** שם איש קשר (call), אפליקציה/שולח (notif), או ריק. */
        String arg = "";
        /** דקות המתנה אחרי האירוע. */
        int delay;
        /** הבקשה לעוזר. */
        String action;
        /** notif: החבילה של האפליקציה, כשהשם הוא של אפליקציה ("וואטסאפ" -> com.whatsapp); אחרת ריק. */
        String pkg = "";

        /** "כשהטלפון מתחיל להיטען, אחרי חצי שעה: "תזכיר לי לנתק"". */
        String describe() {
            return "כש" + when() + (delay > 0 ? ", אחרי " + minutesText(delay) : "") + ": \"" + action + "\"";
        }

        String when() {
            if (CHARGE_ON.equals(trigger)) return "הטלפון מתחיל להיטען";
            if (CHARGE_OFF.equals(trigger)) return "הטלפון מתנתק מהמטען";
            if (CALL.equals(trigger)) return (arg.length() == 0 ? "מישהו" : arg) + " מתקשר";
            if (NOTIF.equals(trigger)) return "מגיעה הודעה מ" + arg;
            return trigger;
        }
    }

    /** "דקה", "רבע שעה", "חצי שעה", "שעה וחצי", "שעתיים", "3 שעות", "40 דקות". */
    static String minutesText(int m) {
        if (m == 1) return "דקה";
        if (m == 15) return "רבע שעה";
        if (m == 30) return "חצי שעה";
        if (m == 60) return "שעה";
        if (m == 90) return "שעה וחצי";
        if (m == 120) return "שעתיים";
        if (m == 24 * 60) return "יום";
        if (m % 60 == 0) return (m / 60) + " שעות";
        return m + " דקות";
    }

    // ---------- שמירה ----------

    /** שורה לכל כלל: id\tטריגר\tארגומנט\tהמתנה\tפעולה\tחבילה (כמו בגרסה של efrul). */
    static String encode(List<Rule> rules) {
        StringBuilder sb = new StringBuilder();
        for (Rule r : rules) {
            sb.append(r.id).append('\t').append(r.trigger).append('\t').append(clean(r.arg)).append('\t')
                    .append(r.delay).append('\t').append(clean(r.action)).append('\t').append(clean(r.pkg)).append('\n');
        }
        return sb.toString();
    }

    static List<Rule> decode(String s) {
        List<Rule> out = new ArrayList<>();
        if (s == null) return out;
        for (String line : s.split("\n")) {
            String[] p = line.split("\t", -1);
            if (p.length < 5) continue;
            try {
                Rule r = new Rule();
                r.id = Integer.parseInt(p[0]);
                r.trigger = p[1];
                r.arg = p[2];
                r.delay = Integer.parseInt(p[3]);
                r.action = p[4];
                if (p.length > 5) r.pkg = p[5];
                if (r.action.length() > 0) out.add(r);
            } catch (NumberFormatException ignored) {
                // שורה פגומה - מדלגים
            }
        }
        return out;
    }

    private static String clean(String s) {
        return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim();
    }

    static synchronized List<Rule> load(Host h) {
        return decode(h.rules());
    }

    /** הוספה; null = יש כבר יותר מדי כללים. */
    static synchronized Rule add(Host h, Rule r) {
        List<Rule> all = load(h);
        if (all.size() >= MAX_RULES) return null;
        int id = 1;
        for (Rule x : all) id = Math.max(id, x.id + 1);
        r.id = id;
        all.add(r);
        h.setRules(encode(all));
        return r;
    }

    static synchronized boolean remove(Host h, int id) {
        List<Rule> all = load(h);
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id != id) continue;
            all.remove(i);
            h.setRules(encode(all));
            setDue(h, id, 0);
            h.unschedule(ALARM_BASE + id);
            return true;
        }
        return false;
    }

    /** יש כלל עם הטריגר הזה (ההתראות לא נקראות כשאין כלל התראה). */
    static boolean has(Host h, String trigger) {
        for (Rule r : load(h)) if (trigger.equals(r.trigger)) return true;
        return false;
    }

    // ---------- אירועים ----------

    /**
     * אירוע בטלפון: data = "מספר\nשם" (call; השם - אם נמצא באנשי הקשר) או "חבילה\nשם האפליקציה\nכותרת\nטקסט" (notif).
     * מחזיר את הכללים שצריך להפעיל עכשיו; לכללים עם המתנה נקבע שעון (אירוע חוזר לפני הזמן - ההמתנה מתחילה מחדש).
     */
    static synchronized List<Rule> event(Host h, String kind, String data) {
        List<Rule> now = new ArrayList<>();
        for (Rule r : load(h)) {
            if (!kind.equals(r.trigger) || !matches(h, r, data)) continue;
            if (r.delay <= 0) {
                now.add(r);
                continue;
            }
            long at = h.now() + r.delay * 60000L;
            setDue(h, r.id, at);
            h.schedule(ALARM_BASE + r.id, at);
        }
        return now;
    }

    static boolean matches(Host h, Rule r, String data) {
        if (data == null) data = "";
        if (CALL.equals(r.trigger)) {
            if (r.arg.length() == 0) return true; // "כשמישהו מתקשר"
            String num = digits(data.split("\n", 2)[0]);
            return num.length() >= 7 && h.callerIs(r.arg, num);
        }
        if (NOTIF.equals(r.trigger)) {
            String[] d = data.split("\n", 2);
            if (r.pkg.length() > 0) return r.pkg.equals(d[0]);
            // שולח: הכותרת/הטקסט מכילים את השם (או את השם המלא של הכינוי - "אמא" -> "רחל כהן")
            if (r.arg.length() == 0) return false;
            String body = fold(d.length > 1 ? d[1] : "");
            if (body.contains(fold(r.arg))) return true;
            String name = h.nickname(r.arg);
            return name != null && name.length() > 0 && body.contains(fold(name));
        }
        return true;
    }

    static String fold(String s) {
        return HebText.fold(s.toLowerCase(Locale.ROOT));
    }

    static String digits(String s) {
        return s.replaceAll("[^0-9]", "");
    }

    /** 050-1234567 = +972501234567: משווים את 9 הספרות האחרונות. */
    static boolean sameNumber(String a, String b) {
        a = digits(a);
        b = digits(b);
        int n = Math.min(9, Math.min(a.length(), b.length()));
        return n >= 7 && a.endsWith(b.substring(b.length() - n)) && b.endsWith(a.substring(a.length() - n));
    }

    static boolean isAlarm(int id) {
        return id > ALARM_BASE && id <= ALARM_BASE + 100000;
    }

    /**
     * השעון של כלל צלצל: הכלל להפעלה, או null (נמחק בינתיים, או שאין לו המתנה פתוחה - ה-receiver פתוח לשידורים של
     * המערכת, ושידור מבחוץ לא יפעיל כלל).
     */
    static synchronized Rule due(Host h, int alarmId) {
        int id = alarmId - ALARM_BASE;
        if (!isAlarm(alarmId) || ("\n" + h.due()).indexOf("\n" + id + "\t") < 0) return null;
        setDue(h, id, 0);
        for (Rule r : load(h)) if (r.id == id) return r;
        return null;
    }

    /** אחרי הפעלה מחדש: ממתינים שזמנם עוד לא עבר - שוב לשעון; מה שפוספס בשעה האחרונה - בעוד דקה. */
    static synchronized void rescheduleAll(Host h) {
        long now = h.now();
        List<Rule> all = load(h);
        for (String line : h.due().split("\n")) {
            String[] p = line.split("\t");
            if (p.length < 2) continue;
            try {
                int id = Integer.parseInt(p[0]);
                long at = Long.parseLong(p[1]);
                Rule r = null;
                for (Rule x : all) if (x.id == id) r = x;
                if (r == null || at < now - 3600000L) {
                    setDue(h, id, 0);
                    continue;
                }
                h.schedule(ALARM_BASE + id, Math.max(at, now + 60000L));
            } catch (NumberFormatException ignored) {
                // שורה פגומה
            }
        }
    }

    static synchronized void setDue(Host h, int id, long at) {
        StringBuilder sb = new StringBuilder();
        for (String line : h.due().split("\n")) {
            if (line.length() == 0 || line.startsWith(id + "\t")) continue;
            sb.append(line).append('\n');
        }
        if (at > 0) sb.append(id).append('\t').append(at).append('\n');
        h.setDue(sb.toString());
    }

    // ---------- פעולות שמדברות על האירוע עצמו ----------

    private static final Pattern READ_IT = Pattern.compile(
            "^(תקריא|הקרא|תקרא|קרא|תגיד|תאמר|תכריז|הכרז)( לי)?( אותה| אותו| את ההודעה| את ההתראה| את התוכן| מה כתוב( בה| בו)?| מי מתקשר| מי זה)?$");

    /**
     * פעולה שמדברת על האירוע עצמו ("תקריא אותה", "תגיד מי מתקשר"): התשובה נבנית מהאירוע. null = פעולה רגילה, בקשה לעוזר.
     * בשיחה data = "מספר\nשם" (השם - מאנשי הקשר, אם נמצא).
     */
    static AssistantBase.Reply eventReply(Rule r, String data) {
        if (r.action == null || !READ_IT.matcher(r.action).matches()) return null;
        String d0 = data == null ? "" : data;
        AssistantBase.Reply out;
        if (NOTIF.equals(r.trigger)) {
            String[] d = d0.split("\n", 4);
            String app = d.length > 1 ? d[1] : "", title = d.length > 2 ? d[2] : "", text = d.length > 3 ? d[3] : "";
            String from = title.length() == 0 ? app : title;
            out = new AssistantBase.Reply(text.length() == 0 ? title : text);
            out.title = from.length() == 0 ? "התראה" : "הודעה מ" + from;
            out.speech = (from.length() == 0 ? "" : "הודעה מ" + from + ". ") + text;
        } else if (CALL.equals(r.trigger)) {
            String[] d = d0.split("\n", 2);
            String name = d.length > 1 ? d[1].trim() : "";
            String who = name.length() > 0 ? name + " מתקשר" : r.arg.length() > 0 ? r.arg + " מתקשר" : "שיחה נכנסת";
            out = new AssistantBase.Reply(who);
            if (name.length() == 0 && r.arg.length() == 0 && digits(d[0]).length() > 0) {
                out.text = "שיחה נכנסת מ-" + d[0].trim();
            }
            out.speech = who;
        } else {
            return null;
        }
        return out;
    }

    private static final Pattern REMIND_NOW = Pattern.compile("^(תזכיר|הזכר)( לי)? (ש|על |את )?(.+)$");
    private static final Pattern HAS_TIME = Pattern.compile(
            "(^| )(בעוד|מחר|מחרתיים|בשעה|היום|הערב|בערב|בבוקר|בצהריים|בלילה|ב-?\\d\\S*|ביום|בשבת)( |$)");

    /**
     * "תזכיר לי לנתק": בכלל, ההמתנה היא הזמן - התזכורת עכשיו, עם "לנתק". null = לא תזכורת, או תזכורת עם זמן משלה
     * ("תזכיר לי מחר בשמונה...", שעוברת לעוזר כרגיל).
     */
    static String reminderText(Rule r) {
        Matcher m = REMIND_NOW.matcher(r.action);
        if (!m.find() || HAS_TIME.matcher(m.group(4)).find()) return null;
        return m.group(4).trim();
    }

    // ---------- פענוח מהדיבור ----------

    private static final String[] CHARGE_ON_P = {
            "(אני )?(מחבר|מחברים|מכניס|מכניסים|שם|שמים)( את)? (ה)?(טלפון|מטען|מכשיר)( (ל|אל ה|ב|על ה)?(מטען|טעינה|חשמל))?",
            "(ה)?(טלפון|מכשיר) (מתחיל להיטען|מתחיל לטעון|מתחבר (ל|אל ה)?(מטען|חשמל|טעינה)|נכנס לטעינה|בטעינה|נטען)",
            "(ה)?טעינה מתחילה|מתחילה (ה)?טעינה|מתחילים לטעון"};
    private static final String[] CHARGE_OFF_P = {
            "(אני )?(מנתק|מנתקים|מוציא|מוציאים)( את)? (ה)?(טלפון|מטען|מכשיר)( (מה|מ)(מטען|טעינה|חשמל))?",
            "(ה)?(טלפון|מכשיר) (מתנתק|מפסיק להיטען|מפסיק לטעון|יוצא מטעינה)( (מה|מ)(מטען|חשמל|טעינה))?",
            "(ה)?טעינה (נגמרת|מסתיימת|מפסיקה)"};
    /** "רחל מתקשרת" - השם של איש הקשר יכול להיות בלשון נקבה; הפעולה נשמרת כמו שנאמרה. */
    private static final Pattern CALL_P = Pattern.compile("^(.{2,30}?) (מתקשר|מתקשרת|מצלצל|מצלצלת)( אליי| אלי| לי)?$");
    private static final Pattern NOTIF_P = Pattern.compile(
            "^(מגיעה|מגיע|יש|תגיע|יגיע|נכנסת|נכנס|אני מקבל|מקבלים|קיבלתי)( לי)? (הודעה|התראה|הודעת וואטסאפ|מייל|הודעות|התראות)( חדשה| חדשות)? (מ-|מאת |מ)(.{2,30})$");
    /** פעולה מתחילה בפועל ציווי/עתיד ("תדליק", "שלח", "הקרא") - כך יודעים איפה נגמר שם אחרי "מ..." או לפני "מתקשר". */
    private static final Pattern VERB = Pattern.compile(
            "^(אז |ואז )?(ת\\S{2,}|ו?(הדלק|כבה|הפעל|שלח|הקרא|נגן|פתח|התקשר|חייג|רשום|כתוב|הגבר|הנמך|השתק|עצור|צלם|נווט|הזכר)( |$))");
    /** מילים שמתחילות ב"כש" ואינן "כאשר" ("כשר", "כשרות", "כשל"). */
    private static final Pattern NOT_WHEN = Pattern.compile("^(כשר|כשרה|כשרים|כשרות|כשל|כשלון|כשלים|כשיר|כשירה|כשירות|כשף|כשפים)( |$)");
    /** "כשאני אומר X..." (פקודות שלי) ו"כשאתה שומע X התכוונתי ל..." (תיקון שמיעה) - לא כללים. */
    private static final Pattern NOT_RULE = Pattern.compile(
            "^(אני אומר|אני אומרת|אני אגיד|אגיד|אומר|אתה שומע|אתה תשמע|תשמע|שומעים|אני מבקש)( |$)");

    /** פענוח (טקסט אחרי normalize): null = זה לא כלל; Rule עם trigger==null = כלל עם טריגר שלא נתמך (arg = הטריגר שנאמר). */
    static Rule parse(String t) {
        if (t == null) return null;
        int delay = 0;
        String rest;
        Matcher m = Pattern.compile("^(.+?) אחרי ש(.+)$").matcher(t);
        String[] w = t.split(" ");
        int[] used = {0};
        int pre = HebNum.duration(w, 0, used);
        if (pre > 0 && m.find() && m.group(1).split(" ").length == used[0]) {
            delay = pre;
            rest = m.group(2);
        } else if (t.startsWith("כש") && t.length() > 4 && !NOT_WHEN.matcher(t).find()) {
            rest = t.substring(2);
        } else {
            return null;
        }
        if (rest.startsWith("-")) rest = rest.substring(1);
        if (NOT_RULE.matcher(rest).find()) return null;
        // הטריגר הקצר ביותר שאחריו באה פעולה ("מגיעה הודעה מרחל" + "תשלח לה תודה" - לא "...מרחל תשלח לה" + "תודה");
        // לפני הפעולה אולי "אחרי X" / "תחכה X ו"
        for (int cut = 1; cut <= rest.length(); cut++) {
            if (cut < rest.length() && rest.charAt(cut) != ' ') continue;
            String trig = rest.substring(0, cut).trim(), after = rest.substring(cut).trim();
            if (after.startsWith(",")) after = after.substring(1).trim();
            Rule r = trigger(trig);
            if (r == null) continue;
            String[] aw = after.split(" ");
            if (aw.length > 1 && (aw[0].equals("אחרי") || aw[0].equals("בעוד") || aw[0].equals("תחכה") || aw[0].equals("חכה"))) {
                int[] u = {0};
                int d = HebNum.duration(aw, 1, u);
                if (d > 0) {
                    delay = d;
                    after = join(aw, 1 + u[0]);
                }
            }
            after = after.replaceFirst("^(ואז|אז|ו)\\s+", "").trim();
            if (after.startsWith("ו") && after.length() > 3 && VERB.matcher(after.substring(1)).find()) after = after.substring(1);
            if (after.length() == 0 || !VERB.matcher(after).find()) continue;
            r.delay = Math.min(delay, MAX_DELAY);
            r.action = after;
            return r;
        }
        // נשמע כמו כלל ("כש<משהו> תעשה...") עם טריגר שלא נתמך; אחרת זה לא כלל ("כשאני עצוב מה לעשות").
        // "X אחרי ש..." בלי טריגר מוכר - לא כלל ("שעה אחרי שקיעה תזכיר לי..." שייך לתזכורות)
        if (delay > 0) return null;
        String[] rw = rest.split(" ");
        for (int k = 1; k < rw.length; k++) {
            if (!VERB.matcher(join(rw, k)).find()) continue;
            Rule unknown = new Rule();
            unknown.arg = join(rw, 0, k);
            return unknown;
        }
        return null;
    }

    private static String join(String[] w, int from) {
        return join(w, from, w.length);
    }

    private static String join(String[] w, int from, int to) {
        StringBuilder sb = new StringBuilder();
        for (int i = from; i < to; i++) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(w[i]);
        }
        return sb.toString();
    }

    private static Rule trigger(String s) {
        Rule r = new Rule();
        for (String p : CHARGE_ON_P) {
            if (s.matches(p)) {
                r.trigger = CHARGE_ON;
                return r;
            }
        }
        for (String p : CHARGE_OFF_P) {
            if (s.matches(p)) {
                r.trigger = CHARGE_OFF;
                return r;
            }
        }
        Matcher m = CALL_P.matcher(s);
        if (m.find()) {
            r.trigger = CALL;
            r.arg = m.group(1).trim();
            if (r.arg.matches("^(מישהו|מישהי|כל אחד|מי שהוא|הטלפון|המכשיר|הנייד)$")) r.arg = ""; // כל שיחה נכנסת
            return r;
        }
        m = NOTIF_P.matcher(s);
        if (m.find()) {
            r.trigger = NOTIF;
            r.arg = m.group(6).trim();
            return r;
        }
        return null;
    }

    // ---------- תיקון טריגר שנשמע לא נכון ----------

    /** המילים שבונות טריגר: מילה בטריגר שלא הובן ונשמעת כמו אחת מהן ("להיתען") - מוחלפת בה. */
    private static final String[] TRIGGER_WORDS = {"הטלפון", "טלפון", "המכשיר", "מתחיל", "מתחילה", "להיטען", "לטעון", "נטען",
            "טעינה", "הטעינה", "לטעינה", "מטעינה", "מטען", "המטען", "למטען", "מהמטען", "לחשמל", "מהחשמל", "חשמל", "מחבר", "מנתק",
            "מתנתק", "מתחבר", "מפסיק", "נגמרת", "מסתיימת", "מתקשר", "מצלצל", "מגיעה", "הודעה", "התראה", "מוציא", "מכניס"};

    /**
     * כלל שהטריגר שלו לא הובן ("כשהטלפון מתחיל להיתען תדליק את הפנס"): מנסים להחליף מילים בטריגר במילה הקרובה ברשימה.
     * null = לא נמצא תיקון שנותן טריגר מוכר.
     */
    static Rule fixTrigger(String t) {
        if (t == null || !t.startsWith("כש")) return null;
        Rule bad = parse(t);
        if (bad == null || bad.trigger != null) return null;
        String[] w = t.split(" ");
        boolean changed = false;
        int trigWords = bad.arg.split(" ").length;
        // המילים של הטריגר: אחרי "כש" (המילה הראשונה כוללת אותו) עד הפעולה
        for (int i = 0; i < w.length && i < trigWords; i++) {
            String word = w[i], pre = "";
            if (i == 0 && word.startsWith("כש")) {
                pre = "כש";
                word = word.substring(2);
            }
            String fix = nearWord(word);
            if (fix != null) {
                w[i] = pre + fix;
                changed = true;
            }
        }
        if (!changed) return null;
        Rule r = parse(join(w, 0));
        return r != null && r.trigger != null ? r : null;
    }

    private static String nearWord(String word) {
        if (word.length() < 3) return null;
        for (String k : TRIGGER_WORDS) if (k.equals(word)) return null;
        for (String k : TRIGGER_WORDS) if (HebSound.same(word, k)) return k;
        for (String k : TRIGGER_WORDS) if (word.length() >= 4 && Contacts.editDistance(word, k) <= 1) return k;
        return null;
    }

    // ---------- ניהול בקול ----------

    static final Pattern LIST = Pattern.compile(
            "^(מה |הצג |תציג |תראה |הראה |תקריא |הקרא )?(לי )?(את )?(ה)?(כללים|אוטומציות)( שלי| שיש לי| שהגדרתי)?$|^(אילו|איזה) (כללים|אוטומציות) יש( לי)?$|^רשימת (ה)?(כללים|אוטומציות)$");
    static final Pattern REMOVE = Pattern.compile(
            "^(מחק|תמחק|בטל|תבטל|הסר|תסיר)( את)? (ה)?(כלל|אוטומציה)( מספר| של| על)? (.+)$");

    /** "2", "שתיים", "השני": מספר הכלל; -1 = לא מספר. */
    static int number(String which) {
        String s = which.trim();
        if (s.matches("\\d{1,6}")) return Integer.parseInt(s);
        if (s.matches("\\d+")) return -1; // מספר ענק - לא קריסה
        String[] ord = {"הראשון", "השני", "השלישי", "הרביעי", "החמישי", "השישי", "השביעי", "השמיני", "התשיעי", "העשירי"};
        for (int i = 0; i < ord.length; i++) if (ord[i].equals(s)) return i + 1;
        HebNum.Num n = HebNum.parse(s.split(" "), 0);
        return n != null && n.words == s.split(" ").length ? n.value : -1;
    }

    /** הכללים שמתאימים לשם/מילה ("של אבא", "וואטסאפ", "פנס"): לפי מי/מה מפעיל ולפי הפעולה. */
    static List<Rule> byText(List<Rule> all, String which) {
        List<Rule> out = new ArrayList<>();
        String q = fold(which.trim().replaceFirst("^(של|על|עם) ", ""));
        if (q.length() < 2) return out;
        for (Rule r : all) {
            if (fold(r.arg).equals(q)) out.add(r);
        }
        if (!out.isEmpty()) return out;
        for (Rule r : all) {
            if (fold(r.when()).contains(q) || fold(r.action).contains(q)) out.add(r);
        }
        return out;
    }
}
